package dev.crit.client.pages;

import dev.crit.client.CritScreen;
import dev.crit.client.FilePicker;
import dev.crit.client.Net;
import dev.crit.client.keys.OverlayEditorScreen;
import dev.crit.client.keys.KeyConfig;
import dev.crit.client.keys.OverlayRenderer;
import dev.crit.client.modules.BlockOutlineModule;
import dev.crit.client.modules.CrosshairModule;
import dev.crit.client.modules.CustomTotemModule;
import dev.crit.client.modules.Module;
import dev.crit.client.modules.Modules;
import dev.crit.client.modules.ParticleEffectsModule;
import dev.crit.client.modules.ScoreboardModule;
import dev.crit.client.modules.SkyModule;
import dev.crit.client.modules.ZoomModule;
import dev.crit.client.sky.CustomSky;
import dev.crit.client.ui.ColorPickerScreen;
import dev.crit.client.ui.CrosshairEditorScreen;
import dev.crit.client.ui.Pixel;
import dev.crit.client.ui.TextAppearance;
import dev.crit.client.ui.Ui;
import dev.crit.client.ui.UiFonts;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.lwjgl.glfw.GLFW;

/** The Modules tab: a card grid with toggles and settings editors. */
public final class ModulesPage extends Page {
    private enum View { GALLERY, SETTINGS }

    private static final int CW = 140, CH = 72, GAP = 8;
    private static final int SL_LIMIT = 0, SL_SPEED = 1, SL_THICK = 2, SL_OPAC = 3, SL_BLUR = 4,
            SL_SB_LINES = 5, SL_SB_SCALE = 6, SL_SB_X = 7, SL_SB_Y = 8, SL_SB_BG = 9, SL_COMBO_TIME = 10,
            SL_TAG_OFFSET = 11, SL_TEXT_TRANSPARENCY = 12, SL_TEXT_RADIUS = 13, SL_SATURATION = 14,
            SL_TRAIL_DURATION = 15, SL_TRAIL_WIDTH = 16, SL_FIRE_HEIGHT = 17;

    private View view = View.GALLERY;
    private Module sel;
    private double scroll, target;
    private int settingsScroll;

    // crosshair settings
    private boolean editingTarget;   // false = the idle crosshair, true = the on-target one
    private boolean capturingKey;
    private Module capturingToggle;

    private String xhMsg = "";
    private boolean xhMsgErr;
    private int xhContentHeight;

    // custom sky settings
    private EditBox skyBox;
    private String skyPath = "";
    private EditBox totemBox;
    private String totemName = "";

    // Slider positions remembered for dragging.
    private final int[] slX = new int[SL_FIRE_HEIGHT + 1], slW = new int[SL_FIRE_HEIGHT + 1];
    private int draggingSlider = -1;

    public ModulesPage(CritScreen s) {
        super(s);
    }

    @Override
    public void init() {
        skyBox = null;
        totemBox = null;
        if (view == View.SETTINGS && sel == Modules.CUSTOM_TOTEM) {
            totemBox = s.box(x, settingsTop() + 50, totemWidth() - 88, 18, "My skin", totemName, 16, v -> totemName = v);
        }
        if (view == View.SETTINGS && sel == Modules.SKY && Modules.SKY.mode() == SkyModule.Mode.IMAGE && skyPathWidth() >= 20) {
            int top = settingsTop();
            skyBox = s.box(x, top + 28, skyPathWidth(), 18, "Path to an image (or drop one on the window)", skyPath, 512, v -> skyPath = v);
        }
    }

    /** Where a module's own controls start: below its title, toggle key and wrapped description. */
    private int settingsTop() {
        return y + 52 + Ui.wrap(s.font(), sel.desc, w).size() * 11 + 10;
    }

    @Override
    public void filesDropped(List<Path> paths) {
        if (view != View.SETTINGS || sel != Modules.SKY || paths.isEmpty()) return;
        Path p = paths.get(0);
        skyPath = p.toString();
        if (skyBox != null) skyBox.setValue(skyPath);
        CustomSky.importImage(p);
    }

    // ------------------------------------------------------------------ layout

    private int cols() { return Math.max(1, (w + GAP) / (CW + GAP)); }

    private double maxScroll() {
        int rows = (Modules.all().size() + cols() - 1) / cols();
        return Math.max(0, rows * (CH + GAP) - h);
    }

    @Override
    public void shown() {
        view = View.GALLERY;
        sel = null;
        capturingKey = false;
        capturingToggle = null;
        draggingSlider = -1;
    }

    @Override
    public void hidden() {
        view = View.GALLERY;
        capturingKey = false;
        capturingToggle = null;
        draggingSlider = -1;
    }

    @Override
    public boolean scroll(double mx, double my, double dy) {
        if (view != View.GALLERY) {
            if (!isScrollableSettings()) return false;
            settingsScroll = Math.clamp(settingsScroll - (int) Math.round(dy * 24), 0, maxSettingsScroll());
            return true;
        }
        target = Math.max(0, Math.min(target - dy * 40, maxScroll()));
        return true;
    }

    @Override
    public boolean drag(MouseButtonEvent event, double dx, double dy) {
        if (view == View.SETTINGS && draggingSlider >= 0) {
            applySlider(draggingSlider, event.x());
            return true;
        }
        return false;
    }

    @Override
    public boolean release(MouseButtonEvent event) {
        if (draggingSlider >= 0) {
            draggingSlider = -1;
            return true;
        }
        return false;
    }

    public boolean isCapturingKey() {
        return capturingToggle != null || (view == View.SETTINGS && sel == Modules.ZOOM && capturingKey);
    }

