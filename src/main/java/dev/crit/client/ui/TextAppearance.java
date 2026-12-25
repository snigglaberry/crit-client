package dev.crit.client.ui;

import com.google.gson.JsonObject;

/** Shared nametag and HUD text styling. Transparency is 0 (solid) to 100 (invisible). */
public final class TextAppearance {
    private final Runnable changed;
    private boolean smooth;
    private int color = 0x000000;
    private int transparency;
    private int radius = 3;

    public TextAppearance(boolean smooth, int transparency, Runnable changed) {
        this.smooth = smooth;
        this.transparency = transparency;
        this.changed = changed;
    }

    public boolean smooth() { return smooth; }
    public void smooth(boolean value) { smooth = value; changed.run(); }
    public int color() { return color; }
    public void color(int value) { color = value & 0xFFFFFF; changed.run(); }
    public int transparency() { return transparency; }
    public void transparency(int value) { transparency = Math.clamp(value, 0, 100); changed.run(); }
    public int radius() { return radius; }
    public void radius(int value) { radius = Math.clamp(value, 0, 6); changed.run(); }
    public int backgroundArgb() { return (Math.round(255 * (100 - transparency) / 100f) << 24) | color; }

    public void background(net.minecraft.client.gui.GuiGraphicsExtractor g, int x, int y, int w, int h, float scale) {
        int argb = backgroundArgb();
        if ((argb >>> 24) != 0) Ui.shapedBox(g, x, y, w, h, Math.round(radius * scale), argb, argb);
    }

    public void read(JsonObject o) {
        if (o == null) return;
        if (o.has("smooth")) smooth = o.get("smooth").getAsBoolean();
        if (o.has("color")) color = o.get("color").getAsInt() & 0xFFFFFF;
        if (o.has("transparency")) transparency = Math.clamp(o.get("transparency").getAsInt(), 0, 100);
        if (o.has("radius")) radius = Math.clamp(o.get("radius").getAsInt(), 0, 6);
    }

    public JsonObject write() {
        JsonObject o = new JsonObject();
        o.addProperty("smooth", smooth);
        o.addProperty("color", color);
        o.addProperty("transparency", transparency);
        o.addProperty("radius", radius);
        return o;
    }
}
