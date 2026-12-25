package dev.crit.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Reuses the player's flight rotations and scaling for the wing-tip attachment points. */
@Mixin(LivingEntityRenderer.class)
public interface LivingEntityRendererAccessor {
    @Invoker("setupRotations")
    void critclient$setupRotations(LivingEntityRenderState state, PoseStack pose, float bodyRot, float scale);

    @Invoker("scale")
    void critclient$scale(LivingEntityRenderState state, PoseStack pose);
}
