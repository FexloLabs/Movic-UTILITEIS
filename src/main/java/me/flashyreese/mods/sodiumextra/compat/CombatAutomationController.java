package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.MaceItem;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.ThreadLocalRandom;

public final class CombatAutomationController {
    private static final float MIN_ATTACK_COOLDOWN = 1f;

    // --- TRIGGERBOT FIELDS ---
    private static boolean wasOnGround = true;
    private static long landedTime = 0L;
    private static long lastAttackTime = 0L;
    private static boolean forwardKeyReleased = false;
    private static long forwardRestoreTime = 0L;

    // --- AIMASSIST FIELDS (Wexside math engine) ---
    private static LivingEntity currentAimTarget = null;
    private static int trackedAimId = -1;
    private static int shakeTargetId = -1;
    private static int wanderTargetId = -1;
    private static long lastFrameNanos = 0L;
    private static long nextShakeNanos = 0L;
    private static boolean applied = false;
    private static float lastYaw = 0.0f;
    private static float lastPitch = 0.0f;
    private static float mouseYaw = 0.0f;
    private static float mousePitch = 0.0f;
    private static float mouseActivity = 0.0f;
    private static float yawQuantError = 0.0f;
    private static float pitchQuantError = 0.0f;
    private static float captureYawStep = 0.0f;
    private static float capturePitchStep = 0.0f;
    private static float assistGain = 0.36f;
    private static float onTargetScale = 1.0f;
    private static float magnetLock = 0.0f;
    private static float magnetAmount = 0.0f;
    private static float wanderX = 0.0f;
    private static float wanderZ = 0.0f;
    private static float shakeYaw = 0.0f;
    private static float shakePitch = 0.0f;
    private static Vec3d smoothedDelta = null;
    private static int onTargetHold = 0;

    private CombatAutomationController() {}

