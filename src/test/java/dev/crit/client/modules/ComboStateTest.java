package dev.crit.client.modules;

public final class ComboStateTest {
    private static final long SECOND = 1_000_000_000L;

    public static void main(String[] args) {
        thresholdAndAttribution();
        cooldownAndShrink();
        pauseAndReset();
        settingsAndPalette();
        System.out.println("ComboStateTest: all checks passed");
    }

    private static void thresholdAndAttribution() {
        ComboState state = new ComboState();
        state.advance(0L, false);
        check(!state.criticalFeedback(1), "Misses and unattributed crit particles must not count");
        state.damage(1, true);
        check(state.count() == 0, "Ordinary successful melee damage alone must not count");
        state.damage(1, false);
        check(!state.criticalFeedback(1), "Other players and ranged damage must replace local attribution");
        state.damage(1, true);
        check(!state.criticalFeedback(2), "A crit on another target must not count");
        state.discardDamage(1);
        check(!state.criticalFeedback(1), "Magic-only feedback must discard old damage");
        crit(state);
        check(state.count() == 1 && state.displayedCount() == 0, "First crit stays hidden");
        check(!state.criticalFeedback(1), "Duplicate crit feedback must not count twice");
        crit(state);
        check(state.count() == 2 && state.displayedCount() == 0, "Second crit stays hidden");
        crit(state);
        check(state.count() == 3 && state.displayedCount() == 3, "Third crit must display 3");
        crit(state);
        check(state.count() == 4 && state.displayedCount() == 4, "Further crits increment normally");
        state.damage(1, true);
        state.advance(SECOND + 1L, false);
        check(!state.criticalFeedback(1), "Stale ordinary damage must not be reused");
    }

    private static void cooldownAndShrink() {
        ComboState state = threeCrits();
        near(state.scale(), 4.0, "A fresh combo starts large");
        state.advance(2 * SECOND, false);
        near(state.remainingSeconds(), 1.0, "Cooldown uses elapsed time");
        check(state.scale() < 4f && state.scale() > 2f, "Number gradually shrinks during cooldown");
        crit(state);
        near(state.remainingSeconds(), 3.0, "Every qualifying crit refreshes the full cooldown");
        state.advance(4 * SECOND, false);
        state.damage(1, true);
        check(state.count() == 4, "Ordinary successful melee hits must not increment the combo");
        near(state.remainingSeconds(), 3.0, "Ordinary successful melee hits must refresh an active combo");
        state.advance(6 * SECOND, false);
        state.damage(1, false);
        check(!state.criticalFeedback(2), "Unattributed critical feedback must not qualify");
        near(state.remainingSeconds(), 1.0, "Misses and non-local damage must not refresh cooldown");
        state.advance(7 * SECOND, false);
        check(state.count() == 0 && state.displayedCount() == 4, "Expiry resets the combo while preserving the exit number");
        near(state.scale(), 2.0, "Expiry begins without a scale jump");
        state.advance(7 * SECOND + ComboState.SHRINK_NANOS / 2, false);
        near(state.scale(), 1.0, "Exit animation shrinks smoothly through its midpoint");
        state.advance(7 * SECOND + ComboState.SHRINK_NANOS, false);
        check(state.scale() == 0f && state.displayedCount() == 0, "Exit completes after 300 ms");
        crit(state);
        check(state.count() == 1 && state.displayedCount() == 0, "A hit after expiry starts a new hidden combo");

        state = threeCrits();
        state.advance(3 * SECOND, false);
        state.damage(1, true);
        check(state.count() == 0, "Ordinary hits must not revive an expired combo");
        crit(state);
        check(state.count() == 1 && state.displayedCount() == 0, "A hit exactly at the deadline must start a new combo");
    }

    private static void pauseAndReset() {
        ComboState state = threeCrits();
        state.advance(SECOND, false);
        double remaining = state.remainingSeconds();
        float scale = state.scale();
        state.advance(SECOND, true);
        state.advance(100 * SECOND, true);
        state.damage(1, true);
        check(!state.criticalFeedback(1), "Paused feedback must not count");
        near(state.remainingSeconds(), remaining, "Pause freezes the timer");
        near(state.scale(), scale, "Pause freezes the animation");
        state.advance(101 * SECOND, false);
        near(state.remainingSeconds(), remaining, "Resuming must not charge time spent paused");
        state.advance(102 * SECOND, false);
        near(state.remainingSeconds(), remaining - 1.0, "Timer resumes normally");
        state.advance(103 * SECOND, false);
        state.advance(103 * SECOND, true);
        state.advance(200 * SECOND, true);
        near(state.scale(), 2.0, "Pause also freezes the expiry shrink");
        state.reset();
        check(state.count() == 0 && state.displayedCount() == 0 && state.scale() == 0f,
                "World, disconnect, death and disable reset all runtime state");
        check(!state.criticalFeedback(1), "Reset must clear pending attribution");
    }

    private static void settingsAndPalette() {
        ComboState state = new ComboState();
        near(state.cooldown(), 3.0, "Default cooldown is three seconds");
        state.cooldown(-1);
        near(state.cooldown(), 1.0, "Cooldown clamps at one second");
        state.cooldown(11);
        near(state.cooldown(), 10.0, "Cooldown clamps at ten seconds");
        state.cooldown(Double.NaN);
        near(state.cooldown(), 3.0, "Invalid settings recover to the default");
        state.cooldown(1.5);
        state.advance(0L, false);
        crit(state);
        state.advance(SECOND, false);
        near(state.remainingSeconds(), 0.5, "Fractional cooldowns are supported");
        state.reset();
        near(state.cooldown(), 1.5, "Runtime reset preserves the configured cooldown");
        int[] palette = {0xFFFFFF00, 0xFFFFA500, 0xFFFF4040, 0xFF40E040, 0xFF5599FF, 0xFFC060FF};
        for (int i = 0; i < palette.length; i++) check(ComboState.color(i + 3) == palette[i], "Palette entry " + (i + 3));
        check(ComboState.color(9) == palette[5] && ComboState.color(1000) == palette[5]
                && ComboState.color(Integer.MAX_VALUE) == palette[5], "Palette overflow must stay purple");
    }

    private static ComboState threeCrits() {
        ComboState state = new ComboState();
        state.advance(0L, false);
        crit(state);
        crit(state);
        crit(state);
        return state;
    }

    private static void crit(ComboState state) {
        state.damage(1, true);
        check(state.criticalFeedback(1), "Paired local melee damage and server critical feedback must qualify");
    }

    private static void near(double actual, double expected, String message) {
        check(Math.abs(actual - expected) < 0.00001, message + ": expected " + expected + ", got " + actual);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
