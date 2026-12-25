package dev.crit.client.mixin;

import dev.crit.client.modules.DeathCordsModule.DeathLocation;
import dev.crit.client.modules.Modules;
import dev.crit.client.ui.ButtonTheme;
import dev.crit.client.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DeathScreen.class)
public abstract class DeathScreenMixin extends Screen {
    @Unique private DeathLocation critclient$death;
    @Unique private Button critclient$copy;
    @Unique private int critclient$rowX, critclient$rowY, critclient$textWidth;
    @Unique private long critclient$copiedUntil;

    protected DeathScreenMixin(Component title) { super(title); }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void critclient$captureDeath(Component cause, boolean hardcore, LocalPlayer player, CallbackInfo ci) {
        critclient$death = Modules.DEATH_CORDS.recordDeath(player);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void critclient$coordinates(CallbackInfo ci) {
        critclient$copy = null;
        if (critclient$death == null || !Modules.DEATH_CORDS.enabled()) return;
        int bottom = children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .mapToInt(Button::getBottom).max().orElse(height / 4 + 116);
        int rowWidth = Math.min(width - 16, Math.max(font.width(critclient$death.coordinates()) + 76,
                font.width("Death Cords · " + critclient$death.dimensionName()) + 12));
        critclient$rowX = (width - rowWidth) / 2;
        critclient$rowY = bottom + 8;
        critclient$textWidth = rowWidth - 62;
        critclient$copy = Button.builder(Component.literal("Copy"), button -> {
            minecraft.keyboardHandler.setClipboard(critclient$death.clipboardText());
            critclient$copiedUntil = System.currentTimeMillis() + 1500;
            button.setMessage(Component.literal("Copied!"));
        }).bounds(critclient$rowX + rowWidth - 56, critclient$rowY, 56, 20).build();
        critclient$copy.setTooltip(Tooltip.create(Component.literal(critclient$death.coordinates() + " (" + critclient$death.dimensionName() + ")")));
        ButtonTheme.style(critclient$copy);
        addRenderableWidget(critclient$copy);
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void critclient$updateCopy(GuiGraphicsExtractor g, int mx, int my, float delta, CallbackInfo ci) {
        if (critclient$copy == null) return;
        critclient$copy.visible = Modules.DEATH_CORDS.enabled();
        critclient$copy.setMessage(Component.literal(System.currentTimeMillis() < critclient$copiedUntil ? "Copied!" : "Copy"));
        if (critclient$copy.visible) Ui.panel(g, critclient$rowX - 6, critclient$rowY - 4,
                critclient$textWidth + 74, 42, Ui.PANEL, Ui.PANEL, Ui.EDGE_LIGHT);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void critclient$drawCoordinates(GuiGraphicsExtractor g, int mx, int my, float delta, CallbackInfo ci) {
        if (critclient$copy == null || !critclient$copy.visible) return;
        g.text(font, font.plainSubstrByWidth(critclient$death.coordinates(), critclient$textWidth),
                critclient$rowX, critclient$rowY + 6, Ui.TEXT, false);
        String dimension = "Death Cords · " + critclient$death.dimensionName();
        dimension = font.plainSubstrByWidth(dimension, critclient$textWidth + 62);
        g.text(font, dimension, (width - font.width(dimension)) / 2, critclient$rowY + 24, Ui.MUTED, false);
    }
}
