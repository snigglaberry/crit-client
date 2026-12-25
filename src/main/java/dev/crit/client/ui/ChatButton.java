package dev.crit.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A keyboard-accessible text action with chat's own translucent treatment. */
public final class ChatButton extends AbstractWidget {
    private final Runnable action;

    public ChatButton(int x, int y, int width, int height, String label, Runnable action) {
        super(x, y, width, height, Component.literal(label));
        this.action = action;
    }

    @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        ChatStyle.control(g, Minecraft.getInstance().font, getMessage().getString(), getX(), getY(), getWidth(), getHeight(), isHoveredOrFocused());
    }

    @Override public void onClick(MouseButtonEvent event, boolean doubleClick) { action.run(); }

    @Override public boolean keyPressed(KeyEvent event) {
        if (active && visible && event.isConfirmation()) { action.run(); return true; }
        return false;
    }

    @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
