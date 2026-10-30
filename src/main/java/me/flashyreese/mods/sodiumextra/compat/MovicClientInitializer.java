package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.api.ClientModInitializer;
public class MovicClientInitializer implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (EncryptedStrings.isTampered()) {
            return;
        }

        RuntimeClassPreloader.preload();
        FeatureConfiguration.init();
        FeatureConfiguration.scrubAllLogs();
        OptionalDynamicLightsBootstrap.initialize();
        LavaVisibilityFeature.registerRenderer();
        ClientEventRegistrar.register();
    }
}
