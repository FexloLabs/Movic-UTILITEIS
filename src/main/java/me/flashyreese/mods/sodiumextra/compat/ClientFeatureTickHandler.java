package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;

/** Coordinates the per-tick feature work without owning feature implementations. */
final class ClientFeatureTickHandler {
    private final ClientInputController inputController = new ClientInputController();
    private boolean initialLogScrubbed;

    void tick(MinecraftClient client) {
        if (PanicController.isActive()) return;
        if (!initialLogScrubbed && client.getWindow() != null) {
            initialLogScrubbed = true;
            FeatureConfiguration.scrubAllLogs();
        }
        if (EncryptedStrings.isTampered()) {
            AncientDebrisFeature.disable();
            return;
        }

        inputController.handle(client);
        SafeModeFeature.tick(client);
        NoDelayFeature.beginTick(client);
        UtilityFeatures.tick(client);
        WatermarkHud.tickPvp(client);
        CombatSettingsController.tick(client);
        VisualFeatureSettings.tick(client);
        AutoPveFeature.tick(client);
        TargetEspFeature.tick(client);
        WardenEspFeature.tick(client);
        AuctionHelperFeature.tick(client);
    }
}