    @Override
    public boolean key(KeyEvent event) {
        if (capturingToggle != null) {
            if (event.key() != GLFW.GLFW_KEY_ESCAPE) {
                capturingToggle.toggleKey(event.key() == GLFW.GLFW_KEY_BACKSPACE || event.key() == GLFW.GLFW_KEY_DELETE
                        ? GLFW.GLFW_KEY_UNKNOWN : event.key());
            }
            capturingToggle = null;
            return true;
        }
        if (isCapturingKey()) {
            if (event.key() != GLFW.GLFW_KEY_ESCAPE) Modules.ZOOM.key(event.key());
            capturingKey = false;
            return true;
        }
        if (totemBox != null && totemBox.isFocused()
                && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)) {
            if (CustomTotemModule.validName(totemName)) Modules.CUSTOM_TOTEM.username(totemName);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ render

    @Override
    public void render(GuiGraphicsExtractor g, int mx, int my) {
        if (view == View.SETTINGS && sel != null) settings(g, mx, my);
        else gallery(g, mx, my);
    }

    private void gallery(GuiGraphicsExtractor g, int mx, int my) {
        target = Math.max(0, Math.min(target, maxScroll()));
        scroll += (target - scroll) * 0.35;
        if (Math.abs(target - scroll) < 0.1) scroll = target;

        int top = y, bottom = y + h;
        int cols = cols();
        g.enableScissor(x, top, x + w, bottom);
        s.clip(top, bottom);
        List<Module> all = Modules.all();
        for (int i = 0; i < all.size(); i++) {
            int cx = x + (i % cols) * (CW + GAP);
            int cy = top + (i / cols) * (CH + GAP) - (int) Math.round(scroll);
            if (cy + CH < top || cy > bottom) continue;
            card(g, all.get(i), cx, cy, mx, my, top, bottom);
        }
        s.unclip();
        g.disableScissor();

        // Small hint tucked into the empty bottom-right corner of the grid.
        String hint = "click a card to configure";
        float hintScale = 0.72f;
        int hintW = Math.round(s.font().width(hint) * hintScale);
        int hintY = y + h - 3 - Math.round(8 * hintScale);
        g.pose().pushMatrix().translate(x + w - 3 - hintW, hintY).scale(hintScale, hintScale);
        g.text(s.font(), hint, 0, 0, Ui.MUTED, false);
        g.pose().popMatrix();
    }

    private void card(GuiGraphicsExtractor g, Module m, int cx, int cy, int mx, int my, int top, int bottom) {
        boolean on = m.enabled();
        boolean hov = my >= top && my < bottom && Ui.in(mx, my, cx, cy, CW, CH);
        Ui.controlBox(g, cx, cy, CW, CH, hov ? Ui.TILE_HOVER : Ui.TILE, on ? Ui.ACCENT : hov ? Ui.EDGE_LIGHT : Ui.EDGE);

        Ui.controlBox(g, cx + 9, cy + 9, 30, 30, Ui.FIELD, Ui.EDGE);
        int offset = 9 + (30 - Pixel.iconSize(m.id) * 2) / 2;
        Pixel.drawIcon(g, m.id, cx + offset, cy + offset, 2, on ? Ui.ACCENT : Ui.MUTED);

        int tx = cx + 46, tw = CW - 54;
        Ui.text(g, s.font(), Ui.trim(s.font(), m.name, tw), tx, cy + 11, Ui.TEXT);
        List<String> lines = Ui.wrap(s.font(), m.desc, tw);
        int ly = cy + 25;
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            Ui.text(g, s.font(), Ui.trim(s.font(), lines.get(i), tw), tx, ly, Ui.DIM);
            ly += 10;
        }

        Ui.right(g, s.font(), ">", cx + CW - 10, cy + 54, Ui.MUTED);

        // The card opens settings; registered first so the switch below sits on top of it.
        s.region(cx, cy, CW, CH, () -> openSettings(m));
        s.toggle(g, cx + 9, cy + 52, on, mx, my, m::toggle);
        Ui.text(g, s.font(), on ? "On" : "Off", cx + 41, cy + 54, on ? Ui.ACCENT : Ui.MUTED);
    }

    // ------------------------------------------------------------------ settings

    private void openSettings(Module m) {
        capturingToggle = null;
        sel = m;
        if (m == Modules.CUSTOM_TOTEM) totemName = Modules.CUSTOM_TOTEM.username();
        settingsScroll = 0;
        editingTarget = false;
        capturingKey = false;
        view = View.SETTINGS;
        s.rebuild();
    }

    private void back() {
        view = View.GALLERY;
        sel = null;
        capturingKey = false;
        capturingToggle = null;
        draggingSlider = -1;
        s.rebuild();
    }

