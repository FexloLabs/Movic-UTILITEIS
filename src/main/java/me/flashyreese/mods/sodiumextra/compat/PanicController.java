package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;

/** Session-only emergency stop for Movic callbacks, overlays, and workers. */
public final class PanicController {
    private static volatile boolean active;

    private PanicController() {}

    public static boolean isActive() {
        return active;
    }

    public static void activate(MinecraftClient client) {
        if (active) return;
        active = true;
        AutoSwapFeature.cancel(client);
        TestAura.INSTANCE.stop();
        TestAura2.INSTANCE.stop();
        TestSilentAura.INSTANCE.stop();
        SafeModeFeature.stop(false);
        UtilityFeatures.stop(client);
        NoDelayFeature.release(client);
        LavaVisibilityFeature.detach();
        TargetEspFeature.clearForPanic();
        AncientDebrisScanner.shutdownForPanic();
        XRayFeature.shutdownForPanic();
        FeatureProfileStorage.shutdownForPanic();
        FeatureConfiguration.shutdownForPanic();
        CombatAutomationController.resetAssist();
        if (client != null && client.currentScreen instanceof FeatureMenuScreen) {
            client.setScreen(null);
        }
    }
}
