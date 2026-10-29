package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

// === РАЗДЕЛ CLICKGUI: MISC (В .jar компилируется как безобидный TerrainOcclusionPass.class) ===
public final class TerrainOcclusionPass {
    private static boolean draggingRadiusSlider = false;
    private static float animatedRadiusPct = -1f;

    private TerrainOcclusionPass() {}

    public static void registerEntries() {
        RenderConfiguration.FT_ANCIENT = new RenderConfiguration.Entry(
                "m0", RenderConfiguration.Category.VISUALS, true, GLFW.GLFW_KEY_G, SodiumCompatInitializer::onFirstPassToggled);
        RenderConfiguration.NO_LAVA = new RenderConfiguration.Entry(
                "m1", RenderConfiguration.Category.VISUALS, true, -1, SodiumCompatInitializer::onFluidPassToggled);
        RenderConfiguration.ENTRIES.add(RenderConfiguration.FT_ANCIENT);
        RenderConfiguration.ENTRIES.add(RenderConfiguration.NO_LAVA);
    }

    public static void tick(MinecraftClient client) {
        ChunkSectionScanner.tick(client);
    }

    public static void renderWorld(WorldRenderContext context) {
        ChunkSectionScanner.render(context);
    }

    public static void updateAnimations(float dt) {
        float targetPct = (RenderConfiguration.scanRange - 16f) / (150f - 16f);
        targetPct = Math.max(0f, Math.min(1f, targetPct));
        if (animatedRadiusPct < 0f) {
            animatedRadiusPct = targetPct;
        } else {
            animatedRadiusPct = GlyphAtlasBuffer.approach(animatedRadiusPct, targetPct, dt * 18f);
        }
    }

    public static float drawFtAncientSettings(Graphics2D g, float rx, float rw, float startY) {
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(StrVault.RADIUS_LBL(), rx, startY);

        String valStr = RenderConfiguration.scanRange + " m";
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

        g.setColor(new Color(218, 225, 238));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));

        float thumbR = draggingRadiusSlider ? 13f : 11f;
        if (draggingRadiusSlider) {
            g.setColor(new Color(225, 232, 248, 65));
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
            RenderConfiguration.save();
            SodiumCompatInitializer.requestImmediateRescan();
            return true;
        }
        return false;
    }

    private static void updateRadiusFromMouse(double mx, float rx, float rw) {
        double pct = (mx - rx) / rw;
        pct = Math.max(0.0, Math.min(1.0, pct));
        int newRadius = (int) Math.round(16 + pct * (150 - 16));
        if (newRadius != RenderConfiguration.scanRange) {
            RenderConfiguration.scanRange = newRadius;
            SodiumCompatInitializer.requestImmediateRescan();
        }
    }
}
