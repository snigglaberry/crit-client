package dev.crit.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import dev.crit.client.ui.UiFonts;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** World text uses the atlas's sampler; GUI text has its own GlyphRenderState hook. */
@Mixin(AbstractTexture.class)
public abstract class FontTextureMixin {
    @Shadow protected GpuTexture texture;

    @Inject(method = "getSampler", at = @At("HEAD"), cancellable = true)
    private void critclient$smoothWorldText(CallbackInfoReturnable<GpuSampler> cir) {
        if (UiFonts.isInterAtlas(texture)) {
            cir.setReturnValue(RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        }
    }
}
