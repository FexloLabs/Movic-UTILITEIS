package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.concurrent.TimeUnit;

final class ArmorAlertFeature {
    private static final int ALERT_PERCENT = 20;
    private static final long REMINDER_INTERVAL = TimeUnit.SECONDS.toNanos(5);
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static FeatureConfiguration.FeatureEntry feature;
    private static ClientPlayerEntity owner;
    private static int warnedSlots;
    private static long lastWarning;

    private ArmorAlertFeature() {}

    static void register() {
        feature = new FeatureConfiguration.FeatureEntry(
                FeatureIds.ARMOR_ALERT, FeatureConfiguration.Category.COMBAT, false, -1, ArmorAlertFeature::reset);
        FeatureConfiguration.ENTRIES.add(feature);
    }

    static void tick(MinecraftClient client) {
        var player = client.player;
        if (!feature.isEnabled() || player == null || !player.isAlive()
                || player.isCreative() || player.isSpectator()) {
            reset();
            return;
        }
        if (owner != player) {
            reset();
            owner = player;
        }

        int lowSlots = 0;
        int lowestPercent = 100;
        var lowest = Text.empty();
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            var stack = player.getEquippedStack(ARMOR_SLOTS[i]);
            if (!stack.isDamageable()) continue;

            int maxDamage = stack.getMaxDamage();
            int remaining = Math.max(0, maxDamage - stack.getDamage());
            long remainingPercent = remaining * 100L;
            if (remainingPercent > ALERT_PERCENT * (long) maxDamage) continue;

            lowSlots |= 1 << i;
            int percent = (int) ((remainingPercent + maxDamage - 1) / maxDamage);
            if (percent < lowestPercent) {
                lowestPercent = percent;
                lowest = stack.getName().copy();
            }
        }

        long now = System.nanoTime();
        if (lowSlots != 0 && ((lowSlots & ~warnedSlots) != 0 || now - lastWarning >= REMINDER_INTERVAL)) {
            player.sendMessage(Text.literal("Низкая прочность: ").append(lowest)
                    .append(" (" + lowestPercent + "%)").formatted(Formatting.RED), true);
            lastWarning = now;
        }
        warnedSlots = lowSlots;
    }

    private static void reset() {
        owner = null;
        warnedSlots = 0;
        lastWarning = 0;
    }
}
