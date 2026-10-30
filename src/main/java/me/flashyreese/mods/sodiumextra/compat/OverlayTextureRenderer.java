package me.flashyreese.mods.sodiumextra.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class OverlayTextureRenderer {
    /** Supersample UI canvases; their uploads are cached between visible changes. */
    private final float renderScale;

    private float scale = 1.0f;

    private final Identifier textureId;
    private int logicalWidth;
    private int logicalHeight;
    private int texWidth;
    private int texHeight;

    private BufferedImage bufferedImage;
    private int[] awtPixels;
    private Graphics2D g2d;
    private NativeImageBackedTexture mcTexture;

    // Премиальная типографика (Segoe UI Variable / Bahnschrift / Segoe UI Semibold)
    public static final Font FONT_TITLE = createFont(Font.BOLD, 12.5f);
    public static final Font FONT_CATEGORY = createFont(Font.PLAIN, 13f);
    public static final Font FONT_CATEGORY_ACTIVE = createFont(Font.BOLD, 13f);
    public static final Font FONT_MODULE = createFont(Font.PLAIN, 13.5f);
    public static final Font FONT_MODULE_ACTIVE = createFont(Font.BOLD, 13.5f);
    public static final Font FONT_SEARCH = createFont(Font.PLAIN, 12.5f);
    public static final Font FONT_SMALL = createFont(Font.PLAIN, 11.5f);
    public static final Font FONT_SMALL_BOLD = createFont(Font.BOLD, 11.5f);
    public static final Font FONT_DESC_TITLE = createFont(Font.BOLD, 11.5f);
    public static final Font FONT_DESC_BODY = createFont(Font.PLAIN, 11.5f);
    public static final Font FONT_HUD = createFont(Font.BOLD, 13f);
    public static final Font FONT_POPUP_TITLE = createFont(Font.BOLD, 14.5f);
    public static final Font FONT_BRAND = createEliteFont(Font.BOLD, 16.5f);
    public static final Font FONT_BRAND_BADGE = createEliteFont(Font.BOLD, 9.5f);
    public static final Font FONT_ELITE_BRAND = createEliteFont(Font.BOLD, 16f);
    public static final Font FONT_ELITE_DLC = createEliteFont(Font.BOLD, 9.5f);

    private static Font createFont(int style, float size) {
        String[] preferred = {
                "Segoe UI Variable Text", "Segoe UI Variable Display", "Segoe UI Semibold",
                "Segoe UI", "Bahnschrift", "Inter", "Montserrat", "Arial"
        };
        for (String name : preferred) {
            Font f = new Font(name, style, (int) size);
            if (!f.getFamily().equalsIgnoreCase("Dialog")) {
                return f.deriveFont(style, size);
            }
        }
        return new Font(Font.SANS_SERIF, style, (int) size).deriveFont(style, size);
    }

    private static Font createEliteFont(int style, float size) {
        String[] preferred = {
                "Bahnschrift", "Segoe UI Variable Display", "Segoe UI Semibold",
                "Segoe UI", "Century Gothic", "Arial"
        };
        for (String name : preferred) {
            Font f = new Font(name, style, (int) size);
            if (!f.getFamily().equalsIgnoreCase("Dialog")) {
                return f.deriveFont(style, size);
            }
        }
        return new Font(Font.SANS_SERIF, style, (int) size).deriveFont(style, size);
    }

    public OverlayTextureRenderer(String name, int logicalW, int logicalH) {
        this.textureId = Identifier.of("sodium", "dynamic/" + name);
        this.renderScale = ("watermark".equals(name) || "target_hud".equals(name)) ? 3.0f
                : ("video_overlay".equals(name) || "frame_monitor".equals(name)) ? 2.0f : 1.0f;
        ensureSize(logicalW, logicalH);
    }

    public void ensureSize(int logicalW, int logicalH) {
        float wantScale = renderScale;
        logicalW = Math.max(16, logicalW);
        logicalH = Math.max(16, logicalH);
        if (this.logicalWidth == logicalW && this.logicalHeight == logicalH && mcTexture != null && this.scale == wantScale) {
            return;
        }
        this.logicalWidth = logicalW;
        this.logicalHeight = logicalH;
        this.scale = wantScale;
        this.texWidth = Math.round(logicalW * scale);
        this.texHeight = Math.round(logicalH * scale);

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
        this.mcTexture = renderScale > 1f
                ? new SmoothTexture(() -> textureId.toString(), nativeImg)
                : new NativeImageBackedTexture(() -> textureId.toString(), nativeImg);
        MinecraftClient.getInstance().getTextureManager().registerTexture(textureId, mcTexture);
    }

    private static final class SmoothTexture extends NativeImageBackedTexture {
        private SmoothTexture(Supplier<String> name, NativeImage image) {
            super(name, image);
            this.sampler = RenderSystem.getSamplerCache().getRepeated(FilterMode.LINEAR);
        }
    }

    private static void setupGraphics(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
    }

    public Graphics2D begin() {
        g2d.setTransform(new AffineTransform());
        g2d.setComposite(AlphaComposite.Clear);
        g2d.fillRect(0, 0, texWidth, texHeight);
        g2d.setComposite(AlphaComposite.SrcOver);
        g2d.scale(scale, scale);
        g2d.setClip(null);
        return g2d;
    }

    public void upload() {
        if (mcTexture == null) return;
        NativeImage img = mcTexture.getImage();
        if (img == null) return;
        long ptr = img.imageId();
        int n = texWidth * texHeight;
        if (ptr == 0L || n != awtPixels.length) return;

        // Прямая сверхбыстрая запись в нативную память без оверхеда буферов
        int[] src = awtPixels;
        for (int i = 0; i < n; i++) {
            int p = src[i];
            int rgba = (p & 0xFF00FF00) | ((p >> 16) & 0xFF) | ((p & 0xFF) << 16);
            MemoryUtil.memPutInt(ptr + ((long) i << 2), rgba);
        }
        mcTexture.upload();
    }

    public void drawToScreen(DrawContext context, int x, int y) {
        context.drawTexturedQuad(textureId, x, y, x + logicalWidth, y + logicalHeight, 0.0f, 1.0f, 0.0f, 1.0f);
    }

    public void drawSubQuad(DrawContext context, int x1, int y1, int x2, int y2, float u1, float u2, float v1, float v2) {
        context.drawTexturedQuad(textureId, x1, y1, x2, y2, u1, u2, v1, v2);
    }

    public Identifier getTextureId() {
        return textureId;
    }

    public static float approach(float current, float target, float speed) {
        float diff = target - current;
        if (Math.abs(diff) < 0.0005f) return target;
        float blend = 1.0f - (float) Math.exp(-Math.max(0f, speed));
        return current + diff * blend;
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
        Color c1 = new Color(115, 175, 255, alpha);
        Color c2 = new Color(175, 215, 255, alpha);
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
        g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Float(x + 1.0f, y + 9.4f, x + 9.4f, y + 1.0f));
        g.draw(new Line2D.Float(x + 1.2f, y + 6.4f, x + 4.0f, y + 9.2f));
        g.draw(new Line2D.Float(x + 9.4f, y + 9.4f, x + 1.0f, y + 1.0f));
        g.draw(new Line2D.Float(x + 6.4f, y + 9.2f, x + 9.2f, y + 6.4f));
        g.setStroke(old);
    }

    public static void drawVisualsIcon(Graphics2D g, float x, float y, Color color) {
        g.setColor(color);
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(1.35f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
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

        // Мягкий свет текста
        g.setColor(new Color(110, 160, 255, 45));
        g.drawString(name, x + 0.5f, y + 0.5f);

        // Кристаллический текст (серебристо-белый)
        g.setColor(new Color(250, 252, 255));
        g.drawString(name, x, y);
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

    public static void drawCosmeticsIcon(Graphics2D g, float x, float y, Color color) {
        g.setColor(color);
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D.Float shirt = new Path2D.Float();
        shirt.moveTo(x + 3.0f, y + 1.0f);
        shirt.lineTo(x + 1.0f, y + 3.5f);
        shirt.lineTo(x + 2.5f, y + 5.0f);
        shirt.lineTo(x + 3.2f, y + 4.2f);
        shirt.lineTo(x + 3.2f, y + 9.5f);
        shirt.lineTo(x + 7.8f, y + 9.5f);
        shirt.lineTo(x + 7.8f, y + 4.2f);
        shirt.lineTo(x + 8.5f, y + 5.0f);
        shirt.lineTo(x + 10.0f, y + 3.5f);
        shirt.lineTo(x + 8.0f, y + 1.0f);
        shirt.lineTo(x + 6.8f, y + 2.5f);
        shirt.lineTo(x + 4.2f, y + 2.5f);
        shirt.closePath();
        g.draw(shirt);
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
            g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(heart);
            g.setStroke(old);
        }
    }

    // Flat graphite surfaces shared by the menu and HUD.
    public static final Color GLASS_ACCENT = new Color(105, 173, 222);

    public static Color a(int r, int g, int b, float alpha) {
        return new Color(r, g, b, Math.max(0, Math.min(255, Math.round(alpha))));
    }

    public static Color accentAlpha(float alpha) {
        return a(GLASS_ACCENT.getRed(), GLASS_ACCENT.getGreen(), GLASS_ACCENT.getBlue(), alpha);
    }

    public static void drawGlass(Graphics2D g, float x, float y, float w, float h, float r, float strength, float shadow) {
        g.setColor(new Color(18, 23, 31));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, r, r));
        drawGlassRim(g, x, y, w, h, r, strength);
    }

    public static void drawGlassRim(Graphics2D g, float x, float y, float w, float h, float r, float strength) {
        Stroke oldStroke = g.getStroke();
        g.setColor(new Color(54, 64, 77));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, w - 1f, h - 1f, r, r));
        g.setStroke(oldStroke);
    }

    /** Элемент интерфейса (кнопка, строка модуля, плашка) */
    public static void drawGlassPill(Graphics2D g, float x, float y, float w, float h, float r, float light) {
        light = Math.max(0f, Math.min(1f, light));
        RoundRectangle2D.Float shape = new RoundRectangle2D.Float(x, y, w, h, r, r);
        g.setColor(lerpColor(new Color(30, 37, 48), new Color(47, 62, 78), light));
        g.fill(shape);
    }

    public static void drawGlassToggle(Graphics2D g, float x, float y, float w, float h, float t) {
        t = Math.max(0f, Math.min(1f, t));
        g.setColor(lerpColor(new Color(55, 65, 77), GLASS_ACCENT, t));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, h, h));
        float d = h - 4f;
        float kx = x + 2f + (w - h) * easeOutCubic(t);
        g.setColor(new Color(245, 248, 251));
        g.fill(new Ellipse2D.Float(kx, y + 2f, d, d));
    }
}
