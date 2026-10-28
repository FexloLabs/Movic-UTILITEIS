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
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.ThreadLocalRandom;

public final class EntityLightTracker {
    private static long lastAttackTime = 0L;
    private static long attackDelay = 40L;
    private static float nextCooldownProgress = 0.96f;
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

        // Восстановление клавиши движения после W-Tap по реальному состоянию физической клавиатуры
        if (sprintDropped && now >= sprintRestoreTime) {
            restoreMovementKeys(client);
        }

        if (SodiumCompatInitializer.panicMode || StrVault.isTampered()
                || RenderConfiguration.TRIGGER == null || !RenderConfiguration.TRIGGER.isEnabled()) {
            if (sprintDropped) restoreMovementKeys(client);
            return;
        }

        // Не атакуем в меню, при смерти, в режиме спектатора или во время использования предметов (еда, щит)
        if (client.currentScreen != null || player.isSpectator() || player.isDead() || player.isUsingItem()) {
            return;
        }

        // Строгое ограничение дистанции 3.0 блоками (защита от детекта Reach на GrimAC/Matrix)
        float maxRange = Math.min(3.0f, RenderConfiguration.triggerRange);
        Entity target = findCrosshairTarget(client, player, maxRange);
        if (target == null) {
            return;
        }

        // Проверка неуязвимости: если цель еще мерцает в hurtTime, ждем окончания тиков урона (защита от FastAttack/CPS)
        if (target instanceof LivingEntity living) {
            if (living.hurtTime > 0) {
                return;
            }
        }

        // Проверка кулдауна оружия: бьем только при полной зарядке >= 0.95 (100% урон + 0 флагов AttackFrequency)
        float cooldown = player.getAttackCooldownProgress(0.5f);
        if (cooldown < nextCooldownProgress) {
            return;
        }
        if (now - lastAttackTime < attackDelay) {
            return;
        }

        RenderConfiguration.PassMode mode = RenderConfiguration.triggerMode;
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        // Условия подлинного ванильного крита (падение, отсутствие спринта, не в воде/паутине)
        boolean canCritNow = !onGround && player.fallDistance > 0.05f && player.getVelocity().y < -0.03
                && !player.isTouchingWater() && !player.isSubmergedInWater()
                && !player.isClimbing() && !player.hasVehicle()
                && !player.hasStatusEffect(StatusEffects.BLINDNESS) && !player.getAbilities().flying;

        if (mode == RenderConfiguration.PassMode.ONLY_CRIT) {
            // В ванильном Minecraft спринт блокирует криты! Сбрасываем клавишу вперед на фазе падения
            if (player.isSprinting() && !onGround && player.getVelocity().y < 0) {
                dropForwardKeyCleanly(client, now, 60, 90);
                return;
            }
            if (!canCritNow || player.isSprinting()) {
                return;
            }
            executeAttack(client, player, target, now, rng.nextLong(25, 45), rng);
        } else if (mode == RenderConfiguration.PassMode.SMART) {
            if (!onGround) {
                // В воздухе бьем только на падении ради гарантированного крита
                if (player.isSprinting() && player.getVelocity().y < 0) {
                    dropForwardKeyCleanly(client, now, 60, 90);
                    return;
                }
                if (!canCritNow || player.isSprinting()) {
                    return;
                }
                executeAttack(client, player, target, now, rng.nextLong(25, 45), rng);
            } else {
                // На земле: ждем 150 мс после приземления и отпускаем клавишу вперед для легитного W-Tap сброса спринта
                if ((now - landedTime) >= 150L && !client.options.jumpKey.isPressed()) {
                    executeAttack(client, player, target, now, rng.nextLong(35, 65), rng);
                    if (player.isSprinting()) {
                        dropForwardKeyCleanly(client, now, 60, 90);
                    }
                }
            }
        } else if (mode == RenderConfiguration.PassMode.WTAP) {
            if (!onGround) {
                if (player.getVelocity().y > -0.02 && !canCritNow) {
                    return;
                }
                executeAttack(client, player, target, now, rng.nextLong(25, 45), rng);
                if (player.isSprinting()) {
                    dropForwardKeyCleanly(client, now, 60, 90);
                }
            } else {
                executeAttack(client, player, target, now, rng.nextLong(25, 55), rng);
                if (player.isSprinting()) {
                    dropForwardKeyCleanly(client, now, 60, 90);
                }
            }
        }
    }

    private static void executeAttack(MinecraftClient client, ClientPlayerEntity player, Entity target,
                                      long now, long nextDelayMs, ThreadLocalRandom rng) {
        client.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);
        lastAttackTime = now;
        attackDelay = nextDelayMs;
        // Кулдаун всегда в диапазоне 0.95..0.99 для предотвращения флагов AttackFrequency на GrimAC
        nextCooldownProgress = 0.95f + rng.nextFloat() * 0.04f;
    }

    // Легитный сброс W без отправки искусственных пакетов STOP_SPRINTING, вызывающих флаг Sprint
    private static void dropForwardKeyCleanly(MinecraftClient client, long now, long minMs, long maxMs) {
        if (client.options != null) {
            client.options.forwardKey.setPressed(false);
        }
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
            Box searchBox = player.getBoundingBox().stretch(lookVec.multiply(maxRange)).expand(0.5D, 0.5D, 0.5D);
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

        Vec3d eyePos = player.getEyePos();
        // Строгая проверка дистанции от глаз игрока до хитбокса цели
        double distSq = candidate.getBoundingBox().squaredMagnitude(eyePos);
        if (distSq > (double) maxRange * (double) maxRange) {
            return null;
        }

        // Проверка линии взгляда: сквозь блоки не бьем (100% защита от Wallhit / Raytrace детектов)
        if (client.world != null) {
            BlockHitResult blockHit = client.world.raycast(new RaycastContext(
                    eyePos,
                    candidate.getEyePos(),
                    RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE,
                    player
            ));
            if (blockHit != null && blockHit.getType() == HitResult.Type.BLOCK) {
                return null;
            }
        }

        return candidate;
    }
}
