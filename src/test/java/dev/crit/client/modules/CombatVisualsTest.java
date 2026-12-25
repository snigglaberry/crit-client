package dev.crit.client.modules;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.crit.client.fx.TotemRendererChecks;
import java.util.List;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Checks saved module data, totem geometry and icon assets without opening a game window. */
public final class CombatVisualsTest {
    public static void main(String[] args) throws Exception {
        lowFire();
        effects();
        totem();
        TotemRendererChecks.run();
        for (String id : List.of("low_fire", "hit_effects", "custom_totem")) icon(id);
        System.out.println("CombatVisualsTest: all checks passed");
    }

    private static void lowFire() {
        var fire = new LowFireModule();
        var original = new Matrix4f().translate(0.24f, -0.3f, 0).rotateY(-0.175f);
        var pose = new Matrix4f(original);
        check(!fire.enabled() && fire.height() == 30 && fire.applyHeight(pose, 70) && pose.equals(original),
                "Disabled fire stays in place");
        fire.read(json("{enabled:true, height:30}"));
        for (float fov : new float[] { 60, 70, 90 }) {
            check(fire.applyHeight(pose.set(original), fov), "Partial height keeps the flames visible");
            for (float x : new float[] { -0.5f, 0.5f }) {
                Vector3f before = original.transformPosition(x, 0.5f, -0.5f, new Vector3f());
                Vector3f after = pose.transformPosition(x, 0.5f, -0.5f, new Vector3f());
                double bottom = before.z * Math.tan(Math.toRadians(fov) / 2);
                check(before.x == after.x && before.z == after.z && Math.abs((after.y - bottom) / (before.y - bottom) - 0.3) < 1e-6,
                        "Keep 30% of the visible height at both edges of the angled flame");
            }
        }
        var copy = new LowFireModule();
        copy.read(fire.write());
        check(copy.enabled() && copy.height() == fire.height(), "Fire settings round trip");
        copy.read(json("{height:101}"));
        check(copy.height() == 100 && copy.applyHeight(pose.set(original), 70) && pose.equals(original),
                "Upper limit restores vanilla height");
        copy.read(json("{height:-20}"));
        check(copy.height() == 0 && !copy.applyHeight(pose, 70), "Lower limit hides the overlay");
    }

    private static void effects() {
        var hit = new HitEffectsModule();
        var kill = new KillEffectsModule();
        check(!hit.enabled() && hit.durationTicks() == 5 && hit.amount() == 12, "Short hit defaults");
        check(kill.durationTicks() == 40 && kill.amount() == 32, "Original kill defaults");
        var saved = json("{enabled:true, mode:'PARTICLE', particleId:'minecraft:crit', particleOptions:'',"
                + " colors:[16711680,255], amount:24, durationTicks:60, toggleKey:85}");
        kill.read(saved);
        hit.read(saved);
        check(hit.durationTicks() == 10 && kill.durationTicks() == 60, "Hit lifetime is always bounded independently");
        check(kill.write().equals(saved), "Existing Kill Effects config remains compatible");
        check(hit.mode() == ParticleEffectsModule.Mode.PARTICLE && hit.colors().equals(List.of(0xFF0000, 255))
                && hit.particleId().equals("minecraft:crit") && hit.amount() == 24, "Hit particle and color settings");
        var copy = new HitEffectsModule();
        copy.read(hit.write());
        check(copy.write().equals(hit.write()), "Hit settings round trip");
        hit.read(json("{durationTicks:0,amount:-1}"));
        check(hit.durationTicks() == 1 && hit.amount() == 1, "Minimum lifetime and particle count");
    }

    private static void totem() {
        var totem = new CustomTotemModule();
        check(!totem.enabled() && totem.username().isEmpty() && totem.style() == CustomTotemModule.Style.MINI_ME,
                "Mini Me follows the active skin by default");
        for (var style : CustomTotemModule.Style.values()) {
            JsonObject saved = json("{enabled:true, username:'Example_Player', toggleKey:77}");
            saved.addProperty("style", style.name());
            totem.read(saved);
            check(totem.style() == style && totem.write().equals(saved), "Persist " + style.label);
        }
        totem.read(json("{username:'bad/name',style:'unknown'}"));
        check(totem.username().isEmpty() && totem.style() == CustomTotemModule.Style.MINI_ME, "Invalid settings fall back");
        check(CustomTotemModule.validName("") && CustomTotemModule.validName("_123456789012345")
                && !CustomTotemModule.validName("12345678901234567") && !CustomTotemModule.validName("bad name"),
                "Blank for own skin or a Minecraft username of up to 16 characters");
    }

    private static void icon(String id) throws Exception {
        try (var in = CombatVisualsTest.class.getResourceAsStream("/assets/critclient/textures/modules/" + id + ".png")) {
            check(in != null, "Missing icon: " + id);
            var image = ImageIO.read(in);
            check(image.getWidth() == 128 && image.getHeight() == 128 && image.getColorModel().hasAlpha(),
                    "Expected a 128x128 transparent module icon for " + id);
            int edges = 0;
            for (int pixel : image.getRGB(0, 0, 128, 128, null, 0, 128)) {
                int alpha = pixel >>> 24;
                if (alpha > 0 && alpha < 255) edges++;
            }
            check(edges > 100 && image.getRGB(0, 0) == 0, "Expected antialiased edges and clear background for " + id);
        }
    }

    private static JsonObject json(String text) { return JsonParser.parseString(text).getAsJsonObject(); }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
