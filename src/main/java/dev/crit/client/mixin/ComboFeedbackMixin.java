package dev.crit.client.mixin;

import dev.crit.client.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ComboFeedbackMixin {
    // TAIL runs after vanilla's packet thread check and only on the client thread.
    @Inject(method = "handleDamageEvent", at = @At("TAIL"))
    private void critclient$comboDamage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        Modules.COMBO.onDamage(mc, packet);
        Modules.HIT_EFFECTS.onDamage(mc, packet);
    }

    @Inject(method = "handleAnimate", at = @At("TAIL"))
    private void critclient$comboCriticalFeedback(ClientboundAnimatePacket packet, CallbackInfo ci) {
        Modules.COMBO.onAnimation(Minecraft.getInstance(), packet);
    }
}
