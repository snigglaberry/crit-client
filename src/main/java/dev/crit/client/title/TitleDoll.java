package dev.crit.client.title;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.joml.Intersectiond;
import org.joml.Vector2d;
import org.joml.Vector3d;

/**
 * The main menu's grabbable player doll. In the idle state it shows a lightly animated standing pose;
 * pressing on any body part switches to a 2D rigid-body ragdoll (six bodies: head, torso, two arms, two legs,
 * linked by revolute joints with angle limits). While held, a damped spring pulls the grabbed point to the
 * pointer so the other limbs flop and trail behind; releasing throws it with the pointer's velocity. Parts
 * collide with the arena walls/floor (with bounce and friction) and settle, after which the pose blends back
 * to the standing idle. All coordinates here are model blocks (x right, y down, origin at the neck), with the
 * model rendered 1:1 by {@link DollRenderer} so the screen mapping is exact.
 */
public final class TitleDoll {
    /** A screen space button that behaves like a small solid platform for the pause ragdoll. */
    public record Platform(double left, double top, double right, double bottom) {
        public Platform {
            if (right < left || bottom < top) throw new IllegalArgumentException("Invalid doll platform");
        }
    }

    public record Arena(int x0, int y0, int x1, int y1, float scale, double ox, double oy,
                        List<Platform> platforms) {
        public Arena {
            platforms = platforms == null ? List.of() : List.copyOf(platforms);
        }

        public static final double FLOOR = 1.5;
        public static final double PIVOT = -DollRenderer.PIVOT_Y;
        public static final double CAM_Y = 1.601;
        private static final double RX = Math.toRadians(DollRenderer.TILT_X);
        private static final double RY = Math.toRadians(DollRenderer.TILT_Y);
        private static final double COS_RX = Math.cos(RX), SIN_RX = Math.sin(RX);
        private static final double COS_RY = Math.cos(RY), SIN_RY = Math.sin(RY);

        public double cx() { return (x0 + x1) * 0.5; }
        public double left() { return (x0 - cx()) / (scale * COS_RY) - ox; }
        public double right() { return (x1 - cx()) / (scale * COS_RY) - ox; }

        public double top() {
            return CAM_Y + PIVOT - (y1 - y0) / scale - PIVOT / COS_RX
                    - (SIN_RX / COS_RX) * SIN_RY * ox - oy;
        }

        /** GUI x of a model point (model coordinates relative to the doll's home, z in blocks). */
        public double gx(double mx, double mz) {
            return cx() + scale * (COS_RY * (mx + ox) - SIN_RY * mz);
        }

        /** GUI y of a model point (model y/x/z in blocks, relative to the doll's home). */
        public double gy(double my, double mx, double mz) {
            double wx = mx + ox;
            double zCam = SIN_RY * wx + COS_RY * mz;
            return y0 + PIVOT * scale + COS_RX * ((y1 - y0) - PIVOT * scale + scale * (my + oy - CAM_Y))
                    + SIN_RX * scale * zCam;
        }

        /** Model x on the depth plane {@code mz} under a GUI pointer. */
        public double mx(double guiX, double mz) {
            return ((guiX - cx()) / scale + SIN_RY * mz) / COS_RY - ox;
        }

        /** Model y on the depth plane {@code mz} under a GUI pointer. */
        public double my(double guiX, double guiY, double mz) {
            double wx = ((guiX - cx()) / scale + SIN_RY * mz) / COS_RY;
            double zCam = SIN_RY * wx + COS_RY * mz;
            double v = (guiY - y0 - PIVOT * scale) / scale;
            return (v - SIN_RX * zCam) / COS_RX - (y1 - y0) / scale + PIVOT + CAM_Y - oy;
        }
    }

    private static final int HEAD = 0, BODY = 1, RARM = 2, LARM = 3, RLEG = 4, LLEG = 5;
    private static final int[] HIT_ORDER = {HEAD, RARM, LARM, BODY, RLEG, LLEG};
    private static final int IDLE = 0, ACTIVE = 1, RECOVER = 2, BROKEN = 3;
    public enum Animation { RUN, FLOSS, SIT, SPIN }
    private static final double H = 1.0 / 240.0;
    private static final double GRAVITY = 22.0;
    private static final double RECOVER_TIME = 0.6;
    private static final double REST_TIME = 0.45;
    private static final double BREAK_TIME = 3.0;
    // Damage is measured in "solid hits": a hard slam is 1.0, glancing blows add a fraction, and it takes
    // several separate impacts (not one big collision spread across solver iterations) to snap every joint.
    private static final double BREAK_STRESS = 5.0;
    private static final double IMPACT_MIN = 12.5;
    private static final double IMPACT_FULL = 9.0;
    private static final double HIT_COOLDOWN = 0.18;
    private static final double STRESS_DECAY = 0.35;
    private static final double Z_HEAD = 0.10, Z_BODY = 0.0, Z_RARM = 0.40, Z_LARM = 0.42, Z_RLEG = -0.30, Z_LLEG = -0.32;

    // Self-collision: boxes are shrunk slightly so flush rest poses (arm against torso, the slight leg-skin
    // overlap in the player model) don't fight the joints; the torso's hinge-connected head/legs are skipped
    // because they already pivot along their contact face, while arms are blocked from rotating into the torso.
    private static final double COLLISION_SKIN = 0.008;
    private static final double COLLISION_SLOP = 0.002;
    private static final int[][] SELF_PAIRS = {
            {BODY, RARM}, {BODY, LARM},
            {HEAD, RARM}, {HEAD, LARM},
            {RARM, LARM},
            {RARM, RLEG}, {RARM, LLEG}, {LARM, RLEG}, {LARM, LLEG},
            {HEAD, RLEG}, {HEAD, LLEG},
            {RLEG, LLEG}
    };
    // Pairs only needed once the joints snap: without these, the torso could pass through its former head/legs.
    private static final int[][] DETACHED_PAIRS = {
            {BODY, HEAD}, {BODY, RLEG}, {BODY, LLEG}
    };

    private static final class Joint {
        int a, b;
        double ax, ay, bx, by;
        double min, max;
    }

    private static final class Contact {
        int count;
        double nx, ny;
        final double[] cx = new double[2], cy = new double[2], depth = new double[2];
    }

    private boolean shapesReady, shapesSlim;
    private final double[] mass = new double[6], invMass = new double[6];
    private final double[] inertia = new double[6], invInertia = new double[6];
    private final double[] hx = new double[6], hy = new double[6];
    private final double[] colHx = new double[6], colHy = new double[6];
    private final double[] colOffX = new double[6], colOffY = new double[6];
    private final double[] comX = new double[6], comY = new double[6];
    private final double[] pivX = new double[6], pivY = new double[6];
    private final double[] zPx = {Z_HEAD, Z_BODY, Z_RARM, Z_LARM, Z_RLEG, Z_LLEG};
    private Joint[] joints = new Joint[0];
    private final Contact contact = new Contact();

    private final double[] px = new double[6], py = new double[6], ang = new double[6];
    private final double[] vx = new double[6], vy = new double[6], w = new double[6];

    private int mode = IDLE;
    private int grabbed = -1;
    private double grabLocalX, grabLocalY;
    private double targetX, targetY, prevX, prevY;
    private double pointerVx, pointerVy;
    private long lastPointerNs;
    private long lastUpdateNs;
    private double accum, sleepTimer, recoverT, lastLean, breakT, breakStress;
    private double stepImpact, hitCooldown;
    private double[] frozenPose = new double[DollRenderer.POSE_SIZE];
    private double[] shownPose = DollRenderer.idlePose(0, 0);
    private boolean autoAnimations;
    private boolean recoverAfterRest = true;
    private double animationDelaySeconds = 5.0;
    private Animation animation;
    private long animationStartNs;
    private long nextAnimationNs;
    private int lastAnimation = -1;

