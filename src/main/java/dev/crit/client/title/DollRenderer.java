package dev.crit.client.title;

import com.mojang.blaze3d.platform.NativeImage;
import dev.crit.client.CritClient;
import dev.crit.client.Net;
import dev.crit.client.accounts.Sessions;
import dev.crit.client.skins.AuthState;
import dev.crit.client.skins.OfflineSkin;
import dev.crit.client.skins.SkinApi;
import dev.crit.client.skins.SkinLibrary;
import dev.crit.client.skins.SkinOverride;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.concurrent.Callable;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;

/**
 * Draws the player at the main menu with the game's own GPU player model (the same crisp model the skin
 * picker uses) instead of a software raycaster, and keeps track of which skin to draw. Skins are still
 * fetched/decoded off the render thread; the image is uploaded as a local dynamic texture. The menu's
 * ragdoll puppet ({@link TitleDoll}) re-poses the six body parts directly, so its pose must already be in
 * model space (see {@link #idlePose(double, double)}).
 */
public final class DollRenderer {
    public static final int PART_COUNT = 6;
    /** x, y, z pivot followed by model x rotation, model y rotation and screen z rotation. */
    public static final int POSE_STRIDE = 6;
    public static final int POSE_SIZE = PART_COUNT * POSE_STRIDE;

    // Camera tilt passed to the GUI skin renderer (degrees); TitleDoll projects input and arena bounds with
    // the same values so the ragdoll lines up with the rendered, three-quarter view model.
    public static final float TILT_X = -6f;
    public static final float TILT_Y = 28f;
    public static final float PIVOT_Y = -1.0625f;

    // ------------------------------------------------------------------ skin loading

    public record Skin(byte[] png, boolean slim) {}
    private record Texture(int[] pixels, int width, int height, boolean slim, boolean legacy) {}

    private static volatile Texture skin;
    private static volatile boolean failed;
    private static String loadedKey = "";
    private static int request;

    /** Starts loading the menu player's current skin (local, account, library or a server's player skin). */
    public static void offerSkin(Minecraft mc) {
        var local = OfflineSkin.preview();
        if (local != null) {
            useLocalSkin(local.id().toString(), local.pixels(), local.slim());
            return;
        }
        var user = mc.getUser();
        boolean offline = AuthState.isLocalSession(user);
        boolean ely = "ely".equals(Sessions.launcherAccountType(user));
        String active = !offline && !ely && SkinOverride.active() ? SkinLibrary.active() : "";
        var profile = user.getProfileId();
        String key = user.getName() + ":" + profile + ":" + offline + ":" + ely + ":" + active;
        ensureSkin(key, () -> {
            if (!offline) {
                try {
                    if (!ely && !active.isEmpty()) {
                        for (SkinLibrary.Entry e : SkinLibrary.all()) {
                            if (active.equals(e.id)) return new Skin(SkinLibrary.bytes(e), e.slim);
                        }
                    }
                    var remote = ely ? SkinApi.elySkin(user.getName()) : SkinApi.steal(user.getName());
                    return new Skin(remote.png(), remote.slim());
                } catch (IOException | RuntimeException ignored) {
                    // Use the bundled default when the profile service cannot provide a skin.
                }
            }
            var vanilla = DefaultPlayerSkin.get(profile);
            try (var in = mc.getResourceManager().open(vanilla.body().texturePath())) {
                return new Skin(in.readAllBytes(), vanilla.model() == PlayerModelType.SLIM);
            }
        });
    }

    static boolean failed() { return failed; }

    /** Offline skins are already decoded at boot. Display them without waiting for an I/O worker. */
    static synchronized void useLocalSkin(String key, int[] pixels, boolean slim) {
        if (key.equals(loadedKey)) return;
        select(key);
        skin = new Texture(pixels, 64, 64, slim, false);
    }

