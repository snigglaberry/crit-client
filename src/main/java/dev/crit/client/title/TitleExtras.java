package dev.crit.client.title;

import com.mojang.blaze3d.platform.NativeImage;
import dev.crit.client.CritClient;
import dev.crit.client.skins.AuthState;
import dev.crit.client.skins.OfflineSkin;
import dev.crit.client.skins.SkinApi;
import dev.crit.client.skins.SkinLibrary;
import dev.crit.client.skins.SkinOverride;
import dev.crit.client.ui.Ui;
import dev.crit.client.ui.UiThemes;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;

/**
 * Everything Crit Client adds to the main menu apart from the buttons themselves (TitleScreenMixin adds those so they
 * behave like the game's own): the Crit Client logo, the "Recent" cards on the left and
 * the walking 3D player on the right. There are no panels behind anything; the pieces sit straight on the panorama.
 */
public final class TitleExtras {
    private static final Identifier LOGO = Identifier.fromNamespaceAndPath("critclient", "textures/gui/title_logo.png");
    private static final int LOGO_W = 768, LOGO_H = 395;

    private static final Identifier CRIT_ICON = Identifier.fromNamespaceAndPath("critclient", "textures/gui/crit_icon.png");

    /** x, y, width, height of the Crit Client button and of the small quit button, set when the title screen is built. */
    public static int[] critRect, quitRect;

    /** The title screen's height while it is drawing itself, otherwise 0 (lets VersionTextMixin know it is on the main menu). */
    public static int drawingTitleHeight;

    private static final TitleDoll DOLL = new TitleDoll();
    private static long lastRetry;

    /** Restarts the ragdoll in its standing pose (called whenever the title screen is rebuilt). */
    public static void resetDoll() {
        DOLL.reset(MenuSettings.dollAutoAnimations(), MenuSettings.dollAnimationDelaySeconds());
    }

    // Bundled menu button icons: assets/critclient/textures/gui/menu/{singleplayer,multiplayer,options}.png
    // 512x512 RGBA outline renders (Lucide), shipped inside the mod JAR. They are box-filtered at runtime to the
    // exact physical pixel size of the 12 GUI-pixel icon box (GUI scale aware) so strokes stay crisp and aliasing-free.
    private static final Identifier[] MENU_ICONS = {
            Identifier.fromNamespaceAndPath("critclient", "textures/gui/menu/singleplayer.png"),
            Identifier.fromNamespaceAndPath("critclient", "textures/gui/menu/multiplayer.png"),
            Identifier.fromNamespaceAndPath("critclient", "textures/gui/menu/options.png")
    };
    private static final String[] MENU_ICON_NAMES = {"singleplayer", "multiplayer", "options"};
    private static final int MENU_ICON_SIZE = 512;
    private static final int MENU_ICON_BOX = 12;
    private static final Map<Integer, MenuIcons> MENU_ICON_SETS = new HashMap<>();
    private record MenuIcons(Identifier[] ids, int pixelSize) {}
    /** Main-menu button labels are a hair smaller than the default button text. */
    public static final float MENU_TEXT_SCALE = 0.96f;

    /** Where everything goes, for a screen of this size (GUI pixels). */
    public record Layout(boolean show, int lx, int rx, int pw, int top,
                         int headY, int cap1Y, int btn1Y, int cap2Y, int btn2Y, int btnH,
                         int dollY, int dollH,
                         int logoX, int logoY, int logoW, int logoH) {}

    public static Layout layout(int w, int h) {
        int top = h / 4 + 48;                  // where the game's first button starts
        int half = w / 2;
        int side = half - 100;                 // room on each side of the 200 px button column
        int pw = Math.min(136, side - 16);
        boolean show = pw >= 96;
        int lx = (side - pw) / 2;
        int rx = half + 100 + (side - pw) / 2;

        int btnH = 40;
        int cap1 = top + 16, btn1 = cap1 + 11, cap2 = btn1 + btnH + 8, btn2 = cap2 + 11;

        int rightTop = Math.max(8, top - 136);                       // a tall stage for the player on the right
        int dollH = Math.max(140, h - rightTop - 8);                 // use the space freed below the doll

        int lh = Math.max(24, Math.min(88, top - 24));
        int lw = lh * LOGO_W / LOGO_H;
        int maxW = Math.min(240, w - 20);
        if (lw > maxW) {
            lw = maxW;
            lh = lw * LOGO_H / LOGO_W;
        }
        return new Layout(show, lx, rx, pw, top, top, cap1, btn1, cap2, btn2, btnH, rightTop, dollH,
                (w - lw) / 2, top - 12 - lh, lw, lh);
    }