    private double buttonNx, buttonNy, buttonDepth;

    // ------------------------------------------------------------------ setup

    private void buildShapes(boolean slim) {
        shapesSlim = slim;
        shapesReady = true;
        // Arm boxes are slightly asymmetric in the player model (the right arm sits a little further out).
        double rArmCx, rArmHx, rArmM, lArmCx, lArmHx, lArmM;
        if (slim) {
            rArmCx = -0.28125; rArmHx = 0.15625; rArmM = 0.46875;
            lArmCx = 0.34375; lArmHx = 0.09375; lArmM = 0.28125;
        } else {
            rArmCx = -0.375; rArmHx = 0.125; rArmM = 0.375;
            lArmCx = 0.375; lArmHx = 0.125; lArmM = 0.375;
        }

        // standing pivots (the model part origins) and cube centres (body centres of mass)
        setPart(HEAD, 0, 0, 0, -0.25, 0.25, 0.25, 1.0);
        setPart(BODY, 0, 0, 0, 0.375, 0.25, 0.375, 0.75);
        setPart(RARM, -0.3125, 0.125, rArmCx, 0.375, rArmHx, 0.375, rArmM);
        setPart(LARM, 0.3125, 0.125, lArmCx, 0.375, lArmHx, 0.375, lArmM);
        setPart(RLEG, -0.11875, 0.75, -0.11875, 1.125, 0.125, 0.375, 0.375);
        setPart(LLEG, 0.11875, 0.75, 0.11875, 1.125, 0.125, 0.375, 0.375);
        if (slim) {
            // The slim right arm is 5 px wide in the model and overlaps the 8 px torso by 2 px when hanging straight
            // down. Use the torso's uncovered core (x -2..4 px) as its self-collision box so the resting pose is
            // collision-free while the arm still cannot swing into the chest or across the body.
            colOffX[BODY] = 0.0625;
            colHx[BODY] = 0.1875 - COLLISION_SKIN;
        }

        joints = new Joint[]{
                joint(BODY, HEAD, 0, 0, 1.25),
                joint(BODY, RARM, -0.3125, 0.125, 2.7),
                joint(BODY, LARM, 0.3125, 0.125, 2.7),
                joint(BODY, RLEG, -0.11875, 0.75, 2.2),
                joint(BODY, LLEG, 0.11875, 0.75, 2.2)
        };
        if (mode == ACTIVE || mode == RECOVER || mode == BROKEN) {
            mode = IDLE;
            grabbed = -1;
            breakT = 0;
            breakStress = 0;
            hitCooldown = 0;
            stepImpact = 0;
        }
        Arrays.fill(vx, 0);
        Arrays.fill(vy, 0);
        Arrays.fill(w, 0);
    }

    private void setPart(int i, double pivx, double pivy, double cx, double cy, double hxx, double hyy, double m) {
        pivX[i] = pivx;
        pivY[i] = pivy;
        comX[i] = cx;
        comY[i] = cy;
        hx[i] = hxx;
        hy[i] = hyy;
        colOffX[i] = 0;
        colOffY[i] = 0;
        colHx[i] = Math.max(0.01, hxx - COLLISION_SKIN);
        colHy[i] = Math.max(0.01, hyy - COLLISION_SKIN);
        mass[i] = m;
        invMass[i] = 1.0 / m;
        inertia[i] = m * ((2 * hxx) * (2 * hxx) + (2 * hyy) * (2 * hyy)) / 12.0;
        invInertia[i] = 1.0 / inertia[i];
    }

    private Joint joint(int a, int b, double worldX, double worldY, double limit) {
        Joint j = new Joint();
        j.a = a;
        j.b = b;
        j.ax = worldX - comX[a];
        j.ay = worldY - comY[a];
        j.bx = worldX - comX[b];
        j.by = worldY - comY[b];
        j.min = -limit;
        j.max = limit;
        return j;
    }

    private void ensureShapes() {
        boolean slim = DollRenderer.isSlim();
        if (!shapesReady || shapesSlim != slim) buildShapes(slim);
    }

    public void reset() {
        reset(false);
    }

    /** Resets the doll and optionally enables the main menu's in-place animation loop. */
    public void reset(boolean autoAnimations) {
        reset(autoAnimations, 5.0);
    }

    /** Resets the doll with the requested automatic animation delay. */
    public void reset(boolean autoAnimations, double animationDelaySeconds) {
        this.autoAnimations = autoAnimations;
        this.animationDelaySeconds = clampAnimationDelay(animationDelaySeconds);
        mode = IDLE;
        grabbed = -1;
        accum = sleepTimer = recoverT = breakT = breakStress = 0;
        hitCooldown = stepImpact = 0;
        lastPointerNs = 0;
        lastUpdateNs = 0;
        pointerVx = pointerVy = 0;
        lastLean = 0;
        animation = null;
        animationStartNs = 0;
        lastAnimation = -1;
        long now = System.nanoTime();
        nextAnimationNs = autoAnimations ? now + animationDelayNs() : Long.MAX_VALUE;
        Arrays.fill(vx, 0);
        Arrays.fill(vy, 0);
        Arrays.fill(w, 0);
        if (shapesReady) shownPose = DollRenderer.idlePose(System.nanoTime() / 1e9, 0);
    }

    /** Keeps a released doll in its settled rigid-body pose when the surrounding menu wants a persistent landing. */
    public void setRecoverAfterRest(boolean recoverAfterRest) {
        this.recoverAfterRest = recoverAfterRest;
    }

    /** Applies changed menu settings without rebuilding the title screen. */
    public void configure(boolean autoAnimations, double animationDelaySeconds) {
        double delay = clampAnimationDelay(animationDelaySeconds);
        if (this.autoAnimations == autoAnimations && Math.abs(this.animationDelaySeconds - delay) < 1e-9) return;
        boolean wasAuto = this.autoAnimations;
        this.autoAnimations = autoAnimations;
        this.animationDelaySeconds = delay;
        if (!autoAnimations) {
            animation = null;
            nextAnimationNs = Long.MAX_VALUE;
        } else if (!wasAuto || animation == null) {
            animation = null;
            nextAnimationNs = System.nanoTime() + animationDelayNs();
        }
    }

    private static double clampAnimationDelay(double seconds) {
        return Math.max(1.0, Math.min(15.0, seconds));
    }

    private long animationDelayNs() {
        return (long) (animationDelaySeconds * 1_000_000_000L);
    }

    public static Arena arena(TitleExtras.Layout l, int width, int height) {
        int half = width / 2;
        // The standing doll still starts in the right-hand stage, but the render/pick area is the whole screen.
        int homeX = l.rx() + l.pw() / 2;
        int room = Math.min(homeX - (half + 104), (width - 4) - homeX);
        int halfW = Math.min(room, 260);
        if (halfW < 28) return null;
        int topY = Math.max(4, l.dollY() - 6);
        int homeY = Math.min(height - 4, l.dollY() + l.dollH());
        if (homeY - topY < 80) return null;
        float vertical = (homeY - topY - 4) / 2.12f;
        float horizontal = (halfW - 12) / 0.62f;
        float scale = Math.max(1f, Math.min(vertical, horizontal)) * 0.90f;
        return arenaAt(homeX, homeY, scale, width, height);
    }

    /** Full-screen arena with the doll's home (centre x, floor y in GUI pixels) at the given spot and scale. */
    public static Arena arenaAt(int homeX, int homeY, float scale, int width, int height) {
        return arenaAt(homeX, homeY, scale, width, height, List.of());
    }

