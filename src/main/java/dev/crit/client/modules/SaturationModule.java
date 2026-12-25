package dev.crit.client.modules;

import com.google.gson.JsonObject;

public final class SaturationModule extends Module {
    private double strength = 1.35;

    public SaturationModule() {
        super("saturation", "Saturation", "Make the whole game's colours more vivid, including menus and the HUD.", false);
    }

    public double strength() { return strength; }
    public void strength(double value) { strength = clamp(value); Modules.save(); }
    private static double clamp(double value) { return Double.isFinite(value) ? Math.clamp(value, 0, 3) : 1.35; }

    @Override void read(JsonObject o) {
        super.read(o);
        if (o != null && o.has("strength")) strength = clamp(o.get("strength").getAsDouble());
    }

    @Override JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("strength", strength);
        return o;
    }
}
