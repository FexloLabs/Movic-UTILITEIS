package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import java.util.concurrent.ThreadLocalRandom;

/** Shared rotation smoothing for AuraFarm and TestSilentAura. */
final class TestAura2Rotation {
    enum AimStyle {
        AGGRESSIVE("Агрессивная", 0.85f), NORMAL("Обычная", 0.45f), SLOW("Медленная", 0.23f);
        final String label;
        final float speed;
        AimStyle(String label, float speed) { this.label = label; this.speed = speed; }
    }
    private long lastProcessTime;
    private float smoothYawVelocity;
    private float smoothPitchVelocity;
    private float curveNoise;
    private float curveDestination;
    private float paceNoise;
    private float paceDestination;
    private int noiseTicks;
    private static final float FAST_TRACKING_ANGLE = 8.0f;

    public Rotation process(Rotation current, Rotation target, Vec3d vec, Entity entity, AimStyle style) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (player == null) {
            return target;
        }

        long now = System.currentTimeMillis();
        if (now - lastProcessTime > 300L) {
            resetState();
        }
        lastProcessTime = now;

        if (entity == null) return current;
        float sensitivity = client.options.getMouseSensitivity().getValue().floatValue();
        Rotation next = turnTowards(current, target, sensitivity, style);
        Rotation stable = preserveHit(current, next, player.getEyePos(), entity.getBoundingBox(),
                Math.min(2.85, player.getEntityInteractionRange()));
        if (stable != next) {
            smoothYawVelocity = 0;
            smoothPitchVelocity = 0;
        }
        return stable;
    }

    Rotation turnTowards(Rotation current, Rotation target, float sensitivity) {
        return turnTowards(current, target, sensitivity, AimStyle.AGGRESSIVE);
    }
    Rotation turnTowards(Rotation current, Rotation target, float sensitivity, AimStyle style) {
        var random = ThreadLocalRandom.current();
        float speedScale = random.nextFloat(0.82f, 1.20f);
        float deltaYaw = MathHelper.wrapDegrees(target.yaw() - current.yaw());
        float deltaPitch = MathHelper.clamp(target.pitch(), -89.0f, 89.0f) - current.pitch();
        float distance = (float) Math.hypot(deltaYaw, deltaPitch);
        if (distance < 1.0e-6f) {
            smoothYawVelocity = 0.0f;
            smoothPitchVelocity = 0.0f;
            return current;
        }

        float proximity = MathHelper.clamp(1.0f - distance / FAST_TRACKING_ANGLE, 0.0f, 1.0f);
        float closeTracking = proximity * proximity * (3.0f - 2.0f * proximity);
        float targetSpeed = Math.min(27.0f, Math.max(0.55f, distance * 0.36f)) * speedScale;
        float desiredYawVelocity = (deltaYaw / distance) * Math.min(Math.abs(deltaYaw), targetSpeed);
        float desiredPitchVelocity = (deltaPitch / distance) * Math.min(Math.abs(deltaPitch), targetSpeed * 0.70f);

        // Blend into faster convergence near the module's aim, without a speed jump at the boundary.
        desiredYawVelocity = MathHelper.lerp(closeTracking, desiredYawVelocity, deltaYaw * 0.92f);
        desiredPitchVelocity = MathHelper.lerp(closeTracking, desiredPitchVelocity, deltaPitch * 0.92f);
        float response = MathHelper.clamp(MathHelper.lerp(closeTracking, 0.46f, 0.82f) * speedScale, 0.0f, 0.95f);
        if (style == AimStyle.AGGRESSIVE && Math.abs(deltaYaw) >= 90.0f) {
            float turnSpeed = random.nextFloat(70.0f, 130.0f);
            desiredYawVelocity = deltaYaw / distance * Math.min(distance, turnSpeed);
            desiredPitchVelocity = deltaPitch / distance * Math.min(distance, turnSpeed);
            response = random.nextFloat(0.90f, 1.0f);
        } else if (style == AimStyle.AGGRESSIVE && distance <= FAST_TRACKING_ANGLE) {
            float convergence = random.nextFloat(0.85f, 1.0f);
            desiredYawVelocity = deltaYaw * convergence;
            desiredPitchVelocity = deltaPitch * convergence;
            response = random.nextFloat(0.90f, 1.0f);
        }
        if (--noiseTicks <= 0) {
            curveDestination = random.nextFloat(-1.0f, 1.0f);
            paceDestination = random.nextFloat(-1.0f, 1.0f);
            noiseTicks = random.nextInt(3, 8);
        }
        curveNoise += (curveDestination - curveNoise) * 0.45f;
        paceNoise += (paceDestination - paceNoise) * 0.35f;
        // Fade out near the aim point so noise cannot prevent final convergence.
        float noiseFade = MathHelper.clamp((distance - 5.0f) / 15.0f, 0.0f, 1.0f);
        noiseFade = noiseFade * noiseFade * (3.0f - 2.0f * noiseFade);
        float pace = 1.0f + paceNoise * 0.35f * noiseFade;
        desiredYawVelocity *= pace;
        desiredPitchVelocity *= pace;
        desiredYawVelocity *= style.speed;
        desiredPitchVelocity *= style.speed;
        float acceleration = style == AimStyle.AGGRESSIVE ? Float.MAX_VALUE
                : style == AimStyle.NORMAL ? 2.0f : 0.8f;
        smoothYawVelocity += MathHelper.clamp((desiredYawVelocity - smoothYawVelocity) * response, -acceleration, acceleration);
        smoothPitchVelocity += MathHelper.clamp((desiredPitchVelocity - smoothPitchVelocity) * response, -acceleration, acceleration);

        // Discard momentum that would turn away from or run past the target.
        smoothYawVelocity = MathHelper.clamp(smoothYawVelocity, Math.min(0.0f, deltaYaw), Math.max(0.0f, deltaYaw));
        smoothPitchVelocity = MathHelper.clamp(smoothPitchVelocity, Math.min(0.0f, deltaPitch), Math.max(0.0f, deltaPitch));

        // A perpendicular component bends even a purely horizontal or vertical turn.
        float curve = curveNoise * Math.min(6.0f, distance * 0.14f) * style.speed * noiseFade;
        float combinedYaw = smoothYawVelocity - deltaPitch / distance * curve;
        float combinedPitch = smoothPitchVelocity + deltaYaw / distance * curve;
        float f = sensitivity * 0.6f + 0.2f;
        float gcd = f * f * f * 8.0f * 0.15f;
        if (gcd > 1e-5f) {
            combinedYaw = quantizeStep(combinedYaw, deltaYaw, gcd);
            combinedPitch = quantizeStep(combinedPitch, deltaPitch, gcd);
        }

        return new Rotation(
                MathHelper.wrapDegrees(current.yaw() + combinedYaw),
                MathHelper.clamp(current.pitch() + combinedPitch, -89.0f, 89.0f));
    }

    static Rotation preserveHit(Rotation current, Rotation next, Vec3d eye,
                                net.minecraft.util.math.Box box, double reach) {
        if (hitsBox(current, eye, box, reach) && !hitsBox(next, eye, box, reach)) return current;
        return next;
    }

    private static boolean hitsBox(Rotation look, Vec3d eye, net.minecraft.util.math.Box box, double reach) {
        return box.contains(eye) || box.raycast(eye,
                eye.add(Vec3d.fromPolar(look.pitch(), look.yaw()).multiply(reach))).isPresent();
    }

    private static float quantizeStep(float velocity, float remaining, float gcd) {
        float step = Math.round(velocity / gcd) * gcd;
        // Avoid stalling slow profiles before the nearest mouse increment.
        if (step == 0 && Math.abs(remaining) > gcd * 0.5f && velocity * remaining > 0) {
            return Math.copySign(gcd, remaining);
        }
        return step;
    }
    void resetState() {
        curveNoise = 0.0f;
        curveDestination = 0.0f;
        paceNoise = 0.0f;
        paceDestination = 0.0f;
        noiseTicks = 0;
        lastProcessTime = 0L;
        smoothYawVelocity = 0.0f;
        smoothPitchVelocity = 0.0f;
    }

    public int resetThreshold() {
        return 25;
    }

    public Vec3d randomValue() {
        return Vec3d.ZERO;
    }

    record Rotation(float yaw, float pitch) {
        float getYaw() { return yaw; }
        float getPitch() { return pitch; }
    }
}