    /** Full-screen arena variant with screen-space platforms, used by the pause menu buttons. */
    public static Arena arenaAt(int homeX, int homeY, float scale, int width, int height,
                                List<Platform> platforms) {
        double rx = Math.toRadians(DollRenderer.TILT_X), ry = Math.toRadians(DollRenderer.TILT_Y);
        double cosX = Math.cos(rx), sinX = Math.sin(rx), cosY = Math.cos(ry), sinY = Math.sin(ry);
        double pivot = -DollRenderer.PIVOT_Y;
        double ps = pivot * scale;
        double ox = (homeX - width * 0.5) / (scale * cosY);
        double oy = (((homeY - ps - sinX * scale * sinY * ox) / cosX) - height + ps) / scale;
        return new Arena(0, 0, width, height, scale, ox, oy, platforms);
    }

    // ------------------------------------------------------------------ input

    public boolean click(double guiX, double guiY, Arena a) {
        if (a == null) return false;
        ensureShapes();
        int hit = hitBody(a, guiX, guiY, shownPose);
        if (hit < 0) return false;
        stopAnimationAndDelay(System.nanoTime());
        if (mode != ACTIVE && mode != BROKEN) {
            initBodies(shownPose);
            mode = ACTIVE;
            breakStress = 0;
            breakT = 0;
            hitCooldown = 0;
            stepImpact = 0;
        }
        grabbed = hit;
        double z = zPx[hit] / 16.0;
        double mx = a.mx(guiX, z), my = a.my(guiX, guiY, z);
        double th = ang[hit];
        double c = Math.cos(th), s = Math.sin(th);
        double dx = mx - px[hit], dy = my - py[hit];
        grabLocalX = c * dx + s * dy;
        grabLocalY = -s * dx + c * dy;
        targetX = prevX = mx;
        targetY = prevY = my;
        pointerVx = pointerVy = 0;
        lastPointerNs = System.nanoTime();
        accum = 0;
        sleepTimer = 0;
        return true;
    }

    /** Starts an in-place animation when the main-menu doll itself was right-clicked. */
    public boolean animationClick(double guiX, double guiY, Arena a) {
        if (a == null || mode == ACTIVE || mode == BROKEN) return false;
        ensureShapes();
        if (hitBody(a, guiX, guiY, shownPose) < 0) return false;
        startRandomAnimation(System.nanoTime(), true);
        return true;
    }

    public boolean drag(double guiX, double guiY, Arena a) {
        if (a == null || grabbed < 0 || (mode != ACTIVE && mode != BROKEN)) return false;
        double z = zPx[grabbed] / 16.0;
        double mx = a.mx(guiX, z), my = a.my(guiX, guiY, z);
        long now = System.nanoTime();
        double dt = (now - lastPointerNs) / 1e9;
        if (dt > 0.0005 && dt < 0.25) {
            double ivx = (mx - prevX) / dt, ivy = (my - prevY) / dt;
            pointerVx += (ivx - pointerVx) * 0.45;
            pointerVy += (ivy - pointerVy) * 0.45;
            double sp = Math.hypot(pointerVx, pointerVy);
            if (sp > 30) { pointerVx *= 30 / sp; pointerVy *= 30 / sp; }
        } else if (dt >= 0.25) {
            pointerVx = pointerVy = 0;
        }
        prevX = targetX;
        prevY = targetY;
        targetX = mx;
        targetY = my;
        lastPointerNs = now;
        return true;
    }

    public boolean release() {
        if (grabbed < 0) return false;
        int g = grabbed;
        grabbed = -1;
        sleepTimer = 0;
        long now = System.nanoTime();
        if ((now - lastPointerNs) / 1e9 < 0.12 && Math.hypot(pointerVx, pointerVy) > 0.4) {
            double th = ang[g], c = Math.cos(th), s = Math.sin(th);
            double rx = c * grabLocalX - s * grabLocalY, ry = s * grabLocalX + c * grabLocalY;
            double vpx = vx[g] - w[g] * ry, vpy = vy[g] + w[g] * rx;
            double dvx = pointerVx * 0.8 - vpx, dvy = pointerVy * 0.8 - vpy;
            double im = invMass[g], ii = invInertia[g];
            double kxx = im + ii * ry * ry, kxy = -ii * rx * ry, kyy = im + ii * rx * rx;
            double det = kxx * kyy - kxy * kxy;
            if (Math.abs(det) > 1e-12) {
                double jx = (kyy * dvx - kxy * dvy) / det, jy = (-kxy * dvx + kxx * dvy) / det;
                vx[g] += im * jx;
                vy[g] += im * jy;
                w[g] += ii * (rx * jy - ry * jx);
            }
        }
        pointerVx = pointerVy = 0;
        return true;
    }

    // ------------------------------------------------------------------ frame update + rendering

    /** Advances the ragdoll and renders it into the arena; returns false while the skin is still unavailable. */
    public boolean render(net.minecraft.client.gui.GuiGraphicsExtractor g, net.minecraft.client.Minecraft mc,
                          Arena a, int mouseGuiX) {
        if (a == null) return false;
        ensureShapes();
        long nowNs = System.nanoTime();
        double dt = lastUpdateNs == 0 ? 1.0 / 60.0 : Math.max(0.001, Math.min(0.05, (nowNs - lastUpdateNs) / 1e9));
        lastUpdateNs = nowNs;
        double t = nowNs / 1e9;
        updateAnimation(nowNs);
        double leanHalf = Math.max(1.0, a.scale() * 0.76);
        lastLean = Math.max(-1, Math.min(1, (mouseGuiX - a.gx(0, 0)) / leanHalf));
        if (grabbed >= 0 && (System.nanoTime() - lastPointerNs) / 1e9 > 0.08) {
            double k = Math.exp(-dt * 18);
            pointerVx *= k;
            pointerVy *= k;
        }
        boolean wasBroken = mode == BROKEN;
        if (mode == ACTIVE || mode == BROKEN) {
            accum += dt;
            int steps = 0;
            while (accum >= H && steps < 14) {
                step(H, a);
                accum -= H;
                steps++;
            }
            if (steps == 14) accum = 0;
            if (mode == BROKEN) {
                if (!wasBroken) breakT = 0;
                breakT += dt;
                if (breakT >= BREAK_TIME) reassemble();
            } else if (mode == ACTIVE) {
                if (grabbed < 0) {
                    double maxV = 0, maxW = 0;
                    for (int i = 0; i < 6; i++) {
                        maxV = Math.max(maxV, Math.hypot(vx[i], vy[i]));
                        maxW = Math.max(maxW, Math.abs(w[i]));
                    }
                    // Resting contact still has tiny corner impulses; treat a slow wobble as settled.
                    if (maxV < 0.55 && maxW < 2.2) sleepTimer += dt;
                    else sleepTimer = 0;
                    if (sleepTimer > REST_TIME) {
                        if (recoverAfterRest) {
                            frozenPose = poseFromBodies();
                            mode = RECOVER;
                            recoverT = 0;
                            sleepTimer = 0;
                            breakStress = 0;
                            hitCooldown = 0;
                            Arrays.fill(vx, 0);
                            Arrays.fill(vy, 0);
                            Arrays.fill(w, 0);
                        } else {
                            sleepTimer = REST_TIME;
                            Arrays.fill(vx, 0);
                            Arrays.fill(vy, 0);
                            Arrays.fill(w, 0);
                        }
                    }
                } else {
                    sleepTimer = 0;
                }
            }
        } else if (mode == RECOVER) {
            recoverT += dt;
            if (recoverT >= RECOVER_TIME) {
                mode = IDLE;
                recoverT = 0;
            }
        }
        computeShownPose(t);
        if (!DollRenderer.ensure(mc)) return false;
        double[] p = shownPose;
        drawShadow(g, a, p);
        DollRenderer.render(g, mc, a.x0(), a.y0(), a.x1(), a.y1(), a.scale(), a.ox(), a.oy(), p);
        return true;
    }

