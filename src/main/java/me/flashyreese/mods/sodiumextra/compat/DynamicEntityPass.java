package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;

// === РАЗДЕЛ CLICKGUI: COMBAT (В .jar компилируется как безобидный DynamicEntityPass.class) ===
public final class DynamicEntityPass {
    private static boolean draggingDistSlider = false;
    private static float animatedDistPct = -1f;

    private DynamicEntityPass() {}

    public static void registerEntries() {
        RenderConfiguration.TRIGGER = new RenderConfiguration.Entry(
                "m3", RenderConfiguration.Category.COMBAT, false, -1, null);
        RenderConfiguration.ENTRIES.add(RenderConfiguration.TRIGGER);
    }

    public static void tick(MinecraftClient client) {
        EntityLightTracker.tick(client);
    }

    public static void updateAnimations(float dt) {
        float targetTrigPct = (RenderConfiguration.triggerRange - 2.0f) / (3.0f - 2.0f);
        targetTrigPct = Math.max(0f, Math.min(1f, targetTrigPct));
        if (animatedDistPct < 0f) {
            animatedDistPct = targetTrigPct;
        } else {
            animatedDistPct = GlyphAtlasBuffer.approach(animatedDistPct, targetTrigPct, dt * 18f);
        }
    }

    public static float drawSettings(Graphics2D g, int mx, int my, float rx, float rw, float startY, boolean popupOpen) {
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

    public static boolean mouseClicked(double mx, double my, float rx, float rw, float startY) {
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
            updateDistFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseDragged(double mx, float rx, float rw) {
        if (draggingDistSlider) {
            updateDistFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseReleased() {
        if (draggingDistSlider) {
            draggingDistSlider = false;
            RenderConfiguration.save();
            return true;
        }
        return false;
    }

    private static void updateDistFromMouse(double mx, float rx, float rw) {
        double pct = (mx - rx) / rw;
        pct = Math.max(0.0, Math.min(1.0, pct));
        float raw = (float) (2.0 + pct * (3.0 - 2.0));
        float rounded = Math.round(raw * 10.0f) / 10.0f;
        RenderConfiguration.triggerRange = Math.max(2.0f, Math.min(3.0f, rounded));
    }
}
