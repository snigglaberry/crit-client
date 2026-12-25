package dev.crit.client.pages;

import dev.crit.client.CritScreen;
import dev.crit.client.title.MenuBackground;
import dev.crit.client.title.MenuSettings;
import dev.crit.client.ui.ColorPickerScreen;
import dev.crit.client.ui.Theme;
import dev.crit.client.ui.Ui;
import dev.crit.client.ui.UiThemes;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * Appearance settings and the main menu background. Everything lives in one scrollable card stack:
 * interface style, window theme (presets + custom), accent color (presets + custom), panel transparency
 * and main-menu options.
 */
public final class SettingsPage extends Page {
    private static final int GAP = 8, PAD = 10;
    private static final int STYLE_H = 62, OPACITY_H = 46, MENU_H = 180;
    private static final int GRID_TOP = 27, SWATCH_W = 30, SWATCH_H = 28, SWATCH_GAP = 6;
    private static final Theme.Colorway[] COLORWAYS = Theme.Colorway.values();

    private double scroll;
    private boolean opacityDirty, draggingOpacity, draggingDollDelay;
    private int sliderX, sliderY, sliderW;
    private int dollDelaySliderX, dollDelaySliderY, dollDelaySliderW;

    public SettingsPage(CritScreen s) {
        super(s);
    }

    @Override
    public void init() {
        saveOpacity();
        draggingOpacity = false;
        draggingDollDelay = false;
        scroll = Math.clamp(scroll, 0, maxScroll());
    }

    // ------------------------------------------------------------------ layout helpers

    private int cardW() { return w - 6; }
    private int innerW() { return cardW() - 2 * PAD; }
    private int styleY() { return 0; }
    private int themeY() { return styleY() + STYLE_H + GAP; }
    private int accentY() { return themeY() + paletteH(COLORWAYS.length) + GAP; }
    private int swatchCols() {
        return Math.max(1, (innerW() + SWATCH_GAP) / (SWATCH_W + SWATCH_GAP));
    }
    private boolean customInline(int count) {
        return innerW() >= count * (SWATCH_W + SWATCH_GAP) + 96;
    }
    private int customY(int count) {
        return GRID_TOP + (customInline(count) ? 0 : Math.ceilDiv(count, swatchCols()) * (SWATCH_H + SWATCH_GAP));
    }
    private int paletteH(int count) { return customY(count) + SWATCH_H + PAD; }
    private int opacityY() { return accentY() + paletteH(Theme.ACCENTS.length) + GAP; }
    private int menuY() { return opacityY() + OPACITY_H + GAP; }
    private int contentH() { return menuY() + MENU_H; }

    private int scrollTop() { return y + 22; }
    private int scrollBottom() { return y + h; }
    private double maxScroll() {
        return Math.max(0, contentH() + 2 - (scrollBottom() - scrollTop()));
    }

    // ------------------------------------------------------------------ render

    @Override
    public void render(GuiGraphicsExtractor g, int mx, int my) {
        Font font = s.font();
        g.text(font, Ui.heading("Appearance"), x, y + 1, Ui.TEXT, false);
        Ui.right(g, font, Ui.trim(font, "Themes, colors & main menu", w - 80), x + w, y + 3, Ui.MUTED);
        int top = scrollTop(), bottom = scrollBottom();
        if (bottom <= top) return;
        scroll = Math.clamp(scroll, 0, maxScroll());
        Ui.rect(g, x, top - 4, w, 1, Ui.controlColor(Ui.EDGE));
        int contentY = top + 2 - (int) Math.round(scroll);
        g.enableScissor(x, top, x + w, bottom);
        s.clip(top, bottom);
        int hoverY = my >= top && my < bottom ? my : Integer.MIN_VALUE;
        drawStyle(g, mx, hoverY, contentY + styleY());
        drawTheme(g, mx, hoverY, contentY + themeY());
        drawAccent(g, mx, hoverY, contentY + accentY());
        drawOpacity(g, mx, hoverY, contentY + opacityY());
        drawMenu(g, mx, hoverY, contentY + menuY());
        s.unclip();
        g.disableScissor();
        Ui.scrollbar(g, x + w - 3, top, bottom - top, scroll, maxScroll());
    }

    private void sectionHeader(GuiGraphicsExtractor g, Font font, int top, String title, String hint) {
        g.text(font, Ui.heading(title), x + PAD, top + 9, Ui.TEXT, false);
        if (hint != null && !hint.isEmpty()) {
            Ui.right(g, font, Ui.trim(font, hint, cardW() - 2 * PAD - 90), x + cardW() - PAD, top + 10, Ui.MUTED);
        }
    }

