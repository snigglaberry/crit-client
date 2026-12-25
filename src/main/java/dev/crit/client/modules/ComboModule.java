package dev.crit.client.modules;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;

public final class ComboModule extends Module {
    private final ComboState state = new ComboState();
    private ClientLevel level;
    private LocalPlayer player;

    public ComboModule() {
        super("combo", "Combo Counter", "Counts successful critical melee hits. The counter appears after three crits.", false);
    }

    public double cooldown() {
        return state.cooldown();
    }

    public void cooldown(double seconds) {
        state.cooldown(seconds);
        Modules.save();
    }

    public int count() {
        return state.count();
    }

    public double remainingSeconds() {
        return state.remainingSeconds();
    }

    @Override
    public void onEnable() {
        reset();
    }

    @Override
    public void onDisable() {
        reset();
    }

    public void reset() {
        state.reset();
        level = null;
        player = null;
    }

    @Override
    public void tick(Minecraft mc) {
        update(mc);
    }

    public void onDamage(Minecraft mc, ClientboundDamageEventPacket packet) {
        if (!update(mc)) return;
        boolean localMelee = packet.sourceCauseId() == mc.player.getId()
                && packet.sourceDirectId() == mc.player.getId()
                && packet.getSource(mc.level).is(DamageTypes.PLAYER_ATTACK)
                && mc.level.getEntity(packet.entityId()) instanceof LivingEntity
                && packet.entityId() != mc.player.getId();
        state.damage(packet.entityId(), localMelee);
    }

    public void onAnimation(Minecraft mc, ClientboundAnimatePacket packet) {
        if (!update(mc)) return;
        // ServerPlayer.crit sends CRITICAL_HIT after successful damage, for both players and mobs.
        if (packet.getAction() == ClientboundAnimatePacket.CRITICAL_HIT) state.criticalFeedback(packet.getId());
        else if (packet.getAction() == ClientboundAnimatePacket.MAGIC_CRITICAL_HIT) state.discardDamage(packet.getId());
    }

    public void render(GuiGraphicsExtractor g, Minecraft mc) {
        update(mc);
        int count = state.displayedCount();
        float scale = state.scale();
        if (count == 0 || scale <= 0f || mc.font == null) return;
        String number = Integer.toString(count);
        float centerX = g.guiWidth() / 2f + Math.min(48f, g.guiWidth() * 0.15f);
        float centerY = g.guiHeight() / 2f - 18f;
        float textWidth = (mc.font.width(number) + 2f) * scale;
        float textHeight = (mc.font.lineHeight + 2f) * scale;
        centerX = Math.clamp(centerX, textWidth / 2f, Math.max(textWidth / 2f, g.guiWidth() - textWidth / 2f));
        centerY = Math.clamp(centerY, textHeight / 2f, Math.max(textHeight / 2f, g.guiHeight() - textHeight / 2f));
        int x = -mc.font.width(number) / 2;
        int y = -mc.font.lineHeight / 2;
        g.pose().pushMatrix();
        try {
            g.pose().translate(centerX, centerY);
            g.pose().scale(scale, scale);
            // An opaque outline keeps the number legible over light and dark world geometry.
            g.text(mc.font, number, x - 1, y, 0xFF000000, false);
            g.text(mc.font, number, x + 1, y, 0xFF000000, false);
            g.text(mc.font, number, x, y - 1, 0xFF000000, false);
            g.text(mc.font, number, x, y + 1, 0xFF000000, false);
            g.text(mc.font, number, x, y, ComboState.color(count), false);
        } finally {
            g.pose().popMatrix();
        }
    }

    private boolean update(Minecraft mc) {
        if (!enabled() || mc.level == null || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()) {
            reset();
            return false;
        }
        if (mc.level != level || mc.player != player) {
            reset();
            level = mc.level;
            player = mc.player;
        }
        state.advance(System.nanoTime(), mc.isPaused());
        return !mc.isPaused();
    }

    @Override
    void read(JsonObject o) {
        super.read(o);
        if (o != null && o.has("cooldown")) state.cooldown(o.get("cooldown").getAsDouble());
        reset();
    }

    @Override
    JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("cooldown", cooldown());
        return o;
    }
}
