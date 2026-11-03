package me.flashyreese.mods.sodiumextra.compat;

import java.awt.*;
import java.awt.geom.*;
import java.util.List;
import java.util.Locale;
import org.lwjgl.glfw.GLFW;

final class FriendsPanel {
    private static String input = "", status = "Добавляй друзей по нику или средней кнопкой по игроку.";
    private static boolean focused;
    private static int scroll;
    private static String filter = "";
    private static final int ROW_Y = 192, ROW_H = 29, VISIBLE = 7;
    private FriendsPanel() {}

    static boolean focused() { return focused; }
    static void unfocus() { focused = false; }
    static void drawIcon(Graphics2D g, float x, float y, Color color) {
        g.setColor(color); g.setStroke(new BasicStroke(1.5f));
        g.draw(new Ellipse2D.Float(x + 2, y, 5, 5));
        g.draw(new Arc2D.Float(x, y + 6, 9, 8, 0, 180, Arc2D.OPEN));
        g.draw(new Ellipse2D.Float(x + 9, y + 1, 4, 4));
        g.draw(new Arc2D.Float(x + 8, y + 7, 7, 6, 0, 160, Arc2D.OPEN));
    }

    static void draw(Graphics2D g, int mx, int my, float left, float width, String query) {
        filter = query.toLowerCase(Locale.ROOT);
        float x = left + 28, right = left + width - 28;
        g.setFont(OverlayTextureRenderer.FONT_SMALL); g.setColor(new Color(150, 164, 183));
        g.drawString("Друзья защищены от прямых атак и автоматического наведения.", x, 98);
        g.setColor(new Color(17, 24, 34)); g.fill(new RoundRectangle2D.Float(x, 114, right - x - 98, 32, 9, 9));
        g.setColor(focused ? OverlayTextureRenderer.GLASS_ACCENT : new Color(53, 65, 82));
        g.draw(new RoundRectangle2D.Float(x, 114, right - x - 98, 32, 9, 9));
        g.setFont(OverlayTextureRenderer.FONT_SEARCH); g.setColor(input.isEmpty() ? new Color(116, 132, 153) : Color.WHITE);
        String text = input.isEmpty() && !focused ? "Ник игрока" : input + (focused && System.currentTimeMillis() / 500 % 2 == 0 ? "|" : "");
        g.drawString(text, x + 12, 135);
        g.setColor(new Color(41, 78, 91)); g.fill(new RoundRectangle2D.Float(right - 86, 114, 86, 32, 9, 9));
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD); g.setColor(Color.WHITE); g.drawString("Добавить", right - 75, 134);
        g.setFont(OverlayTextureRenderer.FONT_SMALL); g.setColor(new Color(143, 161, 180)); g.drawString(status, x, 166);
        List<FriendBook.Friend> friends = visible();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, friends.size() - VISIBLE)));
        if (friends.isEmpty()) { g.setColor(new Color(116, 132, 153)); g.drawString("Список пуст", x + 10, ROW_Y + 22); }
        for (int i = scroll; i < Math.min(friends.size(), scroll + VISIBLE); i++) {
            float y = ROW_Y + (i - scroll) * ROW_H;
            g.setColor(new Color(19, 27, 37)); g.fill(new RoundRectangle2D.Float(x, y, right - x, ROW_H - 4, 7, 7));
            g.setColor(new Color(106, 217, 185)); g.fill(new Ellipse2D.Float(x + 11, y + 10, 5, 5));
            g.setColor(new Color(231, 239, 246)); g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD); g.drawString(friends.get(i).name(), x + 27, y + 17);
            boolean hover = mx >= right - 72 && mx <= right && my >= y && my < y + ROW_H - 4;
            g.setColor(hover ? new Color(255, 133, 151) : new Color(184, 118, 133)); g.drawString("Удалить", right - 61, y + 17);
        }
        g.setColor(new Color(126, 143, 161)); g.setFont(OverlayTextureRenderer.FONT_SMALL);
        g.drawString("Всего: " + FriendsFeature.BOOK.list().size() + "  ·  Колесо — прокрутка", x, 416);
    }

    static boolean click(double mx, double my, int button, float left, float width) {
        if (button != 0) return true;
        float x = left + 28, right = left + width - 28;
        focused = mx >= x && mx <= right - 98 && my >= 114 && my <= 146;
        if (mx >= right - 86 && mx <= right && my >= 114 && my <= 146) { add(); return true; }
        List<FriendBook.Friend> friends = visible();
        for (int i = scroll; i < Math.min(friends.size(), scroll + VISIBLE); i++) {
            float y = ROW_Y + (i - scroll) * ROW_H;
            if (mx >= right - 72 && mx <= right && my >= y && my < y + ROW_H - 4) {
                FriendsFeature.remove(friends.get(i).name()); status = "Друг удалён"; return true;
            }
        }
        return true;
    }

    static boolean key(int key, int modifiers, String clipboard) {
        if (!focused) return false;
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) add();
        else if (key == GLFW.GLFW_KEY_ESCAPE) focused = false;
        else if (key == GLFW.GLFW_KEY_BACKSPACE && !input.isEmpty()) input = input.substring(0, input.length() - 1);
        else if (key == GLFW.GLFW_KEY_V && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) type(clipboard);
        return true;
    }

    static boolean type(String value) {
        if (!focused) return false;
        for (char character : value.toCharArray()) if (input.length() < 16 && (Character.isLetterOrDigit(character) && character < 128 || character == '_')) input += character;
        return true;
    }

    static void scroll(double amount) { scroll = Math.max(0, Math.min(Math.max(0, visible().size() - VISIBLE), scroll - (int) Math.signum(amount))); }
    private static List<FriendBook.Friend> visible() { return FriendsFeature.BOOK.list().stream().filter(friend -> friend.name().toLowerCase(Locale.ROOT).contains(filter)).toList(); }
    private static void add() {
        try { FriendsFeature.add(input); status = input + " добавлен в друзья"; input = ""; }
        catch (IllegalArgumentException problem) { status = problem.getMessage(); }
    }
}
