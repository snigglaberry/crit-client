package dev.crit.client.modules;

import com.google.gson.JsonObject;
import dev.crit.client.ui.TextAppearance;

public final class CustomNametagModule extends Module {
    private final TextAppearance appearance = new TextAppearance(true, 75, Modules::save);
    private int offset;

    public CustomNametagModule() {
        super("custom_nametag", "Custom Nametag", "Customize player nametag fonts, height and backgrounds.", false);
    }

    public TextAppearance appearance() { return appearance; }
    /** Nametag pixels; positive values move the tag up (40 pixels = one block). */
    public int offset() { return offset; }
    public void offset(int value) { offset = Math.clamp(value, -40, 80); Modules.save(); }

    @Override
    void read(JsonObject o) {
        super.read(o);
        if (o == null) return;
        if (o.has("offset")) offset = Math.clamp(o.get("offset").getAsInt(), -40, 80);
        if (o.has("appearance")) appearance.read(o.getAsJsonObject("appearance"));
    }

    @Override
    JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("offset", offset);
        o.add("appearance", appearance.write());
        return o;
    }
}
