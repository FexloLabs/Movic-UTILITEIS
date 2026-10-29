package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.List;

public class GlyphAtlasBuffer {
    public static final int SCALE = 2;

    private final Identifier textureId;
    private int logicalWidth;
    private int logicalHeight;
    private int texWidth;
    private int texHeight;

    private BufferedImage bufferedImage;
    private int[] awtPixels;
    private Graphics2D g2d;
    private NativeImageBackedTexture mcTexture;

    public static final Font FONT_TITLE = createFont(Font.BOLD, 12f);
    public static final Font FONT_CATEGORY = createFont(Font.PLAIN, 13f);
    public static final Font FONT_CATEGORY_ACTIVE = createFont(Font.BOLD, 13f);
    public static final Font FONT_MODULE = createFont(Font.PLAIN, 13.5f);
    public static final Font FONT_MODULE_ACTIVE = createFont(Font.BOLD, 13.5f);
    public static final Font FONT_SEARCH = createFont(Font.PLAIN, 12.5f);
    public static final Font FONT_SMALL = createFont(Font.PLAIN, 11.5f);
    public static final Font FONT_SMALL_BOLD = createFont(Font.BOLD, 11.5f);
    public static final Font FONT_DESC_TITLE = createFont(Font.BOLD, 11f);
    public static final Font FONT_DESC_BODY = createFont(Font.PLAIN, 11.5f);
    public static final Font FONT_HUD = createFont(Font.BOLD, 13f);
    public static final Font FONT_POPUP_TITLE = createFont(Font.BOLD, 14f);
    public static final Font FONT_BRAND = createFont(Font.BOLD, 17f);
    public static final Font FONT_BRAND_BADGE = createFont(Font.BOLD, 9.5f);
    public static final Font FONT_ELITE_BRAND = createEliteFont(Font.BOLD, 15.5f);
    public static final Font FONT_ELITE_DLC = createEliteFont(Font.BOLD, 9.5f);

    private static Font createFont(int style, float size) {
        Font f = new Font("Segoe UI", style, (int) size);
        return f.deriveFont(style, size);
    }

    private static Font createEliteFont(int style, float size) {
        String[] preferred = {"Bahnschrift", "Segoe UI Variable Display", "Segoe UI Semibold", "Segoe UI", "Century Gothic", "Arial"};
        for (String name : preferred) {
            Font f = new Font(name, style, (int) size);
            if (!f.getFamily().equalsIgnoreCase("Dialog")) {
                return f.deriveFont(style, size);
            }
        }
        return new Font(Font.SANS_SERIF, style, (int) size).deriveFont(style, size);
    }

    public GlyphAtlasBuffer(String name, int logicalW, int logicalH) {
        this.textureId = Identifier.of("sodium", "dynamic/" + name);
        ensureSize(logicalW, logicalH);
    }

    public void ensureSize(int logicalW, int logicalH) {
        logicalW = Math.max(16, logicalW);
        logicalH = Math.max(16, logicalH);
        if (this.logicalWidth == logicalW && this.logicalHeight == logicalH && mcTexture != null) {
            return;
        }
        this.logicalWidth = logicalW;
        this.logicalHeight = logicalH;
        this.texWidth = logicalW * SCALE;
        this.texHeight = logicalH * SCALE;

        if (g2d != null) {
            g2d.dispose();
        }
        this.bufferedImage = new BufferedImage(texWidth, texHeight, BufferedImage.TYPE_INT_ARGB);
        this.awtPixels = ((DataBufferInt) bufferedImage.getRaster().getDataBuffer()).getData();
        this.g2d = bufferedImage.createGraphics();
        setupGraphics(this.g2d);

        if (mcTexture != null) {
            mcTexture.close();
        }
        NativeImage nativeImg = new NativeImage(NativeImage.Format.RGBA, texWidth, texHeight, false);
        this.mcTexture = new NativeImageBackedTexture(() -> textureId.toString(), nativeImg);
        MinecraftClient.getInstance().getTextureManager().registerTexture(textureId, mcTexture);
    }

    private static void setupGraphics(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }

    public Graphics2D begin() {
        g2d.setTransform(new AffineTransform());
        g2d.setComposite(AlphaComposite.Clear);
        g2d.fillRect(0, 0, texWidth, texHeight);
        g2d.setComposite(AlphaComposite.SrcOver);
        g2d.scale(SCALE, SCALE);
        g2d.setClip(null);
        return g2d;
    }

    public void upload() {
        if (mcTexture == null) return;
        NativeImage img = mcTexture.getImage();
        if (img == null) return;
        int idx = 0;
        for (int y = 0; y < texHeight; y++) {
            for (int x = 0; x < texWidth; x++) {
                img.setColorArgb(x, y, awtPixels[idx++]);
            }
        }
        mcTexture.upload();
    }

