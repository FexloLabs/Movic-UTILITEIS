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
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.ThreadLocalRandom;

public final class EntityLightTracker {
    private static long lastAttackTime = 0L;
    private static long attackDelay = 35L;
    private static float nextCooldownProgress = 0.91f;
    private static long landedTime = 0L;
    private static boolean wasOnGround = true;
    private static boolean sprintDropped = false;
    private static long sprintRestoreTime = 0L;

    private EntityLightTracker() {}

    public static void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null || client.interactionManager == null || client.getWindow() == null) {
            if (sprintDropped) restoreMovementKeys(client);
            return;
        }

        long now = System.currentTimeMillis();
        boolean onGround = player.isOnGround();
        if (onGround && !wasOnGround) {
            landedTime = now;
        }
        wasOnGround = onGround;

        if (sprintDropped && now >= sprintRestoreTime) {
            restoreMovementKeys(client);
        }

        if (SodiumCompatInitializer.panicMode || StrVault.isTampered()
                || RenderConfiguration.TRIGGER == null || !RenderConfiguration.TRIGGER.isEnabled()) {
            if (sprintDropped) restoreMovementKeys(client);
            return;
        }

        if (client.currentScreen != null || player.isSpectator() || player.isDead() || player.isUsingItem()) {
            return;
        }

        float maxRange = RenderConfiguration.triggerRange;
        Entity target = findCrosshairTarget(client, player, maxRange);
        if (target == null) {
            return;
        }

        float cooldown = player.getAttackCooldownProgress(0.5f);
        RenderConfiguration.TriggerMode mode = RenderConfiguration.triggerMode;

        boolean fallingWindow = !onGround && player.fallDistance > 0.02f && player.getVelocity().y < -0.02
                && !player.isTouchingWater() && !player.isSubmergedInWater()
                && !player.isClimbing() && !player.hasVehicle()
                && !player.hasStatusEffect(StatusEffects.BLINDNESS) && !player.getAbilities().flying;

        if (fallingWindow && cooldown >= 0.80f && player.isSprinting()) {
            dropSprintCleanly(client, player, now, 65, 105);
        }

        if (cooldown < nextCooldownProgress) {
            return;
        }
        if (now - lastAttackTime < attackDelay) {
            return;
        }

        boolean canCritNow = !onGround && player.fallDistance > 0.06f && player.getVelocity().y < -0.04
                && !player.isTouchingWater() && !player.isSubmergedInWater()
                && !player.isClimbing() && !player.hasVehicle()
                && !player.hasStatusEffect(StatusEffects.BLINDNESS) && !player.getAbilities().flying;

        ThreadLocalRandom rng = ThreadLocalRandom.current();

        if (mode == RenderConfiguration.TriggerMode.ONLY_CRIT) {
            if (!canCritNow) {
                return;
            }
            if (player.isSprinting()) {
                dropSprintCleanly(client, player, now, 55, 95);
            }
            executeAttack(client, player, target, now, rng.nextLong(12, 32), rng);
        } else if (mode == RenderConfiguration.TriggerMode.SMART) {
            if (!onGround) {
                if (!canCritNow) {
                    return;
                }
                if (player.isSprinting()) {
                    dropSprintCleanly(client, player, now, 55, 95);
                }
                executeAttack(client, player, target, now, rng.nextLong(12, 32), rng);
            } else {
                if ((now - landedTime) >= 200L && !client.options.jumpKey.isPressed()) {
                    executeAttack(client, player, target, now, rng.nextLong(35, 85), rng);
                    dropSprintCleanly(client, player, now, 55, 95);
                }
            }
        } else if (mode == RenderConfiguration.TriggerMode.WTAP) {
            if (!onGround) {
                if (player.getVelocity().y > -0.02 && !canCritNow) {
                    return;
                }
                if (player.isSprinting()) {
                    dropSprintCleanly(client, player, now, 55, 95);
                }
                executeAttack(client, player, target, now, rng.nextLong(15, 38), rng);
            } else {
                executeAttack(client, player, target, now, rng.nextLong(25, 65), rng);
                dropSprintCleanly(client, player, now, 55, 100);
            }
        }
    }

    private static void executeAttack(MinecraftClient client, ClientPlayerEntity player, Entity target,
                                      long now, long nextDelayMs, ThreadLocalRandom rng) {
        client.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);
        lastAttackTime = now;
        attackDelay = nextDelayMs;
        nextCooldownProgress = 0.89f + rng.nextFloat() * 0.07f;
    }

    private static void dropSprintCleanly(MinecraftClient client, ClientPlayerEntity player, long now, long minMs, long maxMs) {
        if (client.options != null) {
            client.options.forwardKey.setPressed(false);
            client.options.sprintKey.setPressed(false);
        }
        player.setSprinting(false);
        sprintDropped = true;
        sprintRestoreTime = now + ThreadLocalRandom.current().nextLong(minMs, maxMs);
    }

    private static void restoreMovementKeys(MinecraftClient client) {
        sprintDropped = false;
        sprintRestoreTime = 0L;
        if (client == null || client.options == null || client.getWindow() == null || client.currentScreen != null) {
            return;
        }
        long handle = client.getWindow().getHandle();
        if (isPhysicalKeyDown(handle, client.options.forwardKey)) {
            client.options.forwardKey.setPressed(true);
        }
        if (isPhysicalKeyDown(handle, client.options.sprintKey)) {
            client.options.sprintKey.setPressed(true);
        }
    }

    private static boolean isPhysicalKeyDown(long windowHandle, KeyBinding keyBinding) {
        try {
            InputUtil.Key key = InputUtil.fromTranslationKey(keyBinding.getBoundKeyTranslationKey());
            if (key.getCategory() == InputUtil.Type.KEYSYM && key.getCode() >= 0) {
                return GLFW.glfwGetKey(windowHandle, key.getCode()) == GLFW.GLFW_PRESS;
            } else if (key.getCategory() == InputUtil.Type.MOUSE && key.getCode() >= 0) {
                return GLFW.glfwGetMouseButton(windowHandle, key.getCode()) == GLFW.GLFW_PRESS;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static Entity findCrosshairTarget(MinecraftClient client, ClientPlayerEntity player, float maxRange) {
        Entity candidate = null;
        HitResult hit = client.crosshairTarget;
        if (hit != null && hit.getType() == HitResult.Type.ENTITY) {
            candidate = ((EntityHitResult) hit).getEntity();
        } else if (hit == null || hit.getType() == HitResult.Type.MISS) {
            Vec3d eyePos = player.getEyePos();
            Vec3d lookVec = player.getRotationVec(1.0F);
            Vec3d endPos = eyePos.add(lookVec.multiply(maxRange));
            Box searchBox = player.getBoundingBox().stretch(lookVec.multiply(maxRange)).expand(1.0D, 1.0D, 1.0D);
            EntityHitResult ehr = ProjectileUtil.raycast(
                    player,
                    eyePos,
                    endPos,
                    searchBox,
                    e -> !e.isSpectator() && e.canHit(),
                    (double) maxRange * (double) maxRange
            );
            if (ehr != null) {
                candidate = ehr.getEntity();
            }
        }

        if (!(candidate instanceof LivingEntity living)) return null;
        if (candidate == player || candidate instanceof ArmorStandEntity) return null;
        if (!living.isAlive() || living.isDead() || living.getHealth() <= 0.0f) return null;
        if (candidate instanceof PlayerEntity p && p.isCreative()) return null;

        double distSq = candidate.getBoundingBox().squaredMagnitude(player.getEyePos());
        if (distSq > (double) maxRange * (double) maxRange) {
            return null;
        }
        return candidate;
    }
}
