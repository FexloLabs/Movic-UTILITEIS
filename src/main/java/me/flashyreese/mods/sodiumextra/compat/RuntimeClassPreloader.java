package me.flashyreese.mods.sodiumextra.compat;

/** Loads optional runtime classes once, before feature registration. */
final class RuntimeClassPreloader {
    private RuntimeClassPreloader() {}

    static void preload() {
        Class<?>[] runtimeClasses = {
                PlayerDirectionIndicator.class, AncientDebrisScanner.class, CombatSettingsController.class,
                TargetEspFeature.class, CombatAutomationController.class, EnabledFeaturesHud.class, TargetHud.class,
                OverlayTextureRenderer.class, ModMetadataEditor.class, FeatureProfileStorage.class,
                FeatureConfiguration.class, EncryptedStrings.class, VisualFeatureSettings.class,
                FeatureMenuScreen.class, HudFeatureRegistry.class, AutoPveFeature.class
        };
        try {
            for (Class<?> runtimeClass : runtimeClasses) {
                Class.forName(runtimeClass.getName());
            }
        } catch (Throwable ignored) {
            // Optional classes must not prevent the client from starting.
        }
    }
}