    private void computeShownPose(double t) {
        if (mode == IDLE) {
            shownPose = animation == null ? DollRenderer.idlePose(t, lastLean)
                    : animationPose(animation, Math.max(0, t - animationStartNs / 1e9), t, lastLean);
        } else if (mode == ACTIVE || mode == BROKEN) {
            shownPose = poseFromBodies();
        } else {
            double[] idle = DollRenderer.idlePose(t, lastLean);
            double s = smooth(Math.max(0, Math.min(1, recoverT / RECOVER_TIME)));
            double[] out = new double[DollRenderer.POSE_SIZE];
            for (int i = 0; i < 6; i++) {
                int k = i * DollRenderer.POSE_STRIDE;
                out[k] = frozenPose[k] + (idle[k] - frozenPose[k]) * s;
                out[k + 1] = frozenPose[k + 1] + (idle[k + 1] - frozenPose[k + 1]) * s;
                out[k + 2] = idle[k + 2];
                out[k + 3] = frozenPose[k + 3] + (idle[k + 3] - frozenPose[k + 3]) * s;
                out[k + 4] = frozenPose[k + 4] + (idle[k + 4] - frozenPose[k + 4]) * s;
                double d = idle[k + 5] - frozenPose[k + 5];
                while (d > Math.PI) d -= Math.PI * 2;
                while (d < -Math.PI) d += Math.PI * 2;
                out[k + 5] = frozenPose[k + 5] + d * s;
            }
            shownPose = out;
        }
    }

    private void updateAnimation(long nowNs) {
        if (mode != IDLE) return;
        if (animation != null) {
            double elapsed = (nowNs - animationStartNs) / 1e9;
            if (elapsed >= animationDuration(animation)) {
                animation = null;
                nextAnimationNs = nowNs + animationDelayNs();
            }
        }
        if (autoAnimations && animation == null && nowNs >= nextAnimationNs) startRandomAnimation(nowNs, false);
    }

    private void startRandomAnimation(long nowNs, boolean forceDifferent) {
        Animation[] values = Animation.values();
        int chosen = ThreadLocalRandom.current().nextInt(values.length);
        if (forceDifferent && animation != null && values.length > 1) {
            while (chosen == animation.ordinal()) chosen = ThreadLocalRandom.current().nextInt(values.length);
        } else if (values.length > 1 && chosen == lastAnimation) {
            chosen = (chosen + 1 + ThreadLocalRandom.current().nextInt(values.length - 1)) % values.length;
        }
        animation = values[chosen];
        lastAnimation = chosen;
        animationStartNs = nowNs;
        nextAnimationNs = Long.MAX_VALUE;
    }

    private void stopAnimationAndDelay(long nowNs) {
        animation = null;
        if (autoAnimations) nextAnimationNs = nowNs + animationDelayNs();
    }

    private static double animationDuration(Animation animation) {
        return switch (animation) {
            case RUN -> 2.4;
            case FLOSS -> FlossAnimation.DURATION;
            case SIT -> 2.5;
            case SPIN -> 2.0;
        };
    }

    static double[] animationPose(Animation animation, double elapsed, double time, double lean) {
        return switch (animation) {
            case RUN -> runPose(elapsed);
            case FLOSS, SIT -> {
                double remaining = animationDuration(animation) - elapsed;
                double transition = animation == Animation.SIT ? 0.4 : 0.16;
                double weight = smooth(Math.clamp(Math.min(elapsed, remaining) / transition, 0, 1));
                double[] target = animation == Animation.SIT ? SEATED : FlossAnimation.pose(elapsed);
                double[] p = DollRenderer.idlePose(time, lean);
                for (int k = 0; k < p.length; k++) p[k] += (target[k] - p[k]) * weight;
                if (animation == Animation.SIT) {
                    // Keep the boots above the floor as the legs swing through the halfway pose.
                    double lift = 4.5 * weight * (1 - weight);
                    for (int k = 1; k < p.length; k += DollRenderer.POSE_STRIDE) p[k] -= lift;
                }
                yield p;
            }
            case SPIN -> spinPose(elapsed);
        };
    }

    private static double[] runPose(double t) {
        double[] p = DollRenderer.idlePose(t, 0);
        double phase = t * 8.4;
        double swing = Math.sin(phase) * 0.72;
        double bounce = Math.abs(Math.sin(phase)) * 0.8;
        put(p, HEAD, 0, bounce, 0.10 * Math.sin(phase * 0.5));
        put(p, BODY, 0, bounce, 0.025 * Math.sin(phase));
        put(p, RARM, -5, 2 + bounce, 0.04 * Math.sin(phase));
        put(p, LARM, 5, 2 + bounce, -0.04 * Math.sin(phase));
        put(p, RLEG, -1.9, 12 + bounce, 0.015 * Math.sin(phase));
        put(p, LLEG, 1.9, 12 + bounce, -0.015 * Math.sin(phase));
        modelRotation(p, HEAD, 0.04 * Math.sin(phase * 0.5), 0);
        modelRotation(p, BODY, 0.05 * Math.sin(phase), 0);
        modelRotation(p, RARM, -swing, 0);
        modelRotation(p, LARM, swing, 0);
        modelRotation(p, RLEG, swing, 0);
        modelRotation(p, LLEG, -swing, 0);
        return p;
    }

    // Reference pose in the menu camera: a 20° left turn, reclined torso, hands behind the hips,
    // and legs extended in a V. The steeper view of the floor is baked into these part transforms.
    private static final double[] SEATED = {
             0.18,  1.84, -2.98, -0.098, 0.838,  0.000, // head: upright, turned slightly left
             0.18,  1.84, -2.98, -0.098, 0.838,  0.000, // torso: aligned with the head
            -3.310,  3.830,  0.606,  0.538, 0.854,  0.072, // right arm: attached to the torso shoulder
             3.513,  3.830, -6.976,  0.182, 0.838,  0.000, // left arm: small shoulder clearance, tilted back ~16°
            -1.964, 13.782, -2.353, -0.959, 0.831,  0.252, // right leg: attached to the torso hip
             0.578, 13.782, -5.178, -1.123, 0.463, -0.014  // left leg: attached to the torso hip
    };

    private static double[] spinPose(double t) {
        double[] p = DollRenderer.idlePose(0, 0);
        double amount = Math.min(1, t / animationDuration(Animation.SPIN));
        double angle = smooth(amount) * Math.PI * 2;
        double cx = 0, cz = 0;
        double c = Math.cos(angle), s = Math.sin(angle);
        for (int i = 0; i < DollRenderer.PART_COUNT; i++) {
            int k = i * DollRenderer.POSE_STRIDE;
            double x = p[k] - cx, z = p[k + 2] - cz;
            p[k] = cx + c * x + s * z;
            p[k + 2] = cz - s * x + c * z;
            p[k + 4] += angle;
        }
        return p;
    }

    private static void put(double[] p, int i, double x, double y, double theta) {
        int k = i * DollRenderer.POSE_STRIDE;
        p[k] = x;
        p[k + 1] = y;
        p[k + 5] = theta;
    }

    private static void modelRotation(double[] p, int i, double xRot, double yRot) {
        int k = i * DollRenderer.POSE_STRIDE;
        p[k + 3] = xRot;
        p[k + 4] = yRot;
    }

