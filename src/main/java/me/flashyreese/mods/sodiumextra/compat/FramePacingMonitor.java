package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class FramePacingMonitor {
    private static final int BOX_W = 175;
    private static final int BOX_H = 115;

    private static GlyphAtlasBuffer hudCanvas;

    private static boolean dragging = false;
    private static float dragOffsetX = 0f;
    private static float dragOffsetY = 0f;
    private static boolean wasMouseDown = false;

    private static float chatFrameAnim = 0f;
    private static long lastNano = System.nanoTime();
    private static long lastUploadMs = 0L;

    private static class AnimEntry {
        final String displayText;
        final float anim;

        AnimEntry(String displayText, float anim) {
            this.displayText = displayText;
            this.anim = anim;
        }
    }

    public static void render(DrawContext context) {
        if (SodiumCompatInitializer.panicMode || StrVault.isTampered()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.options.hudHidden) return;
        if (RenderConfiguration.ARRAY_LIST == null || !RenderConfiguration.ARRAY_LIST.isEnabled()) {
            dragging = false;
            wasMouseDown = false;
            return;
        }

        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.001f, (now - lastNano) / 1_000_000_000f));
        lastNano = now;

        boolean inChat = client.currentScreen instanceof ChatScreen;
        chatFrameAnim = GlyphAtlasBuffer.approach(chatFrameAnim, inChat ? 1f : 0f, dt * 12f);

        List<AnimEntry> entries = new ArrayList<>();
        boolean anyAnimating = (chatFrameAnim > 0.005f && chatFrameAnim < 0.995f);

        RenderConfiguration.Entry[] hudTracked = new RenderConfiguration.Entry[]{
                RenderConfiguration.FT_ANCIENT,
                RenderConfiguration.NO_LAVA
        };
        for (RenderConfiguration.Entry m : hudTracked) {
            if (m == null) continue;
            float target = m.isEnabled() ? 1f : 0f;
            if (Math.abs(m.hudAnim - target) > 0.002f) {
                anyAnimating = true;
                float step = dt * 5.2f;
                if (target > m.hudAnim) {
                    m.hudAnim = Math.min(1f, m.hudAnim + step);
                } else {
                    m.hudAnim = Math.max(0f, m.hudAnim - step);
                }
            } else {
                m.hudAnim = target;
            }

            if (m.hudAnim > 0.01f) {
                String label = (m == RenderConfiguration.FT_ANCIENT)
                        ? (m.getName() + " [" + RenderConfiguration.scanRange + "m]")
                        : m.getName();
                entries.add(new AnimEntry(label, m.hudAnim));
            }
        }

        if (entries.isEmpty() && chatFrameAnim <= 0.01f) {
            return;
        }

        int screenW = context.getScaledWindowWidth();
        int screenH = context.getScaledWindowHeight();

        if (RenderConfiguration.hudPosX < 0) {
            RenderConfiguration.hudPosX = screenW - BOX_W - 8f;
            RenderConfiguration.hudPosY = 8f;
        }

        float boxX = Math.max(2f, Math.min(screenW - BOX_W - 2f, RenderConfiguration.hudPosX));
        float boxY = Math.max(2f, Math.min(screenH - BOX_H - 2f, RenderConfiguration.hudPosY));

        boolean hoveredInChat = false;
        if (inChat) {
            double mx = client.mouse.getX() * (double) screenW / (double) client.getWindow().getWidth();
            double my = client.mouse.getY() * (double) screenH / (double) client.getWindow().getHeight();
            boolean leftDown = GLFW.glfwGetMouseButton(client.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;

            int activeCount = Math.max(1, entries.size());
            float interactiveH = 24f + activeCount * 22f;
            hoveredInChat = (mx >= boxX && mx <= boxX + BOX_W && my >= boxY && my <= boxY + interactiveH);

            if (leftDown && !wasMouseDown && hoveredInChat) {
                dragging = true;
                dragOffsetX = (float) mx - boxX;
                dragOffsetY = (float) my - boxY;
            } else if (leftDown && dragging) {
                boxX = Math.max(2f, Math.min(screenW - BOX_W - 2f, (float) mx - dragOffsetX));
                boxY = Math.max(2f, Math.min(screenH - BOX_H - 2f, (float) my - dragOffsetY));
                RenderConfiguration.hudPosX = boxX;
                RenderConfiguration.hudPosY = boxY;
            } else if (!leftDown && dragging) {
                dragging = false;
                RenderConfiguration.save();
            }
            wasMouseDown = leftDown;
        } else {
            if (dragging) {
                dragging = false;
                RenderConfiguration.save();
            }
            wasMouseDown = false;
        }

        boolean alignRight = (boxX + BOX_W / 2f) >= (screenW / 2f);

        if (hudCanvas == null) {
            hudCanvas = new GlyphAtlasBuffer("frame_monitor", BOX_W, BOX_H);
        }

        long nowMs = System.currentTimeMillis();
        if (anyAnimating || dragging || inChat || (nowMs - lastUploadMs >= 22L)) {
            lastUploadMs = nowMs;
            Graphics2D g = hudCanvas.begin();
            drawArrayList(g, entries, chatFrameAnim, hoveredInChat || dragging, alignRight);
            hudCanvas.upload();
        }

        hudCanvas.drawToScreen(context, Math.round(boxX), Math.round(boxY));
    }

    private static void drawArrayList(Graphics2D g, List<AnimEntry> entries, float chatAnim, boolean highlightDrag, boolean alignRight) {
        g.setFont(GlyphAtlasBuffer.FONT_HUD);
        final FontMetrics fmSort = g.getFontMetrics();

        List<AnimEntry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingInt((AnimEntry e) -> fmSort.stringWidth(e.displayText)).reversed());

        float y = 4f;

        if (chatAnim > 0.01f) {
            float cEase = GlyphAtlasBuffer.easeOutCubic(chatAnim);
            int count = Math.max(1, sorted.size());
            float frameH = 22f + count * 22f;
            int bgAlpha = Math.round((highlightDrag ? 55 : 90) * cEase);
            int borderAlpha = Math.round((highlightDrag ? 225 : 145) * cEase);

            g.setColor(highlightDrag ? new Color(122, 142, 255, bgAlpha) : new Color(30, 34, 44, bgAlpha));
            g.fill(new RoundRectangle2D.Float(1f, 1f, BOX_W - 2f, frameH, 10f, 10f));

            g.setColor(highlightDrag ? new Color(122, 142, 255, borderAlpha) : new Color(140, 152, 182, borderAlpha));
            Stroke old = g.getStroke();
            g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f, new float[]{4f, 3f}, 0f));
            g.draw(new RoundRectangle2D.Float(1f, 1f, BOX_W - 2f, frameH, 10f, 10f));
            g.setStroke(old);

            g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
            g.setColor(new Color(190, 202, 235, Math.round(240 * cEase)));
            String dragTitle = StrVault.DRAG_HINT();
            int dtw = g.getFontMetrics().stringWidth(dragTitle);
            g.drawString(dragTitle, (BOX_W - dtw) / 2f, 15f);
            y = 4f + 18f * cEase;
        }

        if (sorted.isEmpty() && chatAnim > 0.01f) {
            sorted.add(new AnimEntry(StrVault.NO_ACTIVE(), chatAnim));
        }

        g.setFont(GlyphAtlasBuffer.FONT_HUD);
        FontMetrics fm = g.getFontMetrics();

        for (int i = 0; i < sorted.size(); i++) {
            AnimEntry entry = sorted.get(i);
            String text = entry.displayText;
            float t = entry.anim;
            float slideEase = GlyphAtlasBuffer.easeOutBack(t);
            float alphaEase = GlyphAtlasBuffer.easeOutCubic(t);

            int tw = fm.stringWidth(text);
            float cardW = tw + 18f;
            float cardH = 19f;

            float targetX = alignRight ? (BOX_W - cardW - 4f) : 4f;
            float slideDist = (cardW + 16f) * (1f - slideEase);
            float cardX = alignRight ? (targetX + slideDist) : (targetX - slideDist);

            int cardBgAlpha = Math.max(0, Math.min(255, Math.round(228 * alphaEase)));
            int borderAlpha = Math.max(0, Math.min(255, Math.round(115 * alphaEase)));
            int textAlpha = Math.max(0, Math.min(255, Math.round(255 * alphaEase)));

            Color waveAccent = GlyphAtlasBuffer.getWaveColor(i, textAlpha);
            Color waveGlow = GlyphAtlasBuffer.getWaveColor(i, Math.round(65 * alphaEase));

            g.setColor(new Color(32, 36, 46, cardBgAlpha));
            g.fill(new RoundRectangle2D.Float(cardX, y, cardW, cardH, 7f, 7f));

            g.setColor(new Color(95, 108, 142, borderAlpha));
            g.setStroke(new BasicStroke(1.0f));
            g.draw(new RoundRectangle2D.Float(cardX, y, cardW, cardH, 7f, 7f));

            if (alignRight) {
                g.setColor(waveGlow);
                g.fill(new RoundRectangle2D.Float(cardX + cardW - 5.5f, y + 1.5f, 5f, cardH - 3f, 3f, 3f));
                g.setColor(waveAccent);
                g.fill(new RoundRectangle2D.Float(cardX + cardW - 3.2f, y + 3f, 2.5f, cardH - 6f, 2f, 2f));
            } else {
                g.setColor(waveGlow);
                g.fill(new RoundRectangle2D.Float(cardX + 0.5f, y + 1.5f, 5f, cardH - 3f, 3f, 3f));
                g.setColor(waveAccent);
                g.fill(new RoundRectangle2D.Float(cardX + 0.8f, y + 3f, 2.5f, cardH - 6f, 2f, 2f));
            }

            int bracketIdx = text.indexOf(" [");
            float textX = alignRight ? (cardX + 7f) : (cardX + 9f);
            float textY = y + 13.8f;

            if (bracketIdx > 0) {
                String mainPart = text.substring(0, bracketIdx);
                String tagPart = text.substring(bracketIdx);
                g.setColor(new Color(242, 246, 255, textAlpha));
                g.drawString(mainPart, textX, textY);
                int mw = fm.stringWidth(mainPart);
                g.setColor(waveAccent);
                g.drawString(tagPart, textX + mw, textY);
            } else {
                g.setColor(new Color(242, 246, 255, textAlpha));
                g.drawString(text, textX, textY);
            }

            y += (cardH + 3f) * alphaEase;
        }
    }
}