    private void settings(GuiGraphicsExtractor g, int mx, int my) {
        s.button(g, x, y, 62, 16, "< Modules", mx, my, true, false, this::back);
        int nameRoom = w - 74 - 36 - s.font().width("Enabled");
        Ui.text(g, s.font(), Ui.trim(s.font(), sel.name, nameRoom), x + 74, y + 4, Ui.TEXT);

        boolean on = sel.enabled();
        Ui.right(g, s.font(), "Enabled", x + w - 32, y + 4, on ? Ui.ACCENT : Ui.MUTED);
        s.toggle(g, x + w - 26, y + 2, on, mx, my, sel::toggle);

        int bindWidth = Math.min(176, w);
        s.button(g, x, y + 24, bindWidth, 18,
                capturingToggle == sel ? "Press a key..." : "Toggle key: " + sel.toggleKeyName(), mx, my, true, false,
                () -> { capturingKey = false; capturingToggle = sel; });
        Ui.text(g, s.font(), Ui.trim(s.font(), capturingToggle == sel ? "Esc cancels / Del clears" : "Click to assign",
                w - bindWidth - 10), x + bindWidth + 10, y + 29, Ui.DIM);

        if (sel == Modules.CROSSHAIR) {
            crosshair(g, mx, my);
            return;
        }

        boolean scrollable = hasTextAppearance();
        if (scrollable) {
            settingsScroll = Math.min(settingsScroll, maxSettingsScroll());
            g.enableScissor(x, y + 48, x + w, y + h);
            s.clip(y + 48, y + h);
        }
        int dy = y + 52 - (scrollable ? settingsScroll : 0);
        for (String line : Ui.wrap(s.font(), sel.desc, w)) {
            Ui.text(g, s.font(), line, x, dy, Ui.MUTED);
            dy += 11;
        }
        if (sel instanceof ParticleEffectsModule effects) {
            s.button(g, x, dy + 10, Math.min(176, w), 20, "Edit effects...", mx, my, true, false,
                    () -> effects.openSettings(s));
        } else if (sel == Modules.LOW_FIRE) {
            int height = Modules.LOW_FIRE.height();
            slider(g, SL_FIRE_HEIGHT, x, dy + 26, Math.min(230, w), height / 100.0,
                    "Fire height", height + "%", mx, my);
            Ui.text(g, s.font(), Ui.trim(s.font(), "0% hidden / 100% original height", w), x, dy + 48, Ui.DIM);
        } else if (sel == Modules.CUSTOM_TOTEM) {
            customTotem(g, mx, my, dy + 10);
        } else if (sel == Modules.OVERLAY || sel == Modules.ARMOR || sel == Modules.OVERLAYS) {
            OverlayEditorScreen.Group group = sel == Modules.OVERLAY ? OverlayEditorScreen.Group.KEYS
                    : sel == Modules.ARMOR ? OverlayEditorScreen.Group.ARMOR : OverlayEditorScreen.Group.HUD;
            s.button(g, x, dy + 10, Math.min(176, w), 20, "Edit HUD layout...", mx, my, true, false,
                    () -> s.open(new OverlayEditorScreen(s, group)));
            if (sel == Modules.OVERLAYS) textAppearance(g, mx, my, dy + 44, Modules.OVERLAYS.appearance());
        } else if (sel == Modules.ZOOM) zoom(g, mx, my, dy + 10);
        else if (sel == Modules.ELYTRA_TRAIL) elytraTrail(g, mx, my, dy + 10);
        else if (sel == Modules.FREE_LOOK) {
            int ty = dy + 10;
            for (String line : Ui.wrap(s.font(), "Use F5 to enter third person. Mouse movement orbits the camera while your aim and movement direction stay unchanged. Disable Free Look or switch to first person to aim normally. Assign a Toggle key above for quick access.", w)) {
                Ui.text(g, s.font(), line, x, ty, Ui.MUTED);
                ty += 11;
            }
        }
        else if (sel == Modules.DEATH_CORDS) {
            Ui.text(g, s.font(), "Show in chat", x, dy + 13, Ui.TEXT);
            s.toggle(g, x + Math.min(230, w) - 26, dy + 10, Modules.DEATH_CORDS.chatMessage(), mx, my,
                    () -> Modules.DEATH_CORDS.chatMessage(!Modules.DEATH_CORDS.chatMessage()));
            int ty = dy + 40;
            for (String line : Ui.wrap(s.font(), "Adds a local chat message on death. Coordinates and Copy stay on the death screen when this is off.", w)) {
                Ui.text(g, s.font(), line, x, ty, Ui.MUTED);
                ty += 11;
            }
        }
        else if (sel == Modules.MOTION_BLUR) motionBlur(g, mx, my, dy + 14);
        else if (sel == Modules.SATURATION) {
            double value = Modules.SATURATION.strength();
            slider(g, SL_SATURATION, x, dy + 26, Math.min(230, w), value / 3,
                    "Saturation", Math.round(value * 100) + "%", mx, my);
            Ui.text(g, s.font(), Ui.trim(s.font(), "0% greyscale / 100% original / 300% vivid", w), x, dy + 48, Ui.DIM);
        }
        else if (sel == Modules.DAMAGE_TINT || sel == Modules.ENCHANTMENT_GLINT) {
            var colorModule = sel == Modules.DAMAGE_TINT ? Modules.DAMAGE_TINT : Modules.ENCHANTMENT_GLINT;
            int rgb = colorModule.color();
            Ui.text(g, s.font(), "Colour", x, dy + 12, Ui.MUTED);
            Ui.box(g, x, dy + 26, 52, 22, 0xFF000000 | rgb, Ui.EDGE_LIGHT);
            Ui.text(g, s.font(), String.format("#%06X", rgb), x + 62, dy + 33, Ui.TEXT);
            s.region(x, dy + 26, 52, 22, () -> s.open(new ColorPickerScreen(s, colorModule.name + " colour", rgb, colorModule::color)));
        }
        else if (sel == Modules.CHAT_TWEAKS) {
            Ui.text(g, s.font(), "Rounded chat corners", x, dy + 13, Ui.TEXT);
            s.toggle(g, x + Math.min(230, w) - 26, dy + 10, Modules.CHAT_TWEAKS.rounded(), mx, my,
                    () -> Modules.CHAT_TWEAKS.rounded(!Modules.CHAT_TWEAKS.rounded()));
            int ty = dy + 40;
            for (String line : Ui.wrap(s.font(), "Copy appears inside the right edge of a hovered message. Clear and Search sit on the right above the typing bar. Close Search to restore all messages.", w)) {
                Ui.text(g, s.font(), line, x, ty, Ui.MUTED);
                ty += 11;
            }
        }
        else if (sel == Modules.BLOCK_OUTLINE) blockOutline(g, mx, my, dy + 10);
        else if (sel == Modules.SKY) sky(g, mx, my, dy + 10);
        else if (sel == Modules.SCOREBOARD) scoreboard(g, mx, my, dy + 14);
        else if (sel == Modules.HITBOX) hitbox(g, mx, my, dy + 10);
        else if (sel == Modules.COMBO) combo(g, mx, my, dy + 14);
        else if (sel == Modules.CUSTOM_NAMETAG) {
            int offset = Modules.CUSTOM_NAMETAG.offset();
            slider(g, SL_TAG_OFFSET, x, dy + 22, Math.min(230, w), (offset + 40) / 120.0,
                    "Vertical offset (up +)", offset + " px", mx, my);
            textAppearance(g, mx, my, dy + 46, Modules.CUSTOM_NAMETAG.appearance());
        }
        else if (sel == Modules.THIRD_PERSON_NAMETAG) {
            Ui.text(g, s.font(), Ui.trim(s.font(), "Switch to either third-person camera with F5 to see your name.", w), x, dy + 8, Ui.MUTED);
            s.button(g, x, dy + 28, Math.min(176, w), 20, "Customize nametag...", mx, my, true, false,
                    () -> openSettings(Modules.CUSTOM_NAMETAG));
        }
        else if (sel == Modules.SPRINT) sprint(g, dy + 6);
        else if (sel == Modules.TNT_TIMER) {
            Ui.text(g, s.font(), "Green > 2s, yellow > 1s, red for the final second.", x, dy + 8, Ui.MUTED);
            Ui.text(g, s.font(), "KABOOM! appears just before the TNT explodes.", x, dy + 20, Ui.MUTED);
        }
        else if (sel == Modules.FULLBRIGHT) Ui.text(g, s.font(), "Nothing to set: switch it on and the world is lit up.", x, dy + 8, Ui.MUTED);
        else if (sel == Modules.SUBWAY) Ui.text(g, s.font(), "Nothing to set: it fills the right edge of the screen from top to bottom.", x, dy + 8, Ui.MUTED);
        else Ui.text(g, s.font(), "Open the overlay editor to move each readout.", x, dy + 8, Ui.MUTED);
        if (scrollable) {
            s.unclip();
            g.disableScissor();
        }
    }

    private boolean hasTextAppearance() { return sel == Modules.CUSTOM_NAMETAG || sel == Modules.OVERLAYS; }

    private int totemWidth() { return Math.min(236, w); }

