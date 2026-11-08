package me.flashyreese.mods.sodiumextra.compat;

import me.flashyreese.mods.sodiumextra.compat.mixin.BossBarHudAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ClientBossBar;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.lwjgl.glfw.GLFW;

import java.awt.BasicStroke;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class WatermarkHud {
    private static final int WIDTH = 420;
    private static final int HEIGHT = 16;
    private static final DateTimeFormatter CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final long PVP_DURATION_NANOS = 30_000_000_000L;
    private static final Pattern PVP_BOSS_BAR = Pattern.compile("(?i)pvp|пвп|режим боя|combat");
    private static final Pattern PVP_BOSS_SECONDS = Pattern.compile("(?i)(\\d{1,3})\\s*(?:сек(?:унд[аы]?)?|с|s)(?![a-zа-я])");
    private static final Pattern PVP_BOSS_CLOCK = Pattern.compile("(\\d{1,2}):(\\d{2})");
    private static final Font BRAND_FONT = OverlayTextureRenderer.FONT_ELITE_BRAND.deriveFont(9.5f);
    private static final Font VALUE_FONT = OverlayTextureRenderer.FONT_SMALL.deriveFont(9f);
    private static final float OPTION_H = 22f;
    private static final int VISIBLE_OPTIONS = 4;

    private static OverlayTextureRenderer canvas;
    private static long lastSampleMs;
    private static String lastSignature = "";
    private static int islandWidth = 150;
    private static int activeMenuSlot = -1;
    private static int lastMenuSlot = -1;
    private static int menuScroll;
    private static float menuProgress;
    private static boolean dragging;
    private static boolean resizing;
    private static boolean wasMouseDown;
    private static float dragOffsetX;
    private static float dragOffsetY;
    private static float resizeStartMouseX;
    private static float resizeStartScale;
    private static volatile long lastTimePacketNanos;
    private static volatile float estimatedTps = Float.NaN;
    private static volatile long pvpExpiresAtNanos;
    private static Object pvpWorld;
    private static boolean serverPvpBarSeen;
    private static int lastServerPvpSeconds;
    private static long lastServerPvpSampleNanos;

    private WatermarkHud() {}

    public static void onConfirmedPlayerDamage(MinecraftClient client, Entity target) {
        tickPvp(client);
        if (client.player != null && client.player.isAlive()
                && target instanceof PlayerEntity && target != client.player) {
            pvpExpiresAtNanos = System.nanoTime() + PVP_DURATION_NANOS;
        }
    }

    public static void tickPvp(MinecraftClient client) {
        if (client.world != pvpWorld) {
            pvpWorld = client.world;
            pvpExpiresAtNanos = 0L;
            serverPvpBarSeen = false;
        }
        if (client.world == null || client.player == null || !client.player.isAlive()) {
            pvpExpiresAtNanos = 0L;
            serverPvpBarSeen = false;
        }
    }

    public static void closeMenu() {
        activeMenuSlot = -1;
        lastMenuSlot = -1;
        menuProgress = 0f;
        menuScroll = 0;
    }

    public static boolean scrollMenu(double mx, double my, double amount, float rx, float rw, float startY) {
        if (activeMenuSlot < 0 || amount == 0) return false;
        float listY = startY + 16f + activeMenuSlot * 34f + 32f;
        if (mx < rx || mx > rx + rw || my < listY || my >= listY + VISIBLE_OPTIONS * OPTION_H) return false;
        int maxScroll = Math.max(0, FeatureConfiguration.WatermarkItem.values().length - VISIBLE_OPTIONS);
        menuScroll = Math.max(0, Math.min(maxScroll, menuScroll - (int) Math.signum(amount)));
        return true;
    }

    public static boolean updateMenuAnimation(float dt) {
        float target = activeMenuSlot >= 0 ? 1f : 0f;
        if (Math.abs(menuProgress - target) < 0.005f) {
            menuProgress = target;
            if (target == 0f) lastMenuSlot = -1;
            return false;
        }
        menuProgress = OverlayTextureRenderer.approach(menuProgress, target, dt * 12f);
        return true;
    }

    public static boolean handleMenuClick(double mx, double my, int button, float rx, float rw, float startY) {
        if (button != 0) return false;
        if (activeMenuSlot >= 0) {
            float buttonY = startY + 16f + activeMenuSlot * 34f;
            if (mx >= rx && mx <= rx + rw && my >= buttonY && my < buttonY + 28f) {
                activeMenuSlot = -1;
                return true;
            }
            float listY = startY + 16f + activeMenuSlot * 34f + 32f;
            FeatureConfiguration.WatermarkItem[] items = FeatureConfiguration.WatermarkItem.values();
            if (mx >= rx && mx <= rx + rw && my >= listY && my < listY + VISIBLE_OPTIONS * OPTION_H) {
                int option = menuScroll + (int) ((my - listY) / OPTION_H);
                FeatureConfiguration.setWatermarkItem(activeMenuSlot, items[option]);
                activeMenuSlot = -1;
                return true;
            }
            activeMenuSlot = -1;
        }
        for (int i = 0; i < 3; i++) {
            float rowY = startY + 16f + i * 34f;
            if (mx >= rx && mx <= rx + rw && my >= rowY && my < rowY + 28f) {
                activeMenuSlot = i;
                lastMenuSlot = i;
                menuScroll = 0;
                return true;
            }
        }
        return false;
    }

    public static float getSettingsHeight(float startY) {
        return startY + 164f;
    }

    public static float drawSettings(Graphics2D g, int mx, int my, float rx, float rw, float startY) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(190, 204, 220));
        g.drawString("Показатели острова", rx, startY);
        for (int i = 0; i < 3; i++) {
            float rowY = startY + 16f + i * 34f;
            boolean hovered = mx >= rx && mx <= rx + rw && my >= rowY && my < rowY + 28f;
            g.setColor(hovered ? new Color(48, 62, 77) : new Color(35, 45, 57));
            g.fill(new RoundRectangle2D.Float(rx, rowY, rw, 28f, 7f, 7f));
            g.setFont(OverlayTextureRenderer.FONT_SMALL);
            g.setColor(new Color(134, 152, 170));
            g.drawString(String.format(Locale.ROOT, "%02d", i + 1), rx + 10f, rowY + 18f);
            g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
            g.setColor(new Color(240, 245, 250));
            g.drawString(FeatureConfiguration.watermarkItems[i].label, rx + 36f, rowY + 19f);
            g.setColor(new Color(145, 165, 184));
            int ax = Math.round(rx + rw - 16f);
            int ay = Math.round(rowY + 14f);
            g.drawLine(ax - 3, ay - 2, ax, ay + 1);
            g.drawLine(ax, ay + 1, ax + 3, ay - 2);
        }
        g.setFont(OverlayTextureRenderer.FONT_SMALL);
        g.setColor(new Color(113, 130, 149));
        g.drawString("Нажми на слот для выбора", rx, startY + 122f);
        g.drawString("Перемещение: открой чат и перетащи", rx, startY + 138f);
        return getSettingsHeight(startY);
    }

    public static void drawMenuOverlay(Graphics2D g, int mx, int my, float rx, float rw, float startY) {
        if (lastMenuSlot < 0 || menuProgress <= 0.01f) return;
        float listY = startY + 16f + lastMenuSlot * 34f + 32f;
        FeatureConfiguration.WatermarkItem[] items = FeatureConfiguration.WatermarkItem.values();
        float fullHeight = Math.min(VISIBLE_OPTIONS, items.length) * OPTION_H;
        float reveal = OverlayTextureRenderer.easeOutCubic(menuProgress);
        Composite oldComposite = g.getComposite();
        Shape oldClip = g.getClip();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, reveal));
        g.clip(new RoundRectangle2D.Float(rx, listY, rw, fullHeight * reveal, 8f, 8f));
        g.setColor(new Color(25, 33, 43));
        g.fill(new RoundRectangle2D.Float(rx, listY, rw, fullHeight, 8f, 8f));
        g.setColor(new Color(65, 80, 96));
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Float(rx + 0.5f, listY + 0.5f, rw - 1f, fullHeight - 1f, 8f, 8f));
        for (int row = 0; row < Math.min(VISIBLE_OPTIONS, items.length); row++) {
            int i = menuScroll + row;
            float optionY = listY + row * OPTION_H;
            boolean selected = FeatureConfiguration.watermarkItems[lastMenuSlot] == items[i];
            boolean hovered = activeMenuSlot >= 0 && mx >= rx && mx <= rx + rw
                    && my >= optionY && my < optionY + OPTION_H;
            if (selected || hovered) {
                g.setColor(selected ? new Color(43, 66, 84) : new Color(39, 50, 63));
                g.fill(new RoundRectangle2D.Float(rx + 4f, optionY + 1f, rw - 8f, OPTION_H - 2f, 5f, 5f));
            }
            g.setFont(selected ? OverlayTextureRenderer.FONT_SMALL_BOLD : OverlayTextureRenderer.FONT_SMALL);
            g.setColor(selected ? new Color(242, 247, 251) : new Color(185, 198, 211));
            g.drawString(items[i].label, rx + 11f, optionY + 15f);
        }
        g.setClip(oldClip);
        g.setComposite(oldComposite);
    }

    public static void onWorldTimePacket() {
        long now = System.nanoTime();
        long previous = lastTimePacketNanos;
        lastTimePacketNanos = now;
        if (previous == 0L) return;
        double seconds = (now - previous) / 1_000_000_000.0;
        if (seconds <= 0.1 || seconds > 10.0) {
            estimatedTps = Float.NaN;
            return;
        }
        float sample = (float) Math.max(0, Math.min(20, 20.0 / seconds));
        estimatedTps = Float.isNaN(estimatedTps) ? sample : estimatedTps * 0.7f + sample * 0.3f;
    }

    public static float getEstimatedTps() {
        if (Float.isNaN(estimatedTps) || System.nanoTime() - lastTimePacketNanos > 5_000_000_000L) return 20f;
        return Math.max(1f, Math.min(20f, estimatedTps));
    }

    public static void render(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.options.hudHidden || FeatureConfiguration.WATERMARK == null
                || !FeatureConfiguration.WATERMARK.isEnabled()) {
            dragging = false;
            resizing = false;
            wasMouseDown = false;
            return;
        }

        if (canvas == null) canvas = new OverlayTextureRenderer("watermark", WIDTH, HEIGHT);
        int screenW = context.getScaledWindowWidth();
        int screenH = context.getScaledWindowHeight();
        float scale = FeatureConfiguration.clampHudScale(FeatureConfiguration.watermarkScale);
        float x = clamp(FeatureConfiguration.watermarkPosX, 2f, Math.max(2f, screenW - islandWidth * scale - 2f));
        float y = clamp(FeatureConfiguration.watermarkPosY, 2f, Math.max(2f, screenH - HEIGHT * scale - 2f));
        boolean hoveredInChat = false;
        if (client.currentScreen instanceof ChatScreen) {
            double mx = client.mouse.getX() * (double) screenW / client.getWindow().getWidth();
            double my = client.mouse.getY() * (double) screenH / client.getWindow().getHeight();
            boolean leftDown = GLFW.glfwGetMouseButton(client.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT)
                    == GLFW.GLFW_PRESS;
            hoveredInChat = mx >= x && mx <= x + islandWidth * scale
                    && my >= y && my <= y + HEIGHT * scale;
            boolean onResizeHandle = hoveredInChat
                    && mx >= x + (islandWidth - 13f) * scale
                    && my >= y + (HEIGHT - 13f) * scale;
            if (leftDown && !wasMouseDown && hoveredInChat) {
                if (onResizeHandle) {
                    resizing = true;
                    resizeStartMouseX = (float) mx;
                    resizeStartScale = scale;
                } else {
                    dragging = true;
                    dragOffsetX = (float) mx - x;
                    dragOffsetY = (float) my - y;
                }
            }
            if (leftDown && resizing) {
                FeatureConfiguration.watermarkScale = FeatureConfiguration.clampHudScale(
                        resizeStartScale + ((float) mx - resizeStartMouseX) / islandWidth);
                scale = FeatureConfiguration.watermarkScale;
                x = clamp(x, 2f, Math.max(2f, screenW - islandWidth * scale - 2f));
                y = clamp(y, 2f, Math.max(2f, screenH - HEIGHT * scale - 2f));
                FeatureConfiguration.watermarkPosX = x;
                FeatureConfiguration.watermarkPosY = y;
            }
            if (leftDown && dragging) {
                x = clamp((float) mx - dragOffsetX, 2f, Math.max(2f, screenW - islandWidth * scale - 2f));
                y = clamp((float) my - dragOffsetY, 2f, Math.max(2f, screenH - HEIGHT * scale - 2f));
                FeatureConfiguration.watermarkPosX = x;
                FeatureConfiguration.watermarkPosY = y;
            } else if (!leftDown) {
                dragging = false;
                resizing = false;
            }
            wasMouseDown = leftDown;
        } else {
            dragging = false;
            resizing = false;
            wasMouseDown = false;
        }
        long now = System.currentTimeMillis();
        if (lastSignature.isEmpty() || now - lastSampleMs >= 250L) {
            lastSampleMs = now;
            int pvpSeconds = pvpSecondsRemaining(client);
            String[] values = new String[3];
            for (int i = 0; i < values.length; i++) {
                values[i] = FeatureConfiguration.watermarkItems[i] == FeatureConfiguration.WatermarkItem.NONE
                        ? "" : valueFor(client, FeatureConfiguration.watermarkItems[i], pvpSeconds);
            }
            boolean inPvp = pvpSeconds > 0;
            String signature = inPvp + "|" + (hoveredInChat || dragging || resizing) + FeatureConfiguration.watermarkItems[0].name() + values[0]
                    + FeatureConfiguration.watermarkItems[1].name() + values[1]
                    + FeatureConfiguration.watermarkItems[2].name() + values[2];
            if (!signature.equals(lastSignature)) {
                lastSignature = signature;
                Graphics2D g = canvas.begin();
                drawIsland(g, values, hoveredInChat || dragging || resizing, inPvp);
                canvas.upload();
            }
        }
        canvas.drawSubQuad(context, Math.round(x), Math.round(y),
                Math.round(x + islandWidth * scale), Math.round(y + HEIGHT * scale),
                0f, islandWidth / (float) WIDTH, 0f, 1f);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String valueFor(MinecraftClient client, FeatureConfiguration.WatermarkItem item, int pvpSeconds) {
        return switch (item) {
            case NONE -> "";
            case TIME -> LocalTime.now().format(CLOCK_FORMAT);
            case FPS -> client.getCurrentFps() + " FPS";
            case PING -> {
                PlayerListEntry entry = client.getNetworkHandler() == null ? null
                        : client.getNetworkHandler().getPlayerListEntry(client.player.getUuid());
                yield entry == null ? "- ms" : entry.getLatency() + " ms";
            }
            case TPS -> {
                long age = System.nanoTime() - lastTimePacketNanos;
                yield Float.isNaN(estimatedTps) || age > 5_000_000_000L ? "- TPS"
                        : String.format(Locale.ROOT, "%.1f TPS", estimatedTps);
            }
            case PVP -> {
                yield pvpSeconds > 0 ? "PvP " + pvpSeconds + "с" : "PvP -";
            }
        };
    }

    private static int pvpSecondsRemaining(MinecraftClient client) {
        if (client.player == null || !client.player.isAlive()) return 0;
        if (!((Object) client.inGameHud.getBossBarHud() instanceof BossBarHudAccessor accessor)) return 0;
        Map<UUID, ClientBossBar> bars = accessor.movic$getBossBars();
        for (ClientBossBar bar : bars.values()) {
            String title = bar.getName().getString();
            if (!PVP_BOSS_BAR.matcher(title).find()) continue;
            Matcher seconds = PVP_BOSS_SECONDS.matcher(title);
            int remaining;
            if (seconds.find()) {
                remaining = Integer.parseInt(seconds.group(1));
            } else {
                Matcher clock = PVP_BOSS_CLOCK.matcher(title);
                remaining = clock.find()
                        ? Integer.parseInt(clock.group(1)) * 60 + Integer.parseInt(clock.group(2))
                        : Math.round(bar.getPercent() * 30f);
            }
            serverPvpBarSeen = true;
            lastServerPvpSeconds = Math.max(0, remaining);
            lastServerPvpSampleNanos = System.nanoTime();
            return lastServerPvpSeconds;
        }
        if (serverPvpBarSeen) {
            if (System.nanoTime() - lastServerPvpSampleNanos < 500_000_000L) {
                return lastServerPvpSeconds;
            }
            serverPvpBarSeen = false;
            pvpExpiresAtNanos = 0L;
            return 0;
        }
        long remaining = pvpExpiresAtNanos - System.nanoTime();
        return remaining <= 0 ? 0 : (int) Math.min(30L, (remaining + 999_999_999L) / 1_000_000_000L);
    }

    private static void drawIsland(Graphics2D g, String[] values, boolean highlight, boolean inPvp) {
        g.setFont(BRAND_FONT);
        int brandWidth = g.getFontMetrics().stringWidth("Movic");
        g.setFont(VALUE_FONT);
        int total = 8 + brandWidth + 8;
        for (String value : values) {
            if (!value.isEmpty()) total += 16 + g.getFontMetrics().stringWidth(value);
        }
        islandWidth = Math.min(WIDTH - 2, total);
        OverlayTextureRenderer.drawGlass(g, 1f, 1f, islandWidth - 2f, HEIGHT - 2f, HEIGHT - 2f, .8f, 0);
        if (inPvp) {
            g.setColor(new Color(180, 40, 60, 80));
            g.fill(new RoundRectangle2D.Float(1f, 1f, islandWidth - 2f, HEIGHT - 2f, HEIGHT - 2f, HEIGHT - 2f));
        }
        if (highlight) {
            g.setColor(inPvp ? new Color(255, 125, 125) : new Color(139, 105, 218));
            g.setStroke(new BasicStroke(0.7f));
            g.draw(new RoundRectangle2D.Float(1.5f, 1.5f, islandWidth - 3f, HEIGHT - 3f, 12f, 12f));
            g.setColor(inPvp ? new Color(255, 213, 213) : new Color(187, 199, 215));
            g.drawLine(islandWidth - 8, HEIGHT - 3, islandWidth - 3, HEIGHT - 8);
            g.drawLine(islandWidth - 5, HEIGHT - 3, islandWidth - 3, HEIGHT - 5);
        }
        g.setFont(BRAND_FONT);
        g.setColor(new Color(246, 245, 250));
        g.drawString("Movic", 8f, 11.3f);
        float x = 8f + brandWidth + 6f;
        for (String value : values) {
            if (value.isEmpty()) continue;
            g.setFont(VALUE_FONT);
            g.setColor(inPvp ? new Color(239, 157, 160) : new Color(112, 113, 124));
            g.drawString("/", x, 11.1f);
            x += 8f;
            g.setColor(inPvp ? new Color(255, 242, 243) : new Color(224, 224, 230));
            g.drawString(value, x, 11.1f);
            x += g.getFontMetrics().stringWidth(value) + 8f;
        }
    }
}
