package dev.crit.client.modules;

/** Per-hold magnification; wheel changes never overwrite the saved starting zoom. */
final class ZoomState {
    static final double MAX_ZOOM = 30.0;
    private boolean active;
    private double magnification = 1.0;
    private double factor = 1.0;

    void active(boolean held, double initialZoom) {
        if (held && !active) magnification = Math.clamp(initialZoom, 1.0, MAX_ZOOM);
        active = held;
    }

    boolean scroll(double amount) {
        if (!active || !Double.isFinite(amount) || amount == 0.0) return false;
        magnification = Math.clamp(magnification * Math.pow(1.15, Math.clamp(amount, -32.0, 32.0)), 1.0, MAX_ZOOM);
        return true;
    }

    void advance(double seconds, boolean smooth, double speed) {
        double target = active ? 1.0 / magnification : 1.0;
        if (!smooth) {
            factor = target;
            return;
        }
        double k = 1.0 - Math.exp(-(3.0 + speed * 2.2) * Math.max(0.0, seconds));
        factor += (target - factor) * k;
        if (Math.abs(target - factor) < 0.002) factor = target;
    }

    float factor() { return (float) factor; }

    void reset() {
        active = false;
        magnification = 1.0;
        factor = 1.0;
    }
}
