package dev.crit.client.modules;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** World-space wing samples, bounded independently of the frame rate. */
final class ElytraTrailState {
    static final int MAX_SAMPLES = 1024;
    record Sample(Vec3 left, Vec3 right, double time, boolean connected) {}

    private final ArrayDeque<Sample> samples = new ArrayDeque<>();
    private Sample head;
    private boolean emitting;

    void sample(Vec3 left, Vec3 right, double now) {
        boolean connected = emitting && head != null;
        if (connected && (left.distanceToSqr(head.left) > 256.0 || right.distanceToSqr(head.right) > 256.0)) {
            clear(); // A teleport must never leave a ribbon across the world.
            connected = false;
        }
        Sample next = new Sample(left, right, now, connected);
        Sample last = samples.peekLast();
        if (last == null || !connected || now - last.time >= 1.0 / 90.0) {
            if (samples.size() == MAX_SAMPLES) samples.removeFirst();
            samples.addLast(next);
        }
        head = next;
        emitting = true;
    }

    void stop() {
        if (emitting && head != null && samples.peekLast() != head) {
            if (samples.size() == MAX_SAMPLES) samples.removeFirst();
            samples.addLast(head);
        }
        emitting = false;
    }

    List<Sample> snapshot(double now, double lifetime) {
        while (!samples.isEmpty() && now - samples.peekFirst().time >= lifetime) samples.removeFirst();
        if (head != null && now - head.time >= lifetime) head = null;
        List<Sample> result = new ArrayList<>(samples);
        if (emitting && head != null && samples.peekLast() != head) result.add(head);
        return List.copyOf(result);
    }

    static float fade(double age, double lifetime) {
        double remaining = Math.clamp(1.0 - age / lifetime, 0.0, 1.0);
        return (float) (remaining * remaining * (3.0 - 2.0 * remaining));
    }

    void clear() {
        samples.clear();
        head = null;
        emitting = false;
    }
}