    private void drawStyle(GuiGraphicsExtractor g, int mx, int my, int top) {
        Font font = s.font();
        Ui.controlBox(g, x, top, cardW(), STYLE_H, Ui.TILE, Ui.EDGE);
        sectionHeader(g, font, top, "Interface style", UiThemes.current().name());
        List<UiThemes.Preset> presets = UiThemes.available();
        int chipW = Math.max(72, Math.min(132, (innerW() - GAP * (presets.size() - 1)) / presets.size()));
        for (int i = 0; i < presets.size(); i++) {
            UiThemes.Preset preset = presets.get(i);
            boolean active = preset == UiThemes.current();
            int cx = x + PAD + i * (chipW + GAP);
            s.chip(g, cx, top + 27, chipW, 18, preset.name(), active, mx, my, () -> {
                if (UiThemes.current() == preset) return;
                UiThemes.select(preset);
                s.rebuild();
            });
        }
        UiThemes.Preset current = UiThemes.current();
        Ui.text(g, font, Ui.trim(font, current.description(), innerW()), x + PAD, top + 49, Ui.MUTED);
    }

    private void drawTheme(GuiGraphicsExtractor g, int mx, int my, int top) {
        Ui.controlBox(g, x, top, cardW(), paletteH(COLORWAYS.length), Ui.TILE, Ui.EDGE);
        boolean custom = Theme.customColorway();
        String label = custom ? "Custom" : Theme.colorway().label();
        for (int i = 0; i < COLORWAYS.length; i++) {
            Theme.Colorway choice = COLORWAYS[i];
            boolean on = !custom && Theme.colorway() == choice;
            if (drawSwatch(g, mx, my, top, i, choice.swatch(), on, () -> Theme.setColorway(choice))) {
                label = choice.label();
            }
        }
        sectionHeader(g, s.font(), top, "Theme", label);
        drawCustomColor(g, mx, my, top, COLORWAYS.length, Ui.PANEL, custom, this::openThemePicker);
    }

    private void drawAccent(GuiGraphicsExtractor g, int mx, int my, int top) {
        Ui.controlBox(g, x, top, cardW(), paletteH(Theme.ACCENTS.length), Ui.TILE, Ui.EDGE);
        sectionHeader(g, s.font(), top, "Accent color", String.format("#%06X", Theme.accentColor() & 0xFFFFFF));
        boolean custom = Theme.customAccent();
        for (int i = 0; i < Theme.ACCENTS.length; i++) {
            final int idx = i;
            boolean on = !custom && Theme.accentIndex() == i;
            drawSwatch(g, mx, my, top, i, Theme.ACCENTS[i], on, () -> Theme.setAccent(idx));
        }
        int shown = custom ? Theme.customAccentValue() : Ui.mix(Ui.FIELD, Ui.ACCENT, 0.45f);
        drawCustomColor(g, mx, my, top, Theme.ACCENTS.length, shown, custom, this::openAccentPicker);
    }

    private boolean drawSwatch(GuiGraphicsExtractor g, int mx, int my, int top, int index,
                               int color, boolean on, Runnable select) {
        int cols = swatchCols();
        int bx = x + PAD + (index % cols) * (SWATCH_W + SWATCH_GAP);
        int by = top + GRID_TOP + (index / cols) * (SWATCH_H + SWATCH_GAP);
        boolean hover = Ui.in(mx, my, bx, by, SWATCH_W, SWATCH_H);
        int rim = on ? Ui.TEXT : hover ? Ui.MUTED : Ui.mix(color, Ui.TEXT, 0.20f);
        // Keep swatches true to their colors even when the panel is transparent.
        Ui.box(g, bx, by, SWATCH_W, SWATCH_H, color, rim);
        if (on) Ui.surface(g, bx + SWATCH_W / 2 - 2, by + SWATCH_H / 2 - 2, 5, 5, Theme.onColor(color));
        s.region(bx, by, SWATCH_W, SWATCH_H, select);
        return hover;
    }

