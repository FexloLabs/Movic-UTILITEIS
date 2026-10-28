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
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.ThreadLocalRandom;

public final class EntityLightTracker {
    // Готовность оружия для удара
    private static final float MIN_ATTACK_COOLDOWN = 0.92f;

    // Таймеры земли
    private static boolean wasOnGround = true;
    private static long landedTime = 0L;

    // Задержка перед ударом (человеческая реакция, предотвращает детект TriggerBot)
    private static boolean waitingForDelay = false;
    private static long attackReadyTime = 0L;
    private static Entity pendingTarget = null;

    // Сброс спринта (WTap) - активируется ТОЛЬКО после реального удара
    private static boolean forwardKeyReleased = false;
    private static long forwardRestoreTime = 0L;

    private EntityLightTracker() {}

    public static void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null || client.interactionManager == null || client.getWindow() == null) {
            resetAll(client);
            return;
        }

        long now = System.currentTimeMillis();

        // Восстановление клавиши движения после WTap
        if (forwardKeyReleased && now >= forwardRestoreTime) {
            restoreForwardKey(client);
        }

        // Обновление таймера нахождения на земле
        boolean onGround = player.isOnGround();
        if (onGround) {
            if (!wasOnGround) {
                landedTime = now;
            }
            wasOnGround = true;
        } else {
            wasOnGround = false;
            landedTime = 0L;
        }

        // Проверка активности модуля
        if (SodiumCompatInitializer.panicMode || StrVault.isTampered()
                || RenderConfiguration.TRIGGER == null || !RenderConfiguration.TRIGGER.isEnabled()) {
            resetAll(client);
            return;
        }

        // Не бьем в меню, при смерти, в режиме спектатора или при использовании предметов (щит, еда)
        if (client.currentScreen != null || player.isSpectator() || player.isDead() || player.isUsingItem()) {
            resetAttackDelay();
            return;
        }

        // Поиск цели СТРОГО в ванильном прицеле (без фейковых лучей и искусственных расширений хитбоксов)
        float maxRange = Math.min(3.0f, RenderConfiguration.triggerRange);
        LivingEntity target = getCrosshairTarget(client, player, maxRange);
        if (target == null) {
            resetAttackDelay();
            return;
        }

        // Проверка кулдауна оружия
        if (player.getAttackCooldownProgress(0.5f) < MIN_ATTACK_COOLDOWN) {
            return;
        }

        // Проверка соответствия выбранному режиму
        RenderConfiguration.PassMode mode = RenderConfiguration.triggerMode;
        boolean canAttackByMode = checkModeConditions(player, mode, onGround, now);
        if (!canAttackByMode) {
            resetAttackDelay();
            return;
        }

        // Человеческая задержка реакции (50..110 мс): исключает мгновенный удар в 0-й тик наведения
        if (!waitingForDelay || pendingTarget != target) {
            waitingForDelay = true;
            pendingTarget = target;
            attackReadyTime = now + ThreadLocalRandom.current().nextLong(50, 110);
        }

        // Момент удара настал
        if (now >= attackReadyTime) {
            executeAttack(client, player, target, mode, now);
            resetAttackDelay();
        }
    }

    private static boolean checkModeConditions(ClientPlayerEntity player, RenderConfiguration.PassMode mode, boolean onGround, long now) {
        boolean isFallingCrit = !onGround && player.fallDistance > 0.04f && player.getVelocity().y < -0.03
                && !player.isTouchingWater() && !player.isSubmergedInWater()
                && !player.isClimbing() && !player.hasVehicle()
                && !player.hasStatusEffect(StatusEffects.BLINDNESS) && !player.getAbilities().flying;

        if (mode == RenderConfiguration.PassMode.ONLY_CRIT) {
            // Бьем ТОЛЬКО на фазе падения для крита
            return isFallingCrit;
        } else if (mode == RenderConfiguration.PassMode.SMART) {
            if (!onGround) {
                // В прыжке ждем фазу падения ради крита
                return isFallingCrit;
            } else {
                // На земле: ждем 120 мс после приземления (не бьем в первом тике приземления)
                return (now - landedTime) >= 120L;
            }
        } else { // WTAP
            // В режиме WTAP бьем при любом контакте в прицеле
            return true;
        }
    }

    private static void executeAttack(MinecraftClient client, ClientPlayerEntity player, LivingEntity target,
                                      RenderConfiguration.PassMode mode, long now) {
        // Удар строго через стандартный InteractionManager
        client.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);

        // Если включен режим WTap или SMART на земле — выполняем чистый сброс спринта ПОСЛЕ удара
        boolean onGround = player.isOnGround();
        boolean shouldWTap = (mode == RenderConfiguration.PassMode.WTAP)
                || (mode == RenderConfiguration.PassMode.SMART && onGround);

        if (shouldWTap && player.isSprinting() && client.options != null) {
            client.options.forwardKey.setPressed(false);
            forwardKeyReleased = true;
            // Отпускаем W ровно на 1-2 тика (50..80 мс), затем ваниль сама восстанавливает спринт
            forwardRestoreTime = now + ThreadLocalRandom.current().nextLong(50, 80);
        }
    }

    private static LivingEntity getCrosshairTarget(MinecraftClient client, ClientPlayerEntity player, float maxRange) {
        HitResult hit = client.crosshairTarget;
        if (hit instanceof EntityHitResult ehr && hit.getType() == HitResult.Type.ENTITY) {
            Entity entity = ehr.getEntity();
            if (entity instanceof LivingEntity living) {
                if (living == player || living instanceof ArmorStandEntity) return null;
                if (!living.isAlive() || living.isDead() || living.getHealth() <= 0.0f) return null;
                if (living instanceof PlayerEntity p && (p.isCreative() || p.isSpectator())) return null;

                // Строгая проверка дистанции до фактической точки пересечения луча
                double dist = hit.getPos().distanceTo(player.getEyePos());
                if (dist <= (double) maxRange) {
                    return living;
                }
            }
        }
        return null;
    }

    private static void restoreForwardKey(MinecraftClient client) {
        forwardKeyReleased = false;
        forwardRestoreTime = 0L;
        if (client != null && client.options != null && client.getWindow() != null) {
            long handle = client.getWindow().getHandle();
            boolean physicallyHeld = isPhysicalKeyDown(handle, client.options.forwardKey);
            client.options.forwardKey.setPressed(physicallyHeld);
        }
    }

    private static void resetAttackDelay() {
        waitingForDelay = false;
        attackReadyTime = 0L;
        pendingTarget = null;
    }

    private static void resetAll(MinecraftClient client) {
        resetAttackDelay();
        if (forwardKeyReleased) {
            restoreForwardKey(client);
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
}
