package dev.crit.client.modules;

import com.google.gson.JsonObject;
import org.joml.Matrix4f;

public final class LowFireModule extends Module {
    private int height = 30;

    public LowFireModule() {
        super("low_fire", "Low Fire", "Lower or hide the fire overlay.", false);
    }

    public int height() { return height; }
    public void height(int value) { height = Math.clamp(value, 0, 100); Modules.save(); }

    /** Scale each animated flame around the bottom of the screen. Return false to skip a hidden quad. */
    public boolean applyHeight(Matrix4f pose, float hudFov) {
        if (!enabled() || height == 100) return true;
        if (height == 0) return false;
        // The fire quads are angled, so the bottom of the viewport is y = z * tan(fov/2) at each vertex.
        float scale = height / 100f;
        float slope = (float) Math.tan(Math.toRadians(hudFov) / 2);
        pose.mulLocal(new Matrix4f().m11(scale).m21((1 - scale) * slope));
        return true;
    }

    @Override void read(JsonObject o) {
        super.read(o);
        if (o != null && o.has("height") && o.get("height").isJsonPrimitive() && o.getAsJsonPrimitive("height").isNumber())
            height = Math.clamp(o.get("height").getAsInt(), 0, 100);
    }

    @Override JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("height", height);
        return o;
    }
}
