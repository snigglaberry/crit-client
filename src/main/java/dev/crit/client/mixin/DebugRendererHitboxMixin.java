package dev.crit.client.mixin;

import dev.crit.client.modules.Modules;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugRenderer.class)
public abstract class DebugRendererHitboxMixin {
    @Inject(method = "emitGizmos", at = @At("TAIL"))
    private void critclient$playerHitboxes(Frustum frustum, double cameraX, double cameraY, double cameraZ,
                                         float partialTick, CallbackInfo ci) {
        Modules.HITBOX.emitGizmos(frustum, cameraX, cameraY, cameraZ, partialTick);
    }
}
