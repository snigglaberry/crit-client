package dev.crit.client.modules;

import java.util.HashMap;
import java.util.Map;

/** Pure combo timing and attribution; callers feed events in vanilla packet order. */
public final class ComboState {
    public static final double MIN_COOLDOWN = 1.0;
    public static final double MAX_COOLDOWN = 10.0;
    public static final double DEFAULT_COOLDOWN = 3.0;
    public static final long SHRINK_NANOS = 300_000_000L;
    private static final long DAMAGE_WINDOW_NANOS = 1_000_000_000L;
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private final Map<Integer, Long> meleeDamage = new HashMap<>();
    private double cooldown = DEFAULT_COOLDOWN;
    private long activeNanos;
    private long previousNanos;
    private long lastHitNanos;
    private long hitCooldownNanos;
    private boolean clockStarted;
    private boolean previouslyPaused;
    private int count;
    private int displayedCount;

    public double cooldown() {
        return cooldown;
    }

    public void cooldown(double seconds) {
        cooldown = Double.isFinite(seconds)
                ? Math.clamp(seconds, MIN_COOLDOWN, MAX_COOLDOWN) : DEFAULT_COOLDOWN;
    }

    public void advance(long nowNanos, boolean paused) {
        if (clockStarted && !paused && !previouslyPaused) {
            activeNanos += Math.max(0L, nowNanos - previousNanos);
        }
        previousNanos = nowNanos;
        previouslyPaused = paused;
        clockStarted = true;
        if (paused) meleeDamage.clear();
        meleeDamage.values().removeIf(time -> activeNanos - time > DAMAGE_WINDOW_NANOS);
        if (displayedCount == 0) return;
        long age = activeNanos - lastHitNanos;
        if (age >= hitCooldownNanos) count = 0;
        if (age >= hitCooldownNanos + SHRINK_NANOS) displayedCount = 0;
    }

    public void damage(int targetId, boolean localMelee) {
        // A later hit by somebody else must invalidate attribution for the same target.
        meleeDamage.remove(targetId);
        if (!previouslyPaused && localMelee) {
            meleeDamage.put(targetId, activeNanos);
            if (count > 0) refreshCooldown();
        }
    }

    public boolean criticalFeedback(int targetId) {
        Long damageTime = meleeDamage.remove(targetId);
        if (previouslyPaused || damageTime == null || activeNanos - damageTime > DAMAGE_WINDOW_NANOS) return false;
        count = count == Integer.MAX_VALUE ? count : count + 1;
        displayedCount = count;
        refreshCooldown();
        return true;
    }

    private void refreshCooldown() {
        lastHitNanos = activeNanos;
        hitCooldownNanos = Math.round(cooldown * NANOS_PER_SECOND);
    }

    public void discardDamage(int targetId) {
        meleeDamage.remove(targetId);
    }

    public int count() {
        return count;
    }

    public int displayedCount() {
        return displayedCount >= 3 ? displayedCount : 0;
    }

    public double remainingSeconds() {
        return count == 0 ? 0.0 : Math.max(0L, hitCooldownNanos - (activeNanos - lastHitNanos)) / 1_000_000_000.0;
    }

    public float scale() {
        if (displayedCount() == 0) return 0f;
        long age = activeNanos - lastHitNanos;
        if (age < hitCooldownNanos) return 2f + 2f * (1f - (float) age / hitCooldownNanos);
        float progress = Math.clamp((float) (age - hitCooldownNanos) / SHRINK_NANOS, 0f, 1f);
        float smooth = progress * progress * (3f - 2f * progress);
        return 2f * (1f - smooth);
    }

    public static int color(int count) {
        return switch (count) {
            case 3 -> 0xFFFFFF00;
            case 4 -> 0xFFFFA500;
            case 5 -> 0xFFFF4040;
            case 6 -> 0xFF40E040;
            case 7 -> 0xFF5599FF;
            default -> 0xFFC060FF;
        };
    }

    public void reset() {
        meleeDamage.clear();
        activeNanos = 0L;
        previousNanos = 0L;
        lastHitNanos = 0L;
        hitCooldownNanos = 0L;
        clockStarted = false;
        previouslyPaused = false;
        count = 0;
        displayedCount = 0;
    }
}
