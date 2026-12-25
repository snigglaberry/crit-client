package dev.crit.client.mixin;

import dev.crit.client.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.debug.EntityHitboxDebugRenderer;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EntityHitboxDebugRenderer.class)
public abstract class EntityHitboxDebugRendererMixin {
    @Redirect(method = "emitGizmos", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;entitiesForRendering()Ljava/lang/Iterable;"))
    private Iterable<? extends Entity> critclient$playersOnly(ClientLevel level) {
        if (Modules.HITBOX.enabled()) {
            return level.players();
        }
        return level.entitiesForRendering();
    }

    @Redirect(method = "showHitboxes", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/gizmos/GizmoStyle;stroke(I)Lnet/minecraft/gizmos/GizmoStyle;", ordinal = 0))
    private GizmoStyle critclient$targetColor(int color, Entity entity, float partialTick, boolean serverSide) {
        if (entity instanceof Player && Modules.HITBOX.enabled() && Modules.HITBOX.highlightTarget()
                && Minecraft.getInstance().hitResult instanceof EntityHitResult hit
                && hit.getEntity() == entity) {
            return GizmoStyle.stroke(0xFFFF0000);
        }
        return GizmoStyle.stroke(color);
    }
}