    private void drawCustomColor(GuiGraphicsExtractor g, int mx, int my, int top, int count,
                                 int shown, boolean on, Runnable openPicker) {
        Font font = s.font();
        int bw = customInline(count) ? Math.min(126, innerW() - count * (SWATCH_W + SWATCH_GAP)) : innerW();
        int bx = x + PAD + innerW() - bw, by = top + customY(count), bh = SWATCH_H;
        boolean hover = Ui.in(mx, my, bx, by, bw, bh);
        int rim = on ? Ui.ACCENT : hover ? Ui.TEXT : Ui.EDGE_LIGHT;
        Ui.controlBox(g, bx, by, bw, bh, on ? Ui.mix(Ui.FIELD, Ui.ACCENT, 0.10f) : hover ? Ui.TILE_HOVER : Ui.FIELD, rim);
        int sw = bh - 10;
        int sx = bx + 5, sy = by + 5;
        Ui.box(g, sx, sy, sw, sw, shown, on ? Ui.TEXT : Ui.EDGE_LIGHT);
        String text = on ? String.format("#%06X", shown & 0xFFFFFF) : "Custom color...";
        Ui.text(g, font, Ui.trim(font, text, bw - sw - 18), sx + sw + 6, by + (bh - 8) / 2, on ? Ui.TEXT : Ui.MUTED);
        s.region(bx, by, bw, bh, openPicker);
    }

    private void drawOpacity(GuiGraphicsExtractor g, int mx, int my, int top) {
        Font font = s.font();
        Ui.controlBox(g, x, top, cardW(), OPACITY_H, Ui.TILE, Ui.EDGE);
        int transparency = 100 - Theme.panelOpacity();
        Ui.text(g, font, "Panel transparency", x + PAD, top + 10, Ui.TEXT);
        Ui.right(g, font, transparency + "%", x + cardW() - PAD, top + 10,
                draggingOpacity ? Ui.ACCENT : Ui.MUTED);
        double value = transparency / 100.0;
        sliderX = x + PAD;
        sliderY = top + 26;
        sliderW = innerW();
        boolean hov = draggingOpacity || Ui.in(mx, my, sliderX, sliderY - 4, sliderW, 14);
        Ui.slider(g, sliderX, sliderY, sliderW, 8, value, hov);
    }

    private void drawMenu(GuiGraphicsExtractor g, int mx, int my, int top) {
        Font font = s.font();
        Ui.controlBox(g, x, top, cardW(), MENU_H, Ui.TILE, Ui.EDGE);
        sectionHeader(g, font, top, "Main menu", "Title screen");
        boolean customMenu = MenuSettings.customMenu();
        toggleRow(g, font, mx, my, top + 27, "Crit custom menu", customMenu, () -> MenuSettings.setCustomMenu(!customMenu));
        boolean panorama = MenuSettings.panorama();
        toggleRow(g, font, mx, my, top + 47, "Crit panorama", panorama, () -> MenuSettings.setPanorama(!panorama));
        Ui.right(g, font, panorama ? "On" : "Off: vanilla", x + cardW() - PAD, top + 49,
                panorama ? Ui.MUTED : Ui.DIM);
        boolean custom = MenuSettings.customBackground();
        toggleRow(g, font, mx, my, top + 67, "Custom background", custom, () -> MenuSettings.setCustomBackground(!custom));

        boolean visible = MenuSettings.dollVisible();
        toggleRow(g, font, mx, my, top + 87, "Show main menu doll", visible,
                () -> MenuSettings.setDollVisible(!visible));
        boolean auto = MenuSettings.dollAutoAnimations();
        toggleRow(g, font, mx, my, top + 107, "Automatic doll animations", auto,
                () -> MenuSettings.setDollAutoAnimations(!auto));

        int delay = MenuSettings.dollAnimationDelaySeconds();
        Ui.text(g, font, "Animation delay", x + PAD, top + 127, Ui.TEXT);
        Ui.right(g, font, delay + "s", x + cardW() - PAD, top + 127,
                draggingDollDelay ? Ui.ACCENT : Ui.MUTED);
        dollDelaySliderX = x + PAD;
        dollDelaySliderY = top + 143;
        dollDelaySliderW = innerW();
        boolean delayHover = draggingDollDelay || Ui.in(mx, my, dollDelaySliderX, dollDelaySliderY - 4,
                dollDelaySliderW, 14);
        Ui.slider(g, dollDelaySliderX, dollDelaySliderY, dollDelaySliderW, 8, (delay - 1) / 14.0, delayHover);

        int btnW = Math.min(innerW(), 112);
        s.button(g, x + PAD, top + 157, btnW, 18, "Choose image...", mx, my, !MenuBackground.busy(), false,
                () -> MenuBackground.browse(s.mc()));
        int statusX = x + PAD + btnW + 8;
        int statusW = x + cardW() - PAD - statusX;
        if (statusW >= 48) {
            Ui.text(g, font, Ui.trim(font, MenuBackground.status(), statusW), statusX, top + 162,
                    MenuBackground.error() ? Ui.ERR : Ui.MUTED);
        }
    }