    public void drawToScreen(DrawContext context, int x, int y) {
        context.drawTexturedQuad(textureId, x, y, x + logicalWidth, y + logicalHeight, 0.0f, 1.0f, 0.0f, 1.0f);
    }

    public static float approach(float current, float target, float speed) {
        float diff = target - current;
        if (Math.abs(diff) < 0.001f) return target;
        return current + diff * Math.min(1f, speed);
    }

    public static float easeOutCubic(float t) {
        t = Math.max(0f, Math.min(1f, t));
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    public static float easeOutBack(float t) {
        t = Math.max(0f, Math.min(1f, t));
        float c1 = 1.70158f;
        float c3 = c1 + 1f;
        float p = t - 1f;
        return 1f + c3 * p * p * p + c1 * p * p;
    }

    public static Color lerpColor(Color a, Color b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(a.getRed() + (b.getRed() - a.getRed()) * t);
        int g = Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int bl = Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t);
        int al = Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t);
        return new Color(
                Math.max(0, Math.min(255, r)),
                Math.max(0, Math.min(255, g)),
                Math.max(0, Math.min(255, bl)),
                Math.max(0, Math.min(255, al))
        );
    }

    public static Color getWaveColor(float offsetIndex, int alpha) {
        double time = System.currentTimeMillis() / 650.0;
        float wave = (float) (0.5 + 0.5 * Math.sin(time - offsetIndex * 0.65));
        Color c1 = new Color(195, 204, 222, alpha);
        Color c2 = new Color(245, 248, 255, alpha);
        return lerpColor(c1, c2, wave);
    }

    public static void drawSpacedText(Graphics2D g, String text, float x, float y, float tracking, Font font, Color color) {
        g.setFont(font);
        g.setColor(color);
        FontMetrics fm = g.getFontMetrics();
        float curX = x;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            g.drawString(ch, curX, y);
            curX += fm.stringWidth(ch) + tracking;
        }
    }

    public static List<String> wrapText(Graphics2D g, String text, Font font, float maxWidth) {
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        List<String> lines = new ArrayList<>();
        String[] words = text.split(" ");
        StringBuilder current = new StringBuilder();
        for (String w : words) {
            String test = current.isEmpty() ? w : current + " " + w;
            if (fm.stringWidth(test) > maxWidth && !current.isEmpty()) {
                lines.add(current.toString());
                current = new StringBuilder(w);
            } else {
                current = new StringBuilder(test);
            }
        }
        if (!current.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }

    public static void drawCombatIcon(Graphics2D g, float x, float y, Color color) {
        g.setColor(color);
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(1.35f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        // Crossed swords / target icon
        g.draw(new Line2D.Float(x + 1.0f, y + 9.4f, x + 9.4f, y + 1.0f));
        g.draw(new Line2D.Float(x + 1.2f, y + 6.4f, x + 4.0f, y + 9.2f));
        g.draw(new Line2D.Float(x + 9.4f, y + 9.4f, x + 1.0f, y + 1.0f));
        g.draw(new Line2D.Float(x + 6.4f, y + 9.2f, x + 9.2f, y + 6.4f));
        g.setStroke(old);
    }

    public static void drawVisualsIcon(Graphics2D g, float x, float y, Color color) {
        g.setColor(color);
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D.Float eye = new Path2D.Float();
        eye.moveTo(x + 0.5f, y + 5.0f);
        eye.curveTo(x + 3.0f, y + 1.2f, x + 7.5f, y + 1.2f, x + 10.0f, y + 5.0f);
        eye.curveTo(x + 7.5f, y + 8.8f, x + 3.0f, y + 8.8f, x + 0.5f, y + 5.0f);
        eye.closePath();
        g.draw(eye);
        g.draw(new Ellipse2D.Float(x + 3.6f, y + 3.4f, 3.3f, 3.3f));
        g.setStroke(old);
    }

    public static void drawEliteHeader(Graphics2D g, float x, float y) {
        g.setFont(FONT_ELITE_BRAND);
        String name = "Movic";
        int nameW = g.getFontMetrics().stringWidth(name);

        // Мягкое свечение текста / bloom
        g.setColor(new Color(210, 222, 248, 30));
        g.drawString(name, x + 0.5f, y + 0.5f);
        g.drawString(name, x - 0.5f, y - 0.5f);

        // Основной текст Movic (платиновый серебристый)
        g.setColor(new Color(248, 250, 255));
        g.drawString(name, x, y);

        // Элитный бейдж "DLC" в единой серебряной палитре
        g.setFont(FONT_ELITE_DLC);
        String dlc = "DLC";
        int dlcW = g.getFontMetrics().stringWidth(dlc);
        float boxX = x + nameW + 5.5f;
        float boxY = y - 11f;
        float boxW = dlcW + 8f;
        float boxH = 13.5f;

        // Подложка бейджа с тонкой серебряной рамкой
        g.setColor(new Color(255, 255, 255, 18));
        g.fill(new RoundRectangle2D.Float(boxX, boxY, boxW, boxH, 4f, 4f));
        g.setColor(new Color(205, 218, 242, 85));
        g.setStroke(new BasicStroke(0.9f));
        g.draw(new RoundRectangle2D.Float(boxX, boxY, boxW, boxH, 4f, 4f));

        // Текст DLC
        g.setColor(new Color(225, 235, 252));
        g.drawString(dlc, boxX + 4f, boxY + 10f);
    }

    public static void drawMiscIcon(Graphics2D g, float x, float y, Color color) {
        g.setColor(color);
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new RoundRectangle2D.Float(x, y, 4.2f, 4.2f, 1.5f, 1.5f));
        g.draw(new RoundRectangle2D.Float(x + 6.0f, y, 4.2f, 4.2f, 1.5f, 1.5f));
        g.draw(new RoundRectangle2D.Float(x, y + 6.0f, 4.2f, 4.2f, 1.5f, 1.5f));
        g.draw(new RoundRectangle2D.Float(x + 6.0f, y + 6.0f, 4.2f, 4.2f, 1.5f, 1.5f));
        g.setStroke(old);
    }

    public static void drawPveIcon(Graphics2D g, float x, float y, Color color) {
        g.setColor(color);
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Ellipse2D.Float(x + 2.5f, y + 0.3f, 5.2f, 5.2f));
        Path2D p = new Path2D.Float();
        p.moveTo(x + 0.8f, y + 10.2f);
        p.curveTo(x + 0.8f, y + 6.8f, x + 9.4f, y + 6.8f, x + 9.4f, y + 10.2f);
        g.draw(p);
        g.setStroke(old);
    }

    public static void drawHudIcon(Graphics2D g, float x, float y, Color color) {
        g.setColor(color);
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new RoundRectangle2D.Float(x, y + 0.5f, 10.4f, 9.4f, 2.5f, 2.5f));
        g.draw(new Line2D.Float(x + 3.6f, y + 0.5f, x + 3.6f, y + 9.9f));
        g.draw(new Line2D.Float(x + 3.6f, y + 4.2f, x + 10.4f, y + 4.2f));
        g.setStroke(old);
    }

    public static void drawCamouflageIcon(Graphics2D g, float x, float y, Color color) {
        g.setColor(color);
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D shield = new Path2D.Float();
        shield.moveTo(x + 5.2f, y + 0.2f);
        shield.lineTo(x + 9.8f, y + 2.0f);
        shield.curveTo(x + 9.8f, y + 6.2f, x + 8.0f, y + 8.8f, x + 5.2f, y + 10.4f);
        shield.curveTo(x + 2.4f, y + 8.8f, x + 0.6f, y + 6.2f, x + 0.6f, y + 2.0f);
        shield.closePath();
        g.draw(shield);
        g.setStroke(old);
    }

    public static void drawSearchIcon(Graphics2D g, float x, float y, Color color) {
        g.setColor(color);
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(1.35f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Ellipse2D.Float(x, y, 7.2f, 7.2f));
        g.draw(new Line2D.Float(x + 6.2f, y + 6.2f, x + 9.2f, y + 9.2f));
        g.setStroke(old);
    }

    public static void drawHeartIcon(Graphics2D g, float x, float y, boolean filled, Color color) {
        g.setColor(color);
        Path2D heart = new Path2D.Float();
        float w = 10.0f;
        float h = 9.0f;
        heart.moveTo(x + w * 0.5f, y + h * 0.92f);
        heart.curveTo(x + w * 0.1f, y + h * 0.62f, x - w * 0.05f, y + h * 0.22f, x + w * 0.23f, y + h * 0.08f);
        heart.curveTo(x + w * 0.38f, y + h * 0.0f, x + w * 0.5f, y + h * 0.18f, x + w * 0.5f, y + h * 0.26f);
        heart.curveTo(x + w * 0.5f, y + h * 0.18f, x + w * 0.62f, y + h * 0.0f, x + w * 0.77f, y + h * 0.08f);
        heart.curveTo(x + w * 1.05f, y + h * 0.22f, x + w * 0.9f, y + h * 0.62f, x + w * 0.5f, y + h * 0.92f);
        heart.closePath();

        if (filled) {
            g.fill(heart);
        } else {
            Stroke old = g.getStroke();
            g.setStroke(new BasicStroke(1.15f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(heart);
            g.setStroke(old);
        }
    }
}
