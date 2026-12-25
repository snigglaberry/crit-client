package dev.crit.client.modules;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/** Keeps third-person camera angles separate from the player's aim and movement. */
public final class FreeLookModule extends Module {
    private LocalPlayer player;
    private ClientLevel level;
    private float yaw, pitch;

    public FreeLookModule() {
        super("free_look", "Free Look", "Look around in third person without turning your character.", false);
    }

    private void reset() {
        player = null;
        level = null;
    }

    /** Also refreshes the camera origin after changing world, player or perspective. */
    public boolean active() {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled() || mc.player == null || mc.level == null
                || mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != mc.player
                || !mc.player.isAlive() || mc.player.isSleeping()) {
            reset();
            return false;
        }
        if (player != mc.player || level != mc.level) {
            player = mc.player;
            level = mc.level;
            yaw = player.getYRot();
            pitch = player.getXRot();
        }
        return true;
    }

    /** Receives vanilla's sensitivity-adjusted, smoothed and inverted mouse movement. */
    public boolean turn(double dx, double dy) {
        if (!active()) return false;
        if (Double.isFinite(dx) && Double.isFinite(dy)) {
            yaw = Mth.wrapDegrees(yaw + (float) (dx * 0.15));
            pitch = Mth.clamp(pitch + (float) (dy * 0.15), -90f, 90f);
        }
        return true;
    }

    public float yaw() { return yaw; }
    public float pitch() { return pitch; }

    @Override
    public void tick(Minecraft mc) { active(); }

    @Override
    public void onDisable() { reset(); }
}
