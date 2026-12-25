package dev.crit.client.ui;

import dev.crit.client.mixin.ChatComponentAccessor;
import dev.crit.client.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;

/** Chat controls use the same black background opacity and vanilla text as the chat input. */
public final class ChatStyle {
    private record History(int top, int bottom, int lineHeight) {}
    private static final ThreadLocal<History> HISTORY = new ThreadLocal<>();

    public static boolean rounded() { return Modules.CHAT_TWEAKS.enabled() && Modules.CHAT_TWEAKS.rounded(); }

    public static int background() { return Minecraft.getInstance().options.getBackgroundColor(0x80000000); }

    public static void panel(GuiGraphicsExtractor g, int x, int y, int width, int height, int color) {
        Ui.shapedBox(g, x, y, width, height, rounded() ? 3 : 0, color, color);
    }

    public static void control(GuiGraphicsExtractor g, Font font, String label, int x, int y, int width, int height, boolean hover) {
        int color = background();
        if (hover) color = (Math.min(255, (color >>> 24) + 28) << 24) | (color & 0xFFFFFF);
        panel(g, x, y, width, height, color);
        g.text(font, label, x + (width - font.width(label)) / 2, y + (height - 8) / 2, 0xFFFFFFFF, true);
    }

    public static void copyAction(GuiGraphicsExtractor g, Font font, String label, int height, boolean hover) {
        float scale = ChatMessages.COPY_TEXT_SCALE;
        float x = (ChatMessages.COPY_WIDTH - font.width(label) * scale) / 2;
        float y = (height - 8 * scale) / 2;
        g.pose().pushMatrix().translate(x, y).scale(scale, scale);
        g.text(font, label, 0, 0, hover ? 0xFFFFFFFF : 0xFFBBBBBB, true);
        g.pose().popMatrix();
    }

    public static void beginHistory(ChatComponent chat, int guiHeight, int ticks, boolean focused) {
        HISTORY.remove();
        if (!rounded()) return;
        var access = (ChatComponentAccessor) chat;
        double scale = access.critclient$scale();
        if (scale <= 0) return;
        var lines = access.critclient$lines();
        int scroll = access.critclient$scroll();
        int count = Math.min(chat.getLinesPerPage(), lines.size() - scroll);
        while (count > 0 && !focused && ticks - lines.get(scroll + count - 1).addedTime() >= 200) count--;
        if (count <= 0) return;
        int bottom = (int) Math.floor((guiHeight - 40) / scale);
        HISTORY.set(new History(bottom - count * access.critclient$lineHeight(), bottom, access.critclient$lineHeight()));
    }

    public static void endHistory() { HISTORY.remove(); }

    public static boolean historyBackground(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        History bounds = HISTORY.get();
        if (bounds == null || x1 != -4 || x2 - x1 < 20 || y2 - y1 != bounds.lineHeight
                || y1 < bounds.top || y2 > bounds.bottom) return false;
        // Clip one continuous rounded panel to each native row, preserving per-message fade alpha.
        g.enableScissor(x1, y1, x2, y2);
        panel(g, x1, bounds.top, x2 - x1, bounds.bottom - bounds.top, color);
        g.disableScissor();
        return true;
    }

    private ChatStyle() {}
}