    private void drawShadow(net.minecraft.client.gui.GuiGraphicsExtractor g, Arena a, double[] pose) {
        double minX = 1e9, maxX = -1e9, lowY = -1e9;
        var center = new Vector3d();
        for (int i = 0; i < 6; i++) {
            int k = i * DollRenderer.POSE_STRIDE;
            center.set(modelCenterX(i), comY[i] - pivY[i], 0)
                    .rotateX(pose[k + 3]).rotateY(pose[k + 4]).rotateZ(pose[k + 5])
                    .add(pose[k] / 16, pose[k + 1] / 16, pose[k + 2] / 16);
            double sx = a.gx(center.x, center.z);
            double sy = a.gy(center.y, center.x, center.z);
            minX = Math.min(minX, sx);
            maxX = Math.max(maxX, sx);
            lowY = Math.max(lowY, sy);
        }
        int centerX = (int) Math.round((minX + maxX) * 0.5);
        int floorRow = (int) Math.round(a.gy(Arena.FLOOR, 0, 0));
        double height = Math.max(0, floorRow - lowY);
        double fade = Math.max(0.25, 1.0 - height / (a.scale() * 4.0));
        int alpha = (int) Math.round(0x38 * fade);
        int half = Math.max(10, (int) Math.round((maxX - minX) * 0.42 + a.scale() * 0.22));
        centerX = Math.max(a.x0() + half + 4, Math.min(a.x1() - half - 4, centerX));
        int a0 = (alpha << 24);
        int a1 = ((int) (alpha * 0.85) << 24);
        int a2 = ((int) (alpha * 0.65) << 24);
        g.fill(centerX - half + 4, floorRow, centerX + half - 4, floorRow + 1, a0);
        g.fill(centerX - half, floorRow + 1, centerX + half, floorRow + 3, a1);
        g.fill(centerX - half + 4, floorRow + 3, centerX + half - 4, floorRow + 4, a2);
    }

    // ------------------------------------------------------------------ breaking apart

    /** Snaps every joint: the six bodies carry on independently, then reassemble after BREAK_TIME. */
    private void detach() {
        mode = BROKEN;
        breakT = 0;
        breakStress = 0;
        hitCooldown = 0;
        stepImpact = 0;
        sleepTimer = 0;
        double cx = 0, cy = 0;
        for (int i = 0; i < 6; i++) {
            cx += px[i];
            cy += py[i];
        }
        cx /= 6;
        cy /= 6;
        for (int i = 0; i < 6; i++) {
            double dx = px[i] - cx, dy = py[i] - cy;
            double d = Math.hypot(dx, dy);
            if (d > 1e-6) {
                vx[i] += dx / d * 3.0;
                vy[i] += dy / d * 3.0 - 1.0;
            }
            w[i] += (i % 2 == 0 ? 1 : -1) * (2.5 + i * 0.35);
        }
    }

    private void reassemble() {
        grabbed = -1;
        pointerVx = pointerVy = 0;
        frozenPose = poseFromBodies();
        mode = RECOVER;
        recoverT = 0;
        sleepTimer = 0;
        breakT = 0;
        breakStress = 0;
        hitCooldown = 0;
        stepImpact = 0;
        Arrays.fill(vx, 0);
        Arrays.fill(vy, 0);
        Arrays.fill(w, 0);
    }

    // ------------------------------------------------------------------ pose conversions

    private double[] poseFromBodies() {
        double[] p = new double[DollRenderer.POSE_SIZE];
        for (int i = 0; i < 6; i++) {
            double th = ang[i], c = Math.cos(th), s = Math.sin(th);
            double dx = pivX[i] - comX[i], dy = pivY[i] - comY[i];
            int k = i * DollRenderer.POSE_STRIDE;
            p[k] = (px[i] + c * dx - s * dy) * 16.0;
            p[k + 1] = (py[i] + s * dx + c * dy) * 16.0;
            p[k + 2] = zPx[i];
            p[k + 5] = th;
        }
        return p;
    }

    private void initBodies(double[] pose) {
        // Project each pivot and its local down axis onto the ragdoll's fixed depth plane.
        double xPerZ = -Arena.SIN_RY / Arena.COS_RY;
        double yPerZ = Arena.SIN_RX / (Arena.COS_RX * Arena.COS_RY);
        var down = new Vector3d();
        for (int i = 0; i < 6; i++) {
            int k = i * DollRenderer.POSE_STRIDE;
            down.set(0, 1, 0).rotateX(pose[k + 3]).rotateY(pose[k + 4]).rotateZ(pose[k + 5]);
            double th = Math.atan2(-down.x - xPerZ * down.z, down.y + yPerZ * down.z);
            double c = Math.cos(th), s = Math.sin(th);
            double dz = pose[k + 2] - zPx[i];
            double pvx = (pose[k] + xPerZ * dz) / 16, pvy = (pose[k + 1] + yPerZ * dz) / 16;
            double dx = comX[i] - pivX[i], dy = comY[i] - pivY[i];
            px[i] = pvx + c * dx - s * dy;
            py[i] = pvy + s * dx + c * dy;
            ang[i] = th;
            vx[i] = vy[i] = w[i] = 0;
        }
    }

    // The slim model's right sleeve is three pixels wide, unlike the physics proxy.
    private double modelCenterX(int part) {
        return shapesSlim && part == RARM ? -0.5 / 16 : comX[part] - pivX[part];
    }

    private int hitBody(Arena a, double guiX, double guiY, double[] pose) {
        // Pick the nearest visible cuboid in the frame the user clicked. A flat hit box misses
        // the outstretched boots when seated and can select an arm hidden behind the torso.
        var origin = new Vector3d(a.mx(guiX, -2), a.my(guiX, guiY, -2), -2);
        var direction = new Vector3d(a.mx(guiX, -1), a.my(guiX, guiY, -1), -1).sub(origin);
        var local = new Vector3d();
        var ray = new Vector3d();
        var distance = new Vector2d();
        double closest = Double.POSITIVE_INFINITY;
        int hit = -1;
        for (int idx : HIT_ORDER) {
            int k = idx * DollRenderer.POSE_STRIDE;
            local.set(origin).sub(pose[k] / 16, pose[k + 1] / 16, pose[k + 2] / 16)
                    .rotateZ(-pose[k + 5]).rotateY(-pose[k + 4]).rotateX(-pose[k + 3])
                    .sub(modelCenterX(idx), comY[idx] - pivY[idx], 0);
            ray.set(direction).rotateZ(-pose[k + 5]).rotateY(-pose[k + 4]).rotateX(-pose[k + 3]);
            double x = (shapesSlim && idx == RARM ? 1.5 / 16 : hx[idx]) + 0.035;
            double y = hy[idx] + 0.035, z = (idx == HEAD ? 0.25 : 0.125) + 0.035;
            if (Intersectiond.intersectRayAab(local.x, local.y, local.z, ray.x, ray.y, ray.z,
                    -x, -y, -z, x, y, z, distance) && distance.x < closest) {
                hit = idx;
                closest = distance.x;
            }
        }
        return hit;
    }

    private static double smooth(double s) {
        return s * s * (3 - 2 * s);
    }

    // ------------------------------------------------------------------ physics

    private void step(double dt, Arena a) {
        boolean attached = mode == ACTIVE;
        stepImpact = 0;
        if (attached) {
            breakStress = Math.max(0, breakStress - STRESS_DECAY * dt);
            hitCooldown = Math.max(0, hitCooldown - dt);
            // Thrashing the doll around while holding it adds a little wear, but is never a fast solo kill.
            if (grabbed >= 0) {
                double sp = Math.hypot(vx[grabbed], vy[grabbed]);
                if (sp > 26) breakStress = Math.min(BREAK_STRESS, breakStress + (sp - 26) * 0.12 * dt);
            }
        }
        for (int i = 0; i < 6; i++) {
            vy[i] += GRAVITY * dt;
            double damp = 1.0 - 0.18 * dt;
            vx[i] *= damp;
            vy[i] *= damp;
            w[i] *= Math.exp(-1.5 * dt);
        }
        if (grabbed >= 0) applyGrabSpring(dt);
        for (int it = 0; it < 8; it++) {
            if (attached) {
                for (Joint j : joints) solveJointVelocity(j, 0.2, dt);
                for (Joint j : joints) solveLimitVelocity(j, 0.2, dt);
            }
            solveContactsVelocity(a, 0.12, dt);
            solveSelfVelocity(0.12, dt, !attached);
        }
        for (int i = 0; i < 6; i++) {
            px[i] += vx[i] * dt;
            py[i] += vy[i] * dt;
            ang[i] += w[i] * dt;
        }
        for (int it = 0; it < 4; it++) {
            if (attached) {
                for (Joint j : joints) solveJointPosition(j, 0.45);
                for (Joint j : joints) solveLimitPosition(j, 0.35);
            }
            solveContactsPosition(a, 0.4);
            solveSelfPosition(0.4, !attached);
        }
        for (int i = 0; i < 6; i++) {
            double sp = Math.hypot(vx[i], vy[i]);
            if (sp > 45) { vx[i] *= 45 / sp; vy[i] *= 45 / sp; }
            if (Math.abs(w[i]) > 45) w[i] = Math.signum(w[i]) * 45;
        }
        if (mode == ACTIVE && stepImpact >= IMPACT_MIN && hitCooldown <= 0) {
            double damage = Math.min(1.0, (stepImpact - IMPACT_MIN) / IMPACT_FULL);
            breakStress = Math.min(BREAK_STRESS, breakStress + damage);
            hitCooldown = HIT_COOLDOWN;
        }
        if (mode == ACTIVE && breakStress >= BREAK_STRESS) detach();
    }

