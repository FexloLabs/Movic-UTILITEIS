package me.flashyreese.mods.sodiumextra.compat;

/** Loads optional runtime classes once, before feature registration. */
final class RuntimeClassPreloader {
    private RuntimeClassPreloader() {}

    static void preload() {
        Class<?>[] runtimeClasses = {
                TestAura2.class, TestAura2Settings.class, TestAura2Rotation.class,
                PlayerDirectionIndicator.class, AncientDebrisScanner.class, CombatSettingsController.class,
                TargetEspFeature.class, CombatAutomationController.class, EnabledFeaturesHud.class, TargetHud.class,
                OverlayTextureRenderer.class, ModMetadataEditor.class, FeatureProfileStorage.class,
                FeatureConfiguration.class, EncryptedStrings.class, VisualFeatureSettings.class,
                FeatureMenuScreen.class, HudFeatureRegistry.class, AutoPveFeature.class,
                AutoToolFeature.class, AutoToolSettings.class, InventorySwapPlan.class,
                BorrowedToolReturn.class, MiningToolRank.class, AuctionHelperFeature.class,
                AuctionHelperSettings.class, FriendsFeature.class, FriendsPanel.class,
                FriendBook.class, NameTagsFeature.class, NameTagsSettings.class,
                NoDelayFeature.class, SafeModeFeature.class, SafeWalkFeature.class,
                UtilityFeatures.class, WatermarkHud.class, PanicController.class,
                ClientFeatureTickHandler.class, ClientInputController.class,
                PvpUtilityFeatures.class, AutoTotemInventory.class, ArmorAlertFeature.class, ChinaHatFeature.class, TestAura.class, TestAuraSettings.class, WexEsp.class, WexOptions.class,
                LavaVisibilityFeature.class, AncientDebrisFeature.class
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