    // ------------------------------------------------------------------ drawing

    /** Draws the logo, the "Recent" cards and the player; called by TitleScreenMixin after the screen has drawn. */
    public static void draw(GuiGraphicsExtractor g, int width, int height, int mx, int my) {
        Layout l = layout(width, height);
        Minecraft mc = Minecraft.getInstance();
        Font font = Ui.font(mc.font);

        g.blit(RenderPipelines.GUI_TEXTURED, LOGO, l.logoX(), l.logoY(), 0, 0, l.logoW(), l.logoH(), LOGO_W, LOGO_H, LOGO_W, LOGO_H);
        drawCritButton(g, font, mx, my);
        drawQuit(g, mx, my);
        drawVanillaButtonIcons(g, mc, font, mx, my);

        if (l.show()) {
            // ---- left: Recent
            Ui.text(g, font, "Recent", l.lx(), l.headY(), Ui.ACCENT);
            g.fill(l.lx(), l.headY() + 11, l.lx() + l.pw(), l.headY() + 12, Ui.ACCENT_DARK);

            Ui.text(g, font, "Multiplayer", l.lx() + 1, l.cap1Y(), Ui.MUTED);
            boolean hasServer = QuickPlay.hasServer();
            card(g, font, l.lx(), l.btn1Y(), l.pw(), l.btnH(), QuickPlay.serverIcon(mc),
                    hasServer ? QuickPlay.serverName() : "No server yet",
                    hasServer ? QuickPlay.when(QuickPlay.serverTime()) : "Join one to see it here",
                    hasServer, hasServer && Ui.in(mx, my, l.lx(), l.btn1Y(), l.pw(), l.btnH()));

            Ui.text(g, font, "Singleplayer", l.lx() + 1, l.cap2Y(), Ui.MUTED);
            boolean hasWorld = QuickPlay.hasWorld();
            card(g, font, l.lx(), l.btn2Y(), l.pw(), l.btnH(), QuickPlay.worldIcon(mc),
                    hasWorld ? QuickPlay.worldName() : "No world yet",
                    hasWorld ? QuickPlay.when(QuickPlay.worldTime()) : "Open one to see it here",
                    hasWorld, hasWorld && Ui.in(mx, my, l.lx(), l.btn2Y(), l.pw(), l.btnH()));
        }

        // ---- right: the player
        drawDoll(g, mc, font, l, width, height, mx, my);
    }

    private static void drawVanillaButtonIcons(GuiGraphicsExtractor g, Minecraft mc, Font font, int mx, int my) {
        // The game's buttons retain their normal actions and hit boxes; the icon (or the built-in symbol) sits at the left edge.
        Screen screen = mc.gui != null ? mc.gui.screen() : null;
        if (screen == null) return;
        int guiScale = Math.max(1, mc.getWindow().getGuiScale());
        for (var child : screen.children()) {
            if (!(child instanceof net.minecraft.client.gui.components.AbstractWidget button)) continue;
            String label = button.getMessage().getString();
            int kind = label.equals(net.minecraft.network.chat.Component.translatable("menu.singleplayer").getString()) ? 0
                    : label.equals(net.minecraft.network.chat.Component.translatable("menu.multiplayer").getString()) ? 1
                    : label.equals(net.minecraft.network.chat.Component.translatable("menu.options").getString()) ? 2 : -1;
            if (kind < 0 || button.getWidth() < 80) continue;
            int bx = button.getX(), by = button.getY(), bh = button.getHeight();
            int box = Math.min(MENU_ICON_BOX, Math.max(8, bh - 8));
            int ix = bx + 6, iy = by + (bh - box) / 2;
            MenuIcons icons = menuIcons(mc, guiScale, box);
            int size = icons.pixelSize();
            g.blit(RenderPipelines.GUI_TEXTURED, icons.ids()[kind], ix, iy, 0, 0,
                    box, box, size, size, size, size);
        }
    }

