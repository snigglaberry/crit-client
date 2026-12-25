package dev.crit.client.modules;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;

public final class HitEffectsModule extends ParticleEffectsModule {
    public static final int MAX_DURATION_TICKS = 10;

    public HitEffectsModule() {
        super("hit_effects", "Hit Effects", "Particles when you land a hit.",
                12, 5, MAX_DURATION_TICKS, true);
    }

    public void onDamage(Minecraft mc, ClientboundDamageEventPacket packet) {
        if (!enabled() || mc.level == null || mc.player == null || mc.isPaused()
                || mc.player.isSpectator() || !mc.player.isAlive()) return;
        int self = mc.player.getId();
        if (packet.sourceCauseId() != self || packet.entityId() == self) return;
        boolean melee = packet.sourceDirectId() == self && packet.sourceType().is(DamageTypeTags.IS_PLAYER_ATTACK);
        if (!melee && !packet.sourceType().is(DamageTypeTags.IS_PROJECTILE)) return;
        if (!(mc.level.getEntity(packet.entityId()) instanceof LivingEntity target) || target.isRemoved()) return;
        updateLevel(mc);
        // The burst is too brief for sparks to travel out of the middle of a large mob.
        var box = target.getBoundingBox();
        var center = box.getCenter();
        start(box.inflate(0.12).clip(mc.player.getEyePosition(), center).orElse(center));
    }
}
