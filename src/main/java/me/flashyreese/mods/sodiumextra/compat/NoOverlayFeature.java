package me.flashyreese.mods.sodiumextra.compat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.Properties;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.effect.StatusEffects;

public final class NoOverlayFeature {
    public enum Type {
        HURT("Hurt"), PUMPKIN("PumpkinHud"), TOTEM("Totem"), CAMERA_BOUNDS("Cam.Bound"),
        FIRE("Fire"), LIGHT("Light"), BOSS_BAR("BossBar"), CHAT_RECT("ChatRect"), FOG("Fog"),
        ARMOR_STAND("ArmorStand"), WEATHER("Weather"), BLINDNESS("Blindness"),
        CAMERA_SMOOTH("Cam.Smooth"), GLINT("Glint"), SCOREBOARD("Scoreboard"), BACKGROUND("Background");

        final String label;

        Type(String label) {
            this.label = label;
        }
    }

    private static final Type[] TYPES = Type.values();
    static final int HEIGHT = (TYPES.length / 2) * 15;
    static FeatureConfiguration.FeatureEntry entry;
    private static int selections;

    private NoOverlayFeature() {}

    static void register() {
        entry = new FeatureConfiguration.FeatureEntry(
                FeatureIds.NO_OVERLAY, FeatureConfiguration.Category.VISUALS, false, -1, null);
        FeatureConfiguration.ENTRIES.add(entry);
    }

    public static boolean hides(Type type) {
        return entry != null && entry.isEnabled() && (selections & (1 << type.ordinal())) != 0;
    }

    static void tick(MinecraftClient client) {
        if (client.player == null) return;
        if (hides(Type.BLINDNESS)) {
            client.player.removeStatusEffect(StatusEffects.BLINDNESS);
            client.player.removeStatusEffect(StatusEffects.NAUSEA);
        }
        if (hides(Type.CAMERA_SMOOTH)) client.options.smoothCameraEnabled = false;
    }

    static void draw(Graphics2D g, float x, float width, float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        for (var type : TYPES) {
            int i = type.ordinal();
            boolean checked = (selections & (1 << i)) != 0;
            g.setColor(checked ? OverlayTextureRenderer.GLASS_ACCENT : Color.LIGHT_GRAY);
            g.drawString((checked ? "✓ " : "□ ") + type.label, x + i % 2 * width / 2, y + i / 2 * 15 + 10);
        }
    }

    static boolean click(double mx, double my, int button, float x, float width, float y) {
        if (button != 0 || mx < x || mx >= x + width || my < y || my >= y + HEIGHT) return false;
        int index = (int) ((my - y) / 15) * 2 + (mx >= x + width / 2 ? 1 : 0);
        selections ^= 1 << index;
        FeatureConfiguration.save();
        return true;
    }

    static void write(Properties properties) {
        properties.setProperty("nooverlay.types", Integer.toString(selections));
    }

    static void read(Properties properties) {
        try {
            selections = Integer.parseInt(properties.getProperty("nooverlay.types", "0")) & 0xFFFF;
        } catch (NumberFormatException invalid) {
            selections = 0;
        }
    }
}