    private void customTotem(GuiGraphicsExtractor g, int mx, int my, int top) {
        var totem = Modules.CUSTOM_TOTEM;
        int controls = totemWidth();
        Ui.text(g, s.font(), "Style", x, top, Ui.MUTED);
        var styles = CustomTotemModule.Style.values();
        int cell = (controls - 8) / styles.length;
        for (int i = 0; i < styles.length; i++) {
            var style = styles[i];
            s.chip(g, x + i * (cell + 4), top + 12, cell, 18, style.label, totem.style() == style,
                    mx, my, () -> totem.style(style));
        }
        Ui.text(g, s.font(), "Minecraft username", x, top + 38, Ui.MUTED);
        boolean changed = !totem.username().equals(totemName);
        boolean valid = CustomTotemModule.validName(totemName);
        s.button(g, x + controls - 84, top + 50, 42, 18, "Apply", mx, my, valid && (changed || !totem.status().isEmpty()), true,
                () -> totem.username(totemName));
        s.button(g, x + controls - 38, top + 50, 38, 18, "Mine", mx, my,
                !totemName.isEmpty() || !totem.username().isEmpty(), false, () -> {
                    totemBox.setValue("");
                    totem.username("");
                });
        boolean large = w >= controls + 92;
        if (large) {
            int px = x + controls + 14;
            Ui.controlBox(g, px, top, 76, 76, Ui.FIELD, Ui.EDGE);
            g.pose().pushMatrix().translate(px + 6, top + 6).scale(4, 4);
            g.fakeItem(totem.preview(), 0, 0);
            g.pose().popMatrix();
        } else {
            g.fakeItem(totem.preview(), x + controls - 16, top + 72);
        }
        String status = changed ? "Press Enter or Apply to change skin." : totem.status();
        if (!valid) status = "Use letters, numbers and underscores.";
        if (status.isEmpty()) status = totem.username().isEmpty() ? "Using my skin" : "Using " + totem.username();
        Ui.text(g, s.font(), Ui.trim(s.font(), status, controls - (large ? 0 : 20)), x, top + 76, valid ? Ui.DIM : Ui.ERR);
    }

    private boolean isScrollableSettings() {
        return hasTextAppearance() || sel == Modules.CROSSHAIR;
    }

    private int maxSettingsScroll() {
        if (sel == Modules.CROSSHAIR) {
            return Math.max(0, xhContentHeight - Math.max(1, h - 50));
        }
        int contentHeight = 52 + Ui.wrap(s.font(), sel.desc, w).size() * 11
                + (sel == Modules.CUSTOM_NAMETAG ? 46 : 44) + 144;
        return Math.max(0, contentHeight - h);
    }

    private void sprint(GuiGraphicsExtractor g, int dy) {
        Ui.text(g, s.font(), "The sprint key is held for you in the background.", x, dy, Ui.MUTED);
        Ui.text(g, s.font(), "The game still stops it when you are out of food, using an item, or swimming.", x, dy + 12, Ui.MUTED);
    }

    private void textAppearance(GuiGraphicsExtractor g, int mx, int my, int top, TextAppearance style) {
        int controls = Math.min(230, w);
        Ui.text(g, s.font(), "Smooth text", x, top + 3, Ui.TEXT);
        s.toggle(g, x + controls - 26, top, style.smooth(), mx, my, () -> style.smooth(!style.smooth()));

        int rgb = style.color();
        Ui.text(g, s.font(), "Background", x, top + 31, Ui.MUTED);
        Ui.box(g, x + controls - 52, top + 24, 52, 22, 0xFF000000 | rgb, Ui.EDGE_LIGHT);
        s.region(x + controls - 52, top + 24, 52, 22, () -> s.open(new ColorPickerScreen(s,
                "Text background colour", rgb, style::color)));

        slider(g, SL_TEXT_TRANSPARENCY, x, top + 72, controls, style.transparency() / 100.0,
                "Transparency", style.transparency() + "%", mx, my);
        slider(g, SL_TEXT_RADIUS, x, top + 110, controls, style.radius() / 6.0,
                "Corner radius", style.radius() == 0 ? "Square" : style.radius() + " px", mx, my);
        Ui.text(g, s.font(), Ui.trim(s.font(), "0% transparency = solid; 100% = hidden background.", w), x, top + 130, Ui.DIM);

        if (w >= controls + 130) {
            int bx = x + controls + 18, bw = w - controls - 18;
            Ui.text(g, s.font(), "Preview", bx, top + 3, Ui.MUTED);
            Ui.box(g, bx, top + 18, bw, 60, Ui.FIELD, Ui.EDGE);
            if (sel == Modules.OVERLAYS) {
                float size = 0.8f;
                int previewWidth = OverlayRenderer.width(KeyConfig.Kind.FPS, size);
                int previewHeight = OverlayRenderer.height(KeyConfig.Kind.FPS, size, false);
                if (previewWidth <= bw - 8) {
                    OverlayRenderer.drawFps(g, bx + (bw - previewWidth) / 2, top + 18 + (60 - previewHeight) / 2, size, 144);
                }
                return;
            }
            var font = style.smooth() ? UiFonts.smooth(Minecraft.getInstance().font) : Minecraft.getInstance().font;
            String label = Ui.trim(font, "Player", bw - 16);
            int tw = font.width(label), tx = bx + (bw - tw) / 2, ty = top + 44;
            style.background(g, tx - 4, ty - 3, tw + 8, 15, 1);
            g.text(font, label, tx, ty, 0xFFFFFFFF, false);
        }
    }

    private void hitbox(GuiGraphicsExtractor g, int mx, int my, int top) {
        boolean highlight = Modules.HITBOX.highlightTarget();
        Ui.text(g, s.font(), Ui.trim(s.font(), "Red when looking at a player", w - 36), x, top + 2, Ui.TEXT);
        s.toggle(g, x + w - 26, top, highlight, mx, my, () -> Modules.HITBOX.highlightTarget(!highlight));
        int ty = top + 26;
        for (String line : Ui.wrap(s.font(), "Uses Minecraft's hitboxes. Players only.", w)) {
            if (ty + 9 > y + h) break;
            Ui.text(g, s.font(), line, x, ty, Ui.MUTED);
            ty += 11;
        }
    }

