package dev.crit.client.title;

import dev.crit.client.title.TitleDoll.Animation;
import java.util.Arrays;
import org.joml.Vector3d;

public final class DollAnimationTest {
    public static void main(String[] args) {
        double[] sit = TitleDoll.animationPose(Animation.SIT, 1, 2, 0);
        int stride = DollRenderer.POSE_STRIDE;
        for (int axis = 3; axis <= 5; axis++) {
            check(Math.abs(sit[axis] - sit[stride + axis]) < 1e-9,
                    "Seated head must follow the torso's tilt and turn");
        }
        check(sit[0] == sit[stride] && sit[1] == sit[stride + 1],
                "Seated head stays attached to the torso's top");
        double[][] sockets = {{2, -5, 2}, {3, 5, 2}, {4, -1.9, 12}, {5, 1.9, 12}};
        for (double[] socket : sockets) {
            int part = (int) socket[0];
            Vector3d expected = new Vector3d(socket[1], socket[2], 0)
                    .rotateX(sit[stride + 3]).rotateY(sit[stride + 4]).rotateZ(sit[stride + 5])
                    .add(sit[stride], sit[stride + 1], sit[stride + 2]);
            int k = part * stride;
            check(expected.distance(sit[k], sit[k + 1], sit[k + 2]) < 0.25,
                    "Seated limb " + part + " must stay attached to its torso joint");
        }
        for (int leg = 4; leg <= 5; leg++) {
            check(rotate(sit, leg, new Vector3d(0, 1, 0)).z < -0.5, "Both legs extend forward");
        }
        transitions(Animation.SIT, 2.5);
        transitions(Animation.FLOSS, 3.1);
        for (int i = 0; i <= 310; i++) {
            double[] pose = FlossAnimation.pose(i / 100.0);
            check(pose.length == DollRenderer.POSE_SIZE && Arrays.stream(pose).allMatch(Double::isFinite),
                    "Invalid dance sample at " + i);
        }
        check(handDepth(0.3, 3) < -4 && handDepth(0.5, 2) > 4, "First swing and right hand behind hips");
        check(handDepth(1.0, 2) < -4 && handDepth(1.3, 3) > 4, "Return swing and left hand behind hips");
        System.out.println("DollAnimationTest: all checks passed");
    }

    private static void transitions(Animation animation, double duration) {
        for (double t : new double[]{0, duration}) {
            check(Arrays.equals(TitleDoll.animationPose(animation, t, 2, 0.5), DollRenderer.idlePose(2, 0.5)),
                    animation + " must meet the idle pose at both ends");
        }
    }

    private static double handDepth(double time, int arm) {
        double[] pose = FlossAnimation.pose(time);
        return pose[arm * DollRenderer.POSE_STRIDE + 2] + rotate(pose, arm, new Vector3d(0, 10, 0)).z;
    }

    private static Vector3d rotate(double[] pose, int part, Vector3d point) {
        int k = part * DollRenderer.POSE_STRIDE;
        return point.rotateX(pose[k + 3]).rotateY(pose[k + 4]).rotateZ(pose[k + 5]);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
