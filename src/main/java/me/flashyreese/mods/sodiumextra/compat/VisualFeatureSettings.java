package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

// === РАЗДЕЛ CLICKGUI: MISC (В .jar компилируется как безобидный VisualFeatureSettings.class) ===
public final class VisualFeatureSettings {
    private static boolean draggingRadiusSlider = false;
    private static float animatedRadiusPct = -1f;

    private static boolean draggingInvisSlider = false;
    private static float animatedInvisPct = -1f;

    private VisualFeatureSettings() {}

    public static void registerEntries() {
        FeatureConfiguration.ANCIENT_DEBRIS = new FeatureConfiguration.FeatureEntry(
                FeatureIds.ANCIENT_DEBRIS, FeatureConfiguration.Category.VISUALS, false, -1, AncientDebrisFeature::onToggled);
        FeatureConfiguration.HIDE_LAVA = new FeatureConfiguration.FeatureEntry(
                FeatureIds.HIDE_LAVA, FeatureConfiguration.Category.VISUALS, false, -1, LavaVisibilityFeature::onToggled);
        FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY = new FeatureConfiguration.FeatureEntry(
                FeatureIds.INVISIBLE_ENTITY_VISIBILITY, FeatureConfiguration.Category.VISUALS, false, -1, null);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.ANCIENT_DEBRIS);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.HIDE_LAVA);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY);
    }

    public static void tick(MinecraftClient client) {
        LavaVisibilityFeature.tick();
        AncientDebrisScanner.tick(client);
        XRayFeature.tick(client);
    }

    public static void renderWorld(WorldRenderContext context) {
        AncientDebrisScanner.render(context);
        XRayFeature.render(context);
    }

    public static void updateAnimations(float dt) {
        float targetPct = (FeatureConfiguration.scanRange - 16f) / (150f - 16f);
        targetPct = Math.max(0f, Math.min(1f, targetPct));
        if (animatedRadiusPct < 0f) {
            animatedRadiusPct = targetPct;
        } else {
            animatedRadiusPct = OverlayTextureRenderer.approach(animatedRadiusPct, targetPct, dt * 18f);
        }

        float targetInvisPct = Math.max(0f, Math.min(1f, FeatureConfiguration.invisibleOpacity));
        if (animatedInvisPct < 0f) {
            animatedInvisPct = targetInvisPct;
        } else {
            animatedInvisPct = OverlayTextureRenderer.approach(animatedInvisPct, targetInvisPct, dt * 18f);
        }
    }

    public static float drawFtAncientSettings(Graphics2D g, float rx, float rw, float startY) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(205, 214, 230));
        g.drawString(EncryptedStrings.RADIUS_LBL(), rx, startY);

        String valStr = FeatureConfiguration.scanRange + " m";
        int vw = g.getFontMetrics().stringWidth(valStr);
        g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
        g.drawString(valStr, rx + rw - vw, startY);

        float sliderY = startY + 8f;
        float sliderH = 6f;
        g.setColor(new Color(0, 0, 0, 75));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));
        g.setColor(new Color(255, 255, 255, 18));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

        float pct = Math.max(0f, Math.min(1f, animatedRadiusPct));
        float fillW = rw * pct;

        if (fillW > 0.5f) {
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));
        }

        float thumbR = draggingRadiusSlider ? 13f : 11f;
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

        drawAncientMode(g, rx, rw, startY + 38f);
        return startY + 72f;
    }

    private static void drawAncientMode(Graphics2D g,float x,float width,float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(205,214,230)); g.drawString("Подсветка",x,y);
        String label=switch(FeatureConfiguration.ancientMode) { case 1 -> "Трейсеры"; case 2 -> "Оба"; default -> "Обводка"; };
        g.setColor(new Color(40,52,66));
        g.fill(new RoundRectangle2D.Float(x+width-115,y-15,115,23,8,8));
        g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
        g.drawString(label,x+width-58-g.getFontMetrics().stringWidth(label)/2f,y);
    }

    public static boolean mouseClicked(double mx, double my, float rx, float rw, float startY) {
        if(mx>=rx && mx<=rx+rw && my>=startY+23 && my<=startY+46) {
            FeatureConfiguration.ancientMode=(FeatureConfiguration.ancientMode+1)%3;
            FeatureConfiguration.save(); return true;
        }
        float sliderY = startY + 10f;
        if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= sliderY - 8 && my <= startY + 22) {
            draggingRadiusSlider = true;
            updateRadiusFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseDragged(double mx, float rx, float rw) {
        if (draggingRadiusSlider) {
            updateRadiusFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseReleased() {
        if (draggingRadiusSlider) {
            draggingRadiusSlider = false;
            FeatureConfiguration.save();
            AncientDebrisFeature.requestRescan();
            return true;
        }
        return false;
    }

    private static void updateRadiusFromMouse(double mx, float rx, float rw) {
        double pct = (mx - rx) / rw;
        pct = Math.max(0.0, Math.min(1.0, pct));
        int newRadius = (int) Math.round(16 + pct * (150 - 16));
        if (newRadius != FeatureConfiguration.scanRange) {
            FeatureConfiguration.scanRange = newRadius;
            AncientDebrisFeature.requestRescan();
        }
    }

    public static float drawInvisibleSeeSettings(Graphics2D g, float rx, float rw, float startY) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(205, 214, 230));
        g.drawString(EncryptedStrings.INVIS_OPACITY_LBL(), rx, startY);

        int pctVal = Math.round(FeatureConfiguration.invisibleOpacity * 100f);
        String valStr = pctVal + "%";
        int vw = g.getFontMetrics().stringWidth(valStr);
        g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
        g.drawString(valStr, rx + rw - vw, startY);

        float sliderY = startY + 8f;
        float sliderH = 6f;
        g.setColor(new Color(0, 0, 0, 75));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));
        g.setColor(new Color(255, 255, 255, 18));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

        float pct = Math.max(0f, Math.min(1f, animatedInvisPct));
        float fillW = rw * pct;

        if (fillW > 0.5f) {
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));
        }

        float thumbR = draggingInvisSlider ? 13f : 11f;
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

        return startY + 36f;
    }

    public static boolean mouseClickedInvis(double mx, double my, float rx, float rw, float startY) {
        float sliderY = startY + 10f;
        if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= sliderY - 8 && my <= sliderY + 16) {
            draggingInvisSlider = true;
            updateInvisFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseDraggedInvis(double mx, float rx, float rw) {
        if (draggingInvisSlider) {
            updateInvisFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseReleasedInvis() {
        if (draggingInvisSlider) {
            draggingInvisSlider = false;
            FeatureConfiguration.save();
            return true;
        }
        return false;
    }

    private static void updateInvisFromMouse(double mx, float rx, float rw) {
        double pct = (mx - rx) / rw;
        pct = Math.max(0.10, Math.min(1.0, pct));
        FeatureConfiguration.invisibleOpacity = (float) pct;
    }
}
