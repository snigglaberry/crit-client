package dev.crit.client.fx;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.crit.client.modules.CustomTotemModule.Style;
import dev.crit.client.modules.Modules;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.item.SpecialModelWrapper;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Skin-backed item models, rebuilt along with Minecraft's models on each resource reload. */
public final class TotemRenderer implements SpecialModelRenderer<PlayerSkin> {
    private static final Identifier TOTEM = Identifier.withDefaultNamespace("totem_of_undying");
    private static final Set<Direction> ALL_FACES = EnumSet.allOf(Direction.class);
    private final Style style;
    private final Model.Simple wide;
    private final Model.Simple slim;

    public static void register() {
        ModelLoadingPlugin.register(plugin -> plugin.modifyItemModelAfterBake().register((original, context) -> {
            if (!TOTEM.equals(context.itemId())) return original;
            var baking = context.bakingContext();
            var baker = baking.blockModelBaker();
            var base = baker.getModel(TOTEM.withPrefix("item/"));
            var properties = ModelRenderProperties.fromResolvedModel(baker, base, base.getTopTextureSlots());
            var styles = new EnumMap<Style, ItemModel>(Style.class);
            for (Style style : Style.values()) {
                var renderer = new TotemRenderer(style, baking.entityModelSet());
                styles.put(style, new SpecialModelWrapper<>(renderer, properties(style, properties), context.transformation()));
            }
            return (state, stack, resolver, display, level, owner, seed) -> {
                var module = Modules.CUSTOM_TOTEM;
                ItemModel model = module.appliesTo(stack) ? styles.get(module.style()) : original;
                model.update(state, stack, resolver, display, level, owner, seed);
            };
        }));
    }

    static ModelRenderProperties properties(Style style, ModelRenderProperties base) {
        if (style == Style.MINI_ME) return base;
        // Only angle the inventory preview. Both hands inherit the equipped totem's pose and scale.
        ItemTransforms t = base.transforms();
        ItemTransform gui = new ItemTransform(new Vector3f(7, -14, 0), new Vector3f(), new Vector3f(0.96f));
        return new ModelRenderProperties(false, base.particleMaterial(),
                new ItemTransforms(t.thirdPersonLeftHand(), t.thirdPersonRightHand(),
                        t.firstPersonLeftHand(), t.firstPersonRightHand(), t.head(), gui,
                        t.ground(), t.fixed(), t.fixedFromBottom()));
    }

    TotemRenderer(Style style, EntityModelSet models) {
        this.style = style;
        wide = model(style, models, false);
        slim = model(style, models, true);
    }

    @Override public PlayerSkin extractArgument(ItemStack stack) {
        // SpecialModelWrapper includes this value in the inventory's item cache key.
        return Modules.CUSTOM_TOTEM.skin(Minecraft.getInstance());
    }

    @Override public void submit(PlayerSkin skin, PoseStack pose, SubmitNodeCollector collector,
                                 int light, int overlay, boolean foil, int outline) {
        var model = skin.model() == PlayerModelType.SLIM ? slim : wide;
        pose.pushPose();
        transform(pose);
        collector.submitModel(model, Unit.INSTANCE, pose, model.renderType(skin.body().texturePath()),
                light, overlay, -1, null, outline, null);
        if (foil) collector.submitModel(model, Unit.INSTANCE, pose, RenderTypes.entityGlint(),
                light, overlay, -1, null, 0, null);
        pose.popPose();
    }

    @Override public void getExtents(Consumer<Vector3fc> visitor) {
        PoseStack pose = new PoseStack();
        transform(pose);
        wide.root().getExtentsForGui(pose, visitor);
    }

    private void transform(PoseStack pose) {
        pose.translate(0.5f, 0.5f, 0.5f);
        float scale = switch (style) {
            case MINI_ME -> 1f;
            case PLUSHIE -> 16f / 32f;
            case MODEL_3D -> 16f / 34f;
        };
        // Player meshes use positive Y down, with their front facing negative Z.
        pose.scale(scale, -scale, -scale);
        pose.translate(0, style == Style.PLUSHIE ? 2f / 16f : -8f / 16f, 0);
    }

