package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

/** Processes the GUI shortcut and feature keybinds on the client thread. */
final class ClientInputController {
    private boolean guiKeyWasDown;

    void handle(MinecraftClient client) {
        if (PanicController.isActive()) return;
        if (client.getWindow() == null) return;
        long window = client.getWindow().getHandle();

        if (client.currentScreen == null) {
            boolean guiKeyDown = isPressed(window, GLFW.GLFW_KEY_O);
            if (guiKeyDown && !guiKeyWasDown) {
                client.setScreen(new FeatureMenuScreen());
            }
            guiKeyWasDown = guiKeyDown;
            handleFeatureBinds(window);
        } else {
            guiKeyWasDown = isPressed(window, GLFW.GLFW_KEY_O);
            synchronizeFeatureKeyState(window);
        }
    }

    private void handleFeatureBinds(long window) {
        for (FeatureConfiguration.FeatureEntry entry : FeatureConfiguration.ENTRIES) {
            if (entry.keybind < 0) continue;
            boolean keyDown = isPressed(window, entry.keybind);
            if (entry.bindMode == FeatureConfiguration.BindMode.TOGGLE && keyDown && !entry.keyWasDown) {
                entry.toggle();
            } else if (entry.bindMode == FeatureConfiguration.BindMode.HOLD && keyDown != entry.isEnabled()) {
                entry.setEnabled(keyDown);
            }
            entry.keyWasDown = keyDown;
        }
    }

    private void synchronizeFeatureKeyState(long window) {
        for (FeatureConfiguration.FeatureEntry entry : FeatureConfiguration.ENTRIES) {
            if (entry.keybind >= 0) {
                entry.keyWasDown = isPressed(window, entry.keybind);
            }
        }
    }

    private boolean isPressed(long window, int key) {
        return GLFW.glfwGetKey(window, key) == GLFW.GLFW_PRESS;
    }
}