    /** Returns icon textures sized to the exact physical pixels they occupy, generated once per (box, GUI scale). */
    private static MenuIcons menuIcons(Minecraft mc, int guiScale, int box) {
        int px = Math.max(1, box * guiScale);
        if (px > MENU_ICON_SIZE) px = MENU_ICON_SIZE;
        MenuIcons cached = MENU_ICON_SETS.get(px);
        if (cached != null) return cached;
        Identifier[] ids = new Identifier[3];
        try {
            for (int k = 0; k < 3; k++) {
                String name = MENU_ICON_NAMES[k];
                NativeImage source;
                try (InputStream in = TitleExtras.class.getResourceAsStream(
                        "/assets/critclient/textures/gui/menu/" + name + ".png")) {
                    if (in == null) throw new IOException("missing bundled icon " + name);
                    source = NativeImage.read(in);
                }
                NativeImage scaled;
                try {
                    scaled = new NativeImage(px, px, false);
                    if (px == source.getWidth() && px == source.getHeight()) {
                        scaled.copyFrom(source);
                    } else {
                        scalePixels(source, scaled);
                    }
                } finally {
                    source.close();
                }
                DynamicTexture texture = null;
                try {
                    texture = new DynamicTexture(() -> "Crit Client menu icon " + name, scaled);
                    Identifier id = Identifier.fromNamespaceAndPath("critclient", "menu/" + name + "_" + px + "px");
                    mc.getTextureManager().register(id, texture);
                    ids[k] = id;
                } catch (RuntimeException e) {
                    if (texture != null) texture.close(); else scaled.close();
                    throw e;
                }
            }
            cached = new MenuIcons(ids, px);
        } catch (Throwable t) {
            CritClient.LOG.warn("Couldn't prepare the menu button icons at {} px; using the bundled 512 px textures", px, t);
            cached = new MenuIcons(MENU_ICONS, MENU_ICON_SIZE);
        }
        MENU_ICON_SETS.put(px, cached);
        return cached;
    }

    /** Area-averages (premultiplied alpha) the source icon into {@code out}, preserving antialiasing on downscale. */
    private static void scalePixels(NativeImage source, NativeImage out) {
        int sw = source.getWidth(), sh = source.getHeight(), dw = out.getWidth(), dh = out.getHeight();
        int[][] xIdx = new int[dw][], yIdx = new int[dh][];
        float[][] xWt = new float[dw][], yWt = new float[dh][];
        buildWeights(sw, dw, xIdx, xWt);
        buildWeights(sh, dh, yIdx, yWt);
        for (int dy = 0; dy < dh; dy++) {
            int[] ys = yIdx[dy];
            float[] yws = yWt[dy];
            for (int dx = 0; dx < dw; dx++) {
                int[] xs = xIdx[dx];
                float[] xws = xWt[dx];
                float alpha = 0, red = 0, green = 0, blue = 0;
                for (int iy = 0; iy < ys.length; iy++) {
                    int sy = ys[iy];
                    float wy = yws[iy];
                    for (int ix = 0; ix < xs.length; ix++) {
                        int argb = source.getPixel(xs[ix], sy);
                        float a = ((argb >>> 24) & 0xFF) / 255f;
                        float w = xws[ix] * wy * a;
                        alpha += w;
                        red += w * ((argb >> 16) & 0xFF);
                        green += w * ((argb >> 8) & 0xFF);
                        blue += w * (argb & 0xFF);
                    }
                }
                int a8 = clamp8(Math.round(alpha * 255f));
                if (a8 == 0) {
                    out.setPixel(dx, dy, 0);
                } else {
                    int r8 = clamp8(Math.round(red / alpha));
                    int g8 = clamp8(Math.round(green / alpha));
                    int b8 = clamp8(Math.round(blue / alpha));
                    out.setPixel(dx, dy, (a8 << 24) | (r8 << 16) | (g8 << 8) | b8);
                }
            }
        }
    }

