package me.flashyreese.mods.sodiumextra.compat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

final class WexOptions {
    static final class Option {
        final String label;
        final double initial, min, max, step;
        final String[] choices;
        double value;

        Option(String label, double initial, double min, double max, double step, String... choices) {
            this.label = label;
            this.value = initial;
            this.initial = initial;
            this.min = min;
            this.max = max;
            this.step = step;
            this.choices = choices;
        }

        boolean enabled() { return value != 0; }
        String display() {
            if (choices.length != 0) return choices[(int) value];
            return String.format(Locale.ROOT, "%.1f", value);
        }

        void adjust(double fraction, int button) {
            if (choices.length != 0) {
                value = (value + (button == 1 ? choices.length - 1 : 1)) % choices.length;
            } else {
                double raw = min + (max - min) * Math.clamp(fraction, 0, 1);
                value = Math.clamp(Math.round(raw / step) * step, min, max);
            }
        }
    }

    private static final int ROW = 16;
    private final List<Option> options = new ArrayList<>();
    private final String prefix;

    WexOptions(String prefix) { this.prefix = prefix; }

    Option flag(String label, boolean enabled) {
        return add(new Option(label, enabled ? 1 : 0, 0, 1, 1, "Выкл", "Вкл"));
    }

    Option choice(String label, String... names) {
        return add(new Option(label, 0, 0, names.length - 1, 1, names));
    }

    Option slider(String label, double initial, double min, double max, double step) {
        return add(new Option(label, initial, min, max, step));
    }

    private Option add(Option option) {
        options.add(option);
        return option;
    }

    float height() { return ((options.size() + 1) / 2) * ROW; }

    void draw(Graphics2D g, float x, float width, float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        float cell = width / 2;
        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            float left = x + i % 2 * cell;
            float baseline = y + i / 2 * ROW + 11;
            g.setColor(Color.LIGHT_GRAY);
            g.drawString(option.label, left, baseline);
            String value = option.display();
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.drawString(value, left + cell - 10 - g.getFontMetrics().stringWidth(value), baseline);
        }
    }

    boolean click(double mx, double my, int button, float x, float width, float y) {
        if (button > 1 || mx < x || mx >= x + width || my < y || my >= y + height()) return false;
        float cell = width / 2;
        int col = mx < x + cell ? 0 : 1;
        int index = (int) ((my - y) / ROW) * 2 + col;
        if (index >= options.size()) return false;
        options.get(index).adjust((mx - x - col * cell) / cell, button);
        FeatureConfiguration.save();
        return true;
    }

    void write(Properties p) {
        for (var o : options) p.setProperty(key(o), Double.toString(o.value));
    }

    void read(Properties p) {
        for (var o : options) {
            try {
                double n = Double.parseDouble(p.getProperty(key(o), Double.toString(o.initial)));
                o.value = Double.isFinite(n) ? Math.clamp(n, o.min, o.max) : o.initial;
                if (o.choices.length != 0) o.value = Math.round(o.value);
            } catch (NumberFormatException invalid) {
                o.value = o.initial;
            }
        }
    }

    private String key(Option option) {
        return prefix + "." + option.label.toLowerCase(Locale.ROOT).replace(' ', '_');
    }
}
