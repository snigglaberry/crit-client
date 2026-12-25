package dev.crit.client.modules;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;

public final class KillEffectsModule extends ParticleEffectsModule {
    public static final int MAX_DURATION_TICKS = 100;
    private final Map<Player, DeathState> players = new IdentityHashMap<>();

    public KillEffectsModule() {
        super("kill_effects", "Kill Effects", "Show fireworks or particles where a player dies.",
                32, 40, MAX_DURATION_TICKS, false);
    }

    @Override
    protected void levelChanged(ClientLevel level) {
        players.clear();
        if (level != null) {
            for (Player player : level.players()) players.put(player, new DeathState(dying(player)));
        }
    }

    private static boolean dying(Player player) {
        return player.isDeadOrDying() || player.deathTime > 0;
    }

    /** The death status packet also covers remote players whose health was not synchronized. */
    public static void onPlayerDeath(Player player) {
        KillEffectsModule effects = Modules.KILL_EFFECTS;
        if (!effects.enabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || player.level() != mc.level) return;
        effects.updateLevel(mc);
        DeathState state = effects.players.get(player);
        if (state == null && !dying(player)) {
            state = new DeathState(false);
            effects.players.put(player, state);
        }
        if (state == null || state.fired || player.isRemoved()) return;
        effects.start(player, state);
    }

    private void start(Player player, DeathState state) {
        state.fired = true;
        start(player.position().add(0, 0.8, 0));
    }

    @Override
    protected void collectEffects(ClientLevel level) {
        players.keySet().removeIf(player -> player.isRemoved() || !level.players().contains(player));
        for (Player player : level.players()) {
            boolean dead = dying(player);
            DeathState state = players.get(player);
            if (state == null) {
                players.put(player, new DeathState(dead));
            } else if (dead) {
                state.sawDead = true;
                if (!state.fired) start(player, state);
            } else if (state.sawDead) {
                state.sawDead = false;
                state.fired = false;
            }
        }
    }

    private static final class DeathState {
        boolean fired;
        boolean sawDead;

        DeathState(boolean dead) { fired = dead; sawDead = dead; }
    }
}
