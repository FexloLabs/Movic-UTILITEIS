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

public class EnabledFeaturesHud {
    private static final int BOX_W = 240;
    private static final int BOX_H = 280;

    private static OverlayTextureRenderer hudCanvas;

    private static boolean dragging = false;
    private static boolean resizing = false;
    private static float dragOffsetX = 0f;
    private static float dragOffsetY = 0f;
    private static float resizeStartMouseX;
    private static float resizeStartScale;
    private static boolean wasMouseDown = false;

    private static float chatFrameAnim = 0f;
    private static long lastNano = System.nanoTime();
    private static int lastContentSignature = Integer.MIN_VALUE;
    private static boolean lastAlignRight;
    private static boolean lastDragHighlight;
    private static long lastCanvasUploadNano = 0L;

    private static class AnimEntry {
        final String displayText;
        final float anim;

        AnimEntry(String displayText, float anim) {
            this.displayText = displayText;
            this.anim = anim;
        }
    }

    public static void render(DrawContext context) {
        if (EncryptedStrings.isTampered()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.options.hudHidden) return;
        if (FeatureConfiguration.ENABLED_FEATURES_HUD == null || !FeatureConfiguration.ENABLED_FEATURES_HUD.isEnabled()) {
            dragging = false;
            resizing = false;
            wasMouseDown = false;
            return;
        }

        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0f, (now - lastNano) / 1_000_000_000f));
        lastNano = now;

        boolean inChat = client.currentScreen instanceof ChatScreen;
        chatFrameAnim = OverlayTextureRenderer.approach(chatFrameAnim, inChat ? 1f : 0f, dt * 9f);

        List<AnimEntry> entries = new ArrayList<>();
        boolean anyAnimating = (chatFrameAnim > 0.005f && chatFrameAnim < 0.995f);

        for (FeatureConfiguration.FeatureEntry m : FeatureConfiguration.ENTRIES) {
            if (m == null || m == FeatureConfiguration.ENABLED_FEATURES_HUD
                    || m == FeatureConfiguration.WATERMARK || m == FeatureConfiguration.TARGET_HUD) continue;
            float target = m.isEnabled() ? 1f : 0f;
            if (Math.abs(m.hudAnim - target) > 0.002f) {
                anyAnimating = true;
                m.hudAnim = OverlayTextureRenderer.approach(m.hudAnim, target, dt * 9f);
            } else {
                m.hudAnim = target;
            }

            if (m.hudAnim > 0.01f) {
                entries.add(new AnimEntry(HudFeatureRegistry.formatModuleLabel(m), m.hudAnim));
            }
        }

        if (entries.isEmpty() && chatFrameAnim <= 0.01f) {
            return;
        }

        int screenW = context.getScaledWindowWidth();
        int screenH = context.getScaledWindowHeight();

        float scale = FeatureConfiguration.clampHudScale(FeatureConfiguration.hudScale);
        if (FeatureConfiguration.hudPosX < 0) {
            FeatureConfiguration.hudPosX = screenW - BOX_W * scale - 8f;
            FeatureConfiguration.hudPosY = 8f;
        }

        float boxX = Math.max(2f, Math.min(screenW - BOX_W * scale - 2f, FeatureConfiguration.hudPosX));
        float boxY = Math.max(2f, Math.min(screenH - BOX_H * scale - 2f, FeatureConfiguration.hudPosY));

        boolean hoveredInChat = false;
        if (inChat) {
            double mx = client.mouse.getX() * (double) screenW / (double) client.getWindow().getWidth();
            double my = client.mouse.getY() * (double) screenH / (double) client.getWindow().getHeight();
            boolean leftDown = GLFW.glfwGetMouseButton(client.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;

            int activeCount = Math.max(1, entries.size());
            float interactiveH = 22f + activeCount * 25f;
            hoveredInChat = (mx >= boxX && mx <= boxX + BOX_W * scale
                    && my >= boxY && my <= boxY + interactiveH * scale);
            boolean onResizeHandle = hoveredInChat
                    && mx >= boxX + (BOX_W - 17f) * scale
                    && my >= boxY + (interactiveH - 17f) * scale;

            if (leftDown && !wasMouseDown && hoveredInChat) {
                if (onResizeHandle) {
                    resizing = true;
                    resizeStartMouseX = (float) mx;
                    resizeStartScale = scale;
                } else {
                    dragging = true;
                    dragOffsetX = (float) mx - boxX;
                    dragOffsetY = (float) my - boxY;
                }
            } else if (leftDown && resizing) {
                FeatureConfiguration.hudScale = FeatureConfiguration.clampHudScale(
                        resizeStartScale + ((float) mx - resizeStartMouseX) / BOX_W);
                scale = FeatureConfiguration.hudScale;
                boxX = Math.max(2f, Math.min(screenW - BOX_W * scale - 2f, boxX));
                boxY = Math.max(2f, Math.min(screenH - BOX_H * scale - 2f, boxY));
                FeatureConfiguration.hudPosX = boxX;
                FeatureConfiguration.hudPosY = boxY;
            } else if (leftDown && dragging) {
                boxX = Math.max(2f, Math.min(screenW - BOX_W * scale - 2f, (float) mx - dragOffsetX));
                boxY = Math.max(2f, Math.min(screenH - BOX_H * scale - 2f, (float) my - dragOffsetY));
                FeatureConfiguration.hudPosX = boxX;
                FeatureConfiguration.hudPosY = boxY;
            } else if (!leftDown && (dragging || resizing)) {
                dragging = false;
                resizing = false;
                FeatureConfiguration.save();
            }
            wasMouseDown = leftDown;
        } else {
            if (dragging || resizing) {
                dragging = false;
                resizing = false;
                FeatureConfiguration.save();
            }
            wasMouseDown = false;
        }

        boolean alignRight = (boxX + BOX_W * scale / 2f) >= (screenW / 2f);

        if (hudCanvas == null) {
            hudCanvas = new OverlayTextureRenderer("frame_monitor", BOX_W, BOX_H);
        } else {
            hudCanvas.ensureSize(BOX_W, BOX_H);
        }

        boolean dragHighlight = hoveredInChat || dragging || resizing;
        int contentSignature = entries.size();
        for (AnimEntry entry : entries) {
            contentSignature = 31 * contentSignature + entry.displayText.hashCode();
        }
        boolean contentChanged = contentSignature != lastContentSignature
                || alignRight != lastAlignRight || dragHighlight != lastDragHighlight;
        if ((anyAnimating || contentChanged)
                && (contentChanged || now - lastCanvasUploadNano >= 16_000_000L)) {
            lastCanvasUploadNano = now;
            lastContentSignature = contentSignature;
            lastAlignRight = alignRight;
            lastDragHighlight = dragHighlight;
            Graphics2D g = hudCanvas.begin();
            drawArrayList(g, entries, chatFrameAnim, dragHighlight, alignRight);
            hudCanvas.upload();
        }

        hudCanvas.drawSubQuad(context, Math.round(boxX), Math.round(boxY),
                Math.round(boxX + BOX_W * scale), Math.round(boxY + BOX_H * scale), 0f, 1f, 0f, 1f);
    }

    private static void drawArrayList(Graphics2D g, List<AnimEntry> entries, float chatAnim, boolean highlightDrag, boolean alignRight) {
        g.setFont(OverlayTextureRenderer.FONT_HUD);
        final FontMetrics fmSort = g.getFontMetrics();

        List<AnimEntry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingInt((AnimEntry e) -> fmSort.stringWidth(e.displayText)).reversed());

        float y = 4f;

        if (chatAnim > 0.01f) {
            float cEase = OverlayTextureRenderer.easeOutCubic(chatAnim);
            int count = Math.max(1, sorted.size());
            float frameH = 22f + count * 25f;
            Composite oc = g.getComposite();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, cEase))));

            OverlayTextureRenderer.drawGlass(g, 1f, 1f, BOX_W - 2f, frameH, 12f, highlightDrag ? 1.2f : 0.7f, 0f);
            if (highlightDrag) {
                g.setColor(OverlayTextureRenderer.accentAlpha(80));
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f, new float[]{4f, 3f}, 0f));
                g.draw(new RoundRectangle2D.Float(1f, 1f, BOX_W - 2f, frameH, 12f, 12f));
                g.setStroke(new BasicStroke(1f));
            }
            g.setComposite(oc);

            g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
            g.setColor(new Color(220, 235, 255, Math.round(240 * cEase)));
            String dragTitle = EncryptedStrings.DRAG_HINT();
            int dtw = g.getFontMetrics().stringWidth(dragTitle);
            g.drawString(dragTitle, (BOX_W - dtw) / 2f, 15f);
            g.setColor(new Color(158, 184, 205, Math.round(220 * cEase)));
            float handleX = BOX_W - 13f;
            float handleY = frameH - 13f;
            g.drawLine(Math.round(handleX), Math.round(handleY + 9f), Math.round(handleX + 9f), Math.round(handleY));
            g.drawLine(Math.round(handleX + 4f), Math.round(handleY + 9f), Math.round(handleX + 9f), Math.round(handleY + 4f));
            y = 4f + 18f * cEase;
        }

        if (sorted.isEmpty() && chatAnim > 0.01f) {
            sorted.add(new AnimEntry(EncryptedStrings.NO_ACTIVE(), chatAnim));
        }

        g.setFont(OverlayTextureRenderer.FONT_HUD);
        FontMetrics fm = g.getFontMetrics();

        for (int i = 0; i < sorted.size(); i++) {
            AnimEntry entry = sorted.get(i);
            String text = entry.displayText;
            float t = entry.anim;
            float slideEase = OverlayTextureRenderer.easeOutCubic(t);
            float alphaEase = OverlayTextureRenderer.easeOutCubic(t);

            int tw = fm.stringWidth(text);
            float cardW = tw + 24f;
            float cardH = 22f;

            float targetX = alignRight ? (BOX_W - cardW - 4f) : 4f;
            float slideDist = (cardW + 16f) * (1f - slideEase);
            float cardX = alignRight ? (targetX + slideDist) : (targetX - slideDist);

            int textAlpha = Math.max(0, Math.min(255, Math.round(255 * alphaEase)));

            Color waveAccent = OverlayTextureRenderer.lerpColor(
                    new Color(116, 186, 232, textAlpha),
                    new Color(161, 205, 238, textAlpha),
                    Math.min(1f, i * 0.12f));

            Composite oc = g.getComposite();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alphaEase))));

            RoundRectangle2D.Float cardShape = new RoundRectangle2D.Float(cardX, y, cardW, cardH, 7f, 7f);
            g.setColor(new Color(22, 29, 38));
            g.fill(cardShape);

            float barX = alignRight ? (cardX + cardW - 3f) : (cardX + 1f);
            g.setColor(waveAccent);
            g.fill(new RoundRectangle2D.Float(barX, y + 4f, 2f, cardH - 8f, 2f, 2f));

            g.setComposite(oc);

            // Текст (название белое, тег акцентного цвета)
            int bracketIdx = text.indexOf(" [");
            float textX = alignRight ? (cardX + 10f) : (cardX + 12f);
            float textY = y + 15.5f;

            if (bracketIdx > 0) {
                String mainPart = text.substring(0, bracketIdx);
                String tagPart = text.substring(bracketIdx);
                g.setColor(new Color(250, 252, 255, textAlpha));
                g.drawString(mainPart, textX, textY);
                int mw = fm.stringWidth(mainPart);
                g.setColor(waveAccent);
                g.drawString(tagPart, textX + mw, textY);
            } else {
                g.setColor(new Color(250, 252, 255, textAlpha));
                g.drawString(text, textX, textY);
            }

            y += (cardH + 3f) * alphaEase;
        }
    }
}
