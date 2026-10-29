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
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.MaceItem;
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

    // Сброс спринта (W-Tap) после удара ТОЛЬКО на земле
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

        // Проверка булавы: если игрок держит булаву и падает с высоты от ~3 блоков (fallDistance >= 2.5)
        boolean isMaceSmash = isHoldingMace(player) && !onGround && player.getVelocity().y < 0.0 && player.fallDistance >= 2.5f;

        // Минимальная пауза между пакетами (защита от FastAttack/BadPackets)
        long minInterval = isMaceSmash ? 120L : 60L;
        if (now - lastAttackTime < minInterval) {
            return;
        }

        // Поиск цели в ванильном прицеле (строго до 3.00 блоков, без Reach флагов)
        float maxRange = RenderConfiguration.triggerRange;
        LivingEntity target = getCrosshairTarget(client, player, maxRange);
        if (target == null) {
            return;
        }

        // Если булава при падении с 3 блоков — бьём в ЛЮБОЙ момент кд (смеш-атака без ожидания зарядки!)
        if (!isMaceSmash) {
            if (player.getAttackCooldownProgress(0.5f) < MIN_ATTACK_COOLDOWN) {
                return;
            }
        }

        // Проверка условий режима
        RenderConfiguration.PassMode mode = RenderConfiguration.triggerMode;
        if (!checkModeConditions(player, mode, onGround, now, isMaceSmash)) {
            return;
        }

        // Нанесение удара в легитном порядке пакетов
        executeAttack(client, player, target, mode, onGround, now);
    }

    private static boolean isHoldingMace(ClientPlayerEntity player) {
        if (player == null) return false;
        ItemStack stack = player.getMainHandStack();
        if (stack == null || stack.isEmpty()) return false;
        return stack.isOf(Items.MACE) || stack.getItem() instanceof MaceItem;
    }

    private static boolean checkModeConditions(ClientPlayerEntity player, RenderConfiguration.PassMode mode,
                                               boolean onGround, long now, boolean isMaceSmash) {
        // Булава при падении с 3 блоков наносит смеш-удар в любом режиме
        if (isMaceSmash) {
            return true;
        }

        // Критический удар ванили: фаза падения в воздухе
        boolean isFallingCrit = !onGround && player.getVelocity().y < 0.0 && player.fallDistance > 0.0f
                && !player.isTouchingWater() && !player.isSubmergedInWater()
                && !player.isClimbing() && !player.hasVehicle()
                && !player.hasStatusEffect(StatusEffects.BLINDNESS) && !player.getAbilities().flying;

        if (mode == RenderConfiguration.PassMode.ONLY_CRIT) {
            return isFallingCrit;
        } else if (mode == RenderConfiguration.PassMode.SMART) {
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
                                      RenderConfiguration.PassMode mode, boolean onGround, long now) {
        // Запоминаем цель для TargetESP
        DynamicParticlePass.onAttack(target);
        // Ванильная последовательность: атака и анимация руки
        client.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);
        lastAttackTime = now;

        // WTap: сбрасываем спринт ТОЛЬКО на земле и только при активном спринте
        if (onGround && player.isSprinting() && client.options != null
                && (mode == RenderConfiguration.PassMode.WTAP || mode == RenderConfiguration.PassMode.SMART)) {
            client.options.forwardKey.setPressed(false);
            forwardKeyReleased = true;
            forwardRestoreTime = now + ThreadLocalRandom.current().nextLong(45, 70);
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

                // Строго не больше 3.00 блоков (GrimAC / Matrix моментально флагают дистанцию выше 3.00)
                double limit = Math.min(3.0, (double) maxRange);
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