    private static void buildWeights(int src, int dst, int[][] idx, float[][] weights) {
        double step = (double) src / dst;
        for (int d = 0; d < dst; d++) {
            double start = d * step, end = (d + 1) * step;
            int s0 = (int) Math.floor(start);
            int s1 = Math.min(src, (int) Math.ceil(end));
            int n = Math.max(1, s1 - s0);
            int[] ids = new int[n];
            float[] wt = new float[n];
            double sum = 0;
            for (int k = 0; k < n; k++) {
                int s = Math.min(src - 1, s0 + k);
                double overlap = Math.max(0, Math.min(end, s + 1) - Math.max(start, s));
                ids[k] = s;
                wt[k] = (float) overlap;
                sum += overlap;
            }
            if (sum <= 0) {
                ids[0] = Math.min(src - 1, s0);
                wt[0] = 1f;
            } else {
                for (int k = 0; k < n; k++) wt[k] /= (float) sum;
            }
            idx[d] = ids;
            weights[d] = wt;
        }
    }

    private static int clamp8(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }

    public static boolean dollMouseClicked(double mx, double my, int button, int width, int height) {
        if (!MenuSettings.dollVisible()) return false;
        Layout l = layout(width, height);
        TitleDoll.Arena arena = TitleDoll.arena(l, width, height);
        if (arena == null) return false;
        if (button == 1) return DOLL.animationClick(mx, my, arena);
        if (button != 0) return false;
        return DOLL.click(mx, my, arena);
    }

    public static boolean dollMouseDragged(double mx, double my, int width, int height) {
        if (!MenuSettings.dollVisible()) return false;
        Layout l = layout(width, height);
        TitleDoll.Arena arena = TitleDoll.arena(l, width, height);
        return arena != null && DOLL.drag(mx, my, arena);
    }

    public static boolean dollMouseReleased(int button) {
        if (!MenuSettings.dollVisible()) return false;
        if (button != 0) return false;
        return DOLL.release();
    }

    /** The wide Crit Client button: the crosshair logo in the left corner, then the name. */
    private static void drawCritButton(GuiGraphicsExtractor g, Font font, int mx, int my) {
        int[] r = critRect;
        if (r == null) return;
        int x = r[0], y = r[1], w = r[2], h = r[3];
        boolean hover = Ui.in(mx, my, x, y, w, h);
        Ui.box(g, x, y, w, h, hover ? Ui.TILE_HOVER : Ui.TILE, hover ? Ui.ACCENT : Ui.ACCENT_DARK);
        int icon = h - 6;
        g.blit(RenderPipelines.GUI_TEXTURED, CRIT_ICON, x + 6, y + 3, 0, 0, icon, icon, 64, 64, 64, 64);
        float tx = x + 6 + icon + 5;
        float ty = y + h / 2f - 4f * MENU_TEXT_SCALE;
        g.pose().pushMatrix().translate(tx, ty).scale(MENU_TEXT_SCALE, MENU_TEXT_SCALE);
        g.text(font, Ui.heading("Crit Client"), 0, 0, Ui.TEXT, false);
        g.pose().popMatrix();
    }