    public static void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null || client.interactionManager == null) {
            resetAll(client);
            return;
        }

        long now = System.currentTimeMillis();

        // 1. AimAssist: выбор цели (20 TPS)
        if (!EncryptedStrings.isTampered()
                && FeatureConfiguration.AIM_ASSIST != null && FeatureConfiguration.AIM_ASSIST.isEnabled()
                && client.currentScreen == null && !player.isSpectator() && !player.isDead()) {
            currentAimTarget = selectAimTarget(client, player);
        } else {
            currentAimTarget = null;
            if (FeatureConfiguration.AIM_ASSIST == null || !FeatureConfiguration.AIM_ASSIST.isEnabled()) {
                resetAssist();
            }
        }

        // 2. TriggerBot: W-Tap восстановление
        if (forwardKeyReleased && now >= forwardRestoreTime) {
            restoreForwardKey(client);
        }

        // Обновление таймера земли
        boolean onGround = player.isOnGround();
        if (onGround) {
            if (!wasOnGround || landedTime == 0L) {
                landedTime = now;
            }
            wasOnGround = true;
        } else {
            wasOnGround = false;
            landedTime = 0L;
        }

        // Проверка активности триггера
        if (EncryptedStrings.isTampered()
                || FeatureConfiguration.TRIGGER_BOT == null || !FeatureConfiguration.TRIGGER_BOT.isEnabled()) {
            if (forwardKeyReleased) {
                restoreForwardKey(client);
            }
            return;
        }

        // Не бьем в меню, при смерти, в спектаторе или при использовании предметов
        if (client.currentScreen != null || player.isSpectator() || player.isDead() || player.isUsingItem()) {
            return;
        }

        // Проверка булавы
        boolean isMaceSmash = isHoldingMace(player) && !onGround && player.getVelocity().y < 0.0 && player.fallDistance >= 2.5f;

        long minInterval = isMaceSmash ? 120L : 60L;
        if (now - lastAttackTime < minInterval) {
            return;
        }

        float maxRange = FeatureConfiguration.triggerRange;
        LivingEntity target = getCrosshairTarget(client, player, maxRange);
        if (target == null) {
            return;
        }

        if (!isMaceSmash) {
            if (player.getAttackCooldownProgress(0.5f) < MIN_ATTACK_COOLDOWN) {
                return;
            }
        }

        FeatureConfiguration.PassMode mode = FeatureConfiguration.triggerMode;
        if (!checkModeConditions(player, mode, onGround, now, isMaceSmash)) {
            return;
        }

        executeAttack(client, player, target, mode, onGround, now);
    }

    // =========================================================================
    // === AIMASSIST RENDER TICK (Покадровый расчёт плавной доводки 144/240 Гц) ===
    // =========================================================================
    public static void onRenderFrame(MinecraftClient client) {
        if (client == null) return;
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null) {
            resetAssist();
            return;
        }

        if (EncryptedStrings.isTampered()
                || FeatureConfiguration.AIM_ASSIST == null || !FeatureConfiguration.AIM_ASSIST.isEnabled()) {
            resetAssist();
            return;
        }

        if (client.currentScreen != null || player.isSpectator() || player.isDead()) {
            lastFrameNanos = 0L;
            resetAssist();
            return;
        }

        LivingEntity target = currentAimTarget;
        if (target == null || !target.isAlive() || target.isDead() || target.getHealth() <= 0.0f) {
            lastFrameNanos = 0L;
            resetAssist();
            return;
        }

        float dt = frameDelta();
        float yaw = player.getYaw();
        float pitch = player.getPitch();

        boolean captured = (trackedAimId != target.getId());
        if (captured) {
            trackedAimId = target.getId();
            onTargetHold = 0;
            onTargetScale = 1.0f;
            smoothedDelta = null;
            magnetLock = 0.0f;
            magnetAmount = 0.0f;
        }

        updateWander(dt, target);
        float mouseWeight = updateMouse(yaw, pitch, dt);
        rollShake(target, captured);

        Vec3d targetPoint = aimPoint(player, target);
        Vec3d eye = player.getEyePos();
        Vec3d delta = targetPoint.subtract(eye).add(wanderX, 0.0, wanderZ);

        FeatureConfiguration.AimAssistMode mode = FeatureConfiguration.aimAssistMode;
        boolean isAssist = (mode == FeatureConfiguration.AimAssistMode.ASSIST);
        boolean isMagnet = (mode == FeatureConfiguration.AimAssistMode.MAGNET);
        boolean isCapture = (mode == FeatureConfiguration.AimAssistMode.CAPTURE);
        boolean smooth = isAssist;

        Vec3d look = smooth ? smoothDelta(delta, dt, captured) : delta;
        if (!smooth) {
            smoothedDelta = null;
            onTargetHold = 0;
            onTargetScale = 1.0f;
        }

        double diffX = look.x;
        double diffY = look.y;
        double diffZ = look.z;
        double diffXZ = Math.sqrt(diffX * diffX + diffZ * diffZ);
        float targetYaw = (float) Math.toDegrees(Math.atan2(diffZ, diffX)) - 90.0f;

        Box box = target.getBoundingBox();
        float topPitch = (float) -Math.toDegrees(Math.atan2(box.maxY - eye.y - 0.08, diffXZ));
        float bottomPitch = (float) -Math.toDegrees(Math.atan2(box.minY - eye.y + 0.18, diffXZ));
        float rawPitch = (float) -Math.toDegrees(Math.atan2(diffY, diffXZ));
        float targetPitch = Math.max(topPitch, Math.min(bottomPitch, rawPitch));

        float yawDelta = MathHelper.wrapDegrees(targetYaw - yaw);
        float pitchDelta = MathHelper.wrapDegrees(targetPitch - pitch);

        float baseSpeed = FeatureConfiguration.aimAssistSpeed;
        float yawCap = Math.max(1.0f, baseSpeed) * 2.8f;
        float pitchCap = Math.max(1.0f, baseSpeed * 0.65f) * 2.2f;

        float yawFactor = expApproach(dt, 2.8f, Math.max(0.0f, Math.min(4.2f, baseSpeed / 60.0f)) * 4.4f);
        float pitchFactor = expApproach(dt, 2.4f, Math.max(0.0f, Math.min(4.4f, (baseSpeed * 0.65f) / 30.0f)) * 3.8f);

        float yawStep = Math.max(-yawCap * dt, Math.min(yawCap * dt, yawDelta * yawFactor));
        float pitchStep = Math.max(-pitchCap * dt, Math.min(pitchCap * dt, pitchDelta * pitchFactor));

        float nextYaw;
        float nextPitch;

        if (isMagnet) {
            boolean onTarget = isLookingAt(player, target, yaw, pitch);
            float[] mag = magnetAim(yaw, pitch, yawDelta, pitchDelta, dt, captured, onTarget);
            nextYaw = mag[0];
            nextPitch = mag[1];
        } else if (isCapture) {
            if (captured) {
                captureYawStep = 0.0f;
                capturePitchStep = 0.0f;
            }
            float error = Math.abs(yawDelta) + Math.abs(pitchDelta) * 0.7f;
            float zone = 20.0f;
            float t = Math.max(0.0f, Math.min(1.0f, error / zone));
            float speed = MathHelper.lerp(t, 25.0f, Math.max(1.0f, baseSpeed));
            float capYaw = speed * 2.8f;
            float capPitch = speed * 2.2f;
            float captureYawFactor = expApproach(dt, 2.8f, Math.max(0.0f, Math.min(4.2f, speed / 60.0f)) * 4.4f);
            float capturePitchFactor = expApproach(dt, 2.4f, Math.max(0.0f, Math.min(4.4f, speed / 30.0f)) * 3.8f);
            float stepYaw = Math.max(-capYaw * dt, Math.min(capYaw * dt, yawDelta * captureYawFactor));
            float stepPitch = Math.max(-capPitch * dt, Math.min(capPitch * dt, pitchDelta * capturePitchFactor));
            stepYaw = stepYaw * 0.7f + captureYawStep * 0.3f;
            stepPitch = stepPitch * 0.7f + capturePitchStep * 0.3f;
            captureYawStep = stepYaw;
            capturePitchStep = stepPitch;
            nextYaw = yaw + stepYaw;
            nextPitch = pitch + stepPitch;
        } else { // ASSIST
            float gain = calcAssistGain(yawDelta, pitchDelta, mouseWeight);
            assistGain = captured ? gain : MathHelper.lerp(Math.max(0.12f, Math.min(0.5f, expApproach(dt, 0.0f, 16.0f))), assistGain, gain);
            boolean onTarget = Math.abs(yawDelta) < 1.2f && Math.abs(pitchDelta) < 1.2f;
            if (onTarget) {
                onTargetHold = 5;
            } else if (onTargetHold > 0) {
                --onTargetHold;
            }
            float scale = (onTarget || onTargetHold > 0) ? onTargetShakeScale() : 1.0f;
            onTargetScale = captured ? scale : MathHelper.lerp(Math.max(0.04f, Math.min(0.22f, expApproach(dt, 0.0f, 8.0f))), onTargetScale, scale);
            nextYaw = yaw + yawStep * onTargetScale * assistGain;
            nextPitch = pitch + pitchStep * onTargetScale * assistGain;
        }

        double frameStep = getSensitivityStep(client);
        nextYaw = quantize(yaw, nextYaw, frameStep, true);
        nextPitch = Math.max(-90.0f, Math.min(90.0f, quantize(pitch, Math.max(-90.0f, Math.min(90.0f, nextPitch)), frameStep, false)));

        player.setYaw(nextYaw);
        player.setPitch(nextPitch);
        lastYaw = nextYaw;
        lastPitch = nextPitch;
        applied = true;
    }

    // --- АЛГОРИТМЫ WEXSIDE ДЛЯ AIMASSIST ---
    private static LivingEntity selectAimTarget(MinecraftClient client, ClientPlayerEntity player) {
        if (client.world == null) return null;
        float maxRange = FeatureConfiguration.aimAssistRange;
        float maxFov = FeatureConfiguration.aimAssistFov * 0.5f;
        Vec3d eye = player.getEyePos();
        Vec3d lookVec = player.getRotationVec(1.0f);

        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;

        for (Entity entity : client.world.getEntities()) {
            if (!(entity instanceof LivingEntity living)) continue;
            if (living == player || living instanceof ArmorStandEntity) continue;
            if (!living.isAlive() || living.isDead() || living.getHealth() <= 0.0f) continue;
            if (living instanceof PlayerEntity p && (p.isCreative() || p.isSpectator())) continue;

            double dist = eye.distanceTo(living.getEyePos());
            if (dist > maxRange) continue;

            Box box = living.getBoundingBox();
            double targetY = box.minY + (box.maxY - box.minY) * FeatureConfiguration.aimTargetPart.heightRatio;
            Vec3d targetPoint = new Vec3d(box.getCenter().x, targetY, box.getCenter().z);

            Vec3d toTarget = targetPoint.subtract(eye);
            double len = toTarget.length();
            if (len < 0.001) continue;
            Vec3d dir = toTarget.multiply(1.0 / len);

            double dot = lookVec.dotProduct(dir);
            double angleDeg = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
            if (angleDeg > maxFov) continue;

            if (!player.canSee(living)) {
                HitResult hit = client.world.raycast(new net.minecraft.world.RaycastContext(
                        eye, targetPoint,
                        net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
                        net.minecraft.world.RaycastContext.FluidHandling.NONE,
                        player
                ));
                if (hit != null && hit.getType() != HitResult.Type.MISS) {
                    continue;
                }
            }

            double score = angleDeg * 0.8 + dist * 1.5;
            if (score < bestScore) {
                bestScore = score;
                best = living;
            }
        }
        return best;
    }

    private static float frameDelta() {
        long now = System.nanoTime();
        if (lastFrameNanos == 0L) {
            lastFrameNanos = now;
            return 0.016666668f;
        }
        float dt = (float) (now - lastFrameNanos) / 1.0E9f;
        lastFrameNanos = now;
        return Math.max(0.004166667f, Math.min(0.033333335f, dt));
    }

    private static double getSensitivityStep(MinecraftClient client) {
        if (client == null || client.options == null) return 0.15;
        try {
            double sens = client.options.getMouseSensitivity().getValue();
            double f = sens * 0.6 + 0.2;
            return f * f * f * 8.0 * 0.15;
        } catch (Throwable ignored) {
            return 0.15;
        }
    }

    private static float quantize(float from, float to, double step, boolean yawAxis) {
        if (step <= 0.0) return to;
        float error = yawAxis ? yawQuantError : pitchQuantError;
        float delta = to - from + error;
        float snapped = (float) (Math.round((double) delta / step) * step);
        float leftover = Math.max((float) -step, Math.min((float) step, delta - snapped));
        if (yawAxis) {
            yawQuantError = leftover;
        } else {
            pitchQuantError = leftover;
        }
        return from + snapped;
    }

    private static float expApproach(float dt, float base, float extra) {
        return 1.0f - (float) Math.exp(-dt * (base + extra));
    }

    private static Vec3d smoothDelta(Vec3d delta, float dt, boolean captured) {
        if (captured || smoothedDelta == null) {
            smoothedDelta = delta;
            return delta;
        }
        float t = Math.max(0.06f, Math.min(0.28f, expApproach(dt, 0.0f, 13.0f)));
        smoothedDelta = smoothedDelta.add(delta.subtract(smoothedDelta).multiply(t));
        return smoothedDelta;
    }

    private static float updateMouse(float yaw, float pitch, float dt) {
        if (!applied) {
            mouseYaw = 0.0f;
            mousePitch = 0.0f;
            mouseActivity = 0.0f;
            return 0.0f;
        }
        mouseYaw = MathHelper.wrapDegrees(yaw - lastYaw);
        mousePitch = Math.max(-45.0f, Math.min(45.0f, pitch - lastPitch));
        float deadzone = 0.015f;
        float motion = Math.abs(mouseYaw) + Math.abs(mousePitch) * 1.35f;
        float active = Math.max(0.0f, Math.min(1.0f, (motion - deadzone) / 0.62f));
        mouseActivity = MathHelper.lerp(Math.max(0.16f, Math.min(0.48f, expApproach(dt, 0.0f, 18.0f))), mouseActivity, active);
        return mouseActivity;
    }

    private static void rollShake(LivingEntity entity, boolean captured) {
        long now = System.nanoTime();
        if (!captured && shakeTargetId == entity.getId() && now < nextShakeNanos) {
            return;
        }
        shakeTargetId = entity.getId();
        float strength = Math.max(0.0f, Math.min(1.0f, FeatureConfiguration.aimAssistShake / 10.0f));
        if (strength <= 0.0f) {
            shakeYaw = 0.0f;
            shakePitch = 0.0f;
            return;
        }
        float yawRange = strength * 0.042f;
        float pitchRange = strength * 0.032f;
        shakeYaw = ThreadLocalRandom.current().nextFloat(-yawRange, yawRange);
        shakePitch = ThreadLocalRandom.current().nextFloat(-pitchRange, pitchRange);
        nextShakeNanos = now + ThreadLocalRandom.current().nextLong(340000000L, 760000000L);
    }

    private static void updateWander(float dt, LivingEntity target) {
        int id = target.getId();
        if (wanderTargetId != id) {
            wanderX = 0.0f;
            wanderZ = 0.0f;
            wanderTargetId = id;
        }
        float strength = Math.max(0.0f, Math.min(10.0f, FeatureConfiguration.aimAssistShake));
        if (strength <= 0.001f) {
            wanderX = 0.0f;
            wanderZ = 0.0f;
            return;
        }
        double time = (double) System.nanoTime() * 1.0E-9;
        float phase = (float) (id & 0x3FF) * 0.173f;
        float amplitude = strength * 0.013f;
        float x = (float) (Math.sin(time * 1.47 + (double) phase) + Math.sin(time * 2.13 + (double) (phase * 0.41f)) * 0.32) * amplitude;
        float z = (float) (Math.cos(time * 1.31 + (double) (phase * 0.7f)) + Math.sin(time * 1.91 + (double) phase + 1.4) * 0.28) * amplitude;
        float t = Math.max(0.025f, Math.min(0.16f, expApproach(dt, 0.0f, 5.2f)));
        wanderX = MathHelper.lerp(t, wanderX, Math.max(-amplitude, Math.min(amplitude, x)));
        wanderZ = MathHelper.lerp(t, wanderZ, Math.max(-amplitude, Math.min(amplitude, z)));
    }

    private static Vec3d aimPoint(ClientPlayerEntity player, LivingEntity entity) {
        Box box = entity.getBoundingBox();
        Vec3d center = box.getCenter();
        Vec3d eye = player.getEyePos();
        Vec3d offset = new Vec3d(center.x - eye.x, 0.0, center.z - eye.z);
        Vec3d side = offset.lengthSquared() > 1.0E-5 ? new Vec3d(-offset.z, 0.0, offset.x).normalize() : Vec3d.ZERO;
        float strength = Math.max(0.0f, Math.min(1.0f, FeatureConfiguration.aimAssistShake / 10.0f));
        float wobble = (float) Math.sin((double) System.nanoTime() * 1.0E-9 * 1.35 + (double) ((float) entity.getId() * 0.37f)) * 0.006f * strength;
        float heightRatio = FeatureConfiguration.aimTargetPart.heightRatio;
        double y = box.minY + (entity.getHeight() * heightRatio) + (double) shakePitch;
        return new Vec3d(
                center.x + side.x * (double) (shakeYaw + wobble),
                Math.max(box.minY + 0.18, Math.min(box.maxY - 0.08, y)),
                center.z + side.z * (double) (shakeYaw + wobble)
        );
    }

    private static float onTargetShakeScale() {
        return Math.max(0.0f, Math.min(0.22f, Math.max(0.0f, Math.min(10.0f, FeatureConfiguration.aimAssistShake)) / 10.0f * 0.22f));
    }

    private static float calcAssistGain(float yawDelta, float pitchDelta, float mouseWeight) {
        float mouse = Math.abs(mouseYaw) + Math.abs(mousePitch) * 1.35f;
        if (mouse <= 0.002f) {
            return 0.36f;
        }
        float aligned = mouseYaw * yawDelta + mousePitch * pitchDelta * 0.72f;
        float step = Math.max(0.001f, Math.abs(yawDelta) + Math.abs(pitchDelta) * 0.72f);
        float match = Math.max(-1.0f, Math.min(1.0f, aligned / Math.max(0.001f, mouse * step)));
        float scale = match > 0.0f ? MathHelper.lerp(match, 0.62f, 1.0f) : 0.3f;
        return Math.max(0.24f, Math.min(1.22f, (0.42f + mouseWeight * 0.86f) * scale));
    }

    private static boolean isLookingAt(ClientPlayerEntity player, LivingEntity entity, float yaw, float pitch) {
        Vec3d eye = player.getEyePos();
        float dist = (float) eye.distanceTo(entity.getEyePos()) + 1.0f;
        float f = -yaw * 0.017453292f - (float) Math.PI;
        float g = -pitch * 0.017453292f;
        float h = -MathHelper.cos(g);
        float i = MathHelper.sin(g);
        float j = MathHelper.sin(f) * h;
        float k = MathHelper.cos(f) * h;
        Vec3d lookVec = new Vec3d(j, i, k);
        Vec3d end = eye.add(lookVec.multiply(dist));
        return entity.getBoundingBox().expand(0.12).raycast(eye, end).isPresent();
    }

    private static float[] magnetAim(float yaw, float pitch, float yawDelta, float pitchDelta, float dt, boolean captured, boolean onTarget) {
        if (captured) {
            magnetLock = 0.0f;
            magnetAmount = 0.0f;
        }
        float mouse = Math.abs(mouseYaw) + Math.abs(mousePitch);
        float deadzone = 0.02f;
        if (mouse < deadzone) {
            magnetAmount *= 0.6f;
            return new float[]{yaw, pitch};
        }
        float absYaw = Math.abs(yawDelta);
        float absPitch = Math.abs(pitchDelta);
        float error = absYaw + absPitch * 0.62f;
        float fov = Math.max(24.0f, Math.min(180.0f, FeatureConfiguration.aimAssistFov * 0.5f));
        if (!onTarget && error > fov) {
            magnetAmount *= 0.6f;
            return new float[]{yaw, pitch};
        }
        float step = Math.max(0.001f, absYaw + absPitch);
        float aligned = mouseYaw * yawDelta + mousePitch * pitchDelta;
        float match = Math.max(0.0f, Math.min(1.0f, aligned / (mouse * step)));
        float lock = onTarget ? Math.max(0.35f, Math.min(1.0f, 1.0f - error / 8.5f)) : 0.0f;
        magnetLock = MathHelper.lerp(Math.max(0.02f, Math.min(onTarget ? 0.2f : 0.12f, expApproach(dt, 0.0f, onTarget ? 7.5f : 4.2f))), magnetLock, lock);

        float strength = 1.0f;
        float yawScale = Math.max(0.5f, Math.min(3.0f, FeatureConfiguration.aimAssistSpeed / 60.0f));
        float wanted = Math.max(0.0f, Math.min(0.95f, 0.42f * yawScale * strength)) * match * MathHelper.lerp(magnetLock, 1.0f, 0.45f);
        float approach = wanted > magnetAmount
                ? Math.max(0.2f, Math.min(0.85f, expApproach(dt, 0.0f, 42.0f)))
                : Math.max(0.08f, Math.min(0.4f, expApproach(dt, 0.0f, 12.0f)));
        magnetAmount = MathHelper.lerp(approach, magnetAmount, wanted);

        float addYaw = yawDelta * magnetAmount;
        float addPitch = pitchDelta * magnetAmount * 0.92f;
        float clampScale = Math.max(0.3f, Math.min(1.7f, 0.85f * strength));
        float yawLimit = Math.abs(mouseYaw) * clampScale;
        float pitchLimit = Math.abs(mousePitch) * clampScale + Math.abs(mouseYaw) * 0.12f;

        addYaw = clampToDelta(Math.max(-yawLimit, Math.min(yawLimit, addYaw)), yawDelta);
        addPitch = clampToDelta(Math.max(-pitchLimit, Math.min(pitchLimit, addPitch)), pitchDelta);
        return new float[]{yaw + addYaw, pitch + addPitch};
    }

    private static float clampToDelta(float value, float delta) {
        float abs = Math.abs(delta);
        return abs <= 0.001f ? 0.0f : Math.max(-abs, Math.min(abs, value));
    }

    public static void resetAssist() {
        wanderTargetId = -1;
        wanderX = 0.0f;
        wanderZ = 0.0f;
        trackedAimId = -1;
        onTargetHold = 0;
        onTargetScale = 1.0f;
        assistGain = 0.36f;
        captureYawStep = 0.0f;
        capturePitchStep = 0.0f;
        smoothedDelta = null;
        shakeTargetId = -1;
        nextShakeNanos = 0L;
        shakeYaw = 0.0f;
        shakePitch = 0.0f;
        magnetLock = 0.0f;
        magnetAmount = 0.0f;
        lastYaw = 0.0f;
        lastPitch = 0.0f;
        mouseYaw = 0.0f;
        mousePitch = 0.0f;
        mouseActivity = 0.0f;
        applied = false;
        yawQuantError = 0.0f;
        pitchQuantError = 0.0f;
        currentAimTarget = null;
    }

    // =========================================================================
    // === TRIGGERBOT МЕТОДЫ ===
    // =========================================================================
    private static boolean isHoldingMace(ClientPlayerEntity player) {
        if (player == null) return false;
        ItemStack stack = player.getMainHandStack();
        if (stack == null || stack.isEmpty()) return false;
        return stack.isOf(Items.MACE) || stack.getItem() instanceof MaceItem;
    }

    private static boolean checkModeConditions(ClientPlayerEntity player, FeatureConfiguration.PassMode mode,
                                               boolean onGround, long now, boolean isMaceSmash) {
        if (isMaceSmash) {
            return true;
        }

        boolean isFallingCrit = !onGround && player.getVelocity().y < 0.0 && player.fallDistance > 0.0f
                && !player.isTouchingWater() && !player.isSubmergedInWater()
                && !player.isClimbing() && !player.hasVehicle()
                && !player.hasStatusEffect(StatusEffects.BLINDNESS) && !player.getAbilities().flying;

        if (mode == FeatureConfiguration.PassMode.ONLY_CRIT) {
            return isFallingCrit;
        } else if (mode == FeatureConfiguration.PassMode.SMART) {
            if (!onGround) {
                return isFallingCrit;
            } else {
                return (now - landedTime) >= 50L;
            }
        } else { // WTAP
            return true;
        }
    }

    private static void executeAttack(MinecraftClient client, ClientPlayerEntity player, LivingEntity target,
                                      FeatureConfiguration.PassMode mode, boolean onGround, long now) {
        TargetEspFeature.onAttack(target);
        client.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);
        lastAttackTime = now;

        if (onGround && landedTime > 0L && now - landedTime >= 400L
                && player.isSprinting() && client.options != null
                && (mode == FeatureConfiguration.PassMode.WTAP || mode == FeatureConfiguration.PassMode.SMART)) {
            client.options.forwardKey.setPressed(false);
            forwardKeyReleased = true;
            forwardRestoreTime = now + ThreadLocalRandom.current().nextLong(45, 70);
        }
    }

    private static LivingEntity getCrosshairTarget(MinecraftClient client, ClientPlayerEntity player, float maxRange) {
        double reach = Math.min(3.0, maxRange);
        Vec3d eye = player.getEyePos();
        Vec3d look = player.getRotationVec(1.0f);
        Vec3d end = eye.add(look.multiply(reach));
        HitResult blockHit = player.raycast(reach, 1.0f, false);
        double distanceSq = blockHit.getType() == HitResult.Type.MISS
                ? reach * reach : eye.squaredDistanceTo(blockHit.getPos());
        EntityHitResult hit = ProjectileUtil.raycast(player, eye, end,
                player.getBoundingBox().stretch(look.multiply(reach)).expand(1.0),
                entity -> entity instanceof LivingEntity living
                        && living != player && !(living instanceof ArmorStandEntity)
                        && living.isAlive() && !living.isDead() && living.getHealth() > 0.0f
                        && (!(living instanceof PlayerEntity p) || (!p.isCreative() && !p.isSpectator())),
                distanceSq);
        return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
    }

    private static void restoreForwardKey(MinecraftClient client) {
        forwardKeyReleased = false;
        forwardRestoreTime = 0L;
        if (client != null && client.options != null && client.getWindow() != null) {
            long handle = client.getWindow().getHandle();
            KeyBinding key = client.options.forwardKey;
            InputUtil.Key boundKey = InputUtil.fromTranslationKey(key.getBoundKeyTranslationKey());
            boolean physicallyHeld = false;
            if (boundKey.getCategory() == InputUtil.Type.KEYSYM && boundKey.getCode() >= 0) {
                physicallyHeld = GLFW.glfwGetKey(handle, boundKey.getCode()) == GLFW.GLFW_PRESS;
            } else if (boundKey.getCategory() == InputUtil.Type.MOUSE && boundKey.getCode() >= 0) {
                physicallyHeld = GLFW.glfwGetMouseButton(handle, boundKey.getCode()) == GLFW.GLFW_PRESS;
            }
            key.setPressed(physicallyHeld);
        }
    }

    private static void resetAll(MinecraftClient client) {
        wasOnGround = false;
        landedTime = 0L;
        if (forwardKeyReleased) {
            restoreForwardKey(client);
        }
        resetAssist();
    }
}
