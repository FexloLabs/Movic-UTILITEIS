package me.flashyreese.mods.sodiumextra.compat;

/** Owns the scan lifecycle for the ancient-debris overlay. */
final class AncientDebrisFeature {
    private AncientDebrisFeature() {}

    static void onToggled() {
        if (FeatureConfiguration.ANCIENT_DEBRIS != null && !FeatureConfiguration.ANCIENT_DEBRIS.isEnabled()) {
            AncientDebrisScanner.clearTargets();
        } else {
            requestRescan();
        }
    }

    static void requestRescan() {
        AncientDebrisScanner.requestImmediateRescan();
    }

    static void disable() {
        AncientDebrisScanner.clearTargets();
    }
}
