package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3x2fStack;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

public final class PlayerDirectionIndicator {
    private static final int SPRITE_LOGICAL = 26;
    private static OverlayTextureRenderer arrowAtlas;

    private static boolean draggingRadiusSlider = false;
    private static float animatedRadiusPct = -1f;

    private static double[] targetDists = new double[64];
    private static double[] targetRads = new double[64];
    private static int[] targetIndices = new int[64];

    private PlayerDirectionIndicator() {}

    public static void registerEntries() {
        FeatureConfiguration.PLAYER_DIRECTION_INDICATOR = new FeatureConfiguration.FeatureEntry(
                FeatureIds.PLAYER_DIRECTION_INDICATOR, FeatureConfiguration.Category.VISUALS, false, -1, null);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.PLAYER_DIRECTION_INDICATOR);
    }

    private static void ensureAtlas() {
        if (arrowAtlas != null) return;

        arrowAtlas = new OverlayTextureRenderer("arrow_atlas", SPRITE_LOGICAL * 3, SPRITE_LOGICAL);
        Graphics2D g = arrowAtlas.begin();

        // 0: Red / Danger (<= 15m)
        renderArrowSprite(g, 0 * SPRITE_LOGICAL, SPRITE_LOGICAL,
                new Color(255, 56, 76), new Color(255, 180, 190));

        // 1: Amber / Warning (15m - 35m)
        renderArrowSprite(g, 1 * SPRITE_LOGICAL, SPRITE_LOGICAL,
                new Color(255, 160, 20), new Color(255, 230, 140));

        // 2: Cyan / Far (> 35m)
        renderArrowSprite(g, 2 * SPRITE_LOGICAL, SPRITE_LOGICAL,
                new Color(0, 215, 255), new Color(185, 245, 255));

        arrowAtlas.upload();
    }

    private static void renderArrowSprite(Graphics2D g, int offsetX, int size, Color primary, Color highlight) {
        float cx = offsetX + size / 2.0f;
        float cy = size / 2.0f;

        float tipY = cy - 9.0f;
        float bottomY = cy + 8.5f;
        float notchY = cy + 4.0f;
        float halfW = 7.5f;

        Path2D.Float fullPath = new Path2D.Float();
        fullPath.moveTo(cx, tipY);
        fullPath.lineTo(cx + halfW, bottomY);
        fullPath.lineTo(cx, notchY);
        fullPath.lineTo(cx - halfW, bottomY);
        fullPath.closePath();

        // 1. Drop shadow
        g.setColor(new Color(0, 0, 0, 95));
        g.setStroke(new BasicStroke(3.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(fullPath);

        // 2. Neon halo glow
        Color glowColor = new Color(primary.getRed(), primary.getGreen(), primary.getBlue(), 125);
        g.setColor(glowColor);
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(fullPath);

        // 3. Left wing (faceted 3D highlight)
        Path2D.Float leftWing = new Path2D.Float();
        leftWing.moveTo(cx, tipY);
        leftWing.lineTo(cx, notchY);
        leftWing.lineTo(cx - halfW, bottomY);
        leftWing.closePath();

        GradientPaint leftGrad = new GradientPaint(cx, tipY, highlight, cx - halfW, bottomY, primary);
        g.setPaint(leftGrad);
        g.fill(leftWing);

        // 4. Right wing (shaded for metallic contrast)
        Path2D.Float rightWing = new Path2D.Float();
        rightWing.moveTo(cx, tipY);
        rightWing.lineTo(cx + halfW, bottomY);
        rightWing.lineTo(cx, notchY);
        rightWing.closePath();

        Color rightDark = new Color(
                (int) (primary.getRed() * 0.72f),
                (int) (primary.getGreen() * 0.72f),
                (int) (primary.getBlue() * 0.72f),
                255
        );
        GradientPaint rightGrad = new GradientPaint(cx, tipY, highlight, cx + halfW, bottomY, rightDark);
        g.setPaint(rightGrad);
        g.fill(rightWing);

        // 5. Crisp center spine
        g.setColor(new Color(255, 255, 255, 190));
        g.setStroke(new BasicStroke(0.9f));
        g.draw(new Line2D.Float(cx, tipY + 0.8f, cx, notchY - 0.4f));

        // 6. Crisp outer edge
        g.setColor(new Color(255, 255, 255, 220));
        g.setStroke(new BasicStroke(1.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(fullPath);
    }

    public static void render(DrawContext context, RenderTickCounter tickCounter) {
        if (EncryptedStrings.isTampered()) return;
        if (FeatureConfiguration.PLAYER_DIRECTION_INDICATOR == null || !FeatureConfiguration.PLAYER_DIRECTION_INDICATOR.isEnabled()) return;

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || client.options.hudHidden) return;

        Camera camera = client.gameRenderer.getCamera();
        if (camera == null) return;

        ensureAtlas();

        Vec3d camPos = camera.getCameraPos();
        float camYaw = camera.getYaw();
        float tickDelta = tickCounter != null ? tickCounter.getTickProgress(true) : 1.0f;

        int screenW = context.getScaledWindowWidth();
        int screenH = context.getScaledWindowHeight();
        float cx = screenW / 2.0f;
        float cy = screenH / 2.0f;
        float circleRadius = 72.0f;

        double maxRange = FeatureConfiguration.arrowRange;
        TextRenderer textRenderer = client.textRenderer;

        int count = 0;

        for (AbstractClientPlayerEntity other : client.world.getPlayers()) {
            if (other == null || other == client.player || !other.isAlive() || other.isSpectator()) continue;

            Vec3d targetPos = other.getLerpedPos(tickDelta);
            double diffX = targetPos.x - camPos.x;
            double diffY = targetPos.y - camPos.y;
            double diffZ = targetPos.z - camPos.z;

            double dist = Math.sqrt(diffX * diffX + diffY * diffY + diffZ * diffZ);
            if (dist > maxRange || dist < 0.5) continue;

            double angle = Math.toDegrees(Math.atan2(diffZ, diffX)) - 90.0;
            double rad = Math.toRadians(MathHelper.wrapDegrees((float) (angle - camYaw)));

            if (count >= targetDists.length) {
                int newCap = targetDists.length * 2;
                double[] newDists = new double[newCap];
                double[] newRads = new double[newCap];
                int[] newIndices = new int[newCap];
                System.arraycopy(targetDists, 0, newDists, 0, count);
                System.arraycopy(targetRads, 0, newRads, 0, count);
                targetDists = newDists;
                targetRads = newRads;
                targetIndices = newIndices;
            }

            targetDists[count] = dist;
            targetRads[count] = rad;
            targetIndices[count] = count;
            count++;
        }

        if (count == 0) return;

        // Сортировка по убыванию дистанции: более близкие (опасные) враги рисуются поверх дальних
        for (int i = 1; i < count; i++) {
            int keyIdx = targetIndices[i];
            double keyDist = targetDists[keyIdx];
            int j = i - 1;
            while (j >= 0 && targetDists[targetIndices[j]] < keyDist) {
                targetIndices[j + 1] = targetIndices[j];
                j--;
            }
            targetIndices[j + 1] = keyIdx;
        }

        int half = SPRITE_LOGICAL / 2;

        for (int i = 0; i < count; i++) {
            int idx = targetIndices[i];
            double dist = targetDists[idx];
            double rad = targetRads[idx];

            float arrowX = cx + (float) (Math.sin(rad) * circleRadius);
            float arrowY = cy - (float) (Math.cos(rad) * circleRadius);

            int spriteIdx;
            int badgeColor;
            if (dist <= 15.0) {
                spriteIdx = 0; // Красный
                badgeColor = 0xFFFF384C;
            } else if (dist <= 35.0) {
                spriteIdx = 1; // Оранжево-желтый
                badgeColor = 0xFFFF9F0A;
            } else {
                spriteIdx = 2; // Голубой
                badgeColor = 0xFF00D2FF;
            }

            float u1 = spriteIdx / 3.0f;
            float u2 = (spriteIdx + 1) / 3.0f;

            // Отрисовка сглаженной векторной стрелки (Stealth Aero Chevron)
            Matrix3x2fStack matrices = context.getMatrices();
            matrices.pushMatrix();
            matrices.translate(arrowX, arrowY);
            matrices.rotate((float) rad);

            arrowAtlas.drawSubQuad(context, -half, -half, half, half, u1, u2, 0.0f, 1.0f);

            matrices.popMatrix();

            // Отображение глассморфного бейджа с дистанцией (например "18m")
            String distStr = (int) Math.round(dist) + "m";
            int textW = textRenderer.getWidth(distStr);

            float badgeOffset = circleRadius + 16.0f;
            float badgeCenterX = cx + (float) (Math.sin(rad) * badgeOffset);
            float badgeCenterY = cy - (float) (Math.cos(rad) * badgeOffset);

            int pillW = textW + 13;
            int pillH = 12;
            int pillX = Math.round(badgeCenterX - pillW / 2.0f);
            int pillY = Math.round(badgeCenterY - pillH / 2.0f);

            drawModernBadge(context, textRenderer, pillX, pillY, pillW, pillH, distStr, badgeColor);
        }
    }

    private static void drawModernBadge(DrawContext context, TextRenderer textRenderer,
                                        int px, int py, int pw, int ph, String text, int accentColor) {
        // Тень бейджа
        context.fill(px, py + 1, px + pw, py + ph + 1, 0x55000000);

        // Полупрозрачный фон со скругленными углами
        int bgColor = 0xD00B0E17;
        context.fill(px + 1, py, px + pw - 1, py + ph, bgColor);
        context.fill(px, py + 1, px + 1, py + ph - 1, bgColor);
        context.fill(px + pw - 1, py + 1, px + pw, py + ph - 1, bgColor);

        // Тонкая акцентная обводка
        int borderColor = (accentColor & 0x00FFFFFF) | 0x66000000;
        context.fill(px + 1, py, px + pw - 1, py + 1, borderColor);
        context.fill(px + 1, py + ph - 1, px + pw - 1, py + ph, borderColor);
        context.fill(px, py + 1, px + 1, py + ph - 1, borderColor);
        context.fill(px + pw - 1, py + 1, px + pw, py + ph - 1, borderColor);

        // Акцентная точка слева от текста
        int dotX = px + 4;
        int dotY = py + (ph - 3) / 2;
        context.fill(dotX + 1, dotY, dotX + 2, dotY + 3, accentColor);
        context.fill(dotX, dotY + 1, dotX + 3, dotY + 2, accentColor);

        // Четкий текст дистанции
        int textX = dotX + 5;
        int textY = py + (ph - 8) / 2;
        context.drawText(textRenderer, text, textX, textY, 0xFFF0F4FF, false);
    }

    public static void updateAnimations(float dt) {
        float targetPct = (FeatureConfiguration.arrowRange - 15f) / (120f - 15f);
        targetPct = Math.max(0f, Math.min(1f, targetPct));
        if (animatedRadiusPct < 0f) {
            animatedRadiusPct = targetPct;
        } else {
            animatedRadiusPct = OverlayTextureRenderer.approach(animatedRadiusPct, targetPct, dt * 18f);
        }
    }

    public static float drawSettings(Graphics2D g, float rx, float rw, float startY) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(EncryptedStrings.ARROW_RADIUS_LBL(), rx, startY);

        String valStr = FeatureConfiguration.arrowRange + " m";
        int vw = g.getFontMetrics().stringWidth(valStr);
        g.setColor(new Color(220, 228, 245));
        g.drawString(valStr, rx + rw - vw, startY);

        float sliderY = startY + 10f;
        float sliderH = 6f;
        g.setColor(new Color(22, 24, 30));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));
        g.setColor(new Color(55, 60, 72, 120));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

        float pct = Math.max(0f, Math.min(1f, animatedRadiusPct));
        float fillW = rw * pct;

        if (fillW > 0.5f) {
            Paint oldP = g.getPaint();
            g.setPaint(new LinearGradientPaint(rx, sliderY, rx + rw, sliderY, new float[]{0f, 1f}, new Color[]{
                    new Color(115, 83, 255),
                    new Color(140, 110, 255)
            }));
            g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));
            g.setPaint(oldP);
        }

        float thumbR = draggingRadiusSlider ? 13f : 11f;
        if (draggingRadiusSlider) {
            g.setColor(new Color(115, 83, 255, 90));
            g.fill(new Ellipse2D.Float(rx + fillW - 9f, sliderY + sliderH / 2f - 9f, 18f, 18f));
        }
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

        return startY + 36f;
    }

    public static boolean mouseClicked(double mx, double my, float rx, float rw, float startY) {
        float sliderY = startY + 10f;
        if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= sliderY - 8 && my <= sliderY + 16) {
            draggingRadiusSlider = true;
            updateRangeFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseDragged(double mx, float rx, float rw) {
        if (draggingRadiusSlider) {
            updateRangeFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseReleased() {
        if (draggingRadiusSlider) {
            draggingRadiusSlider = false;
            FeatureConfiguration.save();
            return true;
        }
        return false;
    }

    private static void updateRangeFromMouse(double mx, float rx, float rw) {
        double pct = (mx - rx) / rw;
        pct = Math.max(0.0, Math.min(1.0, pct));
        int newRange = (int) Math.round(15 + pct * (120 - 15));
        FeatureConfiguration.arrowRange = newRange;
    }
}
