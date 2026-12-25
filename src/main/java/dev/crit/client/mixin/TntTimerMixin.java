package dev.crit.client.mixin;

import dev.crit.client.modules.Modules;
import dev.crit.client.modules.TntTimerModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Uses Minecraft's billboard name tags, so the timer follows moving TNT and faces the camera. */
@Mixin(EntityRenderer.class)
public abstract class TntTimerMixin {
    @Inject(method = "extractNameTags(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FDD)V", at = @At("TAIL"))
    private void critclient$tntTimer(Entity entity, EntityRenderState state, float partialTicks,
                                     double nameTagDistance, double belowNameDistance, CallbackInfo ci) {
        if (!Modules.TNT_TIMER.enabled() || !(entity instanceof PrimedTnt tnt)
                || Minecraft.getInstance().gui.hud.isHidden() || state.distanceToCameraSq > 64 * 64) return;
        state.nameTag = TntTimerModule.label(tnt.getFuse() - partialTicks);
        state.nameTagAttachment = new Vec3(0, entity.getBbHeight() + 0.35, 0);
    }
}
