package me.flashyreese.mods.sodiumextra.compat;

import java.util.Properties;

public final class StorageEspOptions {
    public static int distance = 64;
    public static boolean chests = true, shulkers = true, barrels = true, throughWalls = true, fill = true;
    public static int chestColor = 0xF7BA57, shulkerColor = 0xAD86FF, barrelColor = 0x5BD4CA;
    private StorageEspOptions() {}
    static void write(Properties p) {
        p.setProperty("storage.distance", Integer.toString(distance));
        p.setProperty("storage.chests", Boolean.toString(chests)); p.setProperty("storage.shulkers", Boolean.toString(shulkers));
        p.setProperty("storage.barrels", Boolean.toString(barrels)); p.setProperty("storage.walls", Boolean.toString(throughWalls)); p.setProperty("storage.fill", Boolean.toString(fill));
        p.setProperty("storage.chestColor", Integer.toString(chestColor)); p.setProperty("storage.shulkerColor", Integer.toString(shulkerColor)); p.setProperty("storage.barrelColor", Integer.toString(barrelColor));
    }
    static void read(Properties p) {
        distance = number(p, "storage.distance", 64, 4, 256);
        chests = Boolean.parseBoolean(p.getProperty("storage.chests", "true")); shulkers = Boolean.parseBoolean(p.getProperty("storage.shulkers", "true"));
        barrels = Boolean.parseBoolean(p.getProperty("storage.barrels", "true")); throughWalls = Boolean.parseBoolean(p.getProperty("storage.walls", "true")); fill = Boolean.parseBoolean(p.getProperty("storage.fill", "true"));
        chestColor = number(p, "storage.chestColor", 0xF7BA57, 0, 0xFFFFFF); shulkerColor = number(p, "storage.shulkerColor", 0xAD86FF, 0, 0xFFFFFF); barrelColor = number(p, "storage.barrelColor", 0x5BD4CA, 0, 0xFFFFFF);
    }
    private static int number(Properties p, String key, int fallback, int min, int max) {
        try { return Math.max(min, Math.min(max, Integer.parseInt(p.getProperty(key, Integer.toString(fallback))))); }
        catch (NumberFormatException ignored) { return fallback; }
    }
}
