package dev.crit.client.modules;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

/**
 * Hold a key to zoom in. The zoom eases in fast and settles slower (or snaps straight to the limit if
 * smooth zooming is off). Scrolling changes magnification for the current hold.
 */
public final class ZoomModule extends Module {
    private int key = GLFW.GLFW_KEY_Z;
    private double limit = 4.0;   // how far it zooms in (4 = a quarter of the FOV)
    private double speed = 6.0;   // 1..10, how fast the easing runs
    private boolean smooth = true;

    private final ZoomState state = new ZoomState();

    public ZoomModule() {
        super("zoom", "Zoom", "Hold a key to zoom in. Scroll while holding it to adjust magnification.", false);
    }


    // ------------------------------------------------------------------ settings

    public int key() { return key; }
    public void key(int k) { this.key = k; Modules.save(); }

    public String keyName() {
        try {
            return InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
        } catch (Exception e) {
            return "?";
        }
    }

    public double limit() { return limit; }
    public void limit(double v) { this.limit = Math.max(1.5, Math.min(10.0, v)); Modules.save(); }

    public double speed() { return speed; }
    public void speed(double v) { this.speed = Math.max(1.0, Math.min(10.0, v)); Modules.save(); }

    public boolean smooth() { return smooth; }
    public void smooth(boolean b) { this.smooth = b; Modules.save(); }

    // ------------------------------------------------------------------ zoom

    /** Advances the zoom animation. Called once per frame from the camera FOV hook. */
    public void advance(double dtSeconds) {
        if (!enabled()) {
            state.reset();
            return;
        }
        state.active(held(), limit);
        state.advance(dtSeconds, smooth, speed);
    }

    /** Consumes the wheel only during gameplay while the zoom key is held. */
    public boolean scroll(double amount) {
        if (!enabled()) return false;
        state.active(held(), limit);
        return state.scroll(amount);
    }

    /** The FOV multiplier for the current frame. */
    public float factor() {
        return state.factor();
    }

    private boolean held() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gui.screen() != null || mc.gui.overlay() != null
                || !mc.isWindowActive()) return false;
        return GLFW.glfwGetKey(mc.getWindow().handle(), key) == GLFW.GLFW_PRESS;
    }

    @Override
    public void onDisable() {
        state.reset();
    }

    // ------------------------------------------------------------------ persistence

    @Override
    void read(JsonObject o) {
        super.read(o);
        if (o == null) return;
        if (o.has("key")) key = o.get("key").getAsInt();
        if (o.has("limit")) {
            double value = o.get("limit").getAsDouble();
            if (Double.isFinite(value)) limit = Math.clamp(value, 1.5, 10.0);
        }
        if (o.has("speed")) {
            double value = o.get("speed").getAsDouble();
            if (Double.isFinite(value)) speed = Math.clamp(value, 1.0, 10.0);
        }
        if (o.has("smooth")) smooth = o.get("smooth").getAsBoolean();
    }

    @Override
    JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("key", key);
        o.addProperty("limit", limit);
        o.addProperty("speed", speed);
        o.addProperty("smooth", smooth);
        return o;
    }
}