    private void combo(GuiGraphicsExtractor g, int mx, int my, int top) {
        double seconds = Modules.COMBO.cooldown();
        slider(g, SL_COMBO_TIME, x, top + 12, Math.min(230, w), (seconds - 1) / 9.0,
                "Time between hits", String.format(java.util.Locale.ROOT, "%.1f s", seconds), mx, my);
        int ty = top + 40;
        for (String line : Ui.wrap(s.font(), "Appears on your third critical hit. Every hit restarts the timer; only crits increase the number. It shrinks as time runs out.", w)) {
            if (ty + 9 > y + h) break;
            Ui.text(g, s.font(), line, x, ty, Ui.MUTED);
            ty += 11;
        }
        for (String line : Ui.wrap(s.font(), "Yellow, orange, red, green, blue, then purple.", w)) {
            if (ty + 17 > y + h) break;
            Ui.text(g, s.font(), line, x, ty + 8, Ui.MUTED);
            ty += 11;
        }
    }

    // ------------------------------------------------------------------ crosshair

    private void crosshair(GuiGraphicsExtractor g, int mx, int my) {
        CrosshairModule c = Modules.CROSSHAIR;
        int top = y + 50, bottom = y + h;
        int viewH = Math.max(1, bottom - top);
        if (xhContentHeight > 0) settingsScroll = Math.clamp(settingsScroll, 0, Math.max(0, xhContentHeight - viewH));
        int hy = my >= top && my < bottom ? my : Integer.MIN_VALUE;

        g.enableScissor(x, top, x + w, bottom);
        s.clip(top, bottom);

        int cur = top - settingsScroll;
        Ui.text(g, s.font(), Ui.trim(s.font(), sel.desc, w), x, cur, Ui.DIM);
        cur += 14;

        int cardGap = 8;
        int cardW = Math.max(48, (w - cardGap) / 2);
        int cardH = 56;
        xhPreviewCard(g, x, cur, cardW, cardH, false, c, mx, hy);
        xhPreviewCard(g, x + cardW + cardGap, cur, cardW, cardH, true, c, mx, hy);
        cur += cardH + 6;

        int half = Math.max(1, (w - 6) / 2);
        xhToggle(g, x, cur, half, 26, "Invert look", c.invert(), mx, hy, () -> c.invert(!c.invert()));
        xhToggle(g, x + half + 6, cur, Math.max(1, w - half - 6), 26, "Hit indicator", c.attackIndicator(), mx, hy,
                () -> c.attackIndicator(!c.attackIndicator()));
        cur += 32;

        Ui.text(g, s.font(), "Style", x, cur, Ui.MUTED);
        String hint = "Right-click a custom one to delete";
        Ui.right(g, s.font(), Ui.trim(s.font(), hint, Math.max(0, w - s.font().width("Style") - 12)), x + w, cur, Ui.DIM);
        cur += 12;

        int selected = c.texFor(editingTarget);
        int color = c.colorFor(editingTarget);
        int tileW = 54, tileH = 64, tileGap = 6;
        int total = CrosshairModule.count() + 1;
        int perRow = Math.max(1, (w + tileGap) / (tileW + tileGap));
        int rows = (total + perRow - 1) / perRow;
        for (int i = 0; i < total; i++) {
            int tx = x + (i % perRow) * (tileW + tileGap);
            int ty = cur + (i / perRow) * (tileH + tileGap);
            boolean hov = Ui.in(mx, hy, tx, ty, tileW, tileH);
            if (i == CrosshairModule.count()) {
                Ui.controlBox(g, tx, ty, tileW, tileH, hov ? Ui.TILE_HOVER : Ui.TILE,
                        hov ? Ui.ACCENT : Ui.EDGE_LIGHT);
                int cx = tx + tileW / 2, cy = ty + 25;
                int plus = hov ? Ui.ACCENT : Ui.MUTED;
                Ui.rect(g, cx - 6, cy - 1, 12, 2, plus);
                Ui.rect(g, cx - 1, cy - 6, 2, 12, plus);
                Ui.center(g, s.font(), "Add", cx, ty + tileH - 13, hov ? Ui.TEXT : Ui.MUTED);
                s.region(tx, ty, tileW, tileH, this::openCrosshairEditor);
                continue;
            }
            boolean on = selected == i;
            int fill = on ? Ui.mix(Ui.TILE_HOVER, Ui.ACCENT, 0.13f) : hov ? Ui.TILE_HOVER : Ui.TILE;
            Ui.controlBox(g, tx, ty, tileW, tileH, fill, on ? Ui.ACCENT : hov ? Ui.EDGE_LIGHT : Ui.EDGE);
            int scale = fit(48, i);
            int tw = CrosshairModule.texW(i) * scale, th = CrosshairModule.texH(i) * scale;
            CrosshairModule.draw(g, i, c.invert() ? 0xFFFFFFFF : color, false,
                    tx + (tileW - tw) / 2, ty + (50 - th) / 2, scale);
            Ui.center(g, s.font(), Ui.trim(s.font(), CrosshairModule.name(i), tileW - 6), tx + tileW / 2,
                    ty + tileH - 13, on ? Ui.TEXT : Ui.MUTED);
            final int idx = i;
            s.region(tx, ty, tileW, tileH, () -> c.texFor(editingTarget, idx));
            s.rregion(tx, ty, tileW, tileH, () -> deleteCrosshair(idx));
        }
        cur += rows * tileH + (rows - 1) * tileGap;
        if (!xhMsg.isEmpty()) {
            cur += 4;
            for (String line : Ui.wrap(s.font(), xhMsg, w)) {
                Ui.text(g, s.font(), line, x, cur, xhMsgErr ? Ui.ERR : Ui.MUTED);
                cur += 11;
            }
        }
        cur += 8;

        Ui.text(g, s.font(), "Colour", x, cur, Ui.MUTED);
        cur += 12;
        boolean colorOn = !c.invert();
        int colorGap = 6, colorW = Math.max(72, (w - colorGap) / 2), colorH = 32;
        xhColorCard(g, x, cur, colorW, colorH, "Idle", c.idleColor(), colorOn, mx, hy,
                () -> s.open(new ColorPickerScreen(s, "Idle crosshair colour", c.idleColor(), c::idleColor)));
        xhColorCard(g, x + colorW + colorGap, cur, colorW, colorH, "On target", c.targetColor(), colorOn, mx, hy,
                () -> s.open(new ColorPickerScreen(s, "On-target colour", c.targetColor(), c::targetColor)));
        cur += colorH;
        if (!colorOn) {
            cur += 4;
            Ui.text(g, s.font(), Ui.trim(s.font(), "Invert uses the see-through blend, so colours are ignored.", w),
                    x, cur, Ui.DIM);
            cur += 11;
        }
        cur += 4;

        xhContentHeight = cur - (top - settingsScroll);
        s.unclip();
        g.disableScissor();
        int maxScroll = Math.max(0, xhContentHeight - viewH);
        if (maxScroll > 0) Ui.scrollbar(g, x + w + 4, top, viewH, settingsScroll, maxScroll);
    }