    /** Starts loading the skin for this key (once per key). */
    static synchronized void ensureSkin(String key, Callable<Skin> loader) {
        if (key.equals(loadedKey)) return;
        int id = select(key);
        Net.POOL.execute(() -> {
            try {
                Skin source = loader.call();
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(source.png()));
                if (img == null) throw new IllegalStateException("not an image");
                int w = img.getWidth(), h = img.getHeight();
                int[] px = img.getRGB(0, 0, w, h, null, 0, w);
                boolean leg = h * 2 == w;
                finish(id, new Texture(px, w, h, !leg && source.slim(), leg));
            } catch (Exception e) {
                finish(id, null);
            }
        });
    }

    private static int select(String key) {
        loadedKey = key;
        skin = null;
        failed = false;
        return ++request;
    }

    private static synchronized void finish(int id, Texture texture) {
        if (id != request) return;
        skin = texture;
        failed = texture == null;
    }

    /** Forgets the loaded key so the next offerSkin tries again (used after a failure). */
    static synchronized void retry() { select(""); }

    // ------------------------------------------------------------------ GPU texture + models

    private static Identifier uploadedId;
    private static Texture uploaded;
    private static Texture uploadFailed;
    private static int uploadCounter;
    private static Rig wideRig, slimRig;
    private static boolean modelFailed;
    private static long lastModelTry;

    private record Rig(Model.Simple model, ModelPart head, ModelPart body,
                       ModelPart rightArm, ModelPart leftArm, ModelPart rightLeg, ModelPart leftLeg) {}

    /** Makes sure the current skin is uploaded and the robot models are baked; render thread only. */
    public static boolean ensure(Minecraft mc) {
        Texture s = skin;
        if (s == null) return false;
        if (uploadedId == null || uploaded != s) {
            if (s == uploadFailed) return false;
            if (!upload(mc, s)) {
                uploadFailed = s;
                return false;
            }
        }
        if ((wideRig == null || slimRig == null) && !modelFailed) {
            long now = System.currentTimeMillis();
            if (now - lastModelTry > 5000) {
                lastModelTry = now;
                try {
                    wideRig = rig(mc, false);
                    slimRig = rig(mc, true);
                } catch (Throwable t) {
                    modelFailed = true;
                    CritClient.LOG.warn("Couldn't bake the player model for the menu doll", t);
                }
            }
        }
        return (s.slim() ? slimRig : wideRig) != null;
    }

    /** Whether the currently selected skin uses the slim arm model. */
    public static boolean isSlim() {
        Texture s = uploaded != null ? uploaded : skin;
        return s != null && s.slim();
    }

    private static boolean upload(Minecraft mc, Texture s) {
        DynamicTexture texture = null;
        try {
            NativeImage image = toImage(s);
            texture = new DynamicTexture(() -> "Crit Client menu doll skin", image);
            Identifier id = Identifier.fromNamespaceAndPath("critclient", "doll/skin_" + (uploadCounter++));
            mc.getTextureManager().register(id, texture);
            Identifier old = uploadedId;
            uploadedId = id;
            uploaded = s;
            uploadFailed = null;
            if (old != null) mc.getTextureManager().release(old);
            return true;
        } catch (Throwable t) {
            if (texture != null) texture.close();
            CritClient.LOG.warn("Couldn't upload the menu doll skin", t);
            return false;
        }
    }

    /** Pixels (width x height ARGB) -> NativeImage, expanding legacy 64x32 skins into the modern layout. */
    private static NativeImage toImage(Texture s) {
        int[] px = s.pixels();
        int w = s.width(), h = s.height();
        NativeImage img;
        if (s.legacy() || w == 64 && h == 32) {
            img = new NativeImage(w, w, false);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) img.setPixel(x, y, px[y * w + x]);
            }
            // Legacy skins share the right limbs' texture; modern models read the left limbs from the lower half.
            copyRegion(img, 0, 16, 16, 16, 16, 48);
            copyRegion(img, 40, 16, 16, 16, 32, 48);
        } else {
            img = new NativeImage(w, h, false);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) img.setPixel(x, y, px[y * w + x]);
            }
        }
        return img;
    }

    private static void copyRegion(NativeImage img, int sx, int sy, int w, int h, int dx, int dy) {
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) img.setPixel(dx + x, dy + y, img.getPixel(sx + x, sy + y));
        }
    }

    private static Rig rig(Minecraft mc, boolean slim) {
        Model.Simple model = new Model.Simple(
                mc.getEntityModels().bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER),
                RenderTypes::entityTranslucent);
        ModelPart root = model.root();
        return new Rig(model, root.getChild("head"), root.getChild("body"),
                root.getChild("right_arm"), root.getChild("left_arm"),
                root.getChild("right_leg"), root.getChild("left_leg"));
    }

    /**
     * Poses the player model from 6 part transforms in model pixels. For each part i the six doubles are
     * pivot x, pivot y, z offset (all in model pixels; 16 per block), then model x, model y and screen z
     * rotations in radians. Parts are ordered head, body, right arm, left arm, right leg, left leg; the
     * second skin layer follows its base part automatically.
     */
    public static void render(GuiGraphicsExtractor g, Minecraft mc, int x0, int y0, int x1, int y1,
                              float scale, double[] pose) {
        render(g, mc, x0, y0, x1, y1, scale, 0.0, 0.0, pose);
    }

    /** Same as above, with the model shifted by ({@code ox}, {@code oy}) blocks from the rectangle centre. */
    public static void render(GuiGraphicsExtractor g, Minecraft mc, int x0, int y0, int x1, int y1,
                              float scale, double ox, double oy, double[] pose) {
        Rig rig = (uploaded != null && uploaded.slim() ? slimRig : wideRig);
        if (rig == null || uploadedId == null) return;
        double px = ox * 16.0, py = oy * 16.0;
        pose(rig.head, pose, 0, px, py);
        pose(rig.body, pose, 1, px, py);
        pose(rig.rightArm, pose, 2, px, py);
        pose(rig.leftArm, pose, 3, px, py);
        pose(rig.rightLeg, pose, 4, px, py);
        pose(rig.leftLeg, pose, 5, px, py);
        // Tilted three-quarter camera; TitleDoll mirrors this projection for picking and boundaries.
        g.skin(rig.model, uploadedId, scale, TILT_X, TILT_Y, PIVOT_Y, x0, y0, x1, y1);
    }

    private static void pose(ModelPart part, double[] pose, int i, double ox, double oy) {
        int k = i * POSE_STRIDE;
        part.setPos((float) (pose[k] + ox), (float) (pose[k + 1] + oy), (float) pose[k + 2]);
        part.setRotation((float) pose[k + 3], (float) pose[k + 4], (float) pose[k + 5]);
    }

    /**
     * A relaxed standing pose for the menu doll (part order head, body, right arm, left arm, right leg,
     * left leg; x/y pivot in model pixels, z layer offset, model x rotation, model y rotation and screen z
     * rotation). {@code lean} (-1..1) makes the head and arms follow the mouse a little.
     */
    public static double[] idlePose(double time, double lean) {
        double[] p = new double[POSE_SIZE];
        double body = 0.018 * Math.sin(time * 1.5) + 0.022 * lean;
        double cb = Math.cos(body), sb = Math.sin(body);
        // head: pivot stays at the neck (0,0); a little extra tilt towards the pointer
        put(p, 0, 0, 0, 0.10, body + 0.030 * Math.sin(time * 1.15 + 0.6) + 0.11 * lean);
        put(p, 1, 0, 0, 0.0, body);
        double swing = 0.045 * Math.sin(time * 1.5 + 0.3);
        // shoulders sit at (-5,2) and (5,2) model pixels and ride along with the torso
        double rsx = cb * -5 - sb * 2, rsy = sb * -5 + cb * 2;
        double lsx = cb * 5 - sb * 2, lsy = sb * 5 + cb * 2;
        put(p, 2, rsx, rsy, 0.40, body + swing + 0.05 * lean);
        put(p, 3, lsx, lsy, 0.42, body - swing + 0.05 * lean);
        put(p, 4, -1.9, 12, -0.30, 0.006 * Math.sin(time * 1.0));
        put(p, 5, 1.9, 12, -0.32, -0.006 * Math.sin(time * 1.0));
        return p;
    }

    private static void put(double[] p, int i, double x, double y, double z, double theta) {
        int k = i * POSE_STRIDE;
        p[k] = x;
        p[k + 1] = y;
        p[k + 2] = z;
        p[k + 3] = 0;
        p[k + 4] = 0;
        p[k + 5] = theta;
    }

    private DollRenderer() {}
}
