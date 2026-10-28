package me.flashyreese.mods.sodiumextra.compat;

import java.util.ArrayList;
import java.util.List;

// === РАЗДЕЛ CLICKGUI: HUD (В .jar компилируется как безобидный ViewportOverlayPass.class) ===
public final class ViewportOverlayPass {
    private ViewportOverlayPass() {}

    public static void registerEntries() {
        RenderConfiguration.ARRAY_LIST = new RenderConfiguration.Entry(
                "m2", RenderConfiguration.Category.HUD, true, -1, null);
        RenderConfiguration.ENTRIES.add(RenderConfiguration.ARRAY_LIST);
    }

    public static RenderConfiguration.Entry[] getTrackedModules() {
        List<RenderConfiguration.Entry> list = new ArrayList<>();
        for (RenderConfiguration.Entry m : RenderConfiguration.ENTRIES) {
            if (m != null && m != RenderConfiguration.ARRAY_LIST) {
                list.add(m);
            }
        }
        return list.toArray(new RenderConfiguration.Entry[0]);
    }

    public static String formatModuleLabel(RenderConfiguration.Entry entry) {
        if (entry == null) return "";
        if (entry == RenderConfiguration.FT_ANCIENT || "m0".equals(entry.id)) {
            return entry.getName() + " [" + RenderConfiguration.scanRange + "m]";
        }
        if (entry == RenderConfiguration.TRIGGER || "m3".equals(entry.id)) {
            return entry.getName() + " [" + RenderConfiguration.triggerMode.getDisplayName() + "]";
        }
        return entry.getName();
    }
}
