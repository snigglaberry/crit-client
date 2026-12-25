package dev.crit.client.modules;

import net.minecraft.world.phys.Vec3;

/** Regression checks for input transitions and world-space trail lifetime/continuity. */
public final class FlightVisualStateTest {
    public static void main(String[] args) {
        zoomHoldAndWheel();
        zoomSmoothing();
        trailsFadeAndRestart();
        trailSnapshotsAndLimits();
        System.out.println("FlightVisualStateTest: all checks passed");
    }

    private static void zoomHoldAndWheel() {
        ZoomState state = new ZoomState();
        check(!state.scroll(1), "Ordinary scrolling must be left to Minecraft");
        state.active(true, 4);
        state.advance(0, false, 6);
        near(state.factor(), 0.25, "A new hold starts at the saved zoom");
        check(state.scroll(1), "Wheel scrolling must be consumed while held");
        state.active(true, 4);
        state.advance(0, false, 6);
        near(state.factor(), 1 / 4.6, "Holding another frame must preserve the wheel adjustment");
        state.scroll(-1);
        state.advance(0, false, 6);
        near(state.factor(), 0.25, "Opposite wheel movement must restore magnification");
        for (int i = 0; i < 20; i++) state.scroll(32);
        state.advance(0, false, 6);
        near(state.factor(), 1 / 30.0, "Zoom must stop at 30x");
        check(state.scroll(1), "Scrolling at the limit must still reserve the hotbar wheel");
        check(!state.scroll(Double.NaN) && !state.scroll(Double.POSITIVE_INFINITY), "Invalid input must be ignored");
        for (int i = 0; i < 20; i++) state.scroll(-32);
        state.advance(0, false, 6);
        near(state.factor(), 1, "Zooming out must stop at the normal FOV");
        state.active(false, 4);
        check(!state.scroll(1), "Releasing zoom must return the wheel to Minecraft");
        state.active(true, 4);
        state.advance(0, false, 6);
        near(state.factor(), 0.25, "The next hold must reset to the saved zoom");
        state.reset();
        near(state.factor(), 1, "Disabling must immediately restore the normal FOV");
        check(!state.scroll(1), "Disabling must release scroll capture");
    }

    private static void zoomSmoothing() {
        ZoomState slow = new ZoomState(), fast = new ZoomState();
        slow.active(true, 4);
        fast.active(true, 4);
        for (int i = 0; i < 6; i++) slow.advance(1 / 30.0, true, 6);
        for (int i = 0; i < 24; i++) fast.advance(1 / 120.0, true, 6);
        near(slow.factor(), fast.factor(), "Easing must be independent of frame rate");
        check(slow.factor() > 0.25 && slow.factor() < 1, "Smooth zoom must approach the target");
        slow.scroll(5);
        float before = slow.factor();
        slow.advance(1 / 60.0, true, 6);
        check(slow.factor() < before && slow.factor() > 1 / (4 * Math.pow(1.15, 5)), "Wheel zoom must also ease");
        slow.active(false, 4);
        for (int i = 0; i < 120; i++) slow.advance(1 / 60.0, true, 6);
        near(slow.factor(), 1, "Release must finish returning to the normal FOV");
    }

    private static void trailsFadeAndRestart() {
        ElytraTrailState trail = new ElytraTrailState();
        sample(trail, 0, 0);
        sample(trail, 1, 0.05);
        var flying = trail.snapshot(0.05, 3);
        check(flying.size() == 2 && !flying.get(0).connected() && flying.get(1).connected(), "Flight must produce connected samples");
        check(flying.get(1).left().x != flying.get(1).right().x, "Both wing paths must remain distinct");
        trail.stop();
        check(trail.snapshot(1, 3).size() == 2, "Landing must preserve the fading trail");
        sample(trail, 2, 1);
        check(!trail.snapshot(1, 3).getLast().connected(), "A new flight must not bridge across the landing gap");
        check(trail.snapshot(4, 3).isEmpty(), "Both stopped and active samples must expire");
        near(ElytraTrailState.fade(0, 3), 1, "Fresh trail must be opaque");
        near(ElytraTrailState.fade(1.5, 3), 0.5, "Trail must fade gradually");
        near(ElytraTrailState.fade(3, 3), 0, "Expired trail must be invisible");
        float previous = 1;
        for (int i = 0; i <= 60; i++) {
            float fade = ElytraTrailState.fade(i / 20.0, 3);
            check(fade <= previous && fade >= 0, "Fade must be monotonic and nonnegative");
            previous = fade;
        }
        sample(trail, 3, 4);
        sample(trail, 1000, 4.05);
        var teleported = trail.snapshot(4.05, 3);
        check(teleported.size() == 1 && !teleported.getFirst().connected(), "Teleporting must clear the old path");
    }

    private static void trailSnapshotsAndLimits() {
        ElytraTrailState trail = new ElytraTrailState();
        sample(trail, 0, 0);
        sample(trail, 0.001, 0.001);
        var snapshot = trail.snapshot(0.001, 3);
        near(snapshot.getLast().left().z, 0.001, "The head must follow the latest frame between stored samples");
        trail.stop();
        near(trail.snapshot(0.01, 3).getLast().left().z, 0.001, "Stopping must retain the last attachment point");
        sample(trail, 1, 0.02);
        near(snapshot.getLast().left().z, 0.001, "Submitted frames must not change when new samples arrive");
        trail.clear();
        for (int i = 0; i < 5000; i++) sample(trail, i * 0.01, i * 0.02);
        check(trail.snapshot(100, 1000).size() <= ElytraTrailState.MAX_SAMPLES + 1, "Storage must remain bounded");
        trail.clear();
        for (int i = 0; i <= 10000; i++) sample(trail, i * 0.001, i * 0.0001);
        check(trail.snapshot(1, 6).size() <= 92, "High refresh rates must not inflate trail storage");
        trail.clear();
        check(trail.snapshot(1, 3).isEmpty(), "World changes and disable must discard all samples");
    }

    private static void sample(ElytraTrailState trail, double z, double time) {
        trail.sample(new Vec3(-1, 0, z), new Vec3(1, 0, z), time);
    }

    private static void near(double actual, double expected, String message) {
        check(Math.abs(actual - expected) < 1.0e-6, message + ": expected " + expected + ", got " + actual);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
