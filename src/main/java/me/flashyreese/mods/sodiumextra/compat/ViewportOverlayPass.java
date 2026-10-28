package me.flashyreese.mods.sodiumextra.compat;

// === РАЗДЕЛ CLICKGUI: HUD (В .jar компилируется как безобидный ViewportOverlayPass.class) ===
public final class ViewportOverlayPass {
    private ViewportOverlayPass() {}

    public static void registerEntries() {
        RenderConfiguration.ARRAY_LIST = new RenderConfiguration.Entry(
                "m2", RenderConfiguration.Category.HUD, true, -1, null);
        RenderConfiguration.ENTRIES.add(RenderConfiguration.ARRAY_LIST);
    }

    public static RenderConfiguration.Entry[] getTrackedModules() {
        return new RenderConfiguration.Entry[]{
                RenderConfiguration.TRIGGER,
                RenderConfiguration.FT_ANCIENT,
                RenderConfiguration.NO_LAVA
        };
    }

    public static String formatModuleLabel(RenderConfiguration.Entry entry) {
        if (entry == RenderConfiguration.FT_ANCIENT) {
            return entry.getName() + " [" + RenderConfiguration.scanRange + "m]";
        }
        if (entry == RenderConfiguration.TRIGGER) {
            return entry.getName() + " [" + RenderConfiguration.triggerMode.getDisplayName() + "]";
        }
        return entry.getName();
    }
}
