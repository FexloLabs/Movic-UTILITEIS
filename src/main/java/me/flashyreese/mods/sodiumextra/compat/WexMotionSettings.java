package me.flashyreese.mods.sodiumextra.compat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.Properties;

final class WexMotionSettings {
    private static final String[] LABELS = {"Свой игрок", "Друзья", "Другие игроки"};
    private static final String[] KEYS = {"self", "friends", "players"};
    private static final String[] CHANNELS = {"R", "G", "B", "A"};
    private static final int ROW_HEIGHT = 44;
    static final int HEIGHT = ROW_HEIGHT * LABELS.length;
    static final Style[] CIRCLES = {new Style(true), new Style(false), new Style(false)};
    static final Style[] TRAILS = {new Style(true), new Style(false), new Style(false)};

    static final class Style {
        final boolean defaultEnabled;
        boolean enabled;
        boolean rainbow;
        int argb = 0xB58033CC;

        Style(boolean enabled) {
            this.enabled = enabled;
            this.defaultEnabled = enabled;
        }
    }

    private WexMotionSettings() {}

    static Style[] forModule(FeatureConfiguration.FeatureEntry module) {
        if (module == WexMotionEffects.circles) return CIRCLES;
        if (module == WexMotionEffects.trails) return TRAILS;
        return null;
    }

    static void draw(Style[] styles, Graphics2D g, float x, float width, float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        for (int i = 0; i < LABELS.length; i++) {
            var style = styles[i];
            float row = y + i * ROW_HEIGHT;
            g.setColor(style.enabled ? Color.WHITE : Color.GRAY);
            g.drawString(LABELS[i] + (style.enabled ? "  ✓" : "  —"), x, row + 9);
            g.setColor(new Color(style.argb, true));
            g.fillRect((int) (x + width - 111), (int) row, 13, 10);
            g.setColor(style.rainbow ? OverlayTextureRenderer.GLASS_ACCENT : Color.GRAY);
            g.drawString("Rainbow", x + width - 92, row + 9);
            for (int j = 0; j < CHANNELS.length; j++) {
                float cell = width / CHANNELS.length;
                int value = (style.argb >>> shift(j)) & 255;
                float left = x + cell * j;
                g.setColor(Color.LIGHT_GRAY);
                g.drawString(CHANNELS[j] + " " + value, left, row + 25);
                g.setColor(new Color(47, 59, 73));
                g.fillRect((int) left, (int) (row + 30), (int) (cell - 6), 4);
                g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
                g.fillRect((int) left, (int) (row + 30), Math.round((cell - 6) * value / 255f), 4);
            }
        }
    }

    static boolean click(Style[] styles, double mx, double my, int button, float x, float width, float y) {
        if (button != 0 || mx < x || mx >= x + width || my < y || my >= y + HEIGHT) return false;
        int row = (int) ((my - y) / ROW_HEIGHT);
        double offset = my - y - row * ROW_HEIGHT;
        var style = styles[row];
        if (offset < 15) {
            if (mx >= x + width - 111) style.rainbow = !style.rainbow;
            else style.enabled = !style.enabled;
        } else if (offset >= 27 && offset <= 38) {
            float cell = width / CHANNELS.length;
            int channel = (int) ((mx - x) / cell);
            int value = (int) Math.round(255 * Math.clamp((mx - x - cell * channel) / (cell - 6), 0, 1));
            int shift = shift(channel);
            style.argb = (style.argb & ~(255 << shift)) | (value << shift);
        } else {
            return false;
        }
        FeatureConfiguration.save();
        return true;
    }

    private static int shift(int channel) {
        return (2 - channel + 4) % 4 * 8;
    }

    static void write(Properties properties) {
        write(properties, "jumpcircles", CIRCLES);
        write(properties, "trails", TRAILS);
    }

    static void read(Properties properties) {
        read(properties, "jumpcircles", CIRCLES);
        read(properties, "trails", TRAILS);
    }

    private static void write(Properties properties, String module, Style[] styles) {
        for (int i = 0; i < styles.length; i++) {
            String key = module + "." + KEYS[i];
            properties.setProperty(key + ".enabled", Boolean.toString(styles[i].enabled));
            properties.setProperty(key + ".rainbow", Boolean.toString(styles[i].rainbow));
            properties.setProperty(key + ".color", Integer.toHexString(styles[i].argb));
        }
    }

    private static void read(Properties properties, String module, Style[] styles) {
        for (int i = 0; i < styles.length; i++) {
            var style = styles[i];
            String key = module + "." + KEYS[i];
            style.enabled = Boolean.parseBoolean(properties.getProperty(key + ".enabled", Boolean.toString(style.defaultEnabled)));
            style.rainbow = Boolean.parseBoolean(properties.getProperty(key + ".rainbow", "false"));
            try {
                style.argb = Integer.parseUnsignedInt(properties.getProperty(key + ".color", "b58033cc"), 16);
            } catch (NumberFormatException invalid) {
                style.argb = 0xB58033CC;
            }
        }
    }
}
