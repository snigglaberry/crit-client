package dev.crit.client.modules;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.crit.client.CritClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** The module registry and its config file. Every module is off until the player turns it on. */
public final class Modules {
    public static final OverlayModule OVERLAY = new OverlayModule();
    public static final SprintModule SPRINT = new SprintModule();
    public static final CrosshairModule CROSSHAIR = new CrosshairModule();
    public static final ZoomModule ZOOM = new ZoomModule();
    public static final FreeLookModule FREE_LOOK = new FreeLookModule();
    public static final ElytraTrailModule ELYTRA_TRAIL = new ElytraTrailModule();
    public static final DeathCordsModule DEATH_CORDS = new DeathCordsModule();
    public static final OverlaysModule OVERLAYS = new OverlaysModule();
    public static final ArmorModule ARMOR = new ArmorModule();
    public static final FullbrightModule FULLBRIGHT = new FullbrightModule();
    public static final BlockOutlineModule BLOCK_OUTLINE = new BlockOutlineModule();
    public static final SkyModule SKY = new SkyModule();
    public static final MotionBlurModule MOTION_BLUR = new MotionBlurModule();
    public static final SubwayModule SUBWAY = new SubwayModule();
    public static final ScoreboardModule SCOREBOARD = new ScoreboardModule();
    public static final HitboxModule HITBOX = new HitboxModule();
    public static final LowFireModule LOW_FIRE = new LowFireModule();
    public static final HitEffectsModule HIT_EFFECTS = new HitEffectsModule();
    public static final KillEffectsModule KILL_EFFECTS = new KillEffectsModule();
    public static final CustomTotemModule CUSTOM_TOTEM = new CustomTotemModule();
    public static final ComboModule COMBO = new ComboModule();
    public static final TntTimerModule TNT_TIMER = new TntTimerModule();
    public static final CustomNametagModule CUSTOM_NAMETAG = new CustomNametagModule();
    public static final ThirdPersonNametagModule THIRD_PERSON_NAMETAG = new ThirdPersonNametagModule();
    public static final SaturationModule SATURATION = new SaturationModule();
    public static final ChatTweaksModule CHAT_TWEAKS = new ChatTweaksModule();
    public static final ColorModule DAMAGE_TINT = new ColorModule("damage_tint", "Damage Tint", "Change the flash colour on entities when they take damage.", 0xFF5555);
    public static final ColorModule ENCHANTMENT_GLINT = new ColorModule("enchantment_glint", "Enchantment Glint", "Choose the shimmer colour of enchanted items and armour.", 0xB86BFF);

    private static final List<Module> ALL = List.of(OVERLAY, OVERLAYS, ARMOR, SPRINT, CROSSHAIR, ZOOM, FREE_LOOK,
            ELYTRA_TRAIL, DEATH_CORDS, FULLBRIGHT, MOTION_BLUR, SATURATION, BLOCK_OUTLINE, HITBOX, LOW_FIRE,
            HIT_EFFECTS, KILL_EFFECTS, CUSTOM_TOTEM, COMBO, TNT_TIMER, CUSTOM_NAMETAG, THIRD_PERSON_NAMETAG,
            CHAT_TWEAKS, DAMAGE_TINT, ENCHANTMENT_GLINT, SKY, SUBWAY, SCOREBOARD);

    /** Called on a new press only; menus and text fields never toggle modules. */
    public static boolean handleToggleKey(net.minecraft.client.Minecraft mc, com.mojang.blaze3d.platform.InputConstants.Key key) {
        if (mc.player == null || mc.level == null || mc.gui.screen() != null || mc.gui.overlay() != null
                || key.getType() != com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM) return false;
        boolean handled = false;
        for (Module module : ALL) {
            if (module.toggleKey() == key.getValue()) {
                module.toggle();
                handled = true;
            }
        }
        return handled;
    }

    private static boolean dirty;

    public static List<Module> all() {
        return ALL;
    }

    public static Module byId(String id) {
        for (Module m : ALL) if (m.id.equals(id)) return m;
        return null;
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("critclient-modules.json");
    }

    public static void load() {
        if (!Files.exists(file())) return;
        try {
            JsonObject o = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
            for (Module m : ALL) {
                if (o.has(m.id)) m.read(o.getAsJsonObject(m.id));
            }
        } catch (Exception e) {
            CritClient.LOG.warn("Could not read module config", e);
        }
    }

    public static void save() {
        dirty = true;
    }

    /** Writes the config if anything changed since the last tick. Called once per client tick. */
    public static void tick() {
        if (!dirty) return;
        dirty = false;
        try {
            JsonObject o = new JsonObject();
            for (Module m : ALL) o.add(m.id, m.write());
            Files.writeString(file(), o.toString());
        } catch (IOException e) {
            CritClient.LOG.warn("Could not save module config", e);
        }
    }

    private Modules() {}
}
