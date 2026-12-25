package dev.crit.client.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.crit.client.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
public abstract class LowFireMixin {
    // Each flame gets a fresh copy of the view matrix. Leave the other screen effects untouched.
    @Inject(method = "buildFireQuad", at = @At("HEAD"), cancellable = true)
    private static void critclient$lowerFire(TextureAtlasSprite sprite, VertexConsumer vertices, Matrix4f pose, CallbackInfo ci) {
        var camera = Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
        if (!Modules.LOW_FIRE.applyHeight(pose, camera.hudFov)) ci.cancel();
    }
}
