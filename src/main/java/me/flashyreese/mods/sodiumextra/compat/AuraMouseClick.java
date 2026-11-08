package me.flashyreese.mods.sodiumextra.compat;

import java.lang.reflect.Field;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import org.slf4j.LoggerFactory;

/** One attack-key press, consumed by vanilla handleInputEvents before the world tick. */
final class AuraMouseClick {
    private static final Field PRESS_COUNT = pressCountField();
    private static final Field CLICK_DELAY = clickDelayField();
    private ClientPlayerEntity player;
    private KeyBinding key;
    private EntityHitResult hit;
    private HitResult previousHit;
    private Entity previousTargetedEntity;
    private float visualYaw, visualPitch, attackYaw, attackPitch;
    private Runnable completed;
    private boolean attackObserved;
    private boolean previouslyPressed;

    private static Field clickDelayField() {
        for (String name : new String[]{"attackCooldown", "field_1771"}) {
            try {
                Field field = MinecraftClient.class.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (ReflectiveOperationException ignored) {}
        }
        throw new IllegalStateException("Client click delay unavailable");
    }

    private static Field pressCountField() {
        for (String name : new String[]{"timesPressed", "field_1661"}) {
            try {
                Field field = KeyBinding.class.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (ReflectiveOperationException ignored) {}
        }
        throw new IllegalStateException("Attack key press counter unavailable");
    }

    boolean queue(MinecraftClient client, Entity target, Vec3d point, float yaw, float pitch, Runnable onAttack) {
        if (player != null || client.player == null || client.currentScreen != null || client.isPaused()) return false;
        KeyBinding attack = client.options.attackKey;
        try {
            if (PRESS_COUNT.getInt(attack) != 0 || CLICK_DELAY.getInt(client) > 0) return false;
        } catch (IllegalAccessException failure) {
            LoggerFactory.getLogger("Movic/AuraMouseClick").error("Cannot queue attack key", failure);
            return false;
        }
        player = client.player;
        key = attack;
        previouslyPressed = attack.isPressed();
        previousHit = client.crosshairTarget;
        previousTargetedEntity = client.targetedEntity;
        hit = new EntityHitResult(target, point);
        completed = onAttack;
        visualYaw = player.getYaw();
        visualPitch = player.getPitch();
        attackYaw = yaw;
        attackPitch = pitch;
        player.setYaw(yaw);
        player.setPitch(pitch);
        client.gameRenderer.updateCrosshairTarget(1.0f);
        if (!(client.crosshairTarget instanceof EntityHitResult result) || result.getEntity() != target) {
            client.crosshairTarget = previousHit;
            client.targetedEntity = previousTargetedEntity;
            cancel();
            return false;
        }
        hit = result;
        try {
            PRESS_COUNT.setInt(attack, 1);
        } catch (IllegalAccessException failure) {
            cancel();
            return false;
        }
        key.setPressed(true);
        return true;
    }

    void observeAttack(Entity entity) {
        if (targets(entity)) attackObserved = true;
    }

    boolean targets(Entity entity) {
        return hit != null && hit.getEntity() == entity;
    }

    void finish(MinecraftClient client) {
        if (player == null) return;
        boolean attacked = attackObserved && client.player == player && player.getAttackCooldownProgress(0) < 1.0f;
        Runnable callback = completed;
        cancel();
        if (attacked) callback.run();
    }

    void cancel() {
        if (player == null) return;
        MinecraftClient client = MinecraftClient.getInstance();
        try {
            int remaining = PRESS_COUNT.getInt(key);
            if (remaining > 0) PRESS_COUNT.setInt(key, remaining - 1);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("Cannot release attack key", failure);
        } finally {
            key.setPressed(previouslyPressed);
            if (client.crosshairTarget == hit) client.crosshairTarget = previousHit;
            if (client.targetedEntity == hit.getEntity()) client.targetedEntity = previousTargetedEntity;
            if (player.getYaw() == attackYaw) player.setYaw(visualYaw);
            if (player.getPitch() == attackPitch) player.setPitch(visualPitch);
            player = null;
            key = null;
            hit = null;
            previousHit = null;
            previousTargetedEntity = null;
            completed = null;
            attackObserved = false;
        }
    }
}
