package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.util.math.MathHelper;

public final class CloseTrackingProbe {
    public static void main(String[] args) {
        for (int tick = 0; tick < 1000; tick++) {
            var full = AuraInfinityMotion.offset(tick * 0.12, 1.5f, -0.8f, false);
            var half = AuraInfinityMotion.offset(tick * 0.12, 1.5f, -0.8f, true);
            check(half.yaw() == full.yaw() * 0.5f && half.pitch() == full.pitch() * 0.5f, "exact half amplitude");
        }
        for (float sensitivity : new float[]{0, 0.5f, 1}) {
            float f = sensitivity * 0.6f + 0.2f, step = f * f * f * 1.2f;
            var last = new TestAura2Rotation.Rotation(179, 0);
            for (int tick = 0; tick < 200; tick++) {
                var offset = AuraInfinityMotion.offset(tick * 0.12, 1.4f, -0.7f, tick % 2 == 0);
                var next = AuraInfinityMotion.quantize(last, new TestAura2Rotation.Rotation(179 + offset.yaw(), offset.pitch()), sensitivity);
                float increments = MathHelper.wrapDegrees(next.yaw() - last.yaw()) / step;
                check(Math.abs(increments - Math.round(increments)) < 0.005f, "final motion sensitivity grid");
                last = next;
            }
        }
        var infinity = new AuraInfinityMotion();
        var baseline = new TestAura2Rotation.Rotation(179, 87);
        var animated = baseline;
        for (int tick = 0; tick < 10000; tick++) {
            var restored = infinity.remove(animated);
            check(Math.abs(MathHelper.wrapDegrees(restored.yaw() - baseline.yaw())) < 0.01f
                    && Math.abs(restored.pitch() - baseline.pitch()) < 0.01f, "no accumulating infinity offset");
            animated = infinity.next(restored, tick % 200 < 100);
            check(Math.abs(animated.pitch()) <= 89 && Math.abs(MathHelper.wrapDegrees(animated.yaw() - baseline.yaw())) <= 14.7f,
                    "bounded infinity including pitch limit");
        }
        infinity.reset();
        check(infinity.remove(baseline).equals(baseline), "infinity reset");
        check(InvisibleSeeAttached.opacityAlpha(0.34f) == 86, "invisible opacity slider");
        check(InvisibleSeeAttached.opacityAlpha(1) == 255, "opaque maximum");
        check(InvisibleSeeAttached.opacityAlpha(Float.NaN) > 0, "invalid opacity fallback");
        for (var style : new TestAura2Rotation.AimStyle[]{TestAura2Rotation.AimStyle.NORMAL, TestAura2Rotation.AimStyle.SLOW}) {
            var smooth = new TestAura2Rotation();
            var rear = smooth.turnTowards(new TestAura2Rotation.Rotation(0, 0), new TestAura2Rotation.Rotation(170, 0), 0.5f, style);
            check(Math.abs(rear.yaw()) < 3, "no rear snap " + style);
        }
        var eye = new net.minecraft.util.math.Vec3d(0, 1.6, 0);
        var box = new net.minecraft.util.math.Box(-0.3, 0, 2, 0.3, 1.8, 2.6);
        var aligned = new TestAura2Rotation.Rotation(0, 0);
        var off = new TestAura2Rotation.Rotation(30, 0);
        var inside = new TestAura2Rotation.Rotation(3, 0);
        check(TestAura2Rotation.preserveHit(aligned, off, eye, box, 2.85).equals(aligned), "noise cannot lose hittable target");
        check(TestAura2Rotation.preserveHit(aligned, inside, eye, box, 2.85).equals(inside), "variation inside hitbox retained");
        check(TestAura2Rotation.preserveHit(off, aligned, eye, box, 2.85).equals(aligned), "acquisition retained");
        check(TestAura2Rotation.preserveHit(aligned, off, eye, box, 1).equals(off), "out of reach does not freeze steering");
        var zero = new TestAura2Rotation.Rotation(0, 0);
        var burstEngine = new TestAura2Rotation();
        var rearSteps = new java.util.HashSet<Float>();
        var closeSteps = new java.util.HashSet<Float>();
        for (int tick = 0; tick < 64; tick++) {
            float rear = burstEngine.turnTowards(zero, new TestAura2Rotation.Rotation(180, 0), 0.5f).yaw();
            check(Math.abs(rear) >= 46 && Math.abs(rear) <= 126, "fast rear turn");
            rearSteps.add(rear);
            burstEngine.resetState();
            float close = burstEngine.turnTowards(zero, new TestAura2Rotation.Rotation(4, 0), 0.5f).yaw();
            check(close >= 2.55f && close <= 3.5f, "fast close convergence");
            closeSteps.add(close);
            burstEngine.resetState();
        }
        check(rearSteps.size() > 1 && closeSteps.size() > 1, "speed varies on consecutive ticks");
        for (float error : new float[]{1, 2, 4}) {
            var result = new TestAura2Rotation().turnTowards(zero, new TestAura2Rotation.Rotation(error, 0), 0.5f);
            float oldStep = Math.round(Math.max(0.5f, error * 0.32f) * 0.42f / 0.15f) * 0.15f;
            check(result.yaw() >= oldStep * 2, "near-target speed " + error);
        }
        for (var style : TestAura2Rotation.AimStyle.values())
        for (float sensitivity : new float[]{0, 0.5f, 1}) {
            float f = sensitivity * 0.6f + 0.2f;
            float gcd = f * f * f * 1.2f;
            for (var target : new TestAura2Rotation.Rotation[]{
                    new TestAura2Rotation.Rotation(4, 0),
                    new TestAura2Rotation.Rotation(0, 4),
                    new TestAura2Rotation.Rotation(-4, -3),
                    new TestAura2Rotation.Rotation(-179, 88)}) {
                var engine = new TestAura2Rotation();
                var current = target.yaw() == -179 ? new TestAura2Rotation.Rotation(179, 85) : zero;
                for (int tick = 0; tick < 120; tick++) {
                    var next = engine.turnTowards(current, target, sensitivity, style);
                    float error = MathHelper.wrapDegrees(target.yaw() - current.yaw());
                    float step = MathHelper.wrapDegrees(next.yaw() - current.yaw());
                    check(Math.abs(step) <= Math.abs(error) + gcd * 0.51f, "overshoot bounded");
                    current = next;
                }
                check(Math.abs(MathHelper.wrapDegrees(target.yaw() - current.yaw())) <= gcd * 0.51f, "yaw convergence");
                check(Math.abs(target.pitch() - current.pitch()) <= gcd * 0.51f, "pitch convergence");
            }
        }
        for (var style : TestAura2Rotation.AimStyle.values()) {
            boolean curved = false;
            for (int trial = 0; trial < 24; trial++) {
                var noisy = new TestAura2Rotation();
                var current = zero;
                var target = new TestAura2Rotation.Rotation(120, 0);
                for (int tick = 0; tick < 180; tick++) {
                    current = noisy.turnTowards(current, target, 0.5f, style);
                    curved |= Math.abs(current.pitch()) > 0.15f;
                    check(Float.isFinite(current.yaw()) && Math.abs(current.pitch()) <= 89, "finite bounded noisy pose");
                }
                check(Math.abs(MathHelper.wrapDegrees(target.yaw() - current.yaw())) <= 0.077f
                        && Math.abs(current.pitch()) <= 0.077f, "noisy trajectory converges " + style);
                noisy.resetState();
                check(noisy.turnTowards(zero, zero, 0.5f, style).equals(zero), "noise reset at rest");
            }
            check(curved, "horizontal turn has curved trajectory " + style);
        }
        var engine = new TestAura2Rotation();
        var first = engine.turnTowards(zero, new TestAura2Rotation.Rotation(60, 0), 0.5f);
        var reversed = engine.turnTowards(first, new TestAura2Rotation.Rotation(first.yaw() - 1, 0), 0.5f);
        check(MathHelper.wrapDegrees(reversed.yaw() - first.yaw()) <= 0, "no stale forward momentum after reversal");
        engine.resetState();
        check(engine.turnTowards(zero, zero, 0.5f).equals(zero), "stationary target");
        System.out.println("Close tracking passed: acceleration, axes, wraparound, sensitivity, convergence, reversal.");
    }
    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
