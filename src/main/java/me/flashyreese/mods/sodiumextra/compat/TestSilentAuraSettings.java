package me.flashyreese.mods.sodiumextra.compat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Properties;

final class TestSilentAuraSettings {
    enum Mode {
        SMART("Умный"), WTAP("WTap"), CRITICALS("Криты");

        final String label;
        Mode(String label) { this.label = label; }
    }

    enum AttackType {
        LEFT_MOUSE("ЛКМ");

        final String label;
        AttackType(String label) { this.label = label; }
    }

    enum Target {
        PLAYERS("Игроки"), NAKED("Голые"), INVISIBLE("Невидимки"),
        NAKED_INVISIBLE("Голые невидимки"), FRIENDS("Друзья"), NPC("NPC"), MOBS("Мобы"),
        ANIMALS("Животные"), VILLAGERS("Жители");

        final String label;
        Target(String label) { this.label = label; }
    }

    private static final Mode[] MODES = Mode.values();
    private static final AttackType[] ATTACK_TYPES = AttackType.values();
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

    static TestAura2Rotation.AimStyle aimStyle = TestAura2Rotation.AimStyle.NORMAL;
    static Mode mode = Mode.SMART;
    static AttackType attackType = AttackType.LEFT_MOUSE;
    static double detectionRange = 3.6;
    private static int targets = DEFAULT_TARGETS;
    private static boolean modeOpen;

    private TestSilentAuraSettings() {}

    static boolean selected(Target target) {
        return target != null && (targets & bit(target)) != 0;
    }

    private static int bit(Target target) { return 1 << target.ordinal(); }

    static float height() {
        return 32 + (3 + ROWS.length) * ROW_HEIGHT + (modeOpen ? MODES.length * ROW_HEIGHT : 0);
    }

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

        float attackTypeY = y + ROW_HEIGHT + (modeOpen ? MODES.length * ROW_HEIGHT : 0);
        g.setColor(Color.WHITE);
        g.drawString("Удар", x, attackTypeY + 14);
        float atLeft = x + LABEL_WIDTH;
        for (var at : ATTACK_TYPES) {
            int width = chipWidth(at.label);
            chip(g, atLeft, attackTypeY, width, at.label, attackType == at);
            atLeft += width + 4;
        }

        float aimY = attackTypeY + ROW_HEIGHT;
        g.setColor(Color.WHITE);
        g.drawString("Наводка", x, aimY + 14);
        float aimLeft = x + LABEL_WIDTH;
        for (var style : TestAura2Rotation.AimStyle.values()) {
            int width = chipWidth(style.label);
            chip(g, aimLeft, aimY, width, style.label, aimStyle == style);
            aimLeft += width + 4;
        }
        float rangeY = aimY + ROW_HEIGHT;
        g.setColor(Color.WHITE);
        g.drawString("Обнаружение", x, rangeY + 14);
        chip(g, x + LABEL_WIDTH, rangeY, 26, "−", false);
        chip(g, x + LABEL_WIDTH + 30, rangeY, 80,
                String.format(java.util.Locale.ROOT, "%.1f бл.", detectionRange), true);
        chip(g, x + LABEL_WIDTH + 114, rangeY, 26, "+", false);

        float targetsY = rangeY + ROW_HEIGHT;
        g.setColor(Color.WHITE);
        g.drawString("Цели", x, targetsY + ROW_HEIGHT + 14);
        for (var row : ROWS) {
            float left = x + LABEL_WIDTH;
            for (var target : row) {
                int width = chipWidth(target.label);
                chip(g, left, targetsY, width, target.label, selected(target));
                left += width + 4;
            }
            targetsY += ROW_HEIGHT;
        }
    }

    private static int chipWidth(String label) {
        return (int) Math.ceil(OverlayTextureRenderer.FONT_SMALL_BOLD.getStringBounds(label, TEXT_METRICS).getWidth()) + 18;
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

        float attackTypeY = y + ROW_HEIGHT + (modeOpen ? MODES.length * ROW_HEIGHT : 0);
        if (my >= attackTypeY && my < attackTypeY + ROW_HEIGHT) {
            float atLeft = x + LABEL_WIDTH;
            for (var at : ATTACK_TYPES) {
                int width = chipWidth(at.label);
                if (mx >= atLeft && mx < atLeft + width) {
                    attackType = at;
                    FeatureConfiguration.save();
                    return true;
                }
                atLeft += width + 4;
            }
        }

        float aimY = attackTypeY + ROW_HEIGHT;
        if (my >= aimY && my < aimY + ROW_HEIGHT) {
            float aimLeft = x + LABEL_WIDTH;
            for (var style : TestAura2Rotation.AimStyle.values()) {
                int width = chipWidth(style.label);
                if (mx >= aimLeft && mx < aimLeft + width) {
                    aimStyle = style;
                    FeatureConfiguration.save();
                    return true;
                }
                aimLeft += width + 4;
            }
        }
        float rangeY = aimY + ROW_HEIGHT;
        if (my >= rangeY && my < rangeY + ROW_HEIGHT) {
            if (mx >= left && mx < left + 26) {
                detectionRange = normalizeRange(detectionRange - 0.1);
            } else if (mx >= left + 114 && mx < left + 140) {
                detectionRange = normalizeRange(detectionRange + 0.1);
            } else {
                return false;
            }
            FeatureConfiguration.save();
            return true;
        }

        float targetsY = rangeY + ROW_HEIGHT;
        if (my < targetsY || my >= targetsY + ROWS.length * ROW_HEIGHT) return false;
        int row = (int) ((my - targetsY) / ROW_HEIGHT);
        for (var target : ROWS[row]) {
            int width = chipWidth(target.label);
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
        properties.setProperty("testsilent.aimStyle", aimStyle.name());
        properties.setProperty("testsilent.mode", mode.name());
        properties.setProperty("testsilent.attackType", attackType.name());
        properties.setProperty("testsilent.targets", Integer.toString(targets));
        properties.setProperty("testsilent.detectionRange", Double.toString(detectionRange));
    }

    private static double normalizeRange(double value) {
        if (!Double.isFinite(value)) return 3.6;
        return Math.round(Math.clamp(value, 1.0, 8.0) * 10.0) / 10.0;
    }

    static void read(Properties properties) {
        try {
            aimStyle = TestAura2Rotation.AimStyle.valueOf(properties.getProperty("testsilent.aimStyle", "NORMAL"));
        } catch (IllegalArgumentException invalid) {
            aimStyle = TestAura2Rotation.AimStyle.NORMAL;
        }
        try {
            detectionRange = normalizeRange(Double.parseDouble(properties.getProperty("testsilent.detectionRange", "3.6")));
        } catch (NumberFormatException invalid) {
            detectionRange = 3.6;
        }
        try {
            mode = Mode.valueOf(properties.getProperty("testsilent.mode", Mode.SMART.name()));
        } catch (IllegalArgumentException invalid) {
            mode = Mode.SMART;
        }
        try {
            attackType = AttackType.valueOf(properties.getProperty("testsilent.attackType", AttackType.LEFT_MOUSE.name()));
        } catch (IllegalArgumentException invalid) {
            attackType = AttackType.LEFT_MOUSE;
        }
        try {
            targets = Integer.parseInt(properties.getProperty("testsilent.targets", Integer.toString(DEFAULT_TARGETS)))
                    & ((1 << Target.values().length) - 1);
        } catch (NumberFormatException invalid) {
            targets = DEFAULT_TARGETS;
        }
    }
}