    /** The small quit button in the top right corner: a red X. */
    private static void drawQuit(GuiGraphicsExtractor g, int mx, int my) {
        int[] r = quitRect;
        if (r == null) return;
        int x = r[0], y = r[1], w = r[2], h = r[3];
        boolean hover = Ui.in(mx, my, x, y, w, h);
        Ui.box(g, x, y, w, h, hover ? Ui.TILE_HOVER : Ui.TILE, hover ? Ui.ERR : Ui.EDGE_LIGHT);
        int color = hover ? 0xFFFF6A62 : Ui.ERR;
        if (UiThemes.rounded()) {
            Ui.center(g, Ui.font(Minecraft.getInstance().font), "×", x + w / 2, y + (h - 8) / 2, color);
            return;
        }
        // the X crosshair's own picture, in red, centred on the button
        int[] data = dev.crit.client.modules.CrosshairModule.pixelData(dev.crit.client.modules.CrosshairModule.X_CROSSHAIR);
        if (data == null) return;
        int tw = data[0], th = data[1];
        int minX = tw, minY = th, maxX = -1, maxY = -1;
        for (int py = 0; py < th; py++) {
            for (int px = 0; px < tw; px++) {
                if ((data[2 + py * tw + px] >>> 24) == 0) continue;
                minX = Math.min(minX, px); maxX = Math.max(maxX, px);
                minY = Math.min(minY, py); maxY = Math.max(maxY, py);
            }
        }
        if (maxX < 0) return;
        int ox = x + (w - (maxX - minX + 1)) / 2 - minX, oy = y + (h - (maxY - minY + 1)) / 2 - minY;
        for (int py = minY; py <= maxY; py++) {
            for (int px = minX; px <= maxX; px++) {
                int a = data[2 + py * tw + px] >>> 24;
                if (a == 0) continue;
                g.fill(ox + px, oy + py, ox + px + 1, oy + py + 1, (a << 24) | (color & 0xFFFFFF));
            }
        }
    }

    /** A "recent" card in the client's tile style: icon, name and date. */
    private static void card(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                             QuickPlay.Icon icon, String title, String sub, boolean enabled, boolean hover) {
        Ui.box(g, x, y, w, h, !enabled ? Ui.FIELD : hover ? Ui.TILE_HOVER : Ui.TILE,
                !enabled ? Ui.EDGE : hover ? Ui.ACCENT_DARK : Ui.EDGE_LIGHT);
        if (enabled && (!UiThemes.rounded() || hover)) Ui.indicator(g, x, y, h, hover ? Ui.ACCENT : Ui.ACCENT_DARK);

        int size = 32, ix = x + 8, iy = y + (h - size - 2) / 2;
        Ui.shapedBox(g, ix, iy, size + 2, size + 2, 0, Ui.FIELD, Ui.EDGE);
        g.blit(RenderPipelines.GUI_TEXTURED, icon.id(), ix + 1, iy + 1, 0, 0, size, size, icon.w(), icon.h(), icon.w(), icon.h());
        if (!enabled) g.fill(ix + 1, iy + 1, ix + 1 + size, iy + 1 + size, 0xB0141414);

        int tx = ix + size + 2 + 7, room = x + w - 5 - tx;
        Ui.text(g, font, Ui.trim(font, title, room), tx, y + h / 2 - 9, enabled ? Ui.TEXT : Ui.MUTED);
        Ui.text(g, font, Ui.trim(font, sub, room), tx, y + h / 2 + 2, enabled ? Ui.MUTED : Ui.DIM);
    }

    private static void drawDoll(GuiGraphicsExtractor g, Minecraft mc, Font font, Layout l, int width, int height, int mx, int my) {
        if (!MenuSettings.dollVisible()) return;
        DOLL.configure(MenuSettings.dollAutoAnimations(), MenuSettings.dollAnimationDelaySeconds());
        DollRenderer.offerSkin(mc);
        TitleDoll.Arena arena = TitleDoll.arena(l, width, height);
        if (arena == null) return;
        int cx = (int) Math.round(arena.gx(0, 0));
        if (!DOLL.render(g, mc, arena, mx)) {
            Ui.center(g, font, DollRenderer.failed() ? "?" : "...", cx, (int) Math.round(arena.gy(0.4, 0, 0)) - 4, Ui.DIM);
            long retryNow = System.currentTimeMillis();
            if (DollRenderer.failed() && retryNow - lastRetry > 15000) { // try again now and then, e.g. once the connection is back
                lastRetry = retryNow;
                DollRenderer.retry();
            }
        }
    }

    private static void loadDollSkin(Minecraft mc) {
        DollRenderer.offerSkin(mc);
    }

    private TitleExtras() {}
}
