package dev.crit.client.mixin;

import dev.crit.client.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class ComboLifecycleMixin {
    @Inject(method = "setLevel", at = @At("HEAD"))
    private void critclient$comboWorld(ClientLevel level, CallbackInfo ci) {
        Modules.COMBO.reset();
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("HEAD"))
    private void critclient$comboDisconnect(Screen screen, boolean transferring, boolean save, CallbackInfo ci) {
        Modules.COMBO.reset();
    }

    @Inject(method = "clearClientLevel", at = @At("HEAD"))
    private void critclient$comboClearLevel(Screen screen, CallbackInfo ci) {
        Modules.COMBO.reset();
    }
}
