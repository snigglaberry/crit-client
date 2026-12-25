package dev.crit.client.modules;

import com.google.gson.JsonObject;

/** A saved RGB colour with the standard module toggle and key binding. */
public final class ColorModule extends Module {
    private int color;

    public ColorModule(String id, String name, String description, int defaultColor) {
        super(id, name, description, false);
        color = defaultColor & 0xFFFFFF;
    }

    public int color() { return color; }
    public void color(int value) { color = value & 0xFFFFFF; Modules.save(); }

    @Override void read(JsonObject o) {
        super.read(o);
        if (o != null && o.has("color")) color = o.get("color").getAsInt() & 0xFFFFFF;
    }

    @Override JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("color", color);
        return o;
    }
}
