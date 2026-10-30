package me.flashyreese.mods.sodiumextra.compat;

import java.util.ArrayList;
import java.util.List;

// === РАЗДЕЛ CLICKGUI: HUD (В .jar компилируется как безобидный HudFeatureRegistry.class) ===
public final class HudFeatureRegistry {
    private HudFeatureRegistry() {}

    public static void registerEntries() {
        FeatureConfiguration.ENABLED_FEATURES_HUD = new FeatureConfiguration.FeatureEntry(
                FeatureIds.ENABLED_FEATURES_HUD, FeatureConfiguration.Category.HUD, false, -1, null);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.ENABLED_FEATURES_HUD);
        FeatureConfiguration.WATERMARK = new FeatureConfiguration.FeatureEntry(
                FeatureIds.WATERMARK, FeatureConfiguration.Category.HUD, false, -1, null);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.WATERMARK);
        FeatureConfiguration.TARGET_HUD = new FeatureConfiguration.FeatureEntry(
                FeatureIds.TARGET_HUD, FeatureConfiguration.Category.HUD, false, -1, null);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.TARGET_HUD);
    }

    public static FeatureConfiguration.FeatureEntry[] getTrackedModules() {
        List<FeatureConfiguration.FeatureEntry> list = new ArrayList<>();
        for (FeatureConfiguration.FeatureEntry m : FeatureConfiguration.ENTRIES) {
            if (m != null && m != FeatureConfiguration.ENABLED_FEATURES_HUD
                    && m != FeatureConfiguration.WATERMARK && m != FeatureConfiguration.TARGET_HUD) {
                list.add(m);
            }
        }
        return list.toArray(new FeatureConfiguration.FeatureEntry[0]);
    }

    public static String formatModuleLabel(FeatureConfiguration.FeatureEntry entry) {
        if (entry == null) return "";
        if (entry == FeatureConfiguration.ANCIENT_DEBRIS || FeatureIds.ANCIENT_DEBRIS.equals(entry.id)) {
            return entry.getName() + " [" + FeatureConfiguration.scanRange + "m]";
        }
        if (entry == FeatureConfiguration.TRIGGER_BOT || FeatureIds.TRIGGER_BOT.equals(entry.id)) {
            return entry.getName() + " [" + FeatureConfiguration.triggerMode.getDisplayName() + "]";
        }
        if (entry == FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY || FeatureIds.INVISIBLE_ENTITY_VISIBILITY.equals(entry.id)) {
            return entry.getName() + " [" + Math.round(FeatureConfiguration.invisibleOpacity * 100f) + "%]";
        }
        if (entry == FeatureConfiguration.PLAYER_DIRECTION_INDICATOR || FeatureIds.PLAYER_DIRECTION_INDICATOR.equals(entry.id)) {
            return entry.getName() + " [" + FeatureConfiguration.arrowRange + "m]";
        }
        if (entry == FeatureConfiguration.WARDEN_ESP || FeatureIds.WARDEN_ESP.equals(entry.id)) {
            return entry.getName() + " [" + (int) FeatureConfiguration.wardenMaxDistance + "m]";
        }
        return entry.getName();
    }
}
