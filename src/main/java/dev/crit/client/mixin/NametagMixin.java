package dev.crit.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.crit.client.modules.Modules;
import dev.crit.client.ui.NametagRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.EntityTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class NametagMixin {
    @Inject(method = "extractNameTags(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FDD)V", at = @At("TAIL"))
    private void critclient$ownNametag(Entity entity, EntityRenderState state, float partialTicks,
                                      double nameTagDistance, double belowNameDistance, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (entity != mc.player || !Modules.THIRD_PERSON_NAMETAG.enabled()) return;
        if (mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != entity
                || mc.gui.hud.isHidden() || entity.isInvisible() || entity.isSpectator()
                || state.distanceToCameraSq >= nameTagDistance * nameTagDistance) {
            state.nameTag = null;
            return;
        }
        state.nameTag = entity.getDisplayName();
        state.nameTagAttachment = entity.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, entity.getYRot(partialTicks));
    }

    @Inject(method = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;I)V",
            at = @At("HEAD"), cancellable = true)
    private void critclient$customNametag(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                         CameraRenderState camera, int offset, CallbackInfo ci) {
        if (!Modules.CUSTOM_NAMETAG.enabled() || state.entityType != EntityTypes.PLAYER) return;
        NametagRenderer.submit(state, pose, collector, camera, offset);
        ci.cancel();
    }
}