    private void xhPreviewCard(GuiGraphicsExtractor g, int bx, int by, int bw, int bh, boolean target,
                               CrosshairModule c, int mx, int hy) {
        boolean selected = editingTarget == target;
        boolean hov = Ui.in(mx, hy, bx, by, bw, bh);
        int fill = selected ? Ui.mix(Ui.TILE_HOVER, Ui.ACCENT, 0.11f) : hov ? Ui.TILE_HOVER : Ui.TILE;
        Ui.controlBox(g, bx, by, bw, bh, fill, selected ? Ui.ACCENT : hov ? Ui.EDGE_LIGHT : Ui.EDGE);
        int box = 48, px = bx + 4, py = by + (bh - box) / 2;
        Ui.controlBox(g, px, py, box, box, Ui.FIELD, Ui.EDGE);
        int idx = c.texFor(target), color = c.colorFor(target);
        boolean inv = c.invert();
        int scale = fit(box, idx);
        int tw = CrosshairModule.texW(idx) * scale, th = CrosshairModule.texH(idx) * scale;
        CrosshairModule.draw(g, idx, inv ? 0xFFFFFFFF : color, inv,
                px + (box - tw) / 2, py + (box - th) / 2, scale);
        int tx = px + box + 8, room = Math.max(0, bx + bw - tx - 4);
        Ui.text(g, s.font(), Ui.trim(s.font(), target ? "On target" : "Idle", room), tx, by + 17,
                selected ? Ui.TEXT : Ui.MUTED);
        Ui.text(g, s.font(), Ui.trim(s.font(), selected ? "Editing" : "Click to edit", room), tx, by + 29,
                selected ? Ui.ACCENT : Ui.DIM);
        s.region(bx, by, bw, bh, () -> editingTarget = target);
    }

    private void xhToggle(GuiGraphicsExtractor g, int bx, int by, int bw, int bh, String label, boolean on,
                          int mx, int hy, Runnable flip) {
        boolean hov = Ui.in(mx, hy, bx, by, bw, bh);
        int fill = on ? Ui.mix(Ui.TILE, Ui.ACCENT, 0.12f) : hov ? Ui.TILE_HOVER : Ui.TILE;
        Ui.controlBox(g, bx, by, bw, bh, fill, on ? Ui.ACCENT_DARK : hov ? Ui.EDGE_LIGHT : Ui.EDGE);
        Ui.text(g, s.font(), Ui.trim(s.font(), label, Math.max(0, bw - 42)), bx + 8, by + (bh - 8) / 2,
                on ? Ui.TEXT : Ui.MUTED);
        Ui.switchControl(g, bx + bw - 34, by + (bh - 12) / 2, on, hov);
        s.region(bx, by, bw, bh, flip);
    }

    private void xhColorCard(GuiGraphicsExtractor g, int bx, int by, int bw, int bh, String label, int rgb,
                             boolean enabled, int mx, int hy, Runnable open) {
        boolean hov = enabled && Ui.in(mx, hy, bx, by, bw, bh);
        Ui.controlBox(g, bx, by, bw, bh, enabled && hov ? Ui.TILE_HOVER : Ui.TILE, hov ? Ui.EDGE_LIGHT : Ui.EDGE);
        int sw = 22;
        int shown = enabled ? (0xFF000000 | rgb) : Ui.mix(0xFF000000 | rgb, Ui.PANEL, 0.72f);
        Ui.box(g, bx + 5, by + 5, sw, sw, shown, enabled && hov ? Ui.TEXT : Ui.EDGE_LIGHT);
        int tx = bx + 5 + sw + 6, room = Math.max(0, bx + bw - tx - 4);
        Ui.text(g, s.font(), Ui.trim(s.font(), label, room), tx, by + 6, enabled ? Ui.TEXT : Ui.DIM);
        String hex = enabled ? String.format("#%06X", rgb & 0xFFFFFF) : "Off (inverted)";
        Ui.text(g, s.font(), Ui.trim(s.font(), hex, room), tx, by + 17, enabled ? Ui.MUTED : Ui.DIM);
        if (enabled) s.region(bx, by, bw, bh, open);
    }

    private void openCrosshairEditor() {
        CrosshairModule c = Modules.CROSSHAIR;
        boolean target = editingTarget;
        s.open(new CrosshairEditorScreen(s, target, idx -> {
            c.texFor(target, idx);
            xhMsg = "Added " + CrosshairModule.name(idx) + ". Right-click its tile to delete.";
            xhMsgErr = false;
        }));
    }

    /** Right click on a texture tile: deletes it if the player added it, otherwise says why not. */
    private void deleteCrosshair(int index) {
        if (!CrosshairModule.isCustom(index)) {
            xhMsg = "Only crosshairs you added can be deleted.";
            xhMsgErr = false;
            return;
        }
        String name = CrosshairModule.name(index);
        if (Modules.CROSSHAIR.removeCustom(index)) {
            xhMsg = "Deleted " + name + ".";
            xhMsgErr = false;
        }
    }

    private static int fit(int max, int texIndex) {
        int longest = Math.max(1, Math.max(CrosshairModule.texW(texIndex), CrosshairModule.texH(texIndex)));
        return Math.max(1, Math.min(5, max / longest));
    }

    // ------------------------------------------------------------------ motion blur

    private void motionBlur(GuiGraphicsExtractor g, int mx, int my, int top) {
        double v = Modules.MOTION_BLUR.strength();
        slider(g, SL_BLUR, x, top + 12, 230, (v - 0.1) / 0.8, "Strength", Math.round(v * 100) + "%", mx, my);
        Ui.text(g, s.font(), "Higher means longer trails. The HUD stays sharp.", x, top + 48, Ui.DIM);
    }

    // ------------------------------------------------------------------ block outline

