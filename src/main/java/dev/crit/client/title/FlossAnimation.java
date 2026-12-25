package dev.crit.client.title;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.joml.Matrix3d;
import org.joml.Vector3d;

/** Retargets the recorded Floss to the doll's rigid limbs. See META-INF/licenses/Floss.txt. */
final class FlossAnimation {
    private record Tracks(int fps, double[] hip, double[] torso, double[] head,
                          double[] rightSwing, double[] leftSwing, double[] rightDepth, double[] leftDepth) {}

    private static final Tracks CLIP = load();
    static final double DURATION = (double) CLIP.hip.length / CLIP.fps;
    private static final double YAW = Math.toRadians(DollRenderer.TILT_Y - 8);

    private static Tracks load() {
        try (var input = FlossAnimation.class.getResourceAsStream("/assets/critclient/animations/floss.json")) {
            if (input == null) throw new IOException("Missing Floss animation");
            return new Gson().fromJson(new InputStreamReader(input, StandardCharsets.UTF_8), Tracks.class);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    // Catmull-Rom passes through each captured sample without pausing at the 10 Hz frame boundaries.
    private static double sample(double[] track, double frame) {
        int i = (int) frame, end = track.length - 1;
        double t = frame - i;
        double a = track[Math.max(0, i - 1)], b = track[i];
        double c = track[Math.min(end, i + 1)], d = track[Math.min(end, i + 2)];
        return b + 0.5 * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)));
    }

    static double[] pose(double seconds) {
        double frame = Math.clamp(seconds * CLIP.fps, 0, CLIP.hip.length - 1);
        double hip = sample(CLIP.hip, frame) * 1.35;
        double torso = Math.toRadians(sample(CLIP.torso, frame) * 1.25);
        double head = Math.toRadians(sample(CLIP.head, frame));
        double rightPitch = Math.toRadians(sample(CLIP.rightDepth, frame));
        double leftPitch = Math.toRadians(sample(CLIP.leftDepth, frame));
        double rightRoll = -Math.toRadians(sample(CLIP.rightSwing, frame));
        double leftRoll = -Math.toRadians(sample(CLIP.leftSwing, frame));

        // The feet stay 9 pixels apart. Keep the lowest corner of each rotating boot on the floor.
        double rightLeg = Math.asin((hip - 1.9 + 4.5) / 12);
        double leftLeg = Math.asin((hip + 1.9 - 4.5) / 12);
        double rightY = hipHeight(rightLeg), leftY = hipHeight(leftLeg);
        double c = Math.cos(torso), s = Math.sin(torso);
        double x = hip + 12 * s, y = (rightY + leftY) * 0.5 - 12 * c;
        double shoulderX = x - 2 * s, shoulderY = y + 2 * c;
        // Shift the shoulder along with each pass so the block hands clear the front/back of the shirt.
        double[] pose = {
                x, y, 0, 0.05, 0, head,
                x, y, 0, 0, 0, torso,
                shoulderX - 5 * c, shoulderY - 5 * s, 3.8 * Math.sin(rightPitch), rightPitch, 0, rightRoll,
                shoulderX + 5 * c, shoulderY + 5 * s, 3.8 * Math.sin(leftPitch), leftPitch, 0, leftRoll,
                hip - 1.9, rightY, 0, 0, 0, rightLeg,
                hip + 1.9, leftY, 0, 0, 0, leftLeg
        };

        // Turn the entire rig toward the viewer, including its pivots. ModelPart expects Z-Y-X angles.
        var rotation = new Matrix3d();
        var angles = new Vector3d();
        for (int k = 0; k < pose.length; k += DollRenderer.POSE_STRIDE) {
            double px = pose[k], pz = pose[k + 2];
            pose[k] = Math.cos(YAW) * px + Math.sin(YAW) * pz;
            pose[k + 2] = -Math.sin(YAW) * px + Math.cos(YAW) * pz;
            rotation.rotationY(YAW).rotateZ(pose[k + 5]).rotateX(pose[k + 3]).getEulerAnglesZYX(angles);
            pose[k + 3] = angles.x;
            pose[k + 4] = angles.y;
            pose[k + 5] = angles.z;
        }
        return pose;
    }

    private static double hipHeight(double roll) {
        return 24 - 12 * Math.cos(roll) - 2 * Math.abs(Math.sin(roll));
    }

    private FlossAnimation() {}
}
