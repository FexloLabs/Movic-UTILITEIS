package me.flashyreese.mods.sodiumextra.compat;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.util.math.MathHelper;
/** Continuous figure-eight offset independent of target steering. */
final class AuraInfinityMotion {
    private double phase;
    private TestAura2Rotation.Rotation previous;
    private float yawNoise, pitchNoise, yawDestination, pitchDestination, appliedYaw, appliedPitch;
    private int noiseTicks;
    TestAura2Rotation.Rotation remove(TestAura2Rotation.Rotation look) {
        return new TestAura2Rotation.Rotation(MathHelper.wrapDegrees(look.yaw() - appliedYaw),
                MathHelper.clamp(look.pitch() - appliedPitch, -89, 89));
    }
    TestAura2Rotation.Rotation next(TestAura2Rotation.Rotation base, boolean tracking) {
        return next(base, tracking, 0.5f);
    }
    TestAura2Rotation.Rotation next(TestAura2Rotation.Rotation base, boolean tracking, float sensitivity) {
        var random = ThreadLocalRandom.current();
        phase = (phase + 0.12) % (Math.PI * 2);
        if (--noiseTicks <= 0) {
            yawDestination = random.nextFloat(-2.5f, 2.5f);
            pitchDestination = random.nextFloat(-1.5f, 1.5f);
            noiseTicks = random.nextInt(4, 10);
        }
        yawNoise += (yawDestination - yawNoise) * 0.3f;
        pitchNoise += (pitchDestination - pitchNoise) * 0.3f;
        var offset = offset(phase, yawNoise, pitchNoise, tracking);
        var desired = new TestAura2Rotation.Rotation(base.yaw() + offset.yaw(),
                MathHelper.clamp(base.pitch() + offset.pitch(), -89, 89));
        var output = quantize(previous == null ? base : previous, desired, sensitivity);
        appliedYaw = MathHelper.wrapDegrees(output.yaw() - base.yaw());
        appliedPitch = output.pitch() - base.pitch();
        previous = output;
        return output;
    }
    void accept(TestAura2Rotation.Rotation base, TestAura2Rotation.Rotation output) {
        appliedYaw = MathHelper.wrapDegrees(output.yaw() - base.yaw());
        appliedPitch = output.pitch() - base.pitch();
        previous = output;
    }
    static TestAura2Rotation.Rotation offset(double phase, float yawNoise, float pitchNoise, boolean tracking) {
        float scale = tracking ? 0.5f : 1.0f;
        return new TestAura2Rotation.Rotation(((float) Math.sin(phase) * 12 + yawNoise) * scale,
                ((float) Math.sin(2 * phase) * 6 + pitchNoise) * scale);
    }
    static TestAura2Rotation.Rotation quantize(TestAura2Rotation.Rotation previous,
                                               TestAura2Rotation.Rotation desired, float sensitivity) {
        float f = sensitivity * 0.6f + 0.2f;
        float step = f * f * f * 1.2f;
        float yaw = previous.yaw() + Math.round(MathHelper.wrapDegrees(desired.yaw() - previous.yaw()) / step) * step;
        float pitch = previous.pitch() + Math.round((desired.pitch() - previous.pitch()) / step) * step;
        return new TestAura2Rotation.Rotation(MathHelper.wrapDegrees(yaw), MathHelper.clamp(pitch, -89, 89));
    }
    void reset() {
        previous = null;
        phase = 0;
        yawNoise = pitchNoise = yawDestination = pitchDestination = appliedYaw = appliedPitch = 0;
        noiseTicks = 0;
    }
}
