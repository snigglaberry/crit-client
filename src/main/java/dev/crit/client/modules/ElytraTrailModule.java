package dev.crit.client.modules;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.crit.client.mixin.LivingEntityRendererAccessor;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.equipment.ElytraModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Two soft, camera-facing ribbons anchored to the animated tips of your elytra. */
public final class ElytraTrailModule extends Module {
    private static final RenderStateDataKey<Frame> FRAME = RenderStateDataKey.create(() -> "Crit elytra trails");
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("critclient", "textures/effect/elytra_trail.png");
    private final ElytraTrailState trail = new ElytraTrailState();
    private int color = 0xFFFFFF;
    private double duration = 3.0;
    private double width = 0.065;
    private ClientLevel level;
    private int playerId = -1;
    private EntityModelSet modelSet;
    private ElytraModel model;

    private record Frame(List<ElytraTrailState.Sample> samples, double time, double duration, double width, int color) {}

    public ElytraTrailModule() {
        super("elytra_trail", "Elytra Trail", "Leave smooth, fading ribbons behind both elytra wing tips as you glide.", false);
    }

    public void register() {
        LevelExtractionEvents.END_EXTRACTION.register(this::extract);
        LevelRenderEvents.COLLECT_SUBMITS.register(this::submit);
    }

    public int color() { return color; }
    public void color(int value) { color = value & 0xFFFFFF; Modules.save(); }
    public double duration() { return duration; }
    public void duration(double value) { if (Double.isFinite(value)) duration = Math.clamp(value, 0.5, 6.0); Modules.save(); }
    public double width() { return width; }
    public void width(double value) { if (Double.isFinite(value)) width = Math.clamp(value, 0.02, 0.2); Modules.save(); }

    @Override
    public void onDisable() { reset(); }

    private void reset() {
        trail.clear();
        level = null;
        playerId = -1;
    }

    @Override
    public void tick(Minecraft mc) {
        if (!enabled() || mc.level != level || mc.player == null || mc.player.getId() != playerId) reset();
    }

    private void extract(LevelExtractionContext context) {
        context.levelState().setData(FRAME, null);
        Minecraft mc = Minecraft.getInstance();
        if (!enabled() || mc.player == null || mc.level == null) {
            reset();
            return;
        }
        if (level != mc.level || playerId != mc.player.getId()) {
            reset();
            level = mc.level;
            playerId = mc.player.getId();
        }
        float partialTick = context.deltaTracker().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() / 20.0 + partialTick / 20.0;
        if (mc.player.isFallFlying() && mc.player.isAlive() && !mc.player.isSpectator()
                && !mc.player.isInvisible() && mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
            var renderer = mc.getEntityRenderDispatcher().getPlayerRenderer(mc.player);
            AvatarRenderState state = renderer.createRenderState(mc.player, partialTick);
            if (modelSet != mc.getEntityModels()) {
                modelSet = mc.getEntityModels();
                model = new ElytraModel(modelSet.bakeLayer(ModelLayers.ELYTRA));
            }
            model.setupAnim(state);
            PoseStack pose = new PoseStack();
            Vec3 offset = renderer.getRenderOffset(state);
            // Match LivingEntityRenderer and WingsLayer, keeping large world coordinates out of float matrices.
            pose.translate(offset.x, offset.y, offset.z);
            pose.scale(state.scale, state.scale, state.scale);
            var access = (LivingEntityRendererAccessor) renderer;
            access.critclient$setupRotations(state, pose, state.bodyRot, state.scale);
            pose.scale(-1f, -1f, 1f);
            access.critclient$scale(state, pose);
            pose.translate(0f, -1.501f, 0.125f);
            model.root().translateAndRotate(pose);
            Vec3 origin = new Vec3(state.x, state.y, state.z);
            // The long outer corners of the vanilla wing boxes, in model pixels.
            Vec3 left = tip(pose, model.root().getChild("left_wing"), -10f, origin);
            Vec3 right = tip(pose, model.root().getChild("right_wing"), 10f, origin);
            trail.sample(left, right, now);
        } else {
            trail.stop();
        }
        List<ElytraTrailState.Sample> samples = trail.snapshot(now, duration);
        if (samples.size() > 1) context.levelState().setData(FRAME, new Frame(samples, now, duration, width, color));
    }

    private static Vec3 tip(PoseStack pose, ModelPart wing, float x, Vec3 origin) {
        pose.pushPose();
        wing.translateAndRotate(pose);
        Vector3f point = pose.last().pose().transformPosition(x / 16f, 20f / 16f, 1f / 16f, new Vector3f());
        pose.popPose();
        return origin.add(point.x, point.y, point.z);
    }