    private static Model.Simple model(Style style, EntityModelSet models, boolean slim) {
        if (style == Style.MINI_ME) return new Model.Simple(miniMe(slim), RenderTypes::entityCutoutCull);
        ModelPart root = models.bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER);
        if (style == Style.PLUSHIE) {
            ModelPart head = root.getChild("head");
            head.xScale = head.yScale = head.zScale = 2;
            root.getChild("body").yScale = 8f / 12f;
            for (String side : List.of("right", "left")) {
                ModelPart arm = root.getChild(side + "_arm");
                arm.y = 0;
                arm.yScale = 0.68f;
                arm.zRot = Math.copySign((float) Math.PI / 4, -arm.x);
                ModelPart leg = root.getChild(side + "_leg");
                leg.y = 8;
                leg.yScale = 4.5f / 12f;
            }
        }
        return new Model.Simple(root, RenderTypes::entityTranslucent);
    }

    /** Build a 16-pixel sprite with the same one-pixel depth as a generated Minecraft item. */
    static ModelPart miniMe(boolean slim) {
        var strips = new ArrayList<ModelPart.Cube>();
        strip(strips, 5, 0, 6, 1, 9, 8, 32, 0);
        strip(strips, 4, 1, 8, 7, 8, 9, 32, 0);
        int[] shirt = {21, 24, 26, 29, 31};
        for (int i = 0; i < shirt.length; i++) strip(strips, 4, 8 + i, 8, 1, 20, shirt[i], 0, 16);
        int[] arms = {0, 5, 8, 11};
        for (int i = 0; i < arms.length; i++) {
            int inset = i == 3 ? 1 : 0;
            strip(strips, 1 + inset, 7 + i, 3 - inset, 1, (slim ? 44 : 45) + inset, 20 + arms[i], 0, 16);
            strip(strips, 12, 7 + i, 3 - inset, 1, 36, 52 + arms[i], 16, 0);
        }
        int[] legs = {3, 10, 11};
        for (int i = 0; i < legs.length; i++) {
            int width = i == 2 ? 2 : 3;
            strip(strips, 8 - width, 13 + i, width, 1, 8 - width, 20 + legs[i], 0, 16);
            strip(strips, 8, 13 + i, width, 1, 20, 52 + legs[i], -16, 0);
        }
        return new ModelPart(strips, Map.of());
    }

    private static void strip(List<ModelPart.Cube> strips, int x, int y, int w, int h,
                              int u, int v, int outerU, int outerV) {
        strips.add(extrude(x, y, w, h, u, v, 0));
        // Lift the hat/clothing slightly along each face normal to prevent depth fighting.
        strips.add(extrude(x, y, w, h, u + outerU, v + outerV, 0.01f));
    }

    private static ModelPart.Cube extrude(int x, int y, int w, int h, int u, int v, float lift) {
        var cube = new ModelPart.Cube(0, 0, x - 8, y, -0.5f, w, h, 1, 0, 0, 0, false, 64, 64, ALL_FACES);
        // A skin strip isn't an unfolded box texture. Project it onto both faces and sample
        // the center of the outermost texel along each edge to carry the color around the rim.
        for (var face : cube.polygons) {
            var n = face.normal();
            var vertices = face.vertices();
            for (int i = 0; i < vertices.length; i++) {
                var p = vertices[i];
                float texU = u + p.x() - cube.minX - n.x() * 0.5f;
                float texV = v + p.y() - cube.minY - n.y() * 0.5f;
                vertices[i] = new ModelPart.Vertex(p.x() + n.x() * lift, p.y() + n.y() * lift,
                        p.z() + n.z() * lift, texU / 64, texV / 64);
            }
        }
        return cube;
    }
}
