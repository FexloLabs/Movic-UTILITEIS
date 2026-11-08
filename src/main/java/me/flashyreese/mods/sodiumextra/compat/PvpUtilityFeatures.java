package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.ingame.AbstractSignEditScreen;
import net.minecraft.client.option.KeyBinding;

public final class PvpUtilityFeatures {
    private static final java.util.Map<KeyBinding, Boolean> attachedKeys = new java.util.IdentityHashMap<>();
    private static FeatureConfiguration.FeatureEntry guiWalk;
    private static FeatureConfiguration.FeatureEntry autoSprint;
    private static FeatureConfiguration.FeatureEntry autoTotem;

    private PvpUtilityFeatures() {}

    static void registerEntries() {
        autoSprint = new FeatureConfiguration.FeatureEntry(
                FeatureIds.AUTO_SPRINT, FeatureConfiguration.Category.COMBAT, false, -1, null);
        autoTotem = new FeatureConfiguration.FeatureEntry(
                FeatureIds.AUTO_TOTEM, FeatureConfiguration.Category.TEST, false, -1, null);
        FeatureConfiguration.ENTRIES.add(autoSprint);
        FeatureConfiguration.ENTRIES.add(autoTotem);
        guiWalk = new FeatureConfiguration.FeatureEntry(
                FeatureIds.GUI_WALK, FeatureConfiguration.Category.TEST, false, -1, null);
        FeatureConfiguration.ENTRIES.add(guiWalk);
    }

    public static boolean movementKeyPressed(KeyBinding binding) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (AutoSwapFeature.busy()) return false;
        if (canGuiWalk(client) && binding != client.options.sneakKey) {
            return client.isWindowFocused() && !binding.isUnbound() && FriendsFeature.physicallyPressed(client, binding);
        }
        return binding.isPressed() || (binding == client.options.sprintKey && shouldSprint(client));
    }

    private static boolean canGuiWalk(MinecraftClient client) {
        return !AutoSwapFeature.busy() && guiWalk != null && guiWalk.isEnabled() && client.player != null && client.currentScreen != null
                && !(client.currentScreen instanceof ChatScreen)
                && !(client.currentScreen instanceof AbstractSignEditScreen);
    }

    private static boolean shouldSprint(MinecraftClient client) {
        return autoSprint != null && autoSprint.isEnabled()
                && client.player != null && client.isWindowFocused() && client.currentScreen == null
                && client.options.forwardKey.isPressed() && !client.options.backKey.isPressed();
    }

    static void tickAttached(MinecraftClient client) {
        releaseAttachedSprint(client);
        updateInventoryActions(client);
        var options = client.options;
        if (canGuiWalk(client)) {
            overrideKey(options.forwardKey);
            overrideKey(options.backKey);
            overrideKey(options.leftKey);
            overrideKey(options.rightKey);
            overrideKey(options.jumpKey);
            overrideKey(options.sprintKey);
        } else if (shouldSprint(client)) {
            overrideKey(options.sprintKey);
        }
    }

    private static void overrideKey(KeyBinding binding) {
        boolean pressed = binding.isPressed();
        boolean desired = movementKeyPressed(binding);
        if (pressed == desired) return;
        attachedKeys.put(binding, pressed);
        binding.setPressed(desired);
    }

    static void releaseAttachedSprint(MinecraftClient client) {
        attachedKeys.forEach(KeyBinding::setPressed);
        attachedKeys.clear();
    }

    static void stopAttached(MinecraftClient client) {
        releaseAttachedSprint(client);
        updateInventoryActions(client);
    }

    public static void updateInventoryActions(MinecraftClient client) {
        if (AutoSwapFeature.busy()) return;
        AutoTotemInventory.update(client, autoTotem != null && autoTotem.isEnabled());
    }
}
