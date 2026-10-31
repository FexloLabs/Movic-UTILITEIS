package me.flashyreese.mods.sodiumextra.compat;

import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

final class AuctionHelperSettings {
    private record Control(String id, String label, int height) {}
    private static boolean draggingDurability;
    private static boolean draggingCount;
    private static boolean editingCommand;
    private static boolean waitingForSearchKey;

    private AuctionHelperSettings() {}

    private static List<Control> controls() {
        List<Control> rows = new ArrayList<>();
        rows.add(new Control("count", "Количество предметов", 28));
        if (AuctionHelperFeature.countEnabled) {
            rows.add(new Control("count.mode", "Условие", 28));
            rows.add(new Control("count.value", "Количество", 42));
        }
        rows.add(new Control("calculator", "Калькулятор команд", 28));
        rows.add(new Control("durability", "Прочность", 42));
        rows.add(new Control("balance", "Учитывать баланс", 28));
        rows.add(new Control("enchanted", "Только зачарованные", 28));
        rows.add(new Control("filters", "Фильтры", 28));
        if (AuctionHelperFeature.filtersEnabled) for (AuctionHelperFeature.FilterGroup group : AuctionHelperFeature.GROUPS) {
            rows.add(new Control("group." + group.id, group.label, 28));
            if (group.open) for (int i = 0; i < group.keys.length; i++)
                rows.add(new Control("option." + group.id + "." + group.keys[i], group.labels[i], 26));
        }
        rows.add(new Control("search.key", "Клавиша поиска", 28));
        rows.add(new Control("search.command", "Команда поиска", 52));
        return rows;
    }

    static float getHeight() {
        float height = 18f;
        for (Control row : controls()) height += row.height;
        return height;
    }

    static void draw(Graphics2D g, float rx, float rw, float y) {
        y += 4f;
        for (Control row : controls()) {
            String id = row.id;
            boolean nested = id.startsWith("option.");
            float x = rx + (nested ? 18f : id.startsWith("group.") ? 9f : 0f);
            g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
            g.setColor(nested ? new Color(170, 185, 202) : new Color(205, 214, 230));
            g.drawString(row.label, x, y + 18f);
            if (id.equals("durability") || id.equals("count.value")) {
                int value = id.equals("durability") ? AuctionHelperFeature.durability : AuctionHelperFeature.countValue;
                int min = id.equals("durability") ? 0 : 1;
                int max = id.equals("durability") ? 100 : 64;
                String text = value + (id.equals("durability") ? "%" : "");
                g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
                g.drawString(text, rx + rw - g.getFontMetrics().stringWidth(text), y + 18f);
                float sy = y + 30f;
                g.setColor(new Color(0, 0, 0, 85));
                g.fill(new RoundRectangle2D.Float(rx, sy, rw, 5f, 5f, 5f));
                float fill = rw * (value - min) / (max - min);
                g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
                g.fill(new RoundRectangle2D.Float(rx, sy, Math.max(1f, fill), 5f, 5f, 5f));
                g.setColor(Color.WHITE);
                g.fillOval(Math.round(rx + fill - 5f), Math.round(sy - 3f), 10, 10);
            } else if (id.equals("search.command")) {
                String value = AuctionHelperFeature.searchCommand + (editingCommand ? "|" : "");
                g.setColor(new Color(28, 38, 49));
                g.fill(new RoundRectangle2D.Float(rx, y + 23f, rw, 26f, 7f, 7f));
                g.setColor(new Color(125, 175, 215));
                while (g.getFontMetrics().stringWidth(value) > rw - 18f && value.length() > 1)
                    value = value.substring(1);
                g.drawString(value, rx + 9f, y + 41f);
            } else {
                String value = value(id);
                g.setFont(OverlayTextureRenderer.FONT_SMALL);
                g.setColor(new Color(110, 185, 230));
                g.drawString(value, rx + rw - g.getFontMetrics().stringWidth(value), y + 18f);
            }
            y += row.height;
        }
    }

    private static String value(String id) {
        return switch (id) {
            case "count" -> AuctionHelperFeature.countEnabled ? "Вкл" : "Выкл";
            case "count.mode" -> AuctionHelperFeature.countExact ? "Точно" : "Не меньше";
            case "calculator" -> AuctionHelperFeature.calculator ? "Вкл" : "Выкл";
            case "balance" -> AuctionHelperFeature.balanceInclusion ? "Вкл" : "Выкл";
            case "enchanted" -> AuctionHelperFeature.enchantmentsOnly ? "Вкл" : "Выкл";
            case "filters" -> AuctionHelperFeature.filtersEnabled ? "Вкл" : "Выкл";
            case "search.key" -> waitingForSearchKey ? "Нажмите клавишу" : FeatureConfiguration.getKeyName(AuctionHelperFeature.searchKey);
            default -> {
                if (id.startsWith("group.")) {
                    AuctionHelperFeature.FilterGroup group = findGroup(id.substring(6));
                    yield group != null && group.open ? "Свернуть" : "Открыть";
                }
                String[] parts = id.split("\\.", 3);
                AuctionHelperFeature.FilterGroup group = parts.length == 3 ? findGroup(parts[1]) : null;
                yield group != null && group.has(parts[2]) ? "Да" : "Нет";
            }
        };
    }

