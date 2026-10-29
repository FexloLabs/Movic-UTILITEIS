package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;

// === РАЗДЕЛ CLICKGUI: COMBAT (TriggerBot & AimAssist) ===
public final class DynamicEntityPass {
    // TriggerBot animations & state
    private static boolean draggingDistSlider = false;
    private static float animatedDistPct = -1f;

    // AimAssist animations & state
    private static int activeAimSlider = 0; // 0=none, 1=speed, 2=fov, 3=dist, 4=height, 5=shake
    private static float animSpeedPct = -1f;
    private static float animFovPct = -1f;
    private static float animDistPct = -1f;
    private static float animHeightPct = -1f;
    private static float animShakePct = -1f;

    private DynamicEntityPass() {}

    public static void registerEntries() {
        RenderConfiguration.TRIGGER = new RenderConfiguration.Entry(
                "m3", RenderConfiguration.Category.COMBAT, false, -1, null);
        RenderConfiguration.ENTRIES.add(RenderConfiguration.TRIGGER);

        RenderConfiguration.AIM_ASSIST = new RenderConfiguration.Entry(
                "m5", RenderConfiguration.Category.COMBAT, false, -1, null);
        RenderConfiguration.ENTRIES.add(RenderConfiguration.AIM_ASSIST);
    }

    public static void tick(MinecraftClient client) {
        EntityLightTracker.tick(client);
    }

    public static void updateAnimations(float dt) {
        // Trigger
        float targetTrigPct = (RenderConfiguration.triggerRange - 2.0f) / (3.0f - 2.0f);
        targetTrigPct = Math.max(0f, Math.min(1f, targetTrigPct));
        if (animatedDistPct < 0f) {
            animatedDistPct = targetTrigPct;
        } else {
            animatedDistPct = GlyphAtlasBuffer.approach(animatedDistPct, targetTrigPct, dt * 18f);
        }

        // AimAssist
        float tSpeed = Math.max(0f, Math.min(1f, (RenderConfiguration.aimAssistSpeed - 10f) / (180f - 10f)));
        float tFov = Math.max(0f, Math.min(1f, (RenderConfiguration.aimAssistFov - 20f) / (360f - 20f)));
        float tDist = Math.max(0f, Math.min(1f, (RenderConfiguration.aimAssistRange - 2.0f) / (6.0f - 2.0f)));
        float tHeight = Math.max(0f, Math.min(1f, (RenderConfiguration.aimAssistHeight - 0.20f) / (0.90f - 0.20f)));
        float tShake = Math.max(0f, Math.min(1f, RenderConfiguration.aimAssistShake / 10.0f));

        if (animSpeedPct < 0f) animSpeedPct = tSpeed;
        else animSpeedPct = GlyphAtlasBuffer.approach(animSpeedPct, tSpeed, dt * 18f);

        if (animFovPct < 0f) animFovPct = tFov;
        else animFovPct = GlyphAtlasBuffer.approach(animFovPct, tFov, dt * 18f);

        if (animDistPct < 0f) animDistPct = tDist;
        else animDistPct = GlyphAtlasBuffer.approach(animDistPct, tDist, dt * 18f);

        if (animHeightPct < 0f) animHeightPct = tHeight;
        else animHeightPct = GlyphAtlasBuffer.approach(animHeightPct, tHeight, dt * 18f);

        if (animShakePct < 0f) animShakePct = tShake;
        else animShakePct = GlyphAtlasBuffer.approach(animShakePct, tShake, dt * 18f);
    }

