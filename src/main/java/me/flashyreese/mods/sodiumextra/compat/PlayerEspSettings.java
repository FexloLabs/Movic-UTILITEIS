package me.flashyreese.mods.sodiumextra.compat;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

final class PlayerEspSettings {
    static final float HEIGHT = 270f;
    private static final float[] ROWS = {0, 78, 106, 134, 190, 218, 246};
    private static final float[][] HSV = {{0, 0, 0}, {0, 0, 0}};
    private static final int[] cachedColors = {-1, -1};
    private static int dragging = -1;

    private PlayerEspSettings() {}

    static void cancelDrag() { dragging = -1; }

    static void draw(Graphics2D g, float x, float width, float y) {
        syncColors();
        slider(g, x, width, y, "Дистанция", PlayerEspOptions.distance + " м",
                (PlayerEspOptions.distance - 4f) / 252f, 0, null);
        g.setPaint(new GradientPaint(x, y + 32, new Color(PlayerEspOptions.topColor), x + width, y + 32, new Color(PlayerEspOptions.bottomColor)));
        g.fill(new RoundRectangle2D.Float(x, y + 32, width, 12, 6, 6));
        for (int endpoint = 0; endpoint < 2; endpoint++) {
            float base = y + (endpoint == 0 ? 58 : 170);
            int color = endpoint == 0 ? PlayerEspOptions.topColor : PlayerEspOptions.bottomColor;
            g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
            g.setColor(new Color(220, 228, 240));
            g.drawString(endpoint == 0 ? "Верхний цвет" : "Нижний цвет", x, base);
            String hex = String.format("#%06X", color & 0xFFFFFF);
            g.setColor(new Color(color));
            g.fill(new RoundRectangle2D.Float(x + width - 86, base - 10, 17, 12, 4, 4));
            g.setColor(new Color(205, 215, 230));
            g.drawString(hex, x + width - 63, base);
            for (int component = 0; component < 3; component++) {
                int row = 1 + endpoint * 3 + component;
                Color[] colors = new Color[7];
                for (int step = 0; step < colors.length; step++) {
                    float[] value = HSV[endpoint].clone();
                    value[component] = step / 6f;
                    colors[step] = new Color(Color.HSBtoRGB(value[0], value[1], value[2]));
                }
                if (component == 0) for (int step = 0; step < colors.length; step++) colors[step] = Color.getHSBColor(step / 6f, 1, 1);
                slider(g, x, width, y + ROWS[row], new String[]{"Оттенок", "Насыщенность", "Яркость"}[component],
                        Math.round(HSV[endpoint][component] * (component == 0 ? 360 : 100)) + (component == 0 ? "°" : "%"),
                        HSV[endpoint][component], row, colors);
            }
        }
    }

    private static void slider(Graphics2D g, float x, float width, float y, String label, String value, float progress, int row, Color[] colors) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 207, 225));
        g.drawString(label, x, y);
        g.drawString(value, x + width - g.getFontMetrics().stringWidth(value), y);
        float trackY = y + 8;
        if (colors == null) g.setColor(new Color(43, 64, 85));
        else g.setPaint(new LinearGradientPaint(x, trackY, x + width, trackY,
                new float[]{0, 1f / 6, 2f / 6, 3f / 6, 4f / 6, 5f / 6, 1}, colors));
        g.fill(new RoundRectangle2D.Float(x, trackY, width, 6, 6, 6));
        if (colors == null) {
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(x, trackY, width * progress, 6, 6, 6));
        }
        float diameter = dragging == row ? 12 : 10;
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(x + width * progress - diameter / 2, trackY + 3 - diameter / 2, diameter, diameter));
    }

    static boolean click(double mx, double my, int button, float x, float width, float y) {
        if (button != 0 || mx < x - 6 || mx > x + width + 6) return false;
        for (int row = 0; row < ROWS.length; row++) {
            float track = y + ROWS[row] + 8;
            if (my >= track - 5 && my <= track + 13) {
                dragging = row;
                update(mx, x, width);
                return true;
            }
        }
        return false;
    }

    static boolean drag(double mx, float x, float width) {
        if (dragging < 0) return false;
        update(mx, x, width);
        return true;
    }

    static boolean release() {
        if (dragging < 0) return false;
        dragging = -1;
        FeatureConfiguration.save();
        return true;
    }

    private static void update(double mx, float x, float width) {
        if (width <= 0) return;
        float progress = (float) Math.max(0, Math.min(1, (mx - x) / width));
        if (dragging == 0) PlayerEspOptions.distance = Math.round(4 + 252 * progress);
        else {
            syncColors();
            int endpoint = (dragging - 1) / 3;
            HSV[endpoint][(dragging - 1) % 3] = progress;
            int color = Color.HSBtoRGB(HSV[endpoint][0], HSV[endpoint][1], HSV[endpoint][2]) & 0xFFFFFF;
            cachedColors[endpoint] = color;
            if (endpoint == 0) PlayerEspOptions.topColor = color;
            else PlayerEspOptions.bottomColor = color;
        }
    }

    private static void syncColors() {
        int[] colors = {PlayerEspOptions.topColor, PlayerEspOptions.bottomColor};
        for (int endpoint = 0; endpoint < 2; endpoint++) if (colors[endpoint] != cachedColors[endpoint]) {
            int color = colors[endpoint];
            Color.RGBtoHSB(color >> 16 & 255, color >> 8 & 255, color & 255, HSV[endpoint]);
            cachedColors[endpoint] = color;
        }
    }
}