    private void blockOutline(GuiGraphicsExtractor g, int mx, int my, int top) {
        BlockOutlineModule b = Modules.BLOCK_OUTLINE;
        boolean rb = b.rainbow();
        int rgb = b.color();

        Ui.text(g, s.font(), "Colour", x, top, Ui.MUTED);
        boolean hov = Ui.in(mx, my, x, top + 12, 52, 22);
        Ui.box(g, x, top + 12, 52, 22, rb ? Ui.FIELD : 0xFF000000 | rgb, hov ? Ui.TEXT : Ui.EDGE_LIGHT);
        Ui.text(g, s.font(), rb ? "Rainbow" : String.format("#%06X", rgb), x + 60, top + 19, rb ? Ui.ACCENT : Ui.TEXT);
        if (!rb) {
            s.region(x, top + 12, 52, 22, () -> s.open(new ColorPickerScreen(s, "Outline colour", rgb, col -> b.color(col))));
        }

        slider(g, SL_THICK, x, top + 64, 230, (b.thickness() - 0.5) / 4.5, "Thickness", String.format("%.1fx", b.thickness()), mx, my);
        slider(g, SL_OPAC, x, top + 106, 230, (b.opacity() - 0.1) / 0.9, "Opacity", Math.round(b.opacity() * 100) + "%", mx, my);

        Ui.text(g, s.font(), "Rainbow", x, top + 128, Ui.TEXT);
        s.toggle(g, x + 110, top + 126, rb, mx, my, () -> b.rainbow(!rb));

        // a small preview of the outline around a block
        int px = x + 270, py = top + 8, size = 54;
        Ui.box(g, px, py, size, size, Ui.FIELD, Ui.EDGE);
        int argb = b.argb();
        int t = Math.max(1, Math.min(5, (int) Math.round(b.thickness() * 1.5)));
        int in = 10;
        for (int i = 0; i < t; i++) g.outline(px + in + i, py + in + i, size - 2 * in - 2 * i, size - 2 * in - 2 * i, argb);
    }

    // ------------------------------------------------------------------ custom sky

    private int skyPathWidth() { return Math.min(w - 150, 280); }

    private void sky(GuiGraphicsExtractor g, int mx, int my, int top) {
        SkyModule m = Modules.SKY;
        boolean image = m.mode() == SkyModule.Mode.IMAGE;
        s.chip(g, x, top, 70, 16, "Colour", !image, mx, my, () -> setSkyMode(SkyModule.Mode.COLOR));
        s.chip(g, x + 76, top, 70, 16, "Image", image, mx, my, () -> setSkyMode(SkyModule.Mode.IMAGE));

        if (!image) {
            int rgb = m.color();
            Ui.text(g, s.font(), "Sky colour", x, top + 28, Ui.MUTED);
            boolean hov = Ui.in(mx, my, x, top + 40, 52, 22);
            Ui.box(g, x, top + 40, 52, 22, 0xFF000000 | rgb, hov ? Ui.TEXT : Ui.EDGE_LIGHT);
            Ui.text(g, s.font(), String.format("#%06X", rgb), x + 60, top + 47, Ui.TEXT);
            s.region(x, top + 40, 52, 22, () -> s.open(new ColorPickerScreen(s, "Sky colour", rgb, col -> m.color(col))));
            Ui.text(g, s.font(), "The sun, moon and stars stay. Overworld only.", x, top + 72, Ui.DIM);
            return;
        }

        int buttonsX = x + skyPathWidth() + 6;
        int buttonsY = top + 28;
        s.button(g, buttonsX, buttonsY, 70, 18, "Browse...", mx, my, true, false, this::browseSky);
        s.button(g, buttonsX + 76, buttonsY, 56, 18, "Load", mx, my, true, true, () -> {
            String raw = skyPath.trim().replace("\"", "");
            if (raw.isEmpty()) return;
            try {
                CustomSky.importImage(Path.of(raw));
            } catch (RuntimeException e) {
                // an invalid path: the status line below says so through importImage's own error
            }
        });

        String st = CustomSky.status();
        if (st.isEmpty() && CustomSky.hasImage() && !m.imageName().isEmpty()) st = "Using " + m.imageName();
        if (st.isEmpty()) st = "No image yet.";
        Ui.text(g, s.font(), st, x, top + 54, CustomSky.statusError() ? Ui.ERR : Ui.MUTED);

        boolean pano = m.style() == SkyModule.Style.PANORAMA;
        s.button(g, x, top + 72, 170, 18, pano ? "Style: 360 panorama" : "Style: same on each side", mx, my, true, false,
                () -> m.style(pano ? SkyModule.Style.SIDES : SkyModule.Style.PANORAMA));

        boolean mir = m.mirror();
        Ui.text(g, s.font(), "Mirror image", x, top + 100, Ui.TEXT);
        s.toggle(g, x + 110, top + 98, mir, mx, my, () -> m.mirror(!mir));
        Ui.text(g, s.font(), "Flip it if the picture looks backwards.", x + 150, top + 100, Ui.DIM);

        Ui.text(g, s.font(), "360 panoramas (2:1) look best. JPG or PNG. Drop a file on the window.", x, top + 120, Ui.DIM);
    }

    /** Opens File Explorer for the sky image and loads whatever is picked. */
    private void browseSky() {
        Net.POOL.execute(() -> {
            Path p = FilePicker.pickImage("Choose a sky image");
            if (p == null) return;
            Minecraft.getInstance().execute(() -> {
                skyPath = p.toString();
                if (skyBox != null) skyBox.setValue(skyPath);
                CustomSky.importImage(p);
            });
        });
    }

    private void setSkyMode(SkyModule.Mode mode) {
        Modules.SKY.mode(mode);
        s.rebuild();
    }

    // ------------------------------------------------------------------ zoom

    private void elytraTrail(GuiGraphicsExtractor g, int mx, int my, int top) {
        var trail = Modules.ELYTRA_TRAIL;
        int rgb = trail.color(), controls = Math.min(230, w);
        Ui.text(g, s.font(), "Colour", x, top, Ui.MUTED);
        Ui.box(g, x, top + 14, 52, 22, 0xFF000000 | rgb, Ui.EDGE_LIGHT);
        Ui.text(g, s.font(), String.format("#%06X", rgb), x + 62, top + 21, Ui.TEXT);
        s.region(x, top + 14, 52, 22, () -> s.open(new ColorPickerScreen(s, "Elytra trail colour", rgb, trail::color)));
        slider(g, SL_TRAIL_DURATION, x, top + 64, controls, (trail.duration() - 0.5) / 5.5,
                "Fade duration", String.format(java.util.Locale.ROOT, "%.1f s", trail.duration()), mx, my);
        slider(g, SL_TRAIL_WIDTH, x, top + 106, controls, (trail.width() - 0.02) / 0.18,
                "Width", String.format(java.util.Locale.ROOT, "%.1f cm", trail.width() * 100), mx, my);
        Ui.text(g, s.font(), Ui.trim(s.font(), "Glide with an elytra. Press F5 to see both trails.", w), x, top + 128, Ui.DIM);
    }

