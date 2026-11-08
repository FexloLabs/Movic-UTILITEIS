package me.flashyreese.mods.sodiumextra.compat;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/** Flat black surfaces. Legacy class name retained for existing callers. */
public final class LiquidGlass {
    private LiquidGlass() {}

    public static void draw(Graphics2D g, float x, float y, float w, float h,
                            float radius, float light, float shadow) {
        if (w <= 2 || h <= 2) return;
        Paint previous = g.getPaint();
        int tone = 8 + Math.round(Math.max(0, Math.min(1, light)) * 9);
        g.setColor(new Color(tone, tone, tone));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, Math.min(radius, 10), Math.min(radius, 10)));
        rim(g, x, y, w, h, radius, light);
        g.setPaint(previous);
    }

    public static void rim(Graphics2D g, float x, float y, float w, float h, float radius, float light) {
        if (w <= 2 || h <= 2) return;
        Paint previous = g.getPaint();
        Stroke stroke = g.getStroke();
        g.setColor(new Color(43, 43, 43));
        g.setStroke(new BasicStroke(1));
        g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, Math.min(radius, 10), Math.min(radius, 10)));
        g.setStroke(stroke);
        g.setPaint(previous);
    }
}