    private void toggleRow(GuiGraphicsExtractor g, Font font, int mx, int my, int gy,
                           String label, boolean on, Runnable run) {
        int gx = x + PAD;
        s.toggle(g, gx, gy, on, mx, my, run);
        Ui.text(g, font, label, gx + 34, gy + 2, Ui.TEXT);
        s.region(gx + 26, gy, 8 + font.width(label), 12, run);
    }

    // ------------------------------------------------------------------ pickers

    private void openThemePicker() {
        Theme.Colorway prevCw = Theme.colorway();
        int prevAccent = Theme.accentIndex();
        int prevBase = Theme.customColorwayValue();
        int prevCustomAcc = Theme.customAccentValue();
        int start = prevBase != 0 ? prevBase : Ui.PANEL;
        Theme.previewCustomColorway(start);
        s.open(new ColorPickerScreen(s, "Custom theme color", start,
                Theme::previewCustomColorway,
                () -> Theme.commitCustomColorway(Theme.customColorwayValue()),
                () -> Theme.previewState(prevCw, prevAccent, prevBase, prevCustomAcc)));
    }

    private void openAccentPicker() {
        Theme.Colorway prevCw = Theme.colorway();
        int prevAccent = Theme.accentIndex();
        int prevBase = Theme.customColorwayValue();
        int prevCustomAcc = Theme.customAccentValue();
        int start = prevCustomAcc != 0 ? prevCustomAcc : Theme.ACCENTS[prevAccent];
        Theme.previewCustomAccent(start);
        s.open(new ColorPickerScreen(s, "Custom accent color", start,
                Theme::previewCustomAccent,
                () -> Theme.commitCustomAccent(Theme.accentColor()),
                () -> Theme.previewState(prevCw, prevAccent, prevBase, prevCustomAcc)));
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean click(MouseButtonEvent event) {
        if (event.button() != 0 || sliderW <= 0) return false;
        double mx = event.x(), my = event.y();
        if (my < scrollTop() || my >= scrollBottom()) return false;
        if (dollDelaySliderW > 0 && Ui.in(mx, my, dollDelaySliderX - 2, dollDelaySliderY - 4,
                dollDelaySliderW + 4, 14)) {
            draggingDollDelay = true;
            setDollDelayFromMouse(mx);
            return true;
        }
        if (!Ui.in(mx, my, sliderX - 2, sliderY - 4, sliderW + 4, 14)) return false;
        draggingOpacity = true;
        setOpacityFromMouse(mx);
        return true;
    }

    @Override
    public boolean drag(MouseButtonEvent event, double dx, double dy) {
        if (draggingDollDelay) {
            setDollDelayFromMouse(event.x());
            return true;
        }
        if (!draggingOpacity) return false;
        setOpacityFromMouse(event.x());
        return true;
    }

    @Override
    public boolean release(MouseButtonEvent event) {
        if (draggingDollDelay) {
            draggingDollDelay = false;
            return true;
        }
        if (!draggingOpacity) return false;
        draggingOpacity = false;
        saveOpacity();
        return true;
    }

    private void setOpacityFromMouse(double mx) {
        int usable = sliderW - 8;
        if (usable <= 0) return;
        double v = Math.clamp((mx - (sliderX + 4)) / usable, 0, 1);
        int opacity = 100 - (int) Math.round(v * 100);
        if (opacity == Theme.panelOpacity()) return;
        Theme.previewPanelOpacity(opacity);
        opacityDirty = true;
    }

    private void setDollDelayFromMouse(double mx) {
        int usable = dollDelaySliderW - 8;
        if (usable <= 0) return;
        double value = Math.clamp((mx - (dollDelaySliderX + 4)) / usable, 0, 1);
        int seconds = 1 + (int) Math.round(value * 14);
        if (seconds != MenuSettings.dollAnimationDelaySeconds()) {
            MenuSettings.setDollAnimationDelaySeconds(seconds);
        }
    }

    @Override
    public boolean scroll(double mx, double my, double dy) {
        if (!Ui.in(mx, my, x, scrollTop(), w, scrollBottom() - scrollTop())) return false;
        scroll = Math.clamp(scroll - dy * 28, 0, maxScroll());
        return true;
    }

    @Override
    public void filesDropped(List<Path> paths) {
        if (!paths.isEmpty()) MenuBackground.importImage(s.mc(), paths.getFirst());
    }

    @Override
    public void hidden() {
        draggingOpacity = false;
        draggingDollDelay = false;
        saveOpacity();
    }

    private void saveOpacity() {
        if (!opacityDirty) return;
        Theme.save();
        opacityDirty = false;
    }
}