    private void submit(LevelRenderContext context) {
        if (Minecraft.getInstance().options.getCameraType().isFirstPerson()) return;
        Frame frame = context.levelState().getData(FRAME);
        if (frame == null || !enabled()) return;
        Vec3 camera = context.levelState().cameraRenderState.pos;
        // Use the vanilla translucent beam pipeline: Iris maps it into the shader pack's
        // world passes, with smooth alpha blending and no transparent depth writes.
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.beaconBeam(TEXTURE, true), (pose, vertices) -> {
            ribbon(frame, camera, pose, vertices, true);
            ribbon(frame, camera, pose, vertices, false);
        });
    }

    private static Vec3 point(ElytraTrailState.Sample sample, boolean left) { return left ? sample.left() : sample.right(); }

    private static void ribbon(Frame frame, Vec3 camera, PoseStack.Pose pose, VertexConsumer vertices, boolean left) {
        Vec3 previousSide = null;
        Vec3 previousPoint = null;
        float previousFade = 0;
        for (int i = 0; i < frame.samples.size(); i++) {
            var sample = frame.samples.get(i);
            Vec3 position = point(sample, left);
            Vec3 before = i > 0 && sample.connected() ? point(frame.samples.get(i - 1), left) : position;
            Vec3 after = i + 1 < frame.samples.size() && frame.samples.get(i + 1).connected()
                    ? point(frame.samples.get(i + 1), left) : position;
            Vec3 tangent = after.subtract(before);
            Vec3 side = tangent.cross(camera.subtract(position));
            if (side.lengthSqr() < 1.0e-10) side = previousSide != null ? previousSide : new Vec3(1, 0, 0);
            side = side.normalize();
            if (previousSide != null && side.dot(previousSide) < 0) side = side.scale(-1);
            float fade = ElytraTrailState.fade(frame.time - sample.time(), frame.duration);
            Vec3 relative = position.subtract(camera);
            if (sample.connected() && previousPoint != null && relative.distanceToSqr(previousPoint) > 1.0e-10) {
                // A bright centre with feathered transparent edges, tapered toward the fading tail.
                band(vertices, pose, previousPoint, relative, previousSide, side, previousFade, fade, frame, -1, -0.35, 0, 1);
                band(vertices, pose, previousPoint, relative, previousSide, side, previousFade, fade, frame, -0.35, 0.35, 1, 1);
                band(vertices, pose, previousPoint, relative, previousSide, side, previousFade, fade, frame, 0.35, 1, 1, 0);
            }
            previousSide = side;
            previousPoint = relative;
            previousFade = fade;
        }
    }

    private static void band(VertexConsumer vertices, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 sideA, Vec3 sideB,
                             float fadeA, float fadeB, Frame frame, double inner, double outer, float alphaInner, float alphaOuter) {
        double widthA = frame.width * 0.5 * Math.sqrt(fadeA), widthB = frame.width * 0.5 * Math.sqrt(fadeB);
        Vec3 ai = a.add(sideA.scale(widthA * inner)), ao = a.add(sideA.scale(widthA * outer));
        Vec3 bi = b.add(sideB.scale(widthB * inner)), bo = b.add(sideB.scale(widthB * outer));
        Vec3 normal = sideA.cross(b.subtract(a)).normalize();
        vertex(vertices, pose, ai, normal, 0, 0, frame.color, fadeA * alphaInner);
        vertex(vertices, pose, ao, normal, 1, 0, frame.color, fadeA * alphaOuter);
        vertex(vertices, pose, bo, normal, 1, 1, frame.color, fadeB * alphaOuter);
        vertex(vertices, pose, bi, normal, 0, 1, frame.color, fadeB * alphaInner);
        // Beam faces are culled; submit the reverse face too so turns remain visible
        // from either side without changing the shared vanilla pipeline.
        normal = normal.scale(-1);
        vertex(vertices, pose, bi, normal, 0, 1, frame.color, fadeB * alphaInner);
        vertex(vertices, pose, bo, normal, 1, 1, frame.color, fadeB * alphaOuter);
        vertex(vertices, pose, ao, normal, 1, 0, frame.color, fadeA * alphaOuter);
        vertex(vertices, pose, ai, normal, 0, 0, frame.color, fadeA * alphaInner);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, Vec3 point, Vec3 normal,
                               float u, float v, int color, float alpha) {
        vertices.addVertex(pose, (float) point.x, (float) point.y, (float) point.z)
                .setColor((Math.round(alpha * 230) << 24) | color)
                .setUv(u, v).setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    @Override
    void read(JsonObject o) {
        super.read(o);
        if (o == null) return;
        if (o.has("color")) color = o.get("color").getAsInt() & 0xFFFFFF;
        if (o.has("duration")) {
            double value = o.get("duration").getAsDouble();
            if (Double.isFinite(value)) duration = Math.clamp(value, 0.5, 6.0);
        }
        if (o.has("width")) {
            double value = o.get("width").getAsDouble();
            if (Double.isFinite(value)) width = Math.clamp(value, 0.02, 0.2);
        }
    }

    @Override
    JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("color", color);
        o.addProperty("duration", duration);
        o.addProperty("width", width);
        return o;
    }
}