    private void applyGrabSpring(double dt) {
        int g = grabbed;
        double c = Math.cos(ang[g]), s = Math.sin(ang[g]);
        double rx = c * grabLocalX - s * grabLocalY, ry = s * grabLocalX + c * grabLocalY;
        double ax = px[g] + rx, ay = py[g] + ry;
        double vpx = vx[g] - w[g] * ry, vpy = vy[g] + w[g] * rx;
        double accx = 720.0 * (targetX - ax) - 53.0 * vpx;
        double accy = 720.0 * (targetY - ay) - 53.0 * vpy;
        double am = Math.hypot(accx, accy);
        if (am > 2400) { accx *= 2400 / am; accy *= 2400 / am; }
        vx[g] += accx * dt;
        vy[g] += accy * dt;
        w[g] += (rx * accy - ry * accx) * mass[g] * invInertia[g] * dt;
    }

    private void solveJointVelocity(Joint j, double beta, double dt) {
        double cA = Math.cos(ang[j.a]), sA = Math.sin(ang[j.a]);
        double cB = Math.cos(ang[j.b]), sB = Math.sin(ang[j.b]);
        double rAx = cA * j.ax - sA * j.ay, rAy = sA * j.ax + cA * j.ay;
        double rBx = cB * j.bx - sB * j.by, rBy = sB * j.bx + cB * j.by;
        double ex = (px[j.b] + rBx) - (px[j.a] + rAx);
        double ey = (py[j.b] + rBy) - (py[j.a] + rAy);
        double rvx = (vx[j.b] - w[j.b] * rBy) - (vx[j.a] - w[j.a] * rAy);
        double rvy = (vy[j.b] + w[j.b] * rBx) - (vy[j.a] + w[j.a] * rAx);
        double imA = invMass[j.a], imB = invMass[j.b];
        double iA = invInertia[j.a], iB = invInertia[j.b];
        double kxx = imA + imB + iA * rAy * rAy + iB * rBy * rBy;
        double kxy = -iA * rAx * rAy - iB * rBx * rBy;
        double kyy = imA + imB + iA * rAx * rAx + iB * rBx * rBx;
        double det = kxx * kyy - kxy * kxy;
        if (Math.abs(det) < 1e-14) return;
        double bx = -(rvx + beta * ex / dt), by = -(rvy + beta * ey / dt);
        double ix = (kyy * bx - kxy * by) / det;
        double iy = (-kxy * bx + kxx * by) / det;
        vx[j.a] -= imA * ix;
        vy[j.a] -= imA * iy;
        w[j.a] -= iA * (rAx * iy - rAy * ix);
        vx[j.b] += imB * ix;
        vy[j.b] += imB * iy;
        w[j.b] += iB * (rBx * iy - rBy * ix);
    }

    private void solveJointPosition(Joint j, double beta) {
        double cA = Math.cos(ang[j.a]), sA = Math.sin(ang[j.a]);
        double cB = Math.cos(ang[j.b]), sB = Math.sin(ang[j.b]);
        double rAx = cA * j.ax - sA * j.ay, rAy = sA * j.ax + cA * j.ay;
        double rBx = cB * j.bx - sB * j.by, rBy = sB * j.bx + cB * j.by;
        double ex = (px[j.b] + rBx) - (px[j.a] + rAx);
        double ey = (py[j.b] + rBy) - (py[j.a] + rAy);
        double imA = invMass[j.a], imB = invMass[j.b];
        double iA = invInertia[j.a], iB = invInertia[j.b];
        double kxx = imA + imB + iA * rAy * rAy + iB * rBy * rBy;
        double kxy = -iA * rAx * rAy - iB * rBx * rBy;
        double kyy = imA + imB + iA * rAx * rAx + iB * rBx * rBx;
        double det = kxx * kyy - kxy * kxy;
        if (Math.abs(det) < 1e-14) return;
        double bx = -beta * ex, by = -beta * ey;
        double ix = (kyy * bx - kxy * by) / det;
        double iy = (-kxy * bx + kxx * by) / det;
        px[j.a] -= imA * ix;
        py[j.a] -= imA * iy;
        ang[j.a] -= iA * (rAx * iy - rAy * ix);
        px[j.b] += imB * ix;
        py[j.b] += imB * iy;
        ang[j.b] += iB * (rBx * iy - rBy * ix);
    }

    private void solveLimitVelocity(Joint j, double beta, double dt) {
        double rel = ang[j.b] - ang[j.a];
        double target;
        if (rel < j.min) target = -(beta * (rel - j.min)) / dt;
        else if (rel > j.max) target = -(beta * (rel - j.max)) / dt;
        else return;
        double wRel = w[j.b] - w[j.a];
        double invI = invInertia[j.a] + invInertia[j.b];
        if (invI <= 0) return;
        double impulse = 0;
        if (rel < j.min) {
            if (wRel < target) impulse = (target - wRel) / invI;
        } else {
            if (wRel > target) impulse = (target - wRel) / invI;
        }
        if (impulse != 0) {
            w[j.a] -= invInertia[j.a] * impulse;
            w[j.b] += invInertia[j.b] * impulse;
        }
    }

    private void solveLimitPosition(Joint j, double beta) {
        double rel = ang[j.b] - ang[j.a];
        double c;
        if (rel < j.min) c = rel - j.min;
        else if (rel > j.max) c = rel - j.max;
        else return;
        double invI = invInertia[j.a] + invInertia[j.b];
        if (invI <= 0) return;
        double lambda = -beta * c / invI;
        ang[j.a] -= invInertia[j.a] * lambda;
        ang[j.b] += invInertia[j.b] * lambda;
    }

    private void solveContactsVelocity(Arena a, double beta, double dt) {
        double floor = Arena.FLOOR, ceil = a.top(), left = a.left(), right = a.right();
        for (int i = 0; i < 6; i++) {
            double c = Math.cos(ang[i]), s = Math.sin(ang[i]);
            for (int k = 0; k < 4; k++) {
                double lx = ((k & 1) == 0 ? -1 : 1) * hx[i];
                double ly = ((k & 2) == 0 ? -1 : 1) * hy[i];
                double rx = c * lx - s * ly, ry = s * lx + c * ly;
                double x = px[i] + rx, y = py[i] + ry;
                if (y > floor) contactVelocity(i, rx, ry, 0, -1, y - floor, beta, dt, 0.26);
                else if (y < ceil) contactVelocity(i, rx, ry, 0, 1, ceil - y, beta, dt, 0.12);
                if (x < left) contactVelocity(i, rx, ry, 1, 0, left - x, beta, dt, 0.18);
                else if (x > right) contactVelocity(i, rx, ry, -1, 0, x - right, beta, dt, 0.18);
            }
        }
        solvePlatformContactsVelocity(a, beta, dt);
    }

