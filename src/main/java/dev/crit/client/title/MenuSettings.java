package dev.crit.client.title;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.crit.client.CritClient;
import java.nio.file.Files;
import java.nio.file.Path;

/** Main menu options saved in config/skinstudio/menu.json (set in the Settings tab). */
public final class MenuSettings {
    private static boolean panorama = true;
    private static boolean customBackground;
    private static boolean customMenu = true;
    private static boolean dollVisible = true;
    private static boolean dollAutoAnimations = true;
    private static int dollAnimationDelaySeconds = 5;

    public static void load() {
        try {
            Path f = file();
            if (Files.exists(f)) {
                JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                if (o.has("panorama")) panorama = o.get("panorama").getAsBoolean();
                if (o.has("customBackground")) customBackground = o.get("customBackground").getAsBoolean();
                if (o.has("customMenu")) customMenu = o.get("customMenu").getAsBoolean();
                if (o.has("dollVisible")) dollVisible = o.get("dollVisible").getAsBoolean();
                if (o.has("dollAutoAnimations")) dollAutoAnimations = o.get("dollAutoAnimations").getAsBoolean();
                if (o.has("dollAnimationDelaySeconds")) {
                    dollAnimationDelaySeconds = clampDelay(o.get("dollAnimationDelaySeconds").getAsInt());
                }
            }
        } catch (Exception e) {
            CritClient.LOG.warn("Could not read main menu settings", e);
        }
    }

    private static Path file() { return CritClient.DIR.resolve("menu.json"); }

    /** Whether to use Crit's panorama instead of Minecraft's when no still image is shown. */
    public static boolean panorama() { return panorama; }
    public static boolean customBackground() { return customBackground; }
    public static boolean customMenu() { return customMenu; }
    public static boolean dollVisible() { return dollVisible; }
    public static boolean dollAutoAnimations() { return dollAutoAnimations; }
    public static int dollAnimationDelaySeconds() { return dollAnimationDelaySeconds; }

    public static void setCustomMenu(boolean on) {
        customMenu = on;
        save();
    }

    public static void setPanorama(boolean on) {
        panorama = on;
        save();
    }

    public static void setCustomBackground(boolean on) {
        customBackground = on;
        save();
    }

    public static void setDollVisible(boolean on) {
        dollVisible = on;
        save();
    }

    public static void setDollAutoAnimations(boolean on) {
        dollAutoAnimations = on;
        save();
    }

    public static void setDollAnimationDelaySeconds(int seconds) {
        dollAnimationDelaySeconds = clampDelay(seconds);
        save();
    }

    private static void save() {
        try {
            Path f = file();
            Files.createDirectories(f.getParent());
            JsonObject o = new JsonObject();
            o.addProperty("panorama", panorama);
            o.addProperty("customBackground", customBackground);
            o.addProperty("customMenu", customMenu);
            o.addProperty("dollVisible", dollVisible);
            o.addProperty("dollAutoAnimations", dollAutoAnimations);
            o.addProperty("dollAnimationDelaySeconds", dollAnimationDelaySeconds);
            Files.writeString(f, o.toString());
        } catch (Exception e) {
            CritClient.LOG.warn("Could not save main menu settings", e);
        }
    }

    private static int clampDelay(int seconds) {
        return Math.max(1, Math.min(15, seconds));
    }

    private MenuSettings() {}
}
