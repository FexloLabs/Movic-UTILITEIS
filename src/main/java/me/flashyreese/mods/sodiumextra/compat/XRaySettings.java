package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;

public final class XRaySettings {
    public enum Mode {
        BOTH("Оба"), OUTLINE("Обводка"), FILL("Заливка"), TRACERS("Трейсеры");

        final String label;
        Mode(String label) { this.label = label; }
    }

    public enum Ore {
        DIAMOND("Алмазы", 0xFF00E5FF, 0x3500E5FF, Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.DIAMOND_BLOCK),
        DEBRIS("Древние обломки", 0xFFFF6F00, 0x35FF6F00, Blocks.ANCIENT_DEBRIS, Blocks.NETHERITE_BLOCK),
        GOLD("Золото", 0xFFFFD600, 0x35FFD600, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE, Blocks.GOLD_BLOCK, Blocks.RAW_GOLD_BLOCK),
        IRON("Железо", 0xFFD7CCC8, 0x35D7CCC8, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE, Blocks.IRON_BLOCK, Blocks.RAW_IRON_BLOCK),
        EMERALD("Изумруды", 0xFF00E676, 0x3500E676, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE, Blocks.EMERALD_BLOCK),
        COPPER("Медь", 0xFFFF8A65, 0x35FF8A65, Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE, Blocks.COPPER_BLOCK, Blocks.RAW_COPPER_BLOCK),
        REDSTONE("Редстоун", 0xFFFF1744, 0x35FF1744, Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.REDSTONE_BLOCK),
        LAPIS("Лазурит", 0xFF2979FF, 0x352979FF, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE, Blocks.LAPIS_BLOCK),
        COAL("Уголь", 0xFF9E9E9E, 0x309E9E9E, Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.COAL_BLOCK),
        QUARTZ("Кварц", 0xFFFFFFFF, 0x35FFFFFF, Blocks.NETHER_QUARTZ_ORE, Blocks.QUARTZ_BLOCK);

        final String label;
        final int outlineColor;
        final int fillColor;
        final Block[] blocks;

        Ore(String label, int outlineColor, int fillColor, Block... blocks) {
            this.label = label;
            this.outlineColor = outlineColor;
            this.fillColor = fillColor;
            this.blocks = blocks;
        }
    }

    static final Ore[][] ROWS = {
            {Ore.DIAMOND, Ore.DEBRIS, Ore.GOLD},
            {Ore.IRON, Ore.EMERALD, Ore.COPPER},
            {Ore.REDSTONE, Ore.LAPIS, Ore.COAL, Ore.QUARTZ}
    };

    private static final Mode[] MODES = Mode.values();
    private static final int[] PRESETS = {20, 35, 50, 70};

    private static final int DEFAULT_ORES = (1 << Ore.DIAMOND.ordinal())
            | (1 << Ore.DEBRIS.ordinal())
            | (1 << Ore.GOLD.ordinal())
            | (1 << Ore.EMERALD.ordinal());

    private static final int LABEL_WIDTH = 125;
    private static final int ROW_HEIGHT = 22;
    private static final java.awt.font.FontRenderContext TEXT_METRICS = new java.awt.font.FontRenderContext(null, true, true);

    public static Mode mode = Mode.BOTH;
    public static int distance = 35;
    private static int selectedOres = DEFAULT_ORES;

    private XRaySettings() {}

    public static boolean isSelected(Ore ore) {
        return ore != null && (selectedOres & (1 << ore.ordinal())) != 0;
    }

    public static void toggle(Ore ore) {
        if (ore == null) return;
        selectedOres ^= (1 << ore.ordinal());
        XRayFeature.requestImmediateRescan();
    }

    public static void write(java.util.Properties props) {
        props.setProperty("xray.dist", String.valueOf(distance));
        props.setProperty("xray.mode", mode.name());
        props.setProperty("xray.ores", String.valueOf(selectedOres));
    }

    public static void read(java.util.Properties props) {
        try {
            if (props.containsKey("xray.dist")) {
                distance = Math.max(10, Math.min(80, Integer.parseInt(props.getProperty("xray.dist"))));
            }
            if (props.containsKey("xray.mode")) {
                mode = Mode.valueOf(props.getProperty("xray.mode"));
            }
            if (props.containsKey("xray.ores")) {
                selectedOres = Integer.parseInt(props.getProperty("xray.ores"));
            }
        } catch (Exception ignored) {}
    }

    public static float height() {
        return 16 + (3 + ROWS.length) * ROW_HEIGHT;
    }

    public static void draw(Graphics2D g, float x, float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);

