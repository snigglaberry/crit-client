package dev.crit.client.mixin;

import dev.crit.client.modules.Modules;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Applies free-look angles before vanilla camera collision and Zoom to the field of view. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Redirect(method = "alignWithEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
    private float critclient$freeLookYaw(Entity entity, float partialTicks) {
        return Modules.FREE_LOOK.active() ? Modules.FREE_LOOK.yaw() : entity.getViewYRot(partialTicks);
    }

    @Redirect(method = "alignWithEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
    private float critclient$freeLookPitch(Entity entity, float partialTicks) {
        return Modules.FREE_LOOK.active() ? Modules.FREE_LOOK.pitch() : entity.getViewXRot(partialTicks);
    }

    @Inject(method = "update", at = @At("HEAD"))
    private void critclient$zoomAdvance(DeltaTracker delta, CallbackInfo ci) {
        Modules.ZOOM.advance(delta.getRealtimeDeltaTicks() / 20.0);
    }

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void critclient$zoomFov(float partialTicks, CallbackInfoReturnable<Float> cir) {
        float f = Modules.ZOOM.factor();
        if (f != 1.0f) cir.setReturnValue(cir.getReturnValueF() * f);
    }
}
