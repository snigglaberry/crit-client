package dev.crit.client.ui;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.util.ARGB;

/** Paints marked menu buttons while keeping native input, focus and tooltips. */
public final class ButtonTheme {
    private enum Paint { CRIT, ICON, HIDDEN }
    private static final Map<AbstractButton, Paint> CUSTOM = new WeakHashMap<>();
    private static final Map<AbstractButton, Float> TEXT_SCALE = new WeakHashMap<>();

    public static void style(AbstractButton button) {
        style(button, 1f);
    }

    public static void style(AbstractButton button, float textScale) {
        if ((button instanceof Button || button instanceof CycleButton<?>)
                && !(button instanceof PlainTextButton) && !(button instanceof SpriteIconButton)) {
            Paint existing = CUSTOM.putIfAbsent(button, Paint.CRIT);
            if (existing == null || existing == Paint.CRIT) {
                if (textScale == 1f) TEXT_SCALE.remove(button);
                else TEXT_SCALE.put(button, textScale);
            }
        }
    }

    public static void hide(AbstractButton button) { CUSTOM.put(button, Paint.HIDDEN); }

    public static void styleIcon(AbstractButton button) { CUSTOM.put(button, Paint.ICON); }

    public static boolean drawIconBackground(GuiGraphicsExtractor g, AbstractButton button) {
        if (CUSTOM.get(button) != Paint.ICON) return false;
        background(g, button);
        return true;
    }

    public static boolean draw(GuiGraphicsExtractor g, AbstractButton button) {
        Paint paint = CUSTOM.get(button);
        if (paint == null || paint == Paint.ICON) return false;
        float alpha = button.getAlpha();
        if (paint == Paint.HIDDEN || alpha <= 0.02f) return true;

        background(g, button);
        int x = button.getX(), y = button.getY(), w = button.getWidth(), h = button.getHeight();
        Font font = Ui.font(Minecraft.getInstance().font);
        float textScale = TEXT_SCALE.getOrDefault(button, 1f);
        String text = Ui.trim(font, button.getMessage().getString(), Math.round((w - 16) / textScale));
        int color = ARGB.multiplyAlpha(button.active ? Ui.TEXT : Ui.MUTED, alpha);
        if (textScale == 1f) {
            Ui.center(g, font, text, x + w / 2, y + (h - 8) / 2, color);
        } else {
            float tx = x + w / 2f - font.width(text) * textScale / 2f;
            float ty = y + h / 2f - 4f * textScale;
            g.pose().pushMatrix().translate(tx, ty).scale(textScale, textScale);
            g.text(font, text, 0, 0, color, false);
            g.pose().popMatrix();
        }
        return true;
    }

    private static void background(GuiGraphicsExtractor g, AbstractButton button) {
        float alpha = button.getAlpha();
        int x = button.getX(), y = button.getY(), w = button.getWidth(), h = button.getHeight();
        boolean active = button.active, hover = active && button.isHoveredOrFocused();
        int fill = !active ? Ui.FIELD : hover ? Ui.TILE_HOVER : Ui.TILE;
        int edge = !active ? Ui.EDGE : hover ? Ui.ACCENT : Ui.EDGE_LIGHT;
        Ui.box(g, x, y, w, h, ARGB.multiplyAlpha(fill, alpha), ARGB.multiplyAlpha(edge, alpha));
    }

    private ButtonTheme() {}
}