    private void zoom(GuiGraphicsExtractor g, int mx, int my, int top) {
        ZoomModule z = Modules.ZOOM;
        s.button(g, x, top, 150, 18, capturingKey ? "Press a key..." : "Hold key: " + z.keyName(), mx, my, true, false,
                () -> { capturingToggle = null; capturingKey = true; });
        Ui.text(g, s.font(), capturingKey ? "Esc cancels" : "Hold it to zoom in", x + 160, top + 6, Ui.DIM);

        slider(g, SL_LIMIT, x, top + 50, 230, (z.limit() - 1.5) / 8.5, "Starting zoom", String.format("%.1fx", z.limit()), mx, my);
        slider(g, SL_SPEED, x, top + 92, 230, (z.speed() - 1) / 9.0, "Speed", String.format("%.0f", z.speed()), mx, my);

        boolean sm = z.smooth();
        Ui.text(g, s.font(), "Smooth zoom", x, top + 124, Ui.TEXT);
        s.toggle(g, x + 110, top + 122, sm, mx, my, () -> z.smooth(!sm));
        Ui.text(g, s.font(), sm ? "eases in fast and settles slow" : "snaps to the selected zoom", x + 150, top + 124, Ui.DIM);
        Ui.text(g, s.font(), Ui.trim(s.font(), "While holding: scroll up to zoom in, down to zoom out (1x–30x).", w), x, top + 146, Ui.DIM);
    }

    private void slider(GuiGraphicsExtractor g, int id, int x, int y, int w, double v01, String label, String value, int mx, int my) {
        slX[id] = x;
        slW[id] = w;
        v01 = Math.max(0, Math.min(1, v01));
        Ui.text(g, s.font(), label, x, y - 12, Ui.MUTED);
        Ui.right(g, s.font(), value, x + w, y - 12, Ui.TEXT);
        Ui.slider(g, x, y, w, 8, v01, draggingSlider == id || Ui.in(mx, my, x - 4, y - 6, w + 8, 18));
        s.region(x - 4, y - 6, w + 8, 18, () -> {
            draggingSlider = id;
            applySlider(id, mx);
        });
    }

    private void applySlider(int id, double mouseX) {
        int w = slW[id];
        double v = Math.max(0, Math.min(1, (mouseX - slX[id]) / Math.max(1, w - 1)));
        if (id == SL_LIMIT) Modules.ZOOM.limit(1.5 + v * 8.5);
        else if (id == SL_SPEED) Modules.ZOOM.speed(1 + v * 9.0);
        else if (id == SL_THICK) Modules.BLOCK_OUTLINE.thickness(0.5 + v * 4.5);
        else if (id == SL_BLUR) Modules.MOTION_BLUR.strength(0.1 + v * 0.8);
        else if (id == SL_OPAC) Modules.BLOCK_OUTLINE.opacity(0.1 + v * 0.9);
        else if (id == SL_SB_LINES) Modules.SCOREBOARD.maxLines(1 + (int) Math.round(v * (ScoreboardModule.MAX_LINES - 1)));
        else if (id == SL_SB_SCALE) Modules.SCOREBOARD.scale(Math.abs(v - 0.333) < 0.02 ? 1.0 : Math.round((0.5 + v * 1.5) * 20) / 20.0);
        else if (id == SL_SB_X) Modules.SCOREBOARD.offsetX(snapOffset(v));
        else if (id == SL_SB_Y) Modules.SCOREBOARD.offsetY(snapOffset(v));
        else if (id == SL_SB_BG) Modules.SCOREBOARD.background(Math.abs(v - 0.5) < 0.02 ? 1.0 : Math.round(v * 2.0 * 20) / 20.0);
        else if (id == SL_COMBO_TIME) Modules.COMBO.cooldown(Math.round((1 + v * 9.0) * 10) / 10.0);
        else if (id == SL_TAG_OFFSET) {
            int offset = (int) Math.round(-40 + v * 120);
            Modules.CUSTOM_NAMETAG.offset(Math.abs(offset) <= 2 ? 0 : offset);
        }
        else if (id == SL_TEXT_TRANSPARENCY) selectedAppearance().transparency((int) Math.round(v * 100));
        else if (id == SL_TEXT_RADIUS) selectedAppearance().radius((int) Math.round(v * 6));
        else if (id == SL_SATURATION) Modules.SATURATION.strength(Math.round(v * 300) / 100.0);
        else if (id == SL_TRAIL_DURATION) Modules.ELYTRA_TRAIL.duration(Math.round((0.5 + v * 5.5) * 10) / 10.0);
        else if (id == SL_TRAIL_WIDTH) Modules.ELYTRA_TRAIL.width(Math.round((0.02 + v * 0.18) * 1000) / 1000.0);
        else if (id == SL_FIRE_HEIGHT) Modules.LOW_FIRE.height((int) Math.round(v * 100));
    }

    private TextAppearance selectedAppearance() {
        return sel == Modules.CUSTOM_NAMETAG ? Modules.CUSTOM_NAMETAG.appearance() : Modules.OVERLAYS.appearance();
    }

    /** A slider position (0..1) as a -200..200 pixel offset that snaps to 0 near the middle. */
    private static int snapOffset(double v) {
        int px = (int) Math.round(-200 + v * 400);
        return Math.abs(px) <= 4 ? 0 : px;
    }

    // ------------------------------------------------------------------ scoreboard

    private void scoreboard(GuiGraphicsExtractor g, int mx, int my, int top) {
        ScoreboardModule sb = Modules.SCOREBOARD;
        slider(g, SL_SB_LINES, x, top + 12, 230, (sb.maxLines() - 1) / (double) (ScoreboardModule.MAX_LINES - 1),
                "Max lines", sb.maxLines() + (sb.maxLines() == ScoreboardModule.VANILLA_LINES ? " (game default)" : ""), mx, my);
        slider(g, SL_SB_SCALE, x, top + 42, 230, (sb.scale() - 0.5) / 1.5, "Size", Math.round(sb.scale() * 100) + "%", mx, my);
        slider(g, SL_SB_X, x, top + 72, 230, (sb.offsetX() + 200) / 400.0, "Move left / right", sb.offsetX() + " px", mx, my);
        slider(g, SL_SB_Y, x, top + 102, 230, (sb.offsetY() + 200) / 400.0, "Move up / down", sb.offsetY() + " px", mx, my);
        slider(g, SL_SB_BG, x, top + 132, 230, sb.background() / 2.0, "Background darkness", Math.round(sb.background() * 100) + "%", mx, my);
        s.button(g, x + 246, top + 4, 90, 18, "Reset all", mx, my, true, false, sb::reset);
    }
}
