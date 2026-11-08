package me.flashyreese.mods.sodiumextra.compat;

public final class ItemPhysicsFeature {
    private static FeatureConfiguration.FeatureEntry feature;

    private ItemPhysicsFeature() {}

    static void register() {
        feature = new FeatureConfiguration.FeatureEntry(
                FeatureIds.ITEM_PHYSICS, FeatureConfiguration.Category.VISUALS, false, -1, null);
        FeatureConfiguration.ENTRIES.add(feature);
    }

    public static boolean isEnabled() {
        return feature != null && feature.isEnabled();
    }
}