    private void contactVelocity(int i, double rx, double ry, double nx, double ny,
                                 double penetration, double beta, double dt, double restitution) {
        double vpx = vx[i] - w[i] * ry, vpy = vy[i] + w[i] * rx;
        double vn = vpx * nx + vpy * ny;
        if (mode == ACTIVE && vn < 0) stepImpact = Math.max(stepImpact, -vn);
        double e = vn < -1.4 ? restitution : 0.0;
        double target = -e * vn + beta * Math.max(0, penetration) / dt;
        if (vn >= target) return;
        double rn = rx * ny - ry * nx;
        double invEff = invMass[i] + invInertia[i] * rn * rn;
        if (invEff <= 0) return;
        double j = (target - vn) / invEff;
        if (j <= 0) return;
        vx[i] += invMass[i] * j * nx;
        vy[i] += invMass[i] * j * ny;
        w[i] += invInertia[i] * j * rn;

        double tx = -ny, ty = nx;
        double vpx2 = vx[i] - w[i] * ry, vpy2 = vy[i] + w[i] * rx;
        double vt = vpx2 * tx + vpy2 * ty;
        double rt = rx * ty - ry * tx;
        double invEffT = invMass[i] + invInertia[i] * rt * rt;
        double jt = -vt / invEffT;
        double maxF = 0.55 * j;
        if (jt > maxF) jt = maxF;
        else if (jt < -maxF) jt = -maxF;
        vx[i] += invMass[i] * jt * tx;
        vy[i] += invMass[i] * jt * ty;
        w[i] += invInertia[i] * jt * rt;
    }

    private void solveContactsPosition(Arena a, double beta) {
        double floor = Arena.FLOOR, ceil = a.top(), left = a.left(), right = a.right();
        for (int i = 0; i < 6; i++) {
            double c = Math.cos(ang[i]), s = Math.sin(ang[i]);
            for (int k = 0; k < 4; k++) {
                double lx = ((k & 1) == 0 ? -1 : 1) * hx[i];
                double ly = ((k & 2) == 0 ? -1 : 1) * hy[i];
                double rx = c * lx - s * ly, ry = s * lx + c * ly;
                double x = px[i] + rx, y = py[i] + ry;
                if (y > floor) pushOut(i, rx, ry, 0, -1, y - floor, beta);
                else if (y < ceil) pushOut(i, rx, ry, 0, 1, ceil - y, beta);
                if (x < left) pushOut(i, rx, ry, 1, 0, left - x, beta);
                else if (x > right) pushOut(i, rx, ry, -1, 0, x - right, beta);
            }
        }
        solvePlatformContactsPosition(a, beta);
    }

    private void solvePlatformContactsVelocity(Arena a, double beta, double dt) {
        if (a.platforms().isEmpty()) return;
        for (int i = 0; i < 6; i++) {
            double c = Math.cos(ang[i]), s = Math.sin(ang[i]);
            for (int k = 0; k < 4; k++) {
                double lx = ((k & 1) == 0 ? -1 : 1) * hx[i];
                double ly = ((k & 2) == 0 ? -1 : 1) * hy[i];
                double rx = c * lx - s * ly, ry = s * lx + c * ly;
                if (findPlatformContact(a, px[i] + rx, py[i] + ry, zPx[i] / 16.0))
                    contactVelocity(i, rx, ry, buttonNx, buttonNy, buttonDepth, beta, dt, 0.08);
            }
        }
    }

    private void solvePlatformContactsPosition(Arena a, double beta) {
        if (a.platforms().isEmpty()) return;
        for (int i = 0; i < 6; i++) {
            double c = Math.cos(ang[i]), s = Math.sin(ang[i]);
            for (int k = 0; k < 4; k++) {
                double lx = ((k & 1) == 0 ? -1 : 1) * hx[i];
                double ly = ((k & 2) == 0 ? -1 : 1) * hy[i];
                double rx = c * lx - s * ly, ry = s * lx + c * ly;
                if (findPlatformContact(a, px[i] + rx, py[i] + ry, zPx[i] / 16.0))
                    pushOut(i, rx, ry, buttonNx, buttonNy, buttonDepth, beta);
            }
        }
    }

    /** Finds the top platform when a body corner enters a screen-space button. */
    private boolean findPlatformContact(Arena a, double mx, double my, double mz) {
        double sx = a.gx(mx, mz), sy = a.gy(my, mx, mz);
        for (Platform platform : a.platforms()) {
            if (sx < platform.left() || sx > platform.right()
                    || sy < platform.top() || sy > platform.bottom()) continue;
            // Treat each GUI button as a platform. The top face is the useful collision surface for a
            // ragdoll falling onto a menu, and avoids pushing a body sideways when several corners are
            // already over the button's shallow rectangle.
            buttonNx = 0;
            buttonNy = -1;
            buttonDepth = (sy - platform.top()) / (a.scale() * Arena.COS_RX);
            return buttonDepth > 0;
        }
        return false;
    }

    private void pushOut(int i, double rx, double ry, double nx, double ny, double d, double beta) {
        if (d <= 0) return;
        double rn = rx * ny - ry * nx;
        double invEff = invMass[i] + invInertia[i] * rn * rn;
        double lambda = beta * d / invEff;
        px[i] += invMass[i] * lambda * nx;
        py[i] += invMass[i] * lambda * ny;
        ang[i] += invInertia[i] * lambda * rn;
    }

    // ------------------------------------------------------------------ self-collision

    private void solveSelfVelocity(double beta, double dt, boolean detached) {
        for (int[] pair : SELF_PAIRS) collideVelocity(pair[0], pair[1], beta, dt);
        if (detached) for (int[] pair : DETACHED_PAIRS) collideVelocity(pair[0], pair[1], beta, dt);
    }

    private void solveSelfPosition(double beta, boolean detached) {
        for (int[] pair : SELF_PAIRS) collidePosition(pair[0], pair[1], beta);
        if (detached) for (int[] pair : DETACHED_PAIRS) collidePosition(pair[0], pair[1], beta);
    }

    private void collideVelocity(int a, int b, double beta, double dt) {
        if (!boxContact(a, b)) return;
        double nx = contact.nx, ny = contact.ny;
        for (int k = 0; k < contact.count; k++) {
            double cx = contact.cx[k], cy = contact.cy[k];
            double rAx = cx - px[a], rAy = cy - py[a];
            double rBx = cx - px[b], rBy = cy - py[b];
            double rvx = (vx[b] - w[b] * rBy) - (vx[a] - w[a] * rAy);
            double rvy = (vy[b] + w[b] * rBx) - (vy[a] + w[a] * rAx);
            double vn = rvx * nx + rvy * ny;
            if (mode == ACTIVE && vn < 0) stepImpact = Math.max(stepImpact, -vn);
            double penetration = Math.max(0, contact.depth[k] - COLLISION_SLOP);
            double target = beta * penetration / dt;
            if (vn >= target) continue;
            double rnA = rAx * ny - rAy * nx;
            double rnB = rBx * ny - rBy * nx;
            double invEff = invMass[a] + invMass[b] + invInertia[a] * rnA * rnA + invInertia[b] * rnB * rnB;
            if (invEff <= 1e-12) continue;
            double j = (target - vn) / invEff;
            if (j <= 0) continue;
            vx[a] -= invMass[a] * j * nx;
            vy[a] -= invMass[a] * j * ny;
            w[a] -= invInertia[a] * j * rnA;
            vx[b] += invMass[b] * j * nx;
            vy[b] += invMass[b] * j * ny;
            w[b] += invInertia[b] * j * rnB;

            double tx = -ny, ty = nx;
            double fvx = (vx[b] - w[b] * rBy) - (vx[a] - w[a] * rAy);
            double fvy = (vy[b] + w[b] * rBx) - (vy[a] + w[a] * rAx);
            double vt = fvx * tx + fvy * ty;
            double rtA = rAx * ty - rAy * tx;
            double rtB = rBx * ty - rBy * tx;
            double invEffT = invMass[a] + invMass[b] + invInertia[a] * rtA * rtA + invInertia[b] * rtB * rtB;
            if (invEffT <= 1e-12) continue;
            double jt = -vt / invEffT;
            double maxF = 0.5 * j;
            if (jt > maxF) jt = maxF;
            else if (jt < -maxF) jt = -maxF;
            vx[a] -= invMass[a] * jt * tx;
            vy[a] -= invMass[a] * jt * ty;
            w[a] -= invInertia[a] * jt * rtA;
            vx[b] += invMass[b] * jt * tx;
            vy[b] += invMass[b] * jt * ty;
            w[b] += invInertia[b] * jt * rtB;
        }
    }

