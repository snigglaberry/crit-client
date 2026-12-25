package dev.crit.client.ui;

import net.minecraft.client.multiplayer.chat.GuiMessage;

/** A complete message and the screen-space bounds of its hover action. */
public record ChatCopyTarget(GuiMessage message, float x, float y, float width, float height, float scale) {
    public boolean contains(double mx, double my) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }
}
