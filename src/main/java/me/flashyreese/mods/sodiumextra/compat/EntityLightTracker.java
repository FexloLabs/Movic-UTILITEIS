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
    private static final float MIN_ATTACK_COOLDOWN = 0.92f;

    private static boolean wasOnGround = true;
    private static long landedTime = 0L;
    private static long lastAttackTime = 0L;

    // Сброс спринта (W-Tap) после удара
    private static boolean forwardKeyReleased = false;
    private static long forwardRestoreTime = 0L;

    private EntityLightTracker() {}

    public static void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null || client.interactionManager == null) {
            resetAll(client);
            return;
        }

        long now = System.currentTimeMillis();

        // Восстановление клавиши движения после WTap
        if (forwardKeyReleased && now >= forwardRestoreTime) {
            restoreForwardKey(client);
        }

        // Обновление таймера земли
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

        // Не бьем в меню, при смерти, в спектаторе или при использовании предметов (щит, еда)
        if (client.currentScreen != null || player.isSpectator() || player.isDead() || player.isUsingItem()) {
            return;
        }

        // Минимальная пауза между ударами для защиты от двойного клика в одном тике
        if (now - lastAttackTime < 50L) {
            return;
        }

        // Поиск цели в ванильном прицеле
        float maxRange = RenderConfiguration.triggerRange;
        LivingEntity target = getCrosshairTarget(client, player, maxRange);
        if (target == null) {
            return;
        }

        // Проверка кулдауна оружия
        if (player.getAttackCooldownProgress(0.5f) < MIN_ATTACK_COOLDOWN) {
            return;
        }

        // Проверка условий режима
        RenderConfiguration.PassMode mode = RenderConfiguration.triggerMode;
        if (!checkModeConditions(player, mode, onGround, now)) {
            return;
        }

        // Моментальный удар без задержки - цель в прицеле, кулдаун готов!
        executeAttack(client, player, target, mode, onGround, now);
    }

    private static boolean checkModeConditions(ClientPlayerEntity player, RenderConfiguration.PassMode mode, boolean onGround, long now) {
        // Игрок находится в воздухе и падает (фаза крита)
        boolean isFalling = !onGround && player.getVelocity().y < 0.0
                && !player.isTouchingWater() && !player.isSubmergedInWater()
                && !player.isClimbing() && !player.hasVehicle()
                && !player.hasStatusEffect(StatusEffects.BLINDNESS) && !player.getAbilities().flying;

        if (mode == RenderConfiguration.PassMode.ONLY_CRIT) {
            return isFalling;
        } else if (mode == RenderConfiguration.PassMode.SMART) {
            if (!onGround) {
                return isFalling;
            } else {
                return (now - landedTime) >= 60L;
            }
        } else { // WTAP
            return true;
        }
    }

    private static void executeAttack(MinecraftClient client, ClientPlayerEntity player, LivingEntity target,
                                      RenderConfiguration.PassMode mode, boolean onGround, long now) {
        // Для крита в воздухе: если игрок бежит, сбрасываем спринт для гарантированного 1.5x урона
        boolean isAirHit = !onGround && player.getVelocity().y < 0.0;
        if (isAirHit && player.isSprinting()) {
            player.setSprinting(false);
        }

        client.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);
        lastAttackTime = now;

        // W-Tap на земле в режимах WTAP и SMART
        boolean shouldWTap = (mode == RenderConfiguration.PassMode.WTAP)
                || (mode == RenderConfiguration.PassMode.SMART && onGround);

        if (shouldWTap && player.isSprinting() && client.options != null) {
            client.options.forwardKey.setPressed(false);
            forwardKeyReleased = true;
            forwardRestoreTime = now + ThreadLocalRandom.current().nextLong(50, 75);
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

                // Толерантность к ванильному рейкасту: допускаем до 3.08 блоков, чтобы не резать граничные хиты
                double limit = Math.max((double) maxRange, 3.08);
                double dist = hit.getPos().distanceTo(player.getEyePos());
                if (dist <= limit) {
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
        if (forwardKeyReleased) {
            restoreForwardKey(client);
        }
    }
}
