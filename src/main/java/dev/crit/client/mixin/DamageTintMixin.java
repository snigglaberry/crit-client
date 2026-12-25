package dev.crit.client.mixin;

import com.mojang.blaze3d.textures.GpuTextureView;
import dev.crit.client.modules.Modules;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OverlayTexture.class)
public abstract class DamageTintMixin {
    @Shadow @Final private DynamicTexture texture;
    @Unique private int critclient$lastColor = 0xB2FF0000;

    @Inject(method = "getTextureView", at = @At("HEAD"))
    private void critclient$damageColor(CallbackInfoReturnable<GpuTextureView> cir) {
        // Preserve vanilla's alpha, flash timing, and the separate white-overlay rows.
        int color = Modules.DAMAGE_TINT.enabled() ? 0xB2000000 | Modules.DAMAGE_TINT.color() : 0xB2FF0000;
        if (color == critclient$lastColor || texture.getPixels() == null) return;
        for (int y = 0; y < 8; y++) for (int x = 0; x < 16; x++) texture.getPixels().setPixel(x, y, color);
        texture.upload();
        critclient$lastColor = color;
    }
}
