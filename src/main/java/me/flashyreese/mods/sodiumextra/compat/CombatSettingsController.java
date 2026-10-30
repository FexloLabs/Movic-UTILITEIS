package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;

// === РАЗДЕЛ CLICKGUI: COMBAT (TriggerBot & AimAssist) ===
public final class CombatSettingsController {
    // TriggerBot animations & state
    private static boolean draggingDistSlider = false;
    private static float animatedDistPct = -1f;

    // AimAssist animations & state
    private static int activeAimSlider = 0; // 0=none, 1=speed, 2=fov, 3=dist, 4=shake
    private static float animSpeedPct = -1f;
    private static float animFovPct = -1f;
    private static float animDistPct = -1f;
    private static float animShakePct = -1f;
    private static boolean aimTargetMenuOpen;
    private static float aimTargetMenuProgress;

    private CombatSettingsController() {}

    public static void registerEntries() {
        FeatureConfiguration.TRIGGER_BOT = new FeatureConfiguration.FeatureEntry(
                FeatureIds.TRIGGER_BOT, FeatureConfiguration.Category.COMBAT, false, -1, null);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.TRIGGER_BOT);

        FeatureConfiguration.AIM_ASSIST = new FeatureConfiguration.FeatureEntry(
                FeatureIds.AIM_ASSIST, FeatureConfiguration.Category.COMBAT, false, -1, null);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.AIM_ASSIST);
    }

    public static void tick(MinecraftClient client) {
        CombatAutomationController.tick(client);
    }

    public static void updateAnimations(float dt) {
        // Trigger
        float targetTrigPct = (FeatureConfiguration.triggerRange - 2.0f) / (3.0f - 2.0f);
        targetTrigPct = Math.max(0f, Math.min(1f, targetTrigPct));
        if (animatedDistPct < 0f) {
            animatedDistPct = targetTrigPct;
        } else {
            animatedDistPct = OverlayTextureRenderer.approach(animatedDistPct, targetTrigPct, dt * 18f);
        }

        // AimAssist
        float tSpeed = Math.max(0f, Math.min(1f, (FeatureConfiguration.aimAssistSpeed - 10f) / (180f - 10f)));
        float tFov = Math.max(0f, Math.min(1f, (FeatureConfiguration.aimAssistFov - 20f) / (360f - 20f)));
        float tDist = Math.max(0f, Math.min(1f, (FeatureConfiguration.aimAssistRange - 2.0f) / (6.0f - 2.0f)));
        float tShake = Math.max(0f, Math.min(1f, FeatureConfiguration.aimAssistShake / 10.0f));

        if (animSpeedPct < 0f) animSpeedPct = tSpeed;
        else animSpeedPct = OverlayTextureRenderer.approach(animSpeedPct, tSpeed, dt * 18f);

        if (animFovPct < 0f) animFovPct = tFov;
        else animFovPct = OverlayTextureRenderer.approach(animFovPct, tFov, dt * 18f);

        if (animDistPct < 0f) animDistPct = tDist;
        else animDistPct = OverlayTextureRenderer.approach(animDistPct, tDist, dt * 18f);

        if (animShakePct < 0f) animShakePct = tShake;
        else animShakePct = OverlayTextureRenderer.approach(animShakePct, tShake, dt * 18f);

        float targetMenu = aimTargetMenuOpen ? 1f : 0f;
        aimTargetMenuProgress = OverlayTextureRenderer.approach(aimTargetMenuProgress, targetMenu, dt * 12f);
        if (Math.abs(aimTargetMenuProgress - targetMenu) < 0.005f) aimTargetMenuProgress = targetMenu;
    }

    public static boolean isAimTargetMenuAnimating() {
        return aimTargetMenuProgress > 0f && aimTargetMenuProgress < 1f;
    }

    public static void closeAimTargetMenu() {
        aimTargetMenuOpen = false;
        aimTargetMenuProgress = 0f;
    }

    private static float aimTargetMenuGap() {
        return 70f * OverlayTextureRenderer.easeOutCubic(aimTargetMenuProgress);
    }

    // =========================================================================
    // === TRIGGERBOT SETTINGS GUI ===
    // =========================================================================
    public static float drawTriggerSettings(Graphics2D g, int mx, int my, float rx, float rw, float startY, boolean popupOpen) {
        float y = startY;
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(EncryptedStrings.MODE_LBL(), rx, y);

        float modeBtnY = y + 6f;
        float modeBtnH = 22f;
        float gap = 4f;
        FeatureConfiguration.PassMode[] modes = FeatureConfiguration.PassMode.values();
        float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;

        for (int i = 0; i < modes.length; i++) {
            FeatureConfiguration.PassMode tm = modes[i];
            float bx = rx + i * (modeBtnW + gap);
            boolean active = (FeatureConfiguration.triggerMode == tm);
            boolean hov = !popupOpen && mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH;

            g.setColor(active ? new Color(218, 225, 238) : (hov ? new Color(38, 42, 52) : new Color(22, 24, 30)));
            g.fill(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 6f, 6f));
            if (!active) {
                g.setColor(hov ? new Color(150, 160, 180, 160) : new Color(60, 66, 80, 120));
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 6f, 6f));
            }

            g.setFont(active ? OverlayTextureRenderer.FONT_SMALL_BOLD : OverlayTextureRenderer.FONT_SMALL);
            g.setColor(active ? new Color(16, 18, 24) : (hov ? new Color(230, 235, 248) : new Color(170, 178, 195)));
            String mName = tm.getDisplayName();
            int mw = g.getFontMetrics().stringWidth(mName);
            g.drawString(mName, bx + (modeBtnW - mw) / 2f, modeBtnY + 15f);
        }

        y += 42f + aimTargetMenuGap();

        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(205, 214, 230));
        g.drawString(EncryptedStrings.DIST_LBL(), rx, y);

        String distStr = String.format(Locale.ROOT, "%.1f m", FeatureConfiguration.triggerRange);
        int dw = g.getFontMetrics().stringWidth(distStr);
        g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
        g.drawString(distStr, rx + rw - dw, y);

        float sliderY = y + 8f;
        float sliderH = 6f;
        g.setColor(new Color(0, 0, 0, 75));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));
        g.setColor(new Color(255, 255, 255, 18));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

        float pct = Math.max(0f, Math.min(1f, animatedDistPct));
        float fillW = rw * pct;

        if (fillW > 0.5f) {
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));
        }

        float thumbR = draggingDistSlider ? 13f : 11f;
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

        return y + 36f;
    }

    public static boolean mouseClickedTrigger(double mx, double my, float rx, float rw, float startY) {
        float y = startY;
        float modeBtnY = y + 6f;
        float modeBtnH = 22f;
        float gap = 4f;
        FeatureConfiguration.PassMode[] modes = FeatureConfiguration.PassMode.values();
        float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;
        for (int i = 0; i < modes.length; i++) {
            float bx = rx + i * (modeBtnW + gap);
            if (mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH) {
                FeatureConfiguration.triggerMode = modes[i];
                FeatureConfiguration.save();
                return true;
            }
        }
        y += 42f;

        float sliderY = y + 10f;
        if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= sliderY - 8 && my <= sliderY + 16) {
            draggingDistSlider = true;
            updateTriggerDistFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseDraggedTrigger(double mx, float rx, float rw) {
        if (draggingDistSlider) {
            updateTriggerDistFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    private static void updateTriggerDistFromMouse(double mx, float rx, float rw) {
        double pct = (mx - rx) / rw;
        pct = Math.max(0.0, Math.min(1.0, pct));
        float raw = (float) (2.0 + pct * (3.0 - 2.0));
        float rounded = Math.round(raw * 10.0f) / 10.0f;
        FeatureConfiguration.triggerRange = Math.max(2.0f, Math.min(3.0f, rounded));
    }

    // =========================================================================
    // === AIMASSIST SETTINGS GUI ===
    // =========================================================================
    public static float drawAimAssistSettings(Graphics2D g, int mx, int my, float rx, float rw, float startY, boolean popupOpen) {
        float y = startY;

        // 1. Выбор режима (Доводка / Магнит / Захват)
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(EncryptedStrings.MODE_LBL(), rx, y);

        float modeBtnY = y + 5f;
        float modeBtnH = 20f;
        float gap = 4f;
        FeatureConfiguration.AimAssistMode[] modes = FeatureConfiguration.AimAssistMode.values();
        float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;

        for (int i = 0; i < modes.length; i++) {
            FeatureConfiguration.AimAssistMode am = modes[i];
            float bx = rx + i * (modeBtnW + gap);
            boolean active = (FeatureConfiguration.aimAssistMode == am);
            boolean hov = !popupOpen && mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH;

            g.setColor(active ? new Color(218, 225, 238) : (hov ? new Color(38, 42, 52) : new Color(22, 24, 30)));
            g.fill(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 5f, 5f));
            if (!active) {
                g.setColor(hov ? new Color(150, 160, 180, 160) : new Color(60, 66, 80, 120));
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 5f, 5f));
            }

            g.setFont(active ? OverlayTextureRenderer.FONT_SMALL_BOLD : OverlayTextureRenderer.FONT_SMALL);
            g.setColor(active ? new Color(16, 18, 24) : (hov ? new Color(230, 235, 248) : new Color(170, 178, 195)));
            String mName = am.getDisplayName();
            int mw = g.getFontMetrics().stringWidth(mName);
            g.drawString(mName, bx + (modeBtnW - mw) / 2f, modeBtnY + 14f);
        }

        y += 34f;

        // 2. Скорость (Speed)
        String spStr = String.format(Locale.ROOT, "%.0f °/s", FeatureConfiguration.aimAssistSpeed);
        y = drawSlider(g, EncryptedStrings.AIM_SPEED_LBL(), spStr, animSpeedPct, activeAimSlider == 1, rx, rw, y);

        // 3. FOV
        String fovStr = String.format(Locale.ROOT, "%.0f °", FeatureConfiguration.aimAssistFov);
        y = drawSlider(g, EncryptedStrings.AIM_FOV_LBL(), fovStr, animFovPct, activeAimSlider == 2, rx, rw, y);

        // 4. Дистанция (Distance)
        String distStr = String.format(Locale.ROOT, "%.1f m", FeatureConfiguration.aimAssistRange);
        y = drawSlider(g, EncryptedStrings.AIM_DIST_LBL(), distStr, animDistPct, activeAimSlider == 3, rx, rw, y);

        // 5. Точка прицеливания
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(205, 214, 230));
        g.drawString("Куда целиться?", rx, y);
        float targetButtonY = y + 5f;
        boolean targetHovered = !popupOpen && mx >= rx && mx <= rx + rw
                && my >= targetButtonY && my < targetButtonY + 20f;
        g.setColor(targetHovered || aimTargetMenuOpen ? new Color(45, 58, 72) : new Color(28, 37, 48));
        g.fill(new RoundRectangle2D.Float(rx, targetButtonY, rw, 20f, 6f, 6f));
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(235, 242, 249));
        g.drawString(FeatureConfiguration.aimTargetPart.label, rx + 9f, targetButtonY + 14f);
        g.setColor(new Color(150, 173, 192));
        int arrowX = Math.round(rx + rw - 13f);
        int arrowY = Math.round(targetButtonY + 10f);
        g.drawLine(arrowX - 3, arrowY - 2, arrowX, arrowY + 1);
        g.drawLine(arrowX, arrowY + 1, arrowX + 3, arrowY - 2);
        y += 42f;

        // 6. Дрожание (Shake)
        String shkStr = String.format(Locale.ROOT, "%.0f", FeatureConfiguration.aimAssistShake);
        y = drawSlider(g, EncryptedStrings.AIM_SHAKE_LBL(), shkStr, animShakePct, activeAimSlider == 4, rx, rw, y);

        return y + 6f;
    }

    private static float drawSlider(Graphics2D g, String label, String valueStr, float pct, boolean dragging, float rx, float rw, float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(205, 214, 230));
        g.drawString(label, rx, y);

        int dw = g.getFontMetrics().stringWidth(valueStr);
        g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
        g.drawString(valueStr, rx + rw - dw, y);

        float sliderY = y + 7f;
        float sliderH = 5f;
        g.setColor(new Color(0, 0, 0, 75));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));
        g.setColor(new Color(255, 255, 255, 18));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

        float fillPct = Math.max(0f, Math.min(1f, pct));
        float fillW = rw * fillPct;
        if (fillW > 0.5f) {
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));
        }

        float thumbR = dragging ? 12f : 10f;
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

        return y + 27f;
    }

    public static float getAimAssistSettingsHeight(float startY) {
        return startY + 34f + 27f * 4 + 42f + aimTargetMenuGap() + 6f;
    }

    public static boolean handleAimTargetMenuClick(double mx, double my, float rx, float rw, float startY) {
        float buttonY = startY + 34f + 27f * 3 + 5f;
        if (mx >= rx && mx <= rx + rw && my >= buttonY && my < buttonY + 20f) {
            aimTargetMenuOpen = !aimTargetMenuOpen;
            return true;
        }
        float listY = buttonY + 24f;
        FeatureConfiguration.AimTargetPart[] parts = FeatureConfiguration.AimTargetPart.values();
        if (aimTargetMenuOpen && mx >= rx && mx <= rx + rw
                && my >= listY && my < listY + parts.length * 22f) {
            int option = (int) ((my - listY) / 22f);
            FeatureConfiguration.aimTargetPart = parts[option];
            FeatureConfiguration.save();
            aimTargetMenuOpen = false;
            return true;
        }
        aimTargetMenuOpen = false;
        return false;
    }

    public static void drawAimTargetMenuOverlay(Graphics2D g, int mx, int my, float rx, float rw, float startY) {
        if (aimTargetMenuProgress <= 0.01f) return;
        float listY = startY + 34f + 27f * 3 + 29f;
        FeatureConfiguration.AimTargetPart[] parts = FeatureConfiguration.AimTargetPart.values();
        float height = parts.length * 22f;
        Composite previousComposite = g.getComposite();
        Shape previousClip = g.getClip();
        float reveal = OverlayTextureRenderer.easeOutCubic(aimTargetMenuProgress);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, reveal));
        g.clip(new RoundRectangle2D.Float(rx, listY, rw, height * reveal, 7f, 7f));
        g.setColor(new Color(25, 33, 43));
        g.fill(new RoundRectangle2D.Float(rx, listY, rw, height, 7f, 7f));
        for (int i = 0; i < parts.length; i++) {
            float rowY = listY + i * 22f;
            boolean selected = FeatureConfiguration.aimTargetPart == parts[i];
            boolean hovered = aimTargetMenuOpen && mx >= rx && mx <= rx + rw
                    && my >= rowY && my < rowY + 22f;
            if (selected || hovered) {
                g.setColor(selected ? new Color(43, 66, 84) : new Color(39, 50, 63));
                g.fill(new RoundRectangle2D.Float(rx + 4f, rowY + 1f, rw - 8f, 20f, 5f, 5f));
            }
            g.setFont(selected ? OverlayTextureRenderer.FONT_SMALL_BOLD : OverlayTextureRenderer.FONT_SMALL);
            g.setColor(selected ? new Color(242, 247, 251) : new Color(185, 198, 211));
            g.drawString(parts[i].label, rx + 10f, rowY + 15f);
        }
        g.setClip(previousClip);
        g.setComposite(previousComposite);
    }

    public static boolean mouseClickedAimAssist(double mx, double my, float rx, float rw, float startY) {
        float y = startY;
        float modeBtnY = y + 5f;
        float modeBtnH = 20f;
        float gap = 4f;
        FeatureConfiguration.AimAssistMode[] modes = FeatureConfiguration.AimAssistMode.values();
        float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;

        for (int i = 0; i < modes.length; i++) {
            float bx = rx + i * (modeBtnW + gap);
            if (mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH) {
                FeatureConfiguration.aimAssistMode = modes[i];
                FeatureConfiguration.save();
                return true;
            }
        }

        y += 34f;

        float[] sliderYArr = {y + 7f, y + 34f, y + 61f, y + 130f + aimTargetMenuGap()};
        for (int i = 0; i < sliderYArr.length; i++) {
            float sy = sliderYArr[i];
            if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= sy - 7 && my <= sy + 14) {
                activeAimSlider = i + 1;
                updateAimSliderFromMouse(mx, rx, rw);
                return true;
            }
        }
        return false;
    }

    public static boolean mouseDraggedAimAssist(double mx, float rx, float rw) {
        if (activeAimSlider > 0) {
            updateAimSliderFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    private static void updateAimSliderFromMouse(double mx, float rx, float rw) {
        double pct = (mx - rx) / rw;
        pct = Math.max(0.0, Math.min(1.0, pct));
        switch (activeAimSlider) {
            case 1 -> { // Speed: 10..180
                float val = 10f + (float) pct * (180f - 10f);
                FeatureConfiguration.aimAssistSpeed = Math.round(val);
            }
            case 2 -> { // FOV: 20..360
                float val = 20f + (float) pct * (360f - 20f);
                FeatureConfiguration.aimAssistFov = Math.round(val);
            }
            case 3 -> { // Dist: 2.0..6.0
                float val = 2.0f + (float) pct * (6.0f - 2.0f);
                FeatureConfiguration.aimAssistRange = Math.round(val * 10f) / 10f;
            }
            case 4 -> { // Shake: 0..10
                float val = (float) pct * 10f;
                FeatureConfiguration.aimAssistShake = Math.round(val);
            }
        }
    }

    public static boolean mouseReleased() {
        boolean changed = false;
        if (draggingDistSlider) {
            draggingDistSlider = false;
            changed = true;
        }
        if (activeAimSlider > 0) {
            activeAimSlider = 0;
            changed = true;
        }
        if (changed) {
            FeatureConfiguration.save();
            return true;
        }
        return false;
    }
}
