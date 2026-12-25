package dev.crit.client.mixin;

import dev.crit.client.ui.ChatStyle;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = {"net.minecraft.client.gui.components.ChatComponent$DrawingFocusedGraphicsAccess",
        "net.minecraft.client.gui.components.ChatComponent$DrawingBackgroundGraphicsAccess"}, remap = false)
public abstract class ChatGraphicsMixin {
    @Shadow(remap = false) @Final private GuiGraphicsExtractor graphics;

    @Inject(method = "fill", at = @At("HEAD"), cancellable = true, remap = false)
    private void critclient$rounded(int x1, int y1, int x2, int y2, int color, CallbackInfo ci) {
        if (ChatStyle.historyBackground(graphics, x1, y1, x2, y2, color)) ci.cancel();
    }
}
