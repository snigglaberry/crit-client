package dev.crit.client.mixin;

import dev.crit.client.keys.ScrollState;
import dev.crit.client.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tracks the wheel overlay and reserves gameplay scrolling for an active zoom. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Redirect(method = "turnPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void critclient$freeLook(LocalPlayer player, double dx, double dy) {
        if (!Modules.FREE_LOOK.turn(dx, dy)) player.turn(dx, dy);
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void critclient$onScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        if (window != Minecraft.getInstance().getWindow().handle()) return;
        ScrollState.onScroll(yOffset);
        if (Modules.ZOOM.scroll(yOffset)) ci.cancel();
    }
}
