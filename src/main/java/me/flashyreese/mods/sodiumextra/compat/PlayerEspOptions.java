package me.flashyreese.mods.sodiumextra.compat;

import java.util.Locale;
import java.util.Properties;

/** Values shared by the settings panel, profile storage and outline renderer. */
public final class PlayerEspOptions {
    public static final int MIN_DISTANCE = 4, MAX_DISTANCE = 256;
    public static volatile int distance = 64;
    public static volatile int topColor = 0x55D6FF;
    public static volatile int bottomColor = 0xBC6DFF;

    private PlayerEspOptions() {}

    public static int gradient(int bottom, int top, float progress) {
        float t = Float.isFinite(progress) ? Math.max(0f, Math.min(1f, progress)) : 0f;
        int red = Math.round(((bottom >>> 16) & 255) * (1 - t) + ((top >>> 16) & 255) * t);
        int green = Math.round(((bottom >>> 8) & 255) * (1 - t) + ((top >>> 8) & 255) * t);
        int blue = Math.round((bottom & 255) * (1 - t) + (top & 255) * t);
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    static void write(Properties properties) {
        properties.setProperty("playeresp.distance", Integer.toString(distance));
        properties.setProperty("playeresp.top", String.format(Locale.ROOT, "%06X", topColor & 0xFFFFFF));
        properties.setProperty("playeresp.bottom", String.format(Locale.ROOT, "%06X", bottomColor & 0xFFFFFF));
    }

    static void read(Properties properties) {
        try { distance = Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, Integer.parseInt(properties.getProperty("playeresp.distance", "64")))); }
        catch (NumberFormatException ignored) { distance = 64; }
        topColor = parseColor(properties.getProperty("playeresp.top"), 0x55D6FF);
        bottomColor = parseColor(properties.getProperty("playeresp.bottom"), 0xBC6DFF);
    }

    private static int parseColor(String value, int fallback) {
        if (value == null) return fallback;
        String hex = value.startsWith("#") ? value.substring(1) : value;
        return hex.matches("[0-9a-fA-F]{6}") ? Integer.parseInt(hex, 16) : fallback;
    }
}
