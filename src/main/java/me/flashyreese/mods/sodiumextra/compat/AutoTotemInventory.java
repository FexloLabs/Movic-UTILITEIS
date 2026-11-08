package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;

import java.util.concurrent.TimeUnit;

final class AutoTotemInventory {
    private static final float TOTEM_HEALTH = 4.0f;
    private static final int OFFHAND_SWAP_BUTTON = 40;
    private static final long OPEN_TIME = TimeUnit.MILLISECONDS.toNanos(100);
    private static final long SWAP_TIME = TimeUnit.MILLISECONDS.toNanos(30);
    private static final long CLOSED_TIME = TimeUnit.MILLISECONDS.toNanos(100);

    private static ClientPlayerEntity owner;
    private static InventoryScreen screen;
    private static Slot swapSlot;
    private static Slot previousOffhandSlot;
    private static ItemStack previousOffhand = ItemStack.EMPTY;
    private static boolean restoring;
    private static boolean swapped;
    private static long deadline;

    private AutoTotemInventory() {}

    private static boolean owns(Screen candidate) {
        return screen != null && candidate == screen;
    }

    static void update(MinecraftClient client, boolean enabled) {
        var player = client.player;
        long now = System.nanoTime();
        if (owner != player || !enabled || player == null || !player.isAlive()) {
            if (player != null && owner == player && owns(client.currentScreen)) closeIfIdle(player);
            screen = null;
            swapSlot = null;
            previousOffhandSlot = null;
            previousOffhand = ItemStack.EMPTY;
            deadline = now;
            owner = enabled ? player : null;
            if (!enabled || player == null || !player.isAlive()) return;
        }

        if (screen != null) {
            if (client.currentScreen != screen) {
                finish(now);
                return;
            }
            if (now < deadline) return;
            if (!swapped && canSwap(client, player)) {
                swap(client, player);
                swapped = true;
                deadline = System.nanoTime() + SWAP_TIME;
                return;
            }
            closeIfIdle(player);
            finish(System.nanoTime());
            return;
        }

        if (now < deadline || client.currentScreen != null
                || !canUseInventory(client, player)) return;

        var offhand = player.getOffHandStack();
        if (previousOffhandSlot != null && (!ItemStack.areEqual(previousOffhandSlot.getStack(), previousOffhand)
                || (!offhand.isEmpty() && !offhand.isOf(Items.TOTEM_OF_UNDYING)))) {
            previousOffhandSlot = null;
            previousOffhand = ItemStack.EMPTY;
        }

        restoring = !needsTotem(player);
        if (restoring) {
            if (previousOffhandSlot == null) return;
            if (previousOffhand.isEmpty() && offhand.isEmpty()) {
                previousOffhandSlot = null;
                return;
            }
            swapSlot = previousOffhandSlot;
        } else {
            if (offhand.isOf(Items.TOTEM_OF_UNDYING) || player.getMainHandStack().isOf(Items.TOTEM_OF_UNDYING)) return;
            swapSlot = findTotem(player);
            if (swapSlot == null) return;
        }

        screen = new InventoryScreen(player);
        swapped = false;
        client.setScreen(screen);
        deadline = System.nanoTime() + OPEN_TIME;
    }

    private static boolean canUseInventory(MinecraftClient client, ClientPlayerEntity player) {
        return client.interactionManager != null && player.currentScreenHandler == player.playerScreenHandler
                && player.currentScreenHandler.getCursorStack().isEmpty()
                && !player.isCreative() && !player.isSpectator() && !player.isUsingItem();
    }

    private static boolean canSwap(MinecraftClient client, ClientPlayerEntity player) {
        if (!canUseInventory(client, player)) return false;
        var offhand = player.getOffHandStack();
        if (restoring) {
            return !needsTotem(player) && ItemStack.areEqual(swapSlot.getStack(), previousOffhand)
                    && (offhand.isEmpty() || offhand.isOf(Items.TOTEM_OF_UNDYING));
        }
        return needsTotem(player) && !offhand.isOf(Items.TOTEM_OF_UNDYING)
                && !player.getMainHandStack().isOf(Items.TOTEM_OF_UNDYING)
                && swapSlot.getStack().isOf(Items.TOTEM_OF_UNDYING);
    }

    private static void swap(MinecraftClient client, ClientPlayerEntity player) {
        var offhand = player.getOffHandStack().copy();
        client.interactionManager.clickSlot(player.playerScreenHandler.syncId, swapSlot.id,
                OFFHAND_SWAP_BUTTON, SlotActionType.SWAP, player);
        if (restoring) {
            previousOffhandSlot = null;
            previousOffhand = ItemStack.EMPTY;
        } else if (previousOffhandSlot == null) {
            previousOffhandSlot = swapSlot;
            previousOffhand = offhand;
        }
    }

    private static Slot findTotem(ClientPlayerEntity player) {
        for (var slot : player.playerScreenHandler.slots) {
            if (slot.inventory == player.getInventory() && slot.getIndex() < 36
                    && slot.getStack().isOf(Items.TOTEM_OF_UNDYING)) return slot;
        }
        return null;
    }

    private static boolean needsTotem(ClientPlayerEntity player) {
        return player.getHealth() + player.getAbsorptionAmount() <= TOTEM_HEALTH;
    }

    private static void closeIfIdle(ClientPlayerEntity player) {
        if (player.currentScreenHandler == player.playerScreenHandler
                && player.currentScreenHandler.getCursorStack().isEmpty()) player.closeHandledScreen();
    }

    private static void finish(long now) {
        screen = null;
        swapSlot = null;
        deadline = now + CLOSED_TIME;
    }
}