    private static AuctionHelperFeature.FilterGroup findGroup(String id) {
        for (AuctionHelperFeature.FilterGroup group : AuctionHelperFeature.GROUPS)
            if (group.id.equals(id)) return group;
        return null;
    }

    static boolean click(double mx, double my, float rx, float rw, float y) {
        if (mx < rx || mx > rx + rw) return false;
        y += 4f;
        for (Control row : controls()) {
            if (my >= y && my < y + row.height) {
                String id = row.id;
                switch (id) {
                    case "count" -> AuctionHelperFeature.countEnabled = !AuctionHelperFeature.countEnabled;
                    case "count.mode" -> AuctionHelperFeature.countExact = !AuctionHelperFeature.countExact;
                    case "count.value" -> { draggingCount = true; updateSlider(mx, rx, rw); }
                    case "calculator" -> AuctionHelperFeature.calculator = !AuctionHelperFeature.calculator;
                    case "durability" -> { draggingDurability = true; updateSlider(mx, rx, rw); }
                    case "balance" -> AuctionHelperFeature.balanceInclusion = !AuctionHelperFeature.balanceInclusion;
                    case "enchanted" -> AuctionHelperFeature.enchantmentsOnly = !AuctionHelperFeature.enchantmentsOnly;
                    case "filters" -> AuctionHelperFeature.filtersEnabled = !AuctionHelperFeature.filtersEnabled;
                    case "search.key" -> { waitingForSearchKey = true; editingCommand = false; }
                    case "search.command" -> { editingCommand = true; waitingForSearchKey = false; }
                    default -> {
                        if (id.startsWith("group.")) {
                            AuctionHelperFeature.FilterGroup group = findGroup(id.substring(6));
                            if (group != null) group.open = !group.open;
                        } else if (id.startsWith("option.")) {
                            String[] parts = id.split("\\.", 3);
                            AuctionHelperFeature.FilterGroup group = findGroup(parts[1]);
                            if (group != null) for (int i = 0; i < group.keys.length; i++)
                                if (group.keys[i].equals(parts[2])) group.selected[i] = !group.selected[i];
                        }
                    }
                }
                FeatureConfiguration.save();
                return true;
            }
            y += row.height;
        }
        editingCommand = false;
        return false;
    }

    static boolean drag(double mx, float rx, float rw) {
        if (!draggingCount && !draggingDurability) return false;
        updateSlider(mx, rx, rw);
        return true;
    }

    private static void updateSlider(double mx, float rx, float rw) {
        double pct = Math.max(0d, Math.min(1d, (mx - rx) / rw));
        if (draggingCount) AuctionHelperFeature.countValue = 1 + (int) Math.round(63d * pct);
        if (draggingDurability) AuctionHelperFeature.durability = (int) Math.round(100d * pct);
    }

    static boolean release() {
        boolean dragging = draggingCount || draggingDurability;
        draggingCount = draggingDurability = false;
        if (dragging) FeatureConfiguration.save();
        return dragging;
    }

    static boolean keyPressed(int key) {
        if (waitingForSearchKey) {
            AuctionHelperFeature.searchKey = key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_DELETE ? -1 : key;
            waitingForSearchKey = false;
            FeatureConfiguration.save();
            return true;
        }
        if (!editingCommand) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER) editingCommand = false;
        else if (key == GLFW.GLFW_KEY_BACKSPACE && !AuctionHelperFeature.searchCommand.isEmpty())
            AuctionHelperFeature.searchCommand = AuctionHelperFeature.searchCommand.substring(0, AuctionHelperFeature.searchCommand.length() - 1);
        FeatureConfiguration.save();
        return true;
    }

    static boolean charTyped(String value) {
        if (!editingCommand) return false;
        if (AuctionHelperFeature.searchCommand.length() + value.length() <= 50)
            AuctionHelperFeature.searchCommand += value;
        FeatureConfiguration.save();
        return true;
    }

    static void unfocus() { editingCommand = waitingForSearchKey = false; }
}
