package dev.crit.client.modules;

import java.util.Locale;
import net.minecraft.network.chat.Component;

/** Reads the primed TNT's own fuse; no separate timer can drift away from the entity. */
public final class TntTimerModule extends Module {
    public TntTimerModule() {
        super("tnt_timer", "TNT Timer", "A colored countdown above lit TNT until it explodes.", false);
    }

    public static Component label(float ticks) {
        float remaining = Math.max(0, ticks);
        String text = remaining <= 5 ? "KABOOM!" : String.format(Locale.ROOT, "%.1fs", Math.ceil(remaining / 2.0) / 10.0);
        int color = remaining > 40 ? 0x55FF55 : remaining > 20 ? 0xFFFF55 : 0xFF5555;
        return Component.literal(text).withColor(color);
    }
}
