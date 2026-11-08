package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.MathHelper;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Properties;

public final class SpinBotFeature {
    public static FeatureConfiguration.FeatureEntry entry;

    private static float spinYaw;
    private static float previousSpinYaw;
    private static boolean spinning;
    public static float speed = 24.0f; // degrees per tick (min 1, max 72)
    private static boolean draggingSlider;

    private SpinBotFeature() {}

    public static void register() {
        entry = new FeatureConfiguration.FeatureEntry(
                FeatureIds.SPIN_BOT, FeatureConfiguration.Category.VISUALS, false, -1, null);
        FeatureConfiguration.ENTRIES.add(entry);
    }

    public static void tick(MinecraftClient client) {
        if (!controlsPlayerPose() || client.player == null) {
            spinning = false;
            return;
        }
        if (!spinning) {
            spinYaw = client.player.getBodyYaw();
            spinning = true;
        }
        previousSpinYaw = spinYaw;
        spinYaw = MathHelper.wrapDegrees(spinYaw + speed);
    }

    static boolean controlsPlayerPose() {
        return entry != null && entry.isEnabled();
    }

    static float renderYaw(ClientPlayerEntity player, float delta) {
        return spinning
                ? MathHelper.lerpAngleDegrees(delta, previousSpinYaw, spinYaw)
                : player.getBodyYaw();
    }

    public static float settingsHeight() {
        return 42f;
    }

    public static void draw(Graphics2D g, float rx, float rw, float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(205, 214, 230));
        g.drawString("Скорость вращения", rx, y + 14f);

        String valStr = Math.round(speed) + "°/т";
        g.setFont(OverlayTextureRenderer.FONT_SMALL);
        g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
        g.drawString(valStr, rx + rw - g.getFontMetrics().stringWidth(valStr), y + 14f);

        float sliderY = y + 25f;
        g.setColor(new Color(0, 0, 0, 75));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, 6f, 6f, 6f));

        float pct = Math.max(0f, Math.min(1f, (speed - 1f) / 71f));
        float fillW = rw * pct;
        if (fillW > 0.5f) {
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, 6f, 6f, 6f));
        }

        float thumb = draggingSlider ? 12f : 10f;
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumb / 2f, sliderY + 3f - thumb / 2f, thumb, thumb));
    }

    public static boolean click(double mx, double my, int button, float rx, float rw, float y) {
        if (button != 0) return false;
        float sliderY = y + 25f;
        if (my >= sliderY - 8f && my <= sliderY + 14f && mx >= rx - 5f && mx <= rx + rw + 5f) {
            draggingSlider = true;
            updateSpeed(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseDragged(double mx, float rx, float rw) {
        if (draggingSlider) {
            updateSpeed(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseReleased() {
        if (draggingSlider) {
            draggingSlider = false;
            FeatureConfiguration.save();
            return true;
        }
        return false;
    }

    private static void updateSpeed(double mx, float rx, float rw) {
        double pct = Math.max(0.0, Math.min(1.0, (mx - rx) / rw));
        speed = Math.round(1f + (float) pct * 71f);
    }

    public static void write(Properties props) {
        props.setProperty("spinbot.speed", String.valueOf(speed));
    }

    public static void read(Properties props) {
        try {
            speed = Float.parseFloat(props.getProperty("spinbot.speed", "24.0"));
        } catch (NumberFormatException ignored) {
            speed = 24.0f;
        }
    }
}
