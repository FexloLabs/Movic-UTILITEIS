package me.flashyreese.mods.sodiumextra.compat;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Properties;
import org.lwjgl.glfw.GLFW;
final class AutoSwapSettings {
    private static int open = -1;
    private static boolean binding;
    private static final int ROW_HEIGHT = 54, OPTION_HEIGHT = 28;
    private static final AutoSwapFeature.Kind[] OPTIONS = AutoSwapFeature.Kind.values();
    static float height() { return 166 + (open >= 0 ? OPTIONS.length * OPTION_HEIGHT + 4 : 0); }
    private static float rowY(int row, float y) {
        return y + row * ROW_HEIGHT + (open >= 0 && row > open ? OPTIONS.length * OPTION_HEIGHT + 4 : 0);
    }
    static void draw(Graphics2D g, int mx, int my, float x, float width, float y) {
        for (int row = 0; row < 3; row++) {
            float top = rowY(row, y);
            g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
            g.setColor(new Color(195, 204, 224));
            g.drawString(row == 0 ? "С" : row == 1 ? "На" : "Бинд на свап", x, top + 12);
            g.setColor(new Color(28, 38, 49));
            g.fill(new RoundRectangle2D.Float(x, top + 18, width, 28, 7, 7));
            g.setFont(OverlayTextureRenderer.FONT_SMALL);
            g.setColor(new Color(220, 232, 244));
            String name = row == 0 ? AutoSwapFeature.from.label : row == 1 ? AutoSwapFeature.to.label : keyName();
            g.drawString(name, x + 9, top + 37);
            if (row < 2) {
                int arrowX = Math.round(x + width - 13), arrowY = Math.round(top + 34);
                int direction = open == row ? -1 : 1;
                g.drawLine(arrowX - 5, arrowY - direction * 2, arrowX, arrowY + direction * 3);
                g.drawLine(arrowX, arrowY + direction * 3, arrowX + 5, arrowY - direction * 2);
            }
            if (open == row) {
                float menuY = top + 47;
                g.setColor(new Color(23, 32, 42));
                g.fill(new RoundRectangle2D.Float(x, menuY, width, OPTIONS.length * OPTION_HEIGHT, 7, 7));
                var selected = row == 0 ? AutoSwapFeature.from : AutoSwapFeature.to;
                for (int i = 0; i < OPTIONS.length; i++) {
                    float optionY = menuY + i * OPTION_HEIGHT;
                    if (mx >= x && mx < x + width && my >= optionY && my < optionY + OPTION_HEIGHT) {
                        g.setColor(new Color(40, 52, 65));
                        g.fill(new RoundRectangle2D.Float(x + 2, optionY + 1, width - 4, OPTION_HEIGHT - 2, 5, 5));
                    }
                    g.setColor(OPTIONS[i] == selected ? Color.WHITE : new Color(180, 195, 210));
                    g.drawString(OPTIONS[i].label, x + 10, optionY + 18);
                }
            }
        }
    }
    private static String keyName() {
        if (binding) return "Нажми клавишу…";
        if (AutoSwapFeature.swapKey < 0) return "None";
        String name = GLFW.glfwGetKeyName(AutoSwapFeature.swapKey, 0);
        return name == null ? "Key " + AutoSwapFeature.swapKey : name.toUpperCase(java.util.Locale.ROOT);
    }
    static boolean click(double mx, double my, int button, float x, float width, float y) {
        if (button != 0) return false;
        if (mx < x || mx >= x + width) { boolean hadMenu = open >= 0; open = -1; return hadMenu; }
        if (open >= 0) {
            float start = rowY(open,y) + 47;
            if (my >= start && my < start + OPTIONS.length * OPTION_HEIGHT) {
                var selected = OPTIONS[(int)((my-start)/OPTION_HEIGHT)];
                if (open == 0) AutoSwapFeature.from = selected; else AutoSwapFeature.to = selected;
                open = -1; FeatureConfiguration.save(); return true;
            }
        }
        for (int row = 0; row < 3; row++) {
            float top = rowY(row,y);
            if (my >= top + 18 && my < top + 46) {
                if (row == 2) { binding = true; open = -1; }
                else { open = open == row ? -1 : row; binding = false; }
                return true;
            }
        }
        boolean hadMenu = open >= 0; open = -1; return hadMenu;
    }
    static boolean keyPressed(int key) {
        if (!binding) { if (key == GLFW.GLFW_KEY_ESCAPE && open >= 0) { open = -1; return true; } return false; }
        AutoSwapFeature.swapKey = key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE ? -1 : key;
        binding = false; FeatureConfiguration.save(); return true;
    }
    static void write(Properties p) {
        p.setProperty("autoswap.from", AutoSwapFeature.from.name()); p.setProperty("autoswap.to", AutoSwapFeature.to.name());
        p.setProperty("autoswap.key", Integer.toString(AutoSwapFeature.swapKey));
    }
    static void read(Properties p) {
        try { AutoSwapFeature.from = AutoSwapFeature.Kind.valueOf(p.getProperty("autoswap.from", "TALISMAN")); }
        catch (IllegalArgumentException e) { AutoSwapFeature.from = AutoSwapFeature.Kind.TALISMAN; }
        try { AutoSwapFeature.to = AutoSwapFeature.Kind.valueOf(p.getProperty("autoswap.to", "TOTEM")); }
        catch (IllegalArgumentException e) { AutoSwapFeature.to = AutoSwapFeature.Kind.TOTEM; }
        try { int key = Integer.parseInt(p.getProperty("autoswap.key", "-1")); AutoSwapFeature.swapKey = key >= 32 && key <= GLFW.GLFW_KEY_LAST ? key : -1; }
        catch (NumberFormatException e) { AutoSwapFeature.swapKey = -1; }
    }
}
