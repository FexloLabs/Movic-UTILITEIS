package me.flashyreese.mods.sodiumextra.compat;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Properties;

final class TestAuraSettings {
    enum Mode {
        SMART("Умный"), WTAP("WTap"), CRITICALS("Криты");

        final String label;
        Mode(String label) { this.label = label; }
    }

    enum Target {
        PLAYERS("Игроки"), NAKED("Голые"), INVISIBLE("Невидимки"),
        NAKED_INVISIBLE("Голые невидимки"), FRIENDS("Друзья"), NPC("NPC"), MOBS("Мобы"),
        ANIMALS("Животные"), VILLAGERS("Жители");

        final String label;
        Target(String label) { this.label = label; }
    }

    private static final Mode[] MODES = Mode.values();
    private static final Target[][] ROWS = {
            {Target.PLAYERS, Target.NAKED, Target.INVISIBLE},
            {Target.NAKED_INVISIBLE, Target.FRIENDS, Target.NPC, Target.MOBS},
            {Target.ANIMALS, Target.VILLAGERS}
    };
    private static final int DEFAULT_TARGETS = bit(Target.PLAYERS) | bit(Target.NAKED);
    private static final int LABEL_WIDTH = 125;
    private static final int MODE_WIDTH = 125;
    private static final int ROW_HEIGHT = 22;
    private static final java.awt.font.FontRenderContext TEXT_METRICS = new java.awt.font.FontRenderContext(null, true, true);

    static Mode mode = Mode.SMART;
    private static int targets = DEFAULT_TARGETS;
    private static boolean modeOpen;

    private TestAuraSettings() {}

    static boolean selected(Target target) {
        return target != null && (targets & bit(target)) != 0;
    }

    private static int bit(Target target) { return 1 << target.ordinal(); }

    static float height() { return 32 + ROWS.length * ROW_HEIGHT + (modeOpen ? MODES.length * ROW_HEIGHT : 0); }

    static void draw(Graphics2D g, float x, float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(Color.WHITE);
        g.drawString("Мод", x, y + 14);
        chip(g, x + LABEL_WIDTH, y, MODE_WIDTH, mode.label + (modeOpen ? "  ▴" : "  ▾"), true);
        if (modeOpen) {
            for (int i = 0; i < MODES.length; i++) {
                chip(g, x + LABEL_WIDTH, y + (i + 1) * ROW_HEIGHT, MODE_WIDTH, MODES[i].label, mode == MODES[i]);
            }
        }
        float targetsY = y + height() - ROWS.length * ROW_HEIGHT;
        g.setColor(Color.WHITE);
        g.drawString("Цели", x, targetsY + ROW_HEIGHT + 14);
        for (var row : ROWS) {
            float left = x + LABEL_WIDTH;
            for (var target : row) {
                int width = chipWidth(target);
                chip(g, left, targetsY, width, target.label, selected(target));
                left += width + 4;
            }
            targetsY += ROW_HEIGHT;
        }
    }

    private static int chipWidth(Target target) {
        return (int) Math.ceil(OverlayTextureRenderer.FONT_SMALL_BOLD.getStringBounds(target.label, TEXT_METRICS).getWidth()) + 18;
    }

    private static void chip(Graphics2D g, float x, float y, int width, String label, boolean active) {
        var shape = new RoundRectangle2D.Float(x, y, width, ROW_HEIGHT - 3, 7, 7);
        g.setPaint(active
                ? new Color(65, 65, 65)
                : new Color(25, 25, 25));
        g.fill(shape);
        g.setColor(active ? Color.WHITE : new Color(179, 193, 206));
        g.drawString(label, x + 9, y + 14);
    }

    static boolean click(double mx, double my, int button, float x, float y) {
        if (button != 0) return false;
        double left = x + LABEL_WIDTH;
        if (mx >= left && mx < left + MODE_WIDTH && my >= y) {
            int row = (int) ((my - y) / ROW_HEIGHT);
            if (row == 0) {
                modeOpen = !modeOpen;
                return true;
            }
            if (modeOpen && row <= MODES.length) {
                mode = MODES[row - 1];
                modeOpen = false;
                FeatureConfiguration.save();
                return true;
            }
        }
        float targetsY = y + height() - ROWS.length * ROW_HEIGHT;
        if (my < targetsY || my >= targetsY + ROWS.length * ROW_HEIGHT) return false;
        int row = (int) ((my - targetsY) / ROW_HEIGHT);
        for (var target : ROWS[row]) {
            int width = chipWidth(target);
            if (mx >= left && mx < left + width) {
                targets ^= bit(target);
                FeatureConfiguration.save();
                return true;
            }
            left += width + 4;
        }
        return false;
    }

    static void write(Properties properties) {
        properties.setProperty("testaura.mode", mode.name());
        properties.setProperty("testaura.targets", Integer.toString(targets));
    }

    static void read(Properties properties) {
        try {
            mode = Mode.valueOf(properties.getProperty("testaura.mode", Mode.SMART.name()));
        } catch (IllegalArgumentException invalid) {
            mode = Mode.SMART;
        }
        try {
            targets = Integer.parseInt(properties.getProperty("testaura.targets", Integer.toString(DEFAULT_TARGETS)))
                    & ((1 << Target.values().length) - 1);
        } catch (NumberFormatException invalid) {
            targets = DEFAULT_TARGETS;
        }
    }
}