    private void collidePosition(int a, int b, double beta) {
        if (!boxContact(a, b)) return;
        double nx = contact.nx, ny = contact.ny;
        for (int k = 0; k < contact.count; k++) {
            double penetration = contact.depth[k] - COLLISION_SLOP;
            if (penetration <= 0) continue;
            double rAx = contact.cx[k] - px[a], rAy = contact.cy[k] - py[a];
            double rBx = contact.cx[k] - px[b], rBy = contact.cy[k] - py[b];
            double rnA = rAx * ny - rAy * nx;
            double rnB = rBx * ny - rBy * nx;
            double invEff = invMass[a] + invMass[b] + invInertia[a] * rnA * rnA + invInertia[b] * rnB * rnB;
            if (invEff <= 1e-12) continue;
            double lambda = beta * penetration / invEff;
            px[a] -= invMass[a] * lambda * nx;
            py[a] -= invMass[a] * lambda * ny;
            ang[a] -= invInertia[a] * lambda * rnA;
            px[b] += invMass[b] * lambda * nx;
            py[b] += invMass[b] * lambda * ny;
            ang[b] += invInertia[b] * lambda * rnB;
        }
    }

    /** SAT + reference-face clipping for two oriented boxes; fills {@link #contact} with 1 or 2 contacts. */
    private boolean boxContact(int a, int b) {
        double cA = Math.cos(ang[a]), sA = Math.sin(ang[a]);
        double cB = Math.cos(ang[b]), sB = Math.sin(ang[b]);
        double pAx = px[a] + cA * colOffX[a] - sA * colOffY[a];
        double pAy = py[a] + sA * colOffX[a] + cA * colOffY[a];
        double pBx = px[b] + cB * colOffX[b] - sB * colOffY[b];
        double pBy = py[b] + sB * colOffX[b] + cB * colOffY[b];
        double dx = pBx - pAx, dy = pBy - pAy;
        double hAx = colHx[a], hAy = colHy[a], hBx = colHx[b], hBy = colHy[b];
        double bestPen = Double.POSITIVE_INFINITY, bestNx = 0, bestNy = 0;
        int bestAxis = -1;
        for (int k = 0; k < 4; k++) {
            double nx, ny;
            if (k == 0) { nx = cA; ny = sA; }
            else if (k == 1) { nx = -sA; ny = cA; }
            else if (k == 2) { nx = cB; ny = sB; }
            else { nx = -sB; ny = cB; }
            double dist = dx * nx + dy * ny;
            double rA = hAx * Math.abs(cA * nx + sA * ny) + hAy * Math.abs(-sA * nx + cA * ny);
            double rB = hBx * Math.abs(cB * nx + sB * ny) + hBy * Math.abs(-sB * nx + cB * ny);
            double pen = rA + rB - Math.abs(dist);
            if (pen <= COLLISION_SLOP) return false;
            if (pen < bestPen) {
                bestPen = pen;
                if (dist < 0) { bestNx = -nx; bestNy = -ny; }
                else { bestNx = nx; bestNy = ny; }
                bestAxis = k;
            }
        }

        boolean refIsA = bestAxis < 2;
        int r = refIsA ? a : b;
        int inc = refIsA ? b : a;
        double cR = refIsA ? cA : cB, sR = refIsA ? sA : sB;
        double cI = refIsA ? cB : cA, sI = refIsA ? sB : sA;
        double hRx = colHx[r], hRy = colHy[r];
        double rnx = refIsA ? bestNx : -bestNx, rny = refIsA ? bestNy : -bestNy;
        int rLocal = refIsA ? bestAxis : bestAxis - 2;
        double[] ccx = refIsA ? new double[]{pAx} : new double[]{pBx};
        double[] ccy = refIsA ? new double[]{pAy} : new double[]{pBy};
        double rcx = refIsA ? pAx : pBx, rcy = refIsA ? pAy : pBy;
        double icx0 = refIsA ? pBx : pAx, icy0 = refIsA ? pBy : pAy;
        double uRx = cR, uRy = sR, vRx = -sR, vRy = cR;
        double rfCx, rfCy, rtX, rtY, rHalf;
        if (rLocal == 0) {
            double sgn = (rnx * uRx + rny * uRy) >= 0 ? 1 : -1;
            rfCx = rcx + sgn * hRx * uRx;
            rfCy = rcy + sgn * hRx * uRy;
            rtX = vRx; rtY = vRy; rHalf = hRy;
        } else {
            double sgn = (rnx * vRx + rny * vRy) >= 0 ? 1 : -1;
            rfCx = rcx + sgn * hRy * vRx;
            rfCy = rcy + sgn * hRy * vRy;
            rtX = uRx; rtY = uRy; rHalf = hRx;
        }

        double uIx = cI, uIy = sI, vIx = -sI, vIy = cI;
        double du = rnx * uIx + rny * uIy;
        double dv = rnx * vIx + rny * vIy;
        double icx, icy, itX, itY, iHalf;
        if (Math.abs(du) >= Math.abs(dv)) {
            double sgn = du > 0 ? -1 : 1;
            icx = icx0 + sgn * colHx[inc] * uIx;
            icy = icy0 + sgn * colHx[inc] * uIy;
            itX = vIx; itY = vIy; iHalf = colHy[inc];
        } else {
            double sgn = dv > 0 ? -1 : 1;
            icx = icx0 + sgn * colHy[inc] * vIx;
            icy = icy0 + sgn * colHy[inc] * vIy;
            itX = uIx; itY = uIy; iHalf = colHx[inc];
        }
        double p1x = icx - itX * iHalf, p1y = icy - itY * iHalf;
        double p2x = icx + itX * iHalf, p2y = icy + itY * iHalf;
        double t1 = (p1x - rfCx) * rtX + (p1y - rfCy) * rtY;
        double t2 = (p2x - rfCx) * rtX + (p2y - rfCy) * rtY;
        double lo = Math.max(Math.min(t1, t2), -rHalf);
        double hi = Math.min(Math.max(t1, t2), rHalf);
        if (lo > hi) return false;

        contact.nx = bestNx;
        contact.ny = bestNy;
        contact.count = 0;
        boolean two = hi - lo > 1e-4;
        int n = two ? 2 : 1;
        double rfPlane = rfCx * rnx + rfCy * rny;
        for (int i = 0; i < n; i++) {
            double t = two ? (i == 0 ? lo : hi) : (lo + hi) * 0.5;
            double qx, qy;
            if (Math.abs(t2 - t1) > 1e-9) {
                double s = (t - t1) / (t2 - t1);
                qx = p1x + (p2x - p1x) * s;
                qy = p1y + (p2y - p1y) * s;
            } else {
                qx = icx + rtX * t;
                qy = icy + rtY * t;
            }
            double depth = rfPlane - (qx * rnx + qy * rny);
            if (depth <= COLLISION_SLOP) continue;
            contact.cx[contact.count] = qx;
            contact.cy[contact.count] = qy;
            contact.depth[contact.count] = depth;
            contact.count++;
        }
        return contact.count > 0;
    }
}
