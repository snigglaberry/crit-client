package dev.crit.client.mixin;

import dev.crit.client.fx.GlintColors;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TextureManager.class)
public abstract class GlintTextureMixin {
    @Inject(method = "getTexture", at = @At("RETURN"), cancellable = true)
    private void critclient$glint(Identifier id, CallbackInfoReturnable<AbstractTexture> cir) {
        if (GlintColors.isGlint(id)) cir.setReturnValue(GlintColors.texture(id, cir.getReturnValue()));
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void critclient$closeGlint(CallbackInfo ci) { GlintColors.close(); }
}
