package dev.crit.client.title;

import dev.crit.client.accounts.Sessions;
import dev.crit.client.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;

/**
 * The pause menu's grabbable ragdoll: the same body, joints and physics as the main-menu doll
 * ({@link TitleDoll}), standing beside the pause buttons and spendable across the whole screen.
 */
public final class PauseDoll {
    private static final TitleDoll DOLL = new TitleDoll();
    private static long lastRetry;
    private static List<TitleDoll.Platform> BUTTONS = List.of();

    public record Rect(int x, int y, int w, int h) {}

    private PauseDoll() {}

    /** Restarts the ragdoll in its standing pose whenever the pause screen is rebuilt. */
    public static void reset() {
        DOLL.setRecoverAfterRest(false);
        DOLL.reset();
    }

    public static void setButtonRects(List<Rect> buttons) {
        var platforms = new ArrayList<TitleDoll.Platform>();
        for (Rect button : buttons) {
            if (button.w() > 0 && button.h() > 0) {
                platforms.add(new TitleDoll.Platform(button.x(), button.y(),
                        button.x() + button.w(), button.y() + button.h()));
            }
        }
        BUTTONS = List.copyOf(platforms);
    }

    private static Rect rect(int menuTop, int menuRight, int menuBottom, int width, int height) {
        int room = width - menuRight - 24;
        int h = Math.min(160, Math.min(height - 48, menuBottom - menuTop + 16));
        int w = Math.min(136, room);
        h = Math.min(h, w * 3 / 2);
        if (w < 72 || h < 80) return null;
        int x = menuRight + 12 + (room - w) / 2;
        int y = Math.max(12, Math.min(menuTop - 12, height - h - 28));
        return new Rect(x, y, w, h);
    }

    public static TitleDoll.Arena arena(int menuTop, int menuRight, int menuBottom, int width, int height) {
        Rect r = rect(menuTop, menuRight, menuBottom, width, height);
        if (r == null) return null;
        return TitleDoll.arenaAt(r.x() + r.w() / 2, r.y() + r.h(), r.h() / 2.15f, width, height, BUTTONS);
    }

    public static boolean mouseClicked(double mx, double my, int button, int menuTop, int menuRight,
                                       int menuBottom, int width, int height) {
        if (button != 0) return false;
        TitleDoll.Arena arena = arena(menuTop, menuRight, menuBottom, width, height);
        return arena != null && DOLL.click(mx, my, arena);
    }

    public static boolean mouseDragged(double mx, double my, int menuTop, int menuRight,
                                       int menuBottom, int width, int height) {
        TitleDoll.Arena arena = arena(menuTop, menuRight, menuBottom, width, height);
        return arena != null && DOLL.drag(mx, my, arena);
    }

    public static boolean mouseReleased(int button) {
        if (button != 0) return false;
        return DOLL.release();
    }

    public static void draw(GuiGraphicsExtractor g, Minecraft mc, int menuTop, int menuRight, int menuBottom,
                            int width, int height, int mouseX) {
        TitleDoll.Arena arena = arena(menuTop, menuRight, menuBottom, width, height);
        if (arena == null) return;
        Rect r = rect(menuTop, menuRight, menuBottom, width, height);
        DollRenderer.offerSkin(mc);
        int cx = (int) Math.round(arena.gx(0, 0));
        if (!DOLL.render(g, mc, arena, mouseX)) {
            Font font = Ui.font(mc.font);
            Ui.center(g, font, DollRenderer.failed() ? "?" : "...", cx,
                    (int) Math.round(arena.gy(0.4, 0, 0)) - 4, Ui.DIM);
            long now = System.currentTimeMillis();
            if (DollRenderer.failed() && now - lastRetry > 15000) {
                lastRetry = now;
                DollRenderer.retry();
            }
        }
        Font font = Ui.font(mc.font);
        Ui.center(g, font, Ui.trim(font, Sessions.currentName(), r.w()), r.x() + r.w() / 2, r.y() + r.h() + 5, Ui.TEXT);
    }
}