    // =========================================================================
    // === TRIGGERBOT SETTINGS GUI ===
    // =========================================================================
    public static float drawTriggerSettings(Graphics2D g, int mx, int my, float rx, float rw, float startY, boolean popupOpen) {
        float y = startY;
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(StrVault.MODE_LBL(), rx, y);

        float modeBtnY = y + 6f;
        float modeBtnH = 22f;
        float gap = 4f;
        RenderConfiguration.PassMode[] modes = RenderConfiguration.PassMode.values();
        float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;

        for (int i = 0; i < modes.length; i++) {
            RenderConfiguration.PassMode tm = modes[i];
            float bx = rx + i * (modeBtnW + gap);
            boolean active = (RenderConfiguration.triggerMode == tm);
            boolean hov = !popupOpen && mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH;

            g.setColor(active ? new Color(218, 225, 238) : (hov ? new Color(38, 42, 52) : new Color(22, 24, 30)));
            g.fill(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 6f, 6f));
            if (!active) {
                g.setColor(hov ? new Color(150, 160, 180, 160) : new Color(60, 66, 80, 120));
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 6f, 6f));
            }

            g.setFont(active ? GlyphAtlasBuffer.FONT_SMALL_BOLD : GlyphAtlasBuffer.FONT_SMALL);
            g.setColor(active ? new Color(16, 18, 24) : (hov ? new Color(230, 235, 248) : new Color(170, 178, 195)));
            String mName = tm.getDisplayName();
            int mw = g.getFontMetrics().stringWidth(mName);
            g.drawString(mName, bx + (modeBtnW - mw) / 2f, modeBtnY + 15f);
        }

        y += 42f;

        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(StrVault.DIST_LBL(), rx, y);

        String distStr = String.format(Locale.ROOT, "%.1f m", RenderConfiguration.triggerRange);
        int dw = g.getFontMetrics().stringWidth(distStr);
        g.setColor(new Color(220, 228, 245));
        g.drawString(distStr, rx + rw - dw, y);

        float sliderY = y + 10f;
        float sliderH = 6f;
        g.setColor(new Color(22, 24, 30));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));
        g.setColor(new Color(55, 60, 72, 120));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

        float pct = Math.max(0f, Math.min(1f, animatedDistPct));
        float fillW = rw * pct;

        g.setColor(new Color(218, 225, 238));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));

        float thumbR = draggingDistSlider ? 13f : 11f;
        if (draggingDistSlider) {
            g.setColor(new Color(225, 232, 248, 65));
            g.fill(new Ellipse2D.Float(rx + fillW - 9f, sliderY + sliderH / 2f - 9f, 18f, 18f));
        }
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

        return y + 36f;
    }

    public static boolean mouseClickedTrigger(double mx, double my, float rx, float rw, float startY) {
        float y = startY;
        float modeBtnY = y + 6f;
        float modeBtnH = 22f;
        float gap = 4f;
        RenderConfiguration.PassMode[] modes = RenderConfiguration.PassMode.values();
        float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;
        for (int i = 0; i < modes.length; i++) {
            float bx = rx + i * (modeBtnW + gap);
            if (mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH) {
                RenderConfiguration.triggerMode = modes[i];
                RenderConfiguration.save();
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
        RenderConfiguration.triggerRange = Math.max(2.0f, Math.min(3.0f, rounded));
    }

    // =========================================================================
    // === AIMASSIST SETTINGS GUI ===
    // =========================================================================
    public static float drawAimAssistSettings(Graphics2D g, int mx, int my, float rx, float rw, float startY, boolean popupOpen) {
        float y = startY;

        // 1. Выбор режима (Доводка / Магнит / Захват)
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(StrVault.MODE_LBL(), rx, y);

        float modeBtnY = y + 5f;
        float modeBtnH = 20f;
        float gap = 4f;
        RenderConfiguration.AimAssistMode[] modes = RenderConfiguration.AimAssistMode.values();
        float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;

        for (int i = 0; i < modes.length; i++) {
            RenderConfiguration.AimAssistMode am = modes[i];
            float bx = rx + i * (modeBtnW + gap);
            boolean active = (RenderConfiguration.aimAssistMode == am);
            boolean hov = !popupOpen && mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH;

            g.setColor(active ? new Color(218, 225, 238) : (hov ? new Color(38, 42, 52) : new Color(22, 24, 30)));
            g.fill(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 5f, 5f));
            if (!active) {
                g.setColor(hov ? new Color(150, 160, 180, 160) : new Color(60, 66, 80, 120));
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 5f, 5f));
            }

            g.setFont(active ? GlyphAtlasBuffer.FONT_SMALL_BOLD : GlyphAtlasBuffer.FONT_SMALL);
            g.setColor(active ? new Color(16, 18, 24) : (hov ? new Color(230, 235, 248) : new Color(170, 178, 195)));
            String mName = am.getDisplayName();
            int mw = g.getFontMetrics().stringWidth(mName);
            g.drawString(mName, bx + (modeBtnW - mw) / 2f, modeBtnY + 14f);
        }

        y += 34f;

        // 2. Скорость (Speed)
        String spStr = String.format(Locale.ROOT, "%.0f °/s", RenderConfiguration.aimAssistSpeed);
        y = drawSlider(g, StrVault.AIM_SPEED_LBL(), spStr, animSpeedPct, activeAimSlider == 1, rx, rw, y);

        // 3. FOV
        String fovStr = String.format(Locale.ROOT, "%.0f °", RenderConfiguration.aimAssistFov);
        y = drawSlider(g, StrVault.AIM_FOV_LBL(), fovStr, animFovPct, activeAimSlider == 2, rx, rw, y);

        // 4. Дистанция (Distance)
        String distStr = String.format(Locale.ROOT, "%.1f m", RenderConfiguration.aimAssistRange);
        y = drawSlider(g, StrVault.AIM_DIST_LBL(), distStr, animDistPct, activeAimSlider == 3, rx, rw, y);

        // 5. Высота прицеливания (Height)
        String hStr = String.format(Locale.ROOT, "%.0f %%", RenderConfiguration.aimAssistHeight * 100f);
        y = drawSlider(g, StrVault.AIM_HEIGHT_LBL(), hStr, animHeightPct, activeAimSlider == 4, rx, rw, y);

        // 6. Дрожание (Shake)
        String shkStr = String.format(Locale.ROOT, "%.0f", RenderConfiguration.aimAssistShake);
        y = drawSlider(g, StrVault.AIM_SHAKE_LBL(), shkStr, animShakePct, activeAimSlider == 5, rx, rw, y);

        return y + 6f;
    }

    private static float drawSlider(Graphics2D g, String label, String valueStr, float pct, boolean dragging, float rx, float rw, float y) {
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(label, rx, y);

        int dw = g.getFontMetrics().stringWidth(valueStr);
        g.setColor(new Color(220, 228, 245));
        g.drawString(valueStr, rx + rw - dw, y);

        float sliderY = y + 7f;
        float sliderH = 5f;
        g.setColor(new Color(22, 24, 30));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));
        g.setColor(new Color(55, 60, 72, 120));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

        float fillPct = Math.max(0f, Math.min(1f, pct));
        float fillW = rw * fillPct;
        g.setColor(new Color(218, 225, 238));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));

        float thumbR = dragging ? 12f : 10f;
        if (dragging) {
            g.setColor(new Color(225, 232, 248, 65));
            g.fill(new Ellipse2D.Float(rx + fillW - 8f, sliderY + sliderH / 2f - 8f, 16f, 16f));
        }
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

        return y + 27f;
    }

    public static float getAimAssistSettingsHeight(float startY) {
        return startY + 34f + 27f * 5 + 6f;
    }

    public static boolean mouseClickedAimAssist(double mx, double my, float rx, float rw, float startY) {
        float y = startY;
        float modeBtnY = y + 5f;
        float modeBtnH = 20f;
        float gap = 4f;
        RenderConfiguration.AimAssistMode[] modes = RenderConfiguration.AimAssistMode.values();
        float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;

        for (int i = 0; i < modes.length; i++) {
            float bx = rx + i * (modeBtnW + gap);
            if (mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH) {
                RenderConfiguration.aimAssistMode = modes[i];
                RenderConfiguration.save();
                return true;
            }
        }

        y += 34f;

        float[] sliderYArr = {y + 7f, y + 34f, y + 61f, y + 88f, y + 115f};
        for (int i = 0; i < 5; i++) {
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
                RenderConfiguration.aimAssistSpeed = Math.round(val);
            }
            case 2 -> { // FOV: 20..360
                float val = 20f + (float) pct * (360f - 20f);
                RenderConfiguration.aimAssistFov = Math.round(val);
            }
            case 3 -> { // Dist: 2.0..6.0
                float val = 2.0f + (float) pct * (6.0f - 2.0f);
                RenderConfiguration.aimAssistRange = Math.round(val * 10f) / 10f;
            }
            case 4 -> { // Height: 0.20..0.90
                float val = 0.20f + (float) pct * (0.90f - 0.20f);
                RenderConfiguration.aimAssistHeight = Math.round(val * 100f) / 100f;
            }
            case 5 -> { // Shake: 0..10
                float val = (float) pct * 10f;
                RenderConfiguration.aimAssistShake = Math.round(val);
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
            RenderConfiguration.save();
            return true;
        }
        return false;
    }
}
