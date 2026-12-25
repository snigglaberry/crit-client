package dev.crit.client.mixin;

import dev.crit.client.modules.KillEffectsModule;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class KillEffectsDeathMixin {
    @Inject(method = "handleEntityEvent", at = @At("TAIL"))
    private void critclient$playerDeath(byte event, CallbackInfo ci) {
        if (event == EntityEvent.DEATH && (Object) this instanceof Player player) {
            KillEffectsModule.onPlayerDeath(player);
        }
    }
}