        // Row 1: Mode
        g.setColor(Color.WHITE);
        g.drawString("Режим", x, y + 14);
        float mLeft = x + LABEL_WIDTH;
        for (var m : MODES) {
            int width = chipWidth(m.label);
            chip(g, mLeft, y, width, m.label, mode == m);
            mLeft += width + 4;
        }

        // Row 2: Distance
        float distY = y + ROW_HEIGHT;
        g.setColor(Color.WHITE);
        g.drawString("Дистанция", x, distY + 14);
        chip(g, x + LABEL_WIDTH, distY, 26, "−", false);
        chip(g, x + LABEL_WIDTH + 30, distY, 74, distance + " бл.", true);
        chip(g, x + LABEL_WIDTH + 108, distY, 26, "+", false);

        float pLeft = x + LABEL_WIDTH + 142;
        for (int p : PRESETS) {
            String pStr = String.valueOf(p);
            int width = chipWidth(pStr);
            chip(g, pLeft, distY, width, pStr, distance == p);
            pLeft += width + 4;
        }

        // Row 3: Section label "Руды"
        float oresLabelY = distY + ROW_HEIGHT;
        g.setColor(Color.WHITE);
        g.drawString("Руды", x, oresLabelY + 14);

        // Rows 4..6: Ore chips
        float oresY = oresLabelY;
        for (var row : ROWS) {
            float left = x + LABEL_WIDTH;
            for (var ore : row) {
                int width = chipWidth(ore.label);
                chip(g, left, oresY, width, ore.label, isSelected(ore));
                left += width + 4;
            }
            oresY += ROW_HEIGHT;
        }
    }

    private static int chipWidth(String label) {
        return (int) Math.ceil(OverlayTextureRenderer.FONT_SMALL_BOLD.getStringBounds(label, TEXT_METRICS).getWidth()) + 18;
    }

    private static void chip(Graphics2D g, float x, float y, int width, String label, boolean active) {
        var shape = new RoundRectangle2D.Float(x, y, width, ROW_HEIGHT - 3, 7, 7);
        g.setPaint(active
                ? new Color(0, 132, 255)
                : new Color(26, 38, 54));
        g.fill(shape);
        g.setColor(active ? Color.WHITE : new Color(175, 195, 215));
        int textW = (int) Math.ceil(OverlayTextureRenderer.FONT_SMALL_BOLD.getStringBounds(label, TEXT_METRICS).getWidth());
        g.drawString(label, x + (width - textW) / 2f, y + 14);
    }

    public static boolean click(double mx, double my, int button, float x, float y) {
        if (button != 0) return false;

        // Row 1: Mode
        if (my >= y && my < y + ROW_HEIGHT) {
            float mLeft = x + LABEL_WIDTH;
            for (var m : MODES) {
                int width = chipWidth(m.label);
                if (mx >= mLeft && mx < mLeft + width) {
                    mode = m;
                    FeatureConfiguration.save();
                    return true;
                }
                mLeft += width + 4;
            }
        }

        // Row 2: Distance
        float distY = y + ROW_HEIGHT;
        if (my >= distY && my < distY + ROW_HEIGHT) {
            float left = x + LABEL_WIDTH;
            if (mx >= left && mx < left + 26) {
                distance = Math.max(10, distance - 5);
                XRayFeature.requestImmediateRescan();
                FeatureConfiguration.save();
                return true;
            }
            if (mx >= left + 108 && mx < left + 134) {
                distance = Math.min(80, distance + 5);
                XRayFeature.requestImmediateRescan();
                FeatureConfiguration.save();
                return true;
            }
            float pLeft = left + 142;
            for (int p : PRESETS) {
                int width = chipWidth(String.valueOf(p));
                if (mx >= pLeft && mx < pLeft + width) {
                    distance = p;
                    XRayFeature.requestImmediateRescan();
                    FeatureConfiguration.save();
                    return true;
                }
                pLeft += width + 4;
            }
        }

        // Rows 4..6: Ores
        float oresLabelY = distY + ROW_HEIGHT;
        float oresY = oresLabelY;
        for (var row : ROWS) {
            if (my >= oresY && my < oresY + ROW_HEIGHT) {
                float left = x + LABEL_WIDTH;
                for (var ore : row) {
                    int width = chipWidth(ore.label);
                    if (mx >= left && mx < left + width) {
                        toggle(ore);
                        FeatureConfiguration.save();
                        return true;
                    }
                    left += width + 4;
                }
            }
            oresY += ROW_HEIGHT;
        }

        return false;
    }
}
