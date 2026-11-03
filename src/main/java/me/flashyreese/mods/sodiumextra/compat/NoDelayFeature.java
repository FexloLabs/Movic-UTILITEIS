package me.flashyreese.mods.sodiumextra.compat;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

/** Configurable client-side delay between uses of the held item. */
public final class NoDelayFeature {
    private static boolean dragging;
    private static java.lang.reflect.Field cooldownField;
    private static int beforeTick = -1;
    private static boolean modified, accessFailed;

    private NoDelayFeature() {}

    static void registerEntries() {
        FeatureConfiguration.NO_DELAY = new FeatureConfiguration.FeatureEntry(
                FeatureIds.NO_DELAY, FeatureConfiguration.Category.MISC, false, -1, null);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.NO_DELAY);
    }

    public static int itemUseCooldownTicks(int vanillaTicks) {
        return FeatureConfiguration.NO_DELAY != null && FeatureConfiguration.NO_DELAY.isEnabled()
                ? Math.max(0, Math.min(500, FeatureConfiguration.noDelayMs)) / 50 : vanillaTicks;
    }

    /** Late attach cannot install the MinecraftClient mixin; patch the same counter at tick boundaries. */
    static void beginTick(net.minecraft.client.MinecraftClient client) {
        beforeTick = -1;
        if (!MovicInjectEntry.isInjected()) return;
        if (FeatureConfiguration.NO_DELAY == null || !FeatureConfiguration.NO_DELAY.isEnabled()) {
            release(client);
            return;
        }
        if (accessFailed || client.player == null || client.world == null || client.currentScreen != null) return;
        try {
            if (cooldownField == null) {
                String name = net.fabricmc.loader.api.FabricLoader.getInstance().getMappingResolver()
                        .mapFieldName("intermediary", "net.minecraft.class_310", "field_1752", "I");
                cooldownField = net.minecraft.client.MinecraftClient.class.getDeclaredField(name);
                if (cooldownField.getType() != int.class) throw new NoSuchFieldException("itemUseCooldown must be int");
                cooldownField.setAccessible(true);
            }
            int current = cooldownField.getInt(client);
            int adjusted = Math.min(current, itemUseCooldownTicks(4));
            if (adjusted != current) { cooldownField.setInt(client, adjusted); modified = true; }
            beforeTick = adjusted;
        } catch (ReflectiveOperationException failure) { fail(failure); }
    }

    static void endTick(net.minecraft.client.MinecraftClient client) {
        int before = beforeTick;
        beforeTick = -1;
        if (before < 0 || cooldownField == null || !MovicInjectEntry.isInjected()
                || FeatureConfiguration.NO_DELAY == null || !FeatureConfiguration.NO_DELAY.isEnabled()) return;
        try {
            int current = cooldownField.getInt(client);
            int adjusted = afterItemUse(before, current, itemUseCooldownTicks(4));
            if (adjusted != current) { cooldownField.setInt(client, adjusted); modified = true; }
        } catch (IllegalAccessException failure) { fail(failure); }
    }

    static int afterItemUse(int before, int after, int desired) {
        // A reset to four means doItemUse ran, except for the ordinary countdown 5 -> 4.
        return after == 4 && before != 5 ? desired : after;
    }

    static void release(net.minecraft.client.MinecraftClient client) {
        beforeTick = -1;
        if (modified && cooldownField != null) {
            try { if (cooldownField.getInt(client) > 4) cooldownField.setInt(client, 4); }
            catch (IllegalAccessException failure) { fail(failure); }
        }
        modified = false;
    }

    private static void fail(Exception failure) {
        if (!accessFailed) System.err.println("Movic NoDelay: " + failure);
        accessFailed = true;
        beforeTick = -1;
    }

    public static float getSettingsHeight(float y) { return y + 36f; }

    public static void drawSettings(Graphics2D g, float rx, float rw, float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(205, 214, 230));
        g.drawString("Задержка использования", rx, y);
        String value = FeatureConfiguration.noDelayMs + " мс";
        g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
        g.drawString(value, rx + rw - g.getFontMetrics().stringWidth(value), y);

        float trackY = y + 8f;
        float percent = FeatureConfiguration.noDelayMs / 500f;
        g.setColor(new Color(0, 0, 0, 75));
        g.fill(new RoundRectangle2D.Float(rx, trackY, rw, 6f, 6f, 6f));
        g.setColor(new Color(255, 255, 255, 18));
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Float(rx, trackY, rw, 6f, 6f, 6f));
        if (percent > 0) {
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(rx, trackY, rw * percent, 6f, 6f, 6f));
        }
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + rw * percent - 5.5f, trackY - 2.5f, 11f, 11f));
    }

    public static boolean mouseClicked(double mx, double my, int button, float rx, float rw, float y) {
        if (button != 0 || mx < rx - 6 || mx > rx + rw + 6 || my < y || my > y + 24f) return false;
        dragging = true;
        updateDelay(mx, rx, rw);
        return true;
    }

    public static boolean mouseDragged(double mx, float rx, float rw) {
        if (!dragging) return false;
        updateDelay(mx, rx, rw);
        return true;
    }

    public static boolean mouseReleased() {
        if (!dragging) return false;
        dragging = false;
        FeatureConfiguration.save();
        return true;
    }

    private static void updateDelay(double mx, float rx, float rw) {
        double percent = Math.max(0d, Math.min(1d, (mx - rx) / rw));
        FeatureConfiguration.noDelayMs = (int) Math.round(percent * 10d) * 50;
    }
}
