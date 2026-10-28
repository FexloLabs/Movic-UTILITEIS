package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

public class VideoOptionsOverlay extends Screen {
    private static final int PANEL_W = 660;
    private static final int PANEL_H = 420;
    private static final int PAD = 24;
    private static final int CANVAS_W = PANEL_W + PAD * 2;
    private static final int CANVAS_H = PANEL_H + PAD * 2;

    private static final int SIDEBAR_W = 148;
    private static final int CENTER_W = 312;
    private static final int RIGHT_W = PANEL_W - SIDEBAR_W - CENTER_W;
    private static final float CORNER_RADIUS = 18f;

    private static GlyphAtlasBuffer canvas;

    private static RenderConfiguration.Category selectedCategory = RenderConfiguration.Category.COMBAT;
    private static RenderConfiguration.Entry selectedModule = RenderConfiguration.TRIGGER;
    private static float catIndicatorY = 50f;

    private boolean searchFocused = false;
    private String searchText = "";

    private boolean draggingRadiusSlider = false;
    private float animatedRadiusPct = -1f;
    private boolean draggingTriggerDistSlider = false;
    private float animatedTriggerDistPct = -1f;

    private int focusedCamoField = -1;
    private String camoDescInput = "";
    private String camoIdInput = "";
    private String camoNameInput = "";
    private String camoStatusText = "";
    private boolean camoStatusError = false;
    private long camoStatusTimestamp = 0L;

    private float openAnim = 0f;
    private boolean closing = false;
    private long lastFrameNano = System.nanoTime();

    private RenderConfiguration.Entry bindPopupModule = null;
    private RenderConfiguration.Entry lastPopupModule = null;
    private float popupAnim = 0f;
    private boolean waitingForKey = false;

    public VideoOptionsOverlay() {
        super(Text.literal("Options"));
    }

    @Override
    protected void init() {
        if (canvas == null) {
            canvas = new GlyphAtlasBuffer("video_overlay", CANVAS_W, CANVAS_H);
        } else {
            canvas.ensureSize(CANVAS_W, CANVAS_H);
        }
        if (selectedModule == null) {
            selectedModule = RenderConfiguration.TRIGGER;
        }
        camoDescInput = RenderConfiguration.camoDescription != null ? RenderConfiguration.camoDescription : "";
        camoIdInput = RenderConfiguration.camoId != null ? RenderConfiguration.camoId : "";
        camoNameInput = RenderConfiguration.camoName != null ? RenderConfiguration.camoName : "";
        lastFrameNano = System.nanoTime();
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (canvas == null) {
            canvas = new GlyphAtlasBuffer("video_overlay", CANVAS_W, CANVAS_H);
        }

        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.001f, (now - lastFrameNano) / 1_000_000_000f));
        lastFrameNano = now;

        if (closing) {
            openAnim = Math.max(0f, openAnim - dt * 6.5f);
            if (openAnim <= 0.01f) {
                super.close();
                return;
            }
        } else {
            openAnim = Math.min(1f, openAnim + dt * 5.2f);
        }

        int panelX = (this.width - PANEL_W) / 2;
        int panelY = (this.height - PANEL_H) / 2;
        int relMouseX = mouseX - panelX;
        int relMouseY = mouseY - panelY;

        updateAnimations(dt, relMouseX, relMouseY);

        Graphics2D g = canvas.begin();
        float alpha = GlyphAtlasBuffer.easeOutCubic(openAnim);
        float scale = closing
                ? (0.92f + 0.08f * GlyphAtlasBuffer.easeOutCubic(openAnim))
                : (0.90f + 0.10f * GlyphAtlasBuffer.easeOutBack(openAnim));

        g.translate(PAD + PANEL_W / 2.0, PAD + PANEL_H / 2.0);
        g.scale(scale, scale);
        g.translate(-PANEL_W / 2.0, -PANEL_H / 2.0);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));

        drawGui(g, relMouseX, relMouseY);
        canvas.upload();
        canvas.drawToScreen(context, panelX - PAD, panelY - PAD);
    }

    private void updateAnimations(float dt, int mx, int my) {
        float speed = dt * 12f;

        int catIdx = selectedCategory.ordinal();
        float targetCatY = 50f + catIdx * 30f;
        catIndicatorY = GlyphAtlasBuffer.approach(catIndicatorY, targetCatY, dt * 16f);

        int rightColX = SIDEBAR_W + CENTER_W;
        List<RenderConfiguration.Entry> visibleMods = RenderConfiguration.getEntriesByCategory(selectedCategory, searchText);
        float modStartY = 48f;
        float modRowH = 26f;

        for (RenderConfiguration.Entry m : RenderConfiguration.ENTRIES) {
            float targetToggle = m.isEnabled() ? 1f : 0f;
            m.toggleAnim = GlyphAtlasBuffer.approach(m.toggleAnim, targetToggle, speed);

            float targetHeart = m.favorite ? 1f : 0f;
            m.heartAnim = GlyphAtlasBuffer.approach(m.heartAnim, targetHeart, speed);

            int idx = visibleMods.indexOf(m);
            boolean hovered = false;
            if (selectedCategory != RenderConfiguration.Category.CAMOUFLAGE && idx >= 0 && bindPopupModule == null) {
                float myRow = modStartY + idx * modRowH;
                hovered = mx >= SIDEBAR_W + 6 && mx < rightColX - 10 && my >= myRow && my < myRow + modRowH;
            }
            m.hoverAnim = GlyphAtlasBuffer.approach(m.hoverAnim, hovered ? 1f : 0f, dt * 15f);
        }

        float targetPct = (RenderConfiguration.scanRange - 16f) / (150f - 16f);
        targetPct = Math.max(0f, Math.min(1f, targetPct));
        if (animatedRadiusPct < 0f) {
            animatedRadiusPct = targetPct;
        } else {
            animatedRadiusPct = GlyphAtlasBuffer.approach(animatedRadiusPct, targetPct, dt * 18f);
        }

        float targetTrigPct = (RenderConfiguration.triggerRange - 2.5f) / (3.5f - 2.5f);
        targetTrigPct = Math.max(0f, Math.min(1f, targetTrigPct));
        if (animatedTriggerDistPct < 0f) {
            animatedTriggerDistPct = targetTrigPct;
        } else {
            animatedTriggerDistPct = GlyphAtlasBuffer.approach(animatedTriggerDistPct, targetTrigPct, dt * 18f);
        }

        if (bindPopupModule != null) {
            lastPopupModule = bindPopupModule;
            popupAnim = Math.min(1f, popupAnim + dt * 7.5f);
        } else {
            popupAnim = Math.max(0f, popupAnim - dt * 8.5f);
            if (popupAnim <= 0.001f) {
                lastPopupModule = null;
            }
        }
    }

    private void drawGui(Graphics2D g, int mx, int my) {
        Shape outerClip = new RoundRectangle2D.Float(0, 0, PANEL_W, PANEL_H, CORNER_RADIUS, CORNER_RADIUS);
        g.setClip(outerClip);

        Area leftArea = new Area(outerClip);
        leftArea.intersect(new Area(new Rectangle2D.Float(0, 0, SIDEBAR_W, PANEL_H)));
        g.setClip(leftArea);
        GradientPaint sidebarGrad = new GradientPaint(
                0, 0, new Color(84, 95, 122, 212),
                0, PANEL_H, new Color(66, 75, 98, 212)
        );
        g.setPaint(sidebarGrad);
        g.fillRect(0, 0, SIDEBAR_W, PANEL_H);

        Area mainArea = new Area(outerClip);
        mainArea.intersect(new Area(new Rectangle2D.Float(SIDEBAR_W, 0, PANEL_W - SIDEBAR_W, PANEL_H)));
        g.setClip(mainArea);
        g.setColor(new Color(40, 44, 55, 245));
        g.fillRect(SIDEBAR_W, 0, PANEL_W - SIDEBAR_W, PANEL_H);

        g.setClip(outerClip);

        g.setColor(new Color(22, 25, 33, 220));
        g.draw(new Line2D.Float(SIDEBAR_W, 0, SIDEBAR_W, PANEL_H));

        int rightColX = SIDEBAR_W + CENTER_W;
        g.setColor(new Color(65, 72, 88, 130));
        g.draw(new Line2D.Float(rightColX, 0, rightColX, PANEL_H));

        g.setColor(new Color(180, 190, 212, 140));
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Float(rightColX - 6f, 48f, rightColX - 6f, PANEL_H - 95f));

        // --- LEFT SIDEBAR ---
        GlyphAtlasBuffer.drawSpacedText(
                g,
                StrVault.TITLE(),
                14f,
                25f,
                1.1f,
                GlyphAtlasBuffer.FONT_TITLE,
                new Color(190, 200, 222, 230)
        );

        if (searchText.isEmpty()) {
            g.setColor(new Color(122, 142, 255, 70));
            g.fill(new RoundRectangle2D.Float(0f, catIndicatorY + 5f, 5.5f, 20f, 3f, 3f));
            g.setColor(new Color(130, 148, 255));
            g.fill(new RoundRectangle2D.Float(0.5f, catIndicatorY + 7f, 3.2f, 16f, 2f, 2f));
        }

        RenderConfiguration.Category[] categories = RenderConfiguration.Category.values();
        float catStartY = 50f;
        float catRowH = 30f;

        for (int i = 0; i < categories.length; i++) {
            RenderConfiguration.Category cat = categories[i];
            float cy = catStartY + i * catRowH;
            boolean active = (selectedCategory == cat && searchText.isEmpty());
            boolean hovered = bindPopupModule == null && mx >= 4 && mx < SIDEBAR_W - 4 && my >= cy && my < cy + catRowH;

            if (!active && hovered) {
                g.setColor(new Color(255, 255, 255, 16));
                g.fill(new RoundRectangle2D.Float(6f, cy + 2f, SIDEBAR_W - 12f, catRowH - 4f, 6f, 6f));
            }

            Color iconColor = active ? Color.WHITE : (hovered ? new Color(225, 232, 248) : new Color(185, 195, 215));
            Color textColor = active ? Color.WHITE : (hovered ? new Color(230, 236, 250) : new Color(195, 205, 224));
            Color countColor = active ? new Color(200, 210, 232) : new Color(145, 156, 180);

            float iconX = 14f;
            float iconY = cy + 9.5f;
            switch (cat) {
                case COMBAT -> GlyphAtlasBuffer.drawCombatIcon(g, iconX, iconY, iconColor);
                case MISC -> GlyphAtlasBuffer.drawMiscIcon(g, iconX, iconY, iconColor);
                case AUTO_PVE -> GlyphAtlasBuffer.drawPveIcon(g, iconX, iconY, iconColor);
                case HUD -> GlyphAtlasBuffer.drawHudIcon(g, iconX, iconY, iconColor);
                case CAMOUFLAGE -> GlyphAtlasBuffer.drawCamouflageIcon(g, iconX, iconY, iconColor);
            }

            g.setFont(active ? GlyphAtlasBuffer.FONT_CATEGORY_ACTIVE : GlyphAtlasBuffer.FONT_CATEGORY);
            g.setColor(textColor);
            g.drawString(cat.getDisplayName(), 32f, cy + 19.5f);

            String countStr = String.valueOf(RenderConfiguration.getCategoryCount(cat));
            g.setFont(GlyphAtlasBuffer.FONT_SMALL);
            g.setColor(countColor);
            int cw = g.getFontMetrics().stringWidth(countStr);
            g.drawString(countStr, SIDEBAR_W - 14f - cw, cy + 19.5f);
        }

        // --- CENTER COLUMN ---
        float searchX = SIDEBAR_W + 12f;
        float searchY = 10f;
        float searchW = CENTER_W - 24f;
        float searchH = 26f;

        g.setColor(new Color(25, 28, 36, 245));
        g.fill(new RoundRectangle2D.Float(searchX, searchY, searchW, searchH, 9f, 9f));
        if (searchFocused) {
            g.setColor(new Color(122, 142, 255, 160));
            g.setStroke(new BasicStroke(1.0f));
            g.draw(new RoundRectangle2D.Float(searchX, searchY, searchW, searchH, 9f, 9f));
        }

        GlyphAtlasBuffer.drawSearchIcon(g, searchX + 10f, searchY + 8.5f, new Color(140, 150, 172));

        g.setFont(GlyphAtlasBuffer.FONT_SEARCH);
        if (searchText.isEmpty() && !searchFocused) {
            g.setColor(new Color(140, 148, 168));
            g.drawString(StrVault.SEARCH_PH(), searchX + 26f, searchY + 17.5f);
        } else {
            g.setColor(Color.WHITE);
            String cursor = (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0) ? "|" : "";
            g.drawString(searchText + cursor, searchX + 26f, searchY + 17.5f);
        }

        if (selectedCategory == RenderConfiguration.Category.CAMOUFLAGE && searchText.isEmpty()) {
            drawCamouflageCenter(g, mx, my, rightColX);
            drawCamouflageRight(g, rightColX);
        } else {
            List<RenderConfiguration.Entry> modules = RenderConfiguration.getEntriesByCategory(selectedCategory, searchText);
            String totalStr = String.valueOf(modules.size());
            g.setFont(GlyphAtlasBuffer.FONT_SMALL);
            g.setColor(new Color(140, 148, 168));
            int tw = g.getFontMetrics().stringWidth(totalStr);
            g.drawString(totalStr, searchX + searchW - 10f - tw, searchY + 17.5f);

            float modStartY = 48f;
            float modRowH = 26f;

            for (int i = 0; i < modules.size(); i++) {
                RenderConfiguration.Entry m = modules.get(i);
                float myRow = modStartY + i * modRowH;
                boolean isSelected = (selectedModule == m);
                float tAnim = m.toggleAnim;
                float hAnim = m.hoverAnim;

                int rowAlpha = Math.round(14 * tAnim + 16 * hAnim + (isSelected ? 8 : 0));
                if (rowAlpha > 0) {
                    Color rowBg = GlyphAtlasBuffer.lerpColor(
                            new Color(255, 255, 255, rowAlpha),
                            new Color(122, 142, 255, Math.min(45, rowAlpha + 10)),
                            tAnim
                    );
                    g.setColor(rowBg);
                    g.fill(new RoundRectangle2D.Float(SIDEBAR_W + 8f, myRow + 1f, CENTER_W - 20f, modRowH - 2f, 6f, 6f));
                }

                if (tAnim > 0.01f) {
                    float barH = 14f * GlyphAtlasBuffer.easeOutBack(tAnim);
                    float barY = myRow + (modRowH - barH) / 2f;
                    g.setColor(new Color(122, 142, 255, Math.round(235 * tAnim)));
                    g.fill(new RoundRectangle2D.Float(SIDEBAR_W + 8f, barY, 2.6f, barH, 2f, 2f));
                }

                Color heartColor = GlyphAtlasBuffer.lerpColor(new Color(115, 124, 145), new Color(122, 142, 255), m.heartAnim);
                GlyphAtlasBuffer.drawHeartIcon(g, SIDEBAR_W + 14f, myRow + 8.5f, m.favorite, heartColor);

                float textSlideX = SIDEBAR_W + 30f + 3.0f * hAnim + 2.0f * tAnim;
                g.setFont(tAnim > 0.5f ? GlyphAtlasBuffer.FONT_MODULE_ACTIVE : GlyphAtlasBuffer.FONT_MODULE);
                Color baseColor = GlyphAtlasBuffer.lerpColor(new Color(155, 164, 184), new Color(205, 214, 232), hAnim);
                Color finalTextColor = GlyphAtlasBuffer.lerpColor(baseColor, new Color(248, 250, 255), tAnim);
                g.setColor(finalTextColor);
                g.drawString(m.getName(), textSlideX, myRow + 17.5f);

                float rightEdge = rightColX - 16f;
                if (tAnim > 0.01f) {
                    float dotScale = GlyphAtlasBuffer.easeOutBack(tAnim);
                    float dotSize = 6.2f * dotScale;
                    float dotX = rightEdge - 3f - dotSize / 2f;
                    float dotY = myRow + 13f - dotSize / 2f;

                    float glowSize = dotSize + 5f;
                    g.setColor(new Color(122, 142, 255, Math.round(75 * tAnim)));
                    g.fill(new Ellipse2D.Float(rightEdge - 3f - glowSize / 2f, myRow + 13f - glowSize / 2f, glowSize, glowSize));

                    g.setColor(new Color(132, 152, 255, Math.round(255 * Math.min(1f, tAnim * 1.2f))));
                    g.fill(new Ellipse2D.Float(dotX, dotY, dotSize, dotSize));
                    rightEdge -= 12f * tAnim;
                }

                if (m.keybind >= 0) {
                    String keyBadge = "[" + RenderConfiguration.getKeyName(m.keybind) + "]";
                    g.setFont(GlyphAtlasBuffer.FONT_SMALL);
                    int kw = g.getFontMetrics().stringWidth(keyBadge);
                    g.setColor(new Color(135, 146, 175));
                    g.drawString(keyBadge, rightEdge - kw, myRow + 17f);
                }
            }

            drawModuleRightColumn(g, mx, my, rightColX);
        }

        // Bottom command line
        float cmdDividerY = PANEL_H - 32f;
        g.setColor(new Color(75, 82, 100, 110));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new Line2D.Float(SIDEBAR_W + 10f, cmdDividerY, rightColX - 10f, cmdDividerY));

        g.setFont(GlyphAtlasBuffer.FONT_SMALL);
        g.setColor(new Color(135, 144, 165));
        g.drawString(StrVault.CMD_LINE(), SIDEBAR_W + 14f, PANEL_H - 12f);

        // --- KEYBIND POPUP MODAL ---
        RenderConfiguration.Entry activePopMod = bindPopupModule != null ? bindPopupModule : lastPopupModule;
        if (activePopMod != null && popupAnim > 0.01f) {
            float pAlpha = GlyphAtlasBuffer.easeOutCubic(popupAnim);
            float pScale = 0.85f + 0.15f * GlyphAtlasBuffer.easeOutBack(popupAnim);

            g.setColor(new Color(12, 14, 20, Math.round(175 * pAlpha)));
            g.fillRect(0, 0, PANEL_W, PANEL_H);

            AffineTransform oldTx = g.getTransform();
            Composite oldComp = g.getComposite();
            g.translate(PANEL_W / 2.0, PANEL_H / 2.0);
            g.scale(pScale, pScale);
            g.translate(-PANEL_W / 2.0, -PANEL_H / 2.0);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, pAlpha))));

            float popW = 240f;
            float popH = 128f;
            float popX = (PANEL_W - popW) / 2f;
            float popY = (PANEL_H - popH) / 2f;

            g.setColor(new Color(32, 36, 46, 252));
            g.fill(new RoundRectangle2D.Float(popX, popY, popW, popH, 14f, 14f));

            g.setColor(new Color(122, 142, 255, 210));
            g.setStroke(new BasicStroke(1.4f));
            g.draw(new RoundRectangle2D.Float(popX, popY, popW, popH, 14f, 14f));

            g.setFont(GlyphAtlasBuffer.FONT_POPUP_TITLE);
            g.setColor(Color.WHITE);
            String title = "Bind: " + activePopMod.getName();
            int tWidth = g.getFontMetrics().stringWidth(title);
            g.drawString(title, popX + (popW - tWidth) / 2f, popY + 24f);

            float keyBoxX = popX + 20f;
            float keyBoxY = popY + 36f;
            float keyBoxW = popW - 40f;
            float keyBoxH = 32f;

            g.setColor(waitingForKey ? new Color(44, 52, 74) : new Color(22, 25, 33));
            g.fill(new RoundRectangle2D.Float(keyBoxX, keyBoxY, keyBoxW, keyBoxH, 8f, 8f));
            g.setColor(waitingForKey ? new Color(122, 142, 255) : new Color(70, 78, 98));
            g.setStroke(new BasicStroke(1.2f));
            g.draw(new RoundRectangle2D.Float(keyBoxX, keyBoxY, keyBoxW, keyBoxH, 8f, 8f));

            String keyText = waitingForKey
                    ? StrVault.PRESS_KEY()
                    : ("Key: " + RenderConfiguration.getKeyName(activePopMod.keybind) + " (click to change)");
            g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
            g.setColor(waitingForKey ? new Color(150, 170, 255) : new Color(230, 236, 250));
            int ktw = g.getFontMetrics().stringWidth(keyText);
            g.drawString(keyText, keyBoxX + (keyBoxW - ktw) / 2f, keyBoxY + 20.5f);

            float modeY = popY + 80f;
            float modeW = (keyBoxW - 10f) / 2f;
            float modeH = 28f;

            boolean isHold = activePopMod.bindMode == RenderConfiguration.BindMode.HOLD;
            g.setColor(isHold ? new Color(122, 142, 255) : new Color(24, 27, 36));
            g.fill(new RoundRectangle2D.Float(keyBoxX, modeY, modeW, modeH, 8f, 8f));
            g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
            g.setColor(isHold ? Color.WHITE : new Color(160, 170, 192));
            String holdStr = StrVault.HOLD_LBL();
            int hw = g.getFontMetrics().stringWidth(holdStr);
            g.drawString(holdStr, keyBoxX + (modeW - hw) / 2f, modeY + 18.5f);

            float toggleBtnX = keyBoxX + modeW + 10f;
            boolean isToggle = activePopMod.bindMode == RenderConfiguration.BindMode.TOGGLE;
            g.setColor(isToggle ? new Color(122, 142, 255) : new Color(24, 27, 36));
            g.fill(new RoundRectangle2D.Float(toggleBtnX, modeY, modeW, modeH, 8f, 8f));
            g.setColor(isToggle ? Color.WHITE : new Color(160, 170, 192));
            String togStr = StrVault.TOGGLE_LBL();
            int tgw = g.getFontMetrics().stringWidth(togStr);
            g.drawString(togStr, toggleBtnX + (modeW - tgw) / 2f, modeY + 18.5f);

            g.setComposite(oldComp);
            g.setTransform(oldTx);
        }

        g.setClip(null);
        g.setColor(new Color(95, 108, 138, 175));
        g.setStroke(new BasicStroke(1.5f));
        g.draw(new RoundRectangle2D.Float(0.75f, 0.75f, PANEL_W - 1.5f, PANEL_H - 1.5f, CORNER_RADIUS, CORNER_RADIUS));
    }

    private void drawCamouflageCenter(Graphics2D g, int mx, int my, int rightColX) {
        g.setFont(GlyphAtlasBuffer.FONT_SMALL);
        g.setColor(new Color(140, 148, 168));
        String totalStr = "5";
        int tw = g.getFontMetrics().stringWidth(totalStr);
        g.drawString(totalStr, SIDEBAR_W + CENTER_W - 22f - tw, 27.5f);

        String[] labels = new String[]{"Description", "ID", "Name"};
        String[] values = new String[]{camoDescInput, camoIdInput, camoNameInput};

        float startX = SIDEBAR_W + 12f;
        float contentW = CENTER_W - 28f;
        float startY = 46f;
        float blockH = 49f;

        for (int i = 0; i < 3; i++) {
            float ry = startY + i * blockH;

            g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
            g.setColor(new Color(225, 232, 248));
            g.drawString(labels[i], startX + 2f, ry + 12f);

            float boxY = ry + 17f;
            float saveBtnW = 54f;
            float boxW = contentW - saveBtnW - 6f;
            float boxH = 25f;
            boolean focused = (focusedCamoField == i);
            boolean hoverBox = mx >= startX && mx <= startX + boxW && my >= boxY && my <= boxY + boxH;

            g.setColor(focused ? new Color(20, 23, 30) : new Color(26, 30, 39));
            g.fill(new RoundRectangle2D.Float(startX, boxY, boxW, boxH, 7f, 7f));

            g.setColor(focused ? new Color(122, 142, 255, 220) : (hoverBox ? new Color(95, 106, 134, 180) : new Color(65, 72, 90, 140)));
            g.setStroke(new BasicStroke(focused ? 1.3f : 1.0f));
            g.draw(new RoundRectangle2D.Float(startX, boxY, boxW, boxH, 7f, 7f));

            Shape prevClip = g.getClip();
            g.clipRect((int) (startX + 6), (int) boxY, (int) (boxW - 12), (int) boxH);
            g.setFont(GlyphAtlasBuffer.FONT_SEARCH);
            String val = values[i];
            if (val.isEmpty() && !focused) {
                g.setColor(new Color(120, 130, 152));
                g.drawString(StrVault.WRITE_TEXT(), startX + 8f, boxY + 17f);
            } else {
                g.setColor(new Color(240, 244, 255));
                String cursor = (focused && (System.currentTimeMillis() / 500) % 2 == 0) ? "|" : "";
                String display = val + cursor;
                int dWidth = g.getFontMetrics().stringWidth(display);
                float textX = startX + 8f;
                if (dWidth > boxW - 16f) {
                    textX = startX + boxW - 8f - dWidth;
                }
                g.drawString(display, textX, boxY + 17f);
            }
            g.setClip(prevClip);

            float btnX = startX + boxW + 6f;
            boolean hoverSave = mx >= btnX && mx <= btnX + saveBtnW && my >= boxY && my <= boxY + boxH;
            g.setColor(hoverSave ? new Color(135, 154, 255) : new Color(112, 132, 245));
            g.fill(new RoundRectangle2D.Float(btnX, boxY, saveBtnW, boxH, 7f, 7f));

            g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
            g.setColor(Color.WHITE);
            String saveStr = StrVault.SAVE_BTN();
            int sw = g.getFontMetrics().stringWidth(saveStr);
            g.drawString(saveStr, btnX + (saveBtnW - sw) / 2f, boxY + 17f);
        }

        // Row 4: Config Manager (Save Config... | Load Config...)
        float cfgY = startY + 3 * blockH + 4f;
        g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
        g.setColor(new Color(225, 232, 248));
        g.drawString(StrVault.CFG_TITLE(), startX + 2f, cfgY + 12f);

        float cfgBtnY = cfgY + 18f;
        float cfgBtnH = 26f;
        float cfgBtnW = (contentW - 8f) / 2f;

        boolean hoverSaveCfg = mx >= startX && mx <= startX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH;
        g.setColor(hoverSaveCfg ? new Color(135, 154, 255) : new Color(112, 132, 245));
        g.fill(new RoundRectangle2D.Float(startX, cfgBtnY, cfgBtnW, cfgBtnH, 7f, 7f));
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(Color.WHITE);
        String saveCfgStr = StrVault.SAVE_CFG_BTN();
        int scw = g.getFontMetrics().stringWidth(saveCfgStr);
        g.drawString(saveCfgStr, startX + (cfgBtnW - scw) / 2f, cfgBtnY + 17f);

        float loadBtnX = startX + cfgBtnW + 8f;
        boolean hoverLoadCfg = mx >= loadBtnX && mx <= loadBtnX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH;
        g.setColor(hoverLoadCfg ? new Color(58, 66, 86) : new Color(36, 41, 54));
        g.fill(new RoundRectangle2D.Float(loadBtnX, cfgBtnY, cfgBtnW, cfgBtnH, 7f, 7f));
        g.setColor(new Color(112, 132, 245, 160));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(loadBtnX, cfgBtnY, cfgBtnW, cfgBtnH, 7f, 7f));
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(225, 232, 248));
        String loadCfgStr = StrVault.LOAD_CFG_BTN();
        int lcw = g.getFontMetrics().stringWidth(loadCfgStr);
        g.drawString(loadCfgStr, loadBtnX + (cfgBtnW - lcw) / 2f, cfgBtnY + 17f);

        // Row 5: Panic -> Enable
        float panicY = cfgY + 52f;
        g.setColor(new Color(28, 32, 42, 220));
        g.fill(new RoundRectangle2D.Float(startX, panicY, contentW, 38f, 8f, 8f));
        g.setColor(new Color(235, 85, 105, 110));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(startX, panicY, contentW, 38f, 8f, 8f));

        g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
        g.setColor(new Color(245, 248, 255));
        g.drawString(StrVault.PANIC_LBL(), startX + 12f, panicY + 23.5f);

        float enableBtnW = 78f;
        float enableBtnH = 26f;
        float enableBtnX = startX + contentW - enableBtnW - 8f;
        float enableBtnY = panicY + 6f;
        boolean hoverPanic = mx >= enableBtnX && mx <= enableBtnX + enableBtnW && my >= enableBtnY && my <= enableBtnY + enableBtnH;

        g.setColor(hoverPanic ? new Color(245, 82, 102) : new Color(215, 65, 85));
        g.fill(new RoundRectangle2D.Float(enableBtnX, enableBtnY, enableBtnW, enableBtnH, 7f, 7f));

        g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
        g.setColor(Color.WHITE);
        String enStr = StrVault.ENABLE_BTN();
        int ew = g.getFontMetrics().stringWidth(enStr);
        g.drawString(enStr, enableBtnX + (enableBtnW - ew) / 2f, enableBtnY + 17.5f);

        if (!camoStatusText.isEmpty()) {
            long elapsed = System.currentTimeMillis() - camoStatusTimestamp;
            if (elapsed < 6000L) {
                float bannerY = panicY + 44f;
                Color bgCol = camoStatusError ? new Color(235, 70, 90, 38) : new Color(80, 215, 145, 38);
                Color borderCol = camoStatusError ? new Color(245, 85, 105, 180) : new Color(90, 225, 155, 180);
                Color txtCol = camoStatusError ? new Color(255, 115, 130) : new Color(115, 240, 175);

                g.setColor(bgCol);
                g.fill(new RoundRectangle2D.Float(startX, bannerY, contentW, 26f, 7f, 7f));
                g.setColor(borderCol);
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(startX, bannerY, contentW, 26f, 7f, 7f));

                g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
                g.setColor(txtCol);
                int stw = g.getFontMetrics().stringWidth(camoStatusText);
                g.drawString(camoStatusText, startX + (contentW - stw) / 2f, bannerY + 17f);
            }
        }
    }

    private void drawCamouflageRight(Graphics2D g, int rightColX) {
        float rx = rightColX + 12f;
        float rw = RIGHT_W - 24f;

        g.setFont(GlyphAtlasBuffer.FONT_MODULE);
        g.setColor(new Color(150, 158, 178));
        g.drawString("~", rx, 24f);

        g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
        g.setColor(new Color(230, 236, 250));
        g.drawString("fabric.mod.json", rx, 46f);

        g.setFont(GlyphAtlasBuffer.FONT_SMALL);
        g.setColor(new Color(150, 160, 184));
        g.drawString("Current ID:", rx, 70f);
        g.setColor(new Color(130, 148, 255));
        g.drawString(RenderConfiguration.camoId, rx, 85f);

        g.setColor(new Color(150, 160, 184));
        g.drawString("Current Name:", rx, 110f);
        g.setColor(new Color(230, 236, 250));
        g.drawString(RenderConfiguration.camoName, rx, 125f);

        g.setColor(new Color(150, 160, 184));
        g.drawString("Current Description:", rx, 150f);
        List<String> descLines = GlyphAtlasBuffer.wrapText(g, RenderConfiguration.camoDescription, GlyphAtlasBuffer.FONT_SMALL, rw);
        g.setColor(new Color(200, 208, 226));
        float dy = 165f;
        for (int i = 0; i < Math.min(4, descLines.size()); i++) {
            g.drawString(descLines.get(i), rx, dy);
            dy += 14f;
        }

        float descDividerY = PANEL_H - 86f;
        g.setColor(new Color(75, 82, 100, 110));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new Line2D.Float(rightColX + 10f, descDividerY, PANEL_W - 10f, descDividerY));

        GlyphAtlasBuffer.drawSpacedText(
                g,
                StrVault.CAT_CAMO().toUpperCase(),
                rx,
                descDividerY + 18f,
                1.2f,
                GlyphAtlasBuffer.FONT_DESC_TITLE,
                new Color(155, 165, 188)
        );

        String info = StrVault.DESC_CAMO();
        List<String> wrapped = GlyphAtlasBuffer.wrapText(g, info, GlyphAtlasBuffer.FONT_DESC_BODY, rw);
        g.setFont(GlyphAtlasBuffer.FONT_DESC_BODY);
        g.setColor(new Color(195, 204, 222));
        float lineY = descDividerY + 35f;
        for (String line : wrapped) {
            g.drawString(line, rx, lineY);
            lineY += 14.5f;
        }
    }

    private void drawModuleRightColumn(Graphics2D g, int mx, int my, int rightColX) {
        g.setFont(GlyphAtlasBuffer.FONT_MODULE);
        g.setColor(new Color(150, 158, 178));
        g.drawString("~", rightColX + 12f, 24f);

        if (selectedModule != null) {
            float rx = rightColX + 12f;
            float rw = RIGHT_W - 24f;
            float tAnim = selectedModule.toggleAnim;

            float toggleRowY = 38f;
            g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
            g.setColor(GlyphAtlasBuffer.lerpColor(new Color(180, 188, 208), new Color(242, 246, 255), tAnim));
            g.drawString(StrVault.ENABLED_LBL(), rx, toggleRowY + 15f);

            float swW = 34f;
            float swH = 17f;
            float swX = rx + rw - swW;
            float swY = toggleRowY + 1.5f;

            if (tAnim > 0.02f) {
                g.setColor(new Color(122, 142, 255, Math.round(55 * tAnim)));
                g.fill(new RoundRectangle2D.Float(swX - 2f, swY - 2f, swW + 4f, swH + 4f, swH + 4f, swH + 4f));
            }

            Color trackColor = GlyphAtlasBuffer.lerpColor(new Color(52, 58, 74), new Color(122, 142, 255), tAnim);
            g.setColor(trackColor);
            g.fill(new RoundRectangle2D.Float(swX, swY, swW, swH, swH, swH));

            float knobDiameter = swH - 4f;
            float knobX = swX + 2f + (swW - swH) * GlyphAtlasBuffer.easeOutCubic(tAnim);
            g.setColor(Color.WHITE);
            g.fill(new Ellipse2D.Float(knobX, swY + 2f, knobDiameter, knobDiameter));

            float nextSettingY = 74f;
            if (selectedModule == RenderConfiguration.FT_ANCIENT) {
                g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
                g.setColor(new Color(195, 204, 224));
                g.drawString(StrVault.RADIUS_LBL(), rx, nextSettingY);

                String valStr = RenderConfiguration.scanRange + " m";
                int vw = g.getFontMetrics().stringWidth(valStr);
                g.setColor(new Color(122, 142, 255));
                g.drawString(valStr, rx + rw - vw, nextSettingY);

                float sliderY = nextSettingY + 10f;
                float sliderH = 6f;
                g.setColor(new Color(25, 28, 36));
                g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

                float pct = Math.max(0f, Math.min(1f, animatedRadiusPct));
                float fillW = rw * pct;

                g.setColor(new Color(122, 142, 255));
                g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));

                float thumbR = draggingRadiusSlider ? 13f : 11f;
                if (draggingRadiusSlider) {
                    g.setColor(new Color(122, 142, 255, 80));
                    g.fill(new Ellipse2D.Float(rx + fillW - 9f, sliderY + sliderH / 2f - 9f, 18f, 18f));
                }
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

                nextSettingY += 36f;
            } else if (selectedModule == RenderConfiguration.TRIGGER) {
                g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
                g.setColor(new Color(195, 204, 224));
                g.drawString(StrVault.MODE_LBL(), rx, nextSettingY);

                float modeBtnY = nextSettingY + 6f;
                float modeBtnH = 22f;
                float gap = 4f;
                RenderConfiguration.TriggerMode[] modes = RenderConfiguration.TriggerMode.values();
                float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;

                for (int i = 0; i < modes.length; i++) {
                    RenderConfiguration.TriggerMode tm = modes[i];
                    float bx = rx + i * (modeBtnW + gap);
                    boolean active = (RenderConfiguration.triggerMode == tm);
                    boolean hov = bindPopupModule == null && mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH;

                    g.setColor(active ? new Color(122, 142, 255) : (hov ? new Color(46, 52, 68) : new Color(28, 32, 42)));
                    g.fill(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 6f, 6f));
                    if (!active) {
                        g.setColor(new Color(75, 84, 108, 130));
                        g.setStroke(new BasicStroke(1.0f));
                        g.draw(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 6f, 6f));
                    }

                    g.setFont(active ? GlyphAtlasBuffer.FONT_SMALL_BOLD : GlyphAtlasBuffer.FONT_SMALL);
                    g.setColor(active ? Color.WHITE : new Color(185, 195, 218));
                    String mName = tm.getDisplayName();
                    int mw = g.getFontMetrics().stringWidth(mName);
                    g.drawString(mName, bx + (modeBtnW - mw) / 2f, modeBtnY + 15f);
                }

                nextSettingY += 42f;

                g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
                g.setColor(new Color(195, 204, 224));
                g.drawString(StrVault.DIST_LBL(), rx, nextSettingY);

                String distStr = String.format(java.util.Locale.ROOT, "%.1f m", RenderConfiguration.triggerRange);
                int dw = g.getFontMetrics().stringWidth(distStr);
                g.setColor(new Color(122, 142, 255));
                g.drawString(distStr, rx + rw - dw, nextSettingY);

                float sliderY = nextSettingY + 10f;
                float sliderH = 6f;
                g.setColor(new Color(25, 28, 36));
                g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

                float pct = Math.max(0f, Math.min(1f, animatedTriggerDistPct));
                float fillW = rw * pct;

                g.setColor(new Color(122, 142, 255));
                g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));

                float thumbR = draggingTriggerDistSlider ? 13f : 11f;
                if (draggingTriggerDistSlider) {
                    g.setColor(new Color(122, 142, 255, 80));
                    g.fill(new Ellipse2D.Float(rx + fillW - 9f, sliderY + sliderH / 2f - 9f, 18f, 18f));
                }
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

                nextSettingY += 36f;
            }

            g.setFont(GlyphAtlasBuffer.FONT_SMALL);
            g.setColor(new Color(165, 174, 196));
            String bindInfo = "Bind: " + RenderConfiguration.getKeyName(selectedModule.keybind) + " (" + selectedModule.bindMode.getDisplayName() + ")";
            g.drawString(bindInfo, rx, nextSettingY + 4f);

            float bindBtnY = nextSettingY + 12f;
            float bindBtnH = 22f;
            boolean hoverBindBtn = bindPopupModule == null && mx >= rx && mx <= rx + rw && my >= bindBtnY && my <= bindBtnY + bindBtnH;
            g.setColor(hoverBindBtn ? new Color(55, 62, 80) : new Color(32, 36, 46));
            g.fill(new RoundRectangle2D.Float(rx, bindBtnY, rw, bindBtnH, 6f, 6f));
            g.setColor(new Color(85, 95, 120, 140));
            g.setStroke(new BasicStroke(1.0f));
            g.draw(new RoundRectangle2D.Float(rx, bindBtnY, rw, bindBtnH, 6f, 6f));

            g.setFont(GlyphAtlasBuffer.FONT_SMALL);
            g.setColor(new Color(200, 210, 232));
            String btnLabel = StrVault.BIND_BTN();
            int blw = g.getFontMetrics().stringWidth(btnLabel);
            g.drawString(btnLabel, rx + (rw - blw) / 2f, bindBtnY + 15f);

            float descDividerY = PANEL_H - 86f;
            g.setColor(new Color(75, 82, 100, 110));
            g.setStroke(new BasicStroke(1.0f));
            g.draw(new Line2D.Float(rightColX + 10f, descDividerY, PANEL_W - 10f, descDividerY));

            GlyphAtlasBuffer.drawSpacedText(
                    g,
                    selectedModule.getName().toUpperCase(),
                    rx,
                    descDividerY + 18f,
                    1.2f,
                    GlyphAtlasBuffer.FONT_DESC_TITLE,
                    new Color(155, 165, 188)
            );

            List<String> wrapped = GlyphAtlasBuffer.wrapText(g, selectedModule.getDescription(), GlyphAtlasBuffer.FONT_DESC_BODY, rw);
            g.setFont(GlyphAtlasBuffer.FONT_DESC_BODY);
            g.setColor(new Color(195, 204, 222));
            float lineY = descDividerY + 35f;
            for (String line : wrapped) {
                g.drawString(line, rx, lineY);
                lineY += 14.5f;
            }
        }
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        int panelX = (this.width - PANEL_W) / 2;
        int panelY = (this.height - PANEL_H) / 2;
        double mx = click.x() - panelX;
        double my = click.y() - panelY;
        int button = click.button();

        if (bindPopupModule != null) {
            float popW = 240f;
            float popH = 128f;
            float popX = (PANEL_W - popW) / 2f;
            float popY = (PANEL_H - popH) / 2f;

            float keyBoxX = popX + 20f;
            float keyBoxY = popY + 36f;
            float keyBoxW = popW - 40f;
            float keyBoxH = 32f;

            float modeY = popY + 80f;
            float modeW = (keyBoxW - 10f) / 2f;
            float modeH = 28f;
            float toggleBtnX = keyBoxX + modeW + 10f;

            if (mx >= keyBoxX && mx <= keyBoxX + keyBoxW && my >= keyBoxY && my <= keyBoxY + keyBoxH) {
                waitingForKey = true;
                return true;
            }
            if (mx >= keyBoxX && mx <= keyBoxX + modeW && my >= modeY && my <= modeY + modeH) {
                bindPopupModule.bindMode = RenderConfiguration.BindMode.HOLD;
                RenderConfiguration.save();
                return true;
            }
            if (mx >= toggleBtnX && mx <= toggleBtnX + modeW && my >= modeY && my <= modeY + modeH) {
                bindPopupModule.bindMode = RenderConfiguration.BindMode.TOGGLE;
                RenderConfiguration.save();
                return true;
            }
            if (mx < popX || mx > popX + popW || my < popY || my > popY + popH) {
                bindPopupModule = null;
                waitingForKey = false;
                return true;
            }
            return true;
        }

        float searchX = SIDEBAR_W + 12f;
        float searchY = 10f;
        float searchW = CENTER_W - 24f;
        float searchH = 26f;
        if (mx >= searchX && mx <= searchX + searchW && my >= searchY && my <= searchY + searchH) {
            searchFocused = true;
            focusedCamoField = -1;
            if (button == 1) {
                searchText = "";
            }
            return true;
        } else {
            searchFocused = false;
        }

        RenderConfiguration.Category[] categories = RenderConfiguration.Category.values();
        float catStartY = 50f;
        float catRowH = 30f;
        for (int i = 0; i < categories.length; i++) {
            float cy = catStartY + i * catRowH;
            if (mx >= 4 && mx < SIDEBAR_W - 4 && my >= cy && my < cy + catRowH) {
                selectedCategory = categories[i];
                searchText = "";
                focusedCamoField = -1;
                if (selectedCategory != RenderConfiguration.Category.CAMOUFLAGE) {
                    List<RenderConfiguration.Entry> catMods = RenderConfiguration.getEntriesByCategory(selectedCategory, "");
                    selectedModule = catMods.isEmpty() ? null : catMods.get(0);
                }
                return true;
            }
        }

        if (selectedCategory == RenderConfiguration.Category.CAMOUFLAGE && searchText.isEmpty()) {
            float startX = SIDEBAR_W + 12f;
            float contentW = CENTER_W - 28f;
            float startY = 46f;
            float blockH = 49f;
            float saveBtnW = 54f;
            float boxW = contentW - saveBtnW - 6f;
            float boxH = 25f;

            focusedCamoField = -1;
            for (int i = 0; i < 3; i++) {
                float ry = startY + i * blockH;
                float boxY = ry + 17f;
                if (mx >= startX && mx <= startX + boxW && my >= boxY && my <= boxY + boxH) {
                    focusedCamoField = i;
                    if (button == 1) {
                        if (i == 0) camoDescInput = "";
                        else if (i == 1) camoIdInput = "";
                        else camoNameInput = "";
                    }
                    return true;
                }
                float btnX = startX + boxW + 6f;
                if (mx >= btnX && mx <= btnX + saveBtnW && my >= boxY && my <= boxY + boxH) {
                    handleCamoSave(i);
                    return true;
                }
            }

            // Config Manager buttons
            float cfgY = startY + 3 * blockH + 4f;
            float cfgBtnY = cfgY + 18f;
            float cfgBtnH = 26f;
            float cfgBtnW = (contentW - 8f) / 2f;
            float loadBtnX = startX + cfgBtnW + 8f;

            if (mx >= startX && mx <= startX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH) {
                RenderConfiguration.saveConfigWithDialog(() -> {
                    camoStatusError = false;
                    camoStatusText = StrVault.CFG_SAVED();
                    camoStatusTimestamp = System.currentTimeMillis();
                });
                return true;
            }
            if (mx >= loadBtnX && mx <= loadBtnX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH) {
                RenderConfiguration.loadConfigWithDialog(() -> {
                    camoDescInput = RenderConfiguration.camoDescription != null ? RenderConfiguration.camoDescription : "";
                    camoIdInput = RenderConfiguration.camoId != null ? RenderConfiguration.camoId : "";
                    camoNameInput = RenderConfiguration.camoName != null ? RenderConfiguration.camoName : "";
                    camoStatusError = false;
                    camoStatusText = StrVault.CFG_LOADED();
                    camoStatusTimestamp = System.currentTimeMillis();
                });
                return true;
            }

            float panicY = cfgY + 52f;
            float enableBtnW = 78f;
            float enableBtnH = 26f;
            float enableBtnX = startX + contentW - enableBtnW - 8f;
            float enableBtnY = panicY + 6f;
            if (mx >= enableBtnX && mx <= enableBtnX + enableBtnW && my >= enableBtnY && my <= enableBtnY + enableBtnH) {
                SodiumCompatInitializer.enablePanic();
                return true;
            }
            return true;
        }

        int rightColX = SIDEBAR_W + CENTER_W;
        List<RenderConfiguration.Entry> modules = RenderConfiguration.getEntriesByCategory(selectedCategory, searchText);
        float modStartY = 48f;
        float modRowH = 26f;
        for (int i = 0; i < modules.size(); i++) {
            RenderConfiguration.Entry m = modules.get(i);
            float myRow = modStartY + i * modRowH;
            if (mx >= SIDEBAR_W + 6 && mx < rightColX - 10 && my >= myRow && my < myRow + modRowH) {
                if (button == 0 && mx >= SIDEBAR_W + 10 && mx <= SIDEBAR_W + 26) {
                    m.favorite = !m.favorite;
                    RenderConfiguration.save();
                    return true;
                }
                if (button == 0) {
                    m.toggle();
                    selectedModule = m;
                } else if (button == 1) {
                    selectedModule = m;
                } else if (button == 2) {
                    selectedModule = m;
                    bindPopupModule = m;
                    waitingForKey = true;
                }
                return true;
            }
        }

        if (selectedModule != null) {
            float rx = rightColX + 12f;
            float rw = RIGHT_W - 24f;

            float toggleRowY = 38f;
            if (mx >= rx && mx <= rx + rw && my >= toggleRowY && my <= toggleRowY + 22f) {
                selectedModule.toggle();
                return true;
            }

            float nextSettingY = 74f;
            if (selectedModule == RenderConfiguration.FT_ANCIENT) {
                float sliderY = nextSettingY + 10f;
                if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= sliderY - 8 && my <= sliderY + 16) {
                    draggingRadiusSlider = true;
                    updateRadiusFromMouse(mx, rx, rw);
                    return true;
                }
                nextSettingY += 36f;
            } else if (selectedModule == RenderConfiguration.TRIGGER) {
                float modeBtnY = nextSettingY + 6f;
                float modeBtnH = 22f;
                float gap = 4f;
                RenderConfiguration.TriggerMode[] modes = RenderConfiguration.TriggerMode.values();
                float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;
                for (int i = 0; i < modes.length; i++) {
                    float bx = rx + i * (modeBtnW + gap);
                    if (mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH) {
                        RenderConfiguration.triggerMode = modes[i];
                        RenderConfiguration.save();
                        return true;
                    }
                }
                nextSettingY += 42f;

                float sliderY = nextSettingY + 10f;
                if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= sliderY - 8 && my <= sliderY + 16) {
                    draggingTriggerDistSlider = true;
                    updateTriggerDistFromMouse(mx, rx, rw);
                    return true;
                }
                nextSettingY += 36f;
            }

            float bindBtnY = nextSettingY + 12f;
            float bindBtnH = 22f;
            if (mx >= rx && mx <= rx + rw && my >= bindBtnY && my <= bindBtnY + bindBtnH) {
                bindPopupModule = selectedModule;
                waitingForKey = true;
                return true;
            }
        }

        return super.mouseClicked(click, doubled);
    }

    private void handleCamoSave(int fieldIndex) {
        camoStatusTimestamp = System.currentTimeMillis();
        if (fieldIndex == 0) {
            String val = camoDescInput.trim();
            if (!RenderConfiguration.isValidDescription(val)) {
                camoStatusError = true;
                camoStatusText = StrVault.ERR_INVALID();
                return;
            }
            RenderConfiguration.camoDescription = val;
            RenderConfiguration.save();
            camoStatusError = false;
            camoStatusText = StrVault.SAVED_OK();
        } else if (fieldIndex == 1) {
            String val = camoIdInput.trim();
            if (!RenderConfiguration.isValidId(val)) {
                camoStatusError = true;
                camoStatusText = StrVault.ERR_INVALID_ID();
                return;
            }
            RenderConfiguration.camoId = val;
            RenderConfiguration.save();
            camoStatusError = false;
            camoStatusText = StrVault.SAVED_OK();
        } else if (fieldIndex == 2) {
            String val = camoNameInput.trim();
            if (!RenderConfiguration.isValidName(val)) {
                camoStatusError = true;
                camoStatusText = StrVault.ERR_INVALID();
                return;
            }
            RenderConfiguration.camoName = val;
            RenderConfiguration.save();
            camoStatusError = false;
            camoStatusText = StrVault.SAVED_OK();
        }
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (draggingRadiusSlider && selectedModule == RenderConfiguration.FT_ANCIENT) {
            int panelX = (this.width - PANEL_W) / 2;
            double mx = click.x() - panelX;
            float rightColX = SIDEBAR_W + CENTER_W;
            float rx = rightColX + 12f;
            float rw = RIGHT_W - 24f;
            updateRadiusFromMouse(mx, rx, rw);
            return true;
        }
        if (draggingTriggerDistSlider && selectedModule == RenderConfiguration.TRIGGER) {
            int panelX = (this.width - PANEL_W) / 2;
            double mx = click.x() - panelX;
            float rightColX = SIDEBAR_W + CENTER_W;
            float rx = rightColX + 12f;
            float rw = RIGHT_W - 24f;
            updateTriggerDistFromMouse(mx, rx, rw);
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (draggingRadiusSlider) {
            draggingRadiusSlider = false;
            RenderConfiguration.save();
            SodiumCompatInitializer.requestImmediateRescan();
            return true;
        }
        if (draggingTriggerDistSlider) {
            draggingTriggerDistSlider = false;
            RenderConfiguration.save();
            return true;
        }
        return super.mouseReleased(click);
    }

    private void updateRadiusFromMouse(double mx, float rx, float rw) {
        double pct = (mx - rx) / rw;
        pct = Math.max(0.0, Math.min(1.0, pct));
        int newRadius = (int) Math.round(16 + pct * (150 - 16));
        if (newRadius != RenderConfiguration.scanRange) {
            RenderConfiguration.scanRange = newRadius;
            SodiumCompatInitializer.requestImmediateRescan();
        }
    }

    private void updateTriggerDistFromMouse(double mx, float rx, float rw) {
        double pct = (mx - rx) / rw;
        pct = Math.max(0.0, Math.min(1.0, pct));
        float raw = (float) (2.5 + pct * (3.5 - 2.5));
        float rounded = Math.round(raw * 10.0f) / 10.0f;
        RenderConfiguration.triggerRange = Math.max(2.5f, Math.min(3.5f, rounded));
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        int mods = input.modifiers();

        if (bindPopupModule != null) {
            if (waitingForKey) {
                if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) {
                    bindPopupModule.keybind = -1;
                } else if (key != GLFW.GLFW_KEY_O) {
                    bindPopupModule.keybind = key;
                }
                waitingForKey = false;
                RenderConfiguration.save();
                return true;
            } else if (key == GLFW.GLFW_KEY_ESCAPE) {
                bindPopupModule = null;
                return true;
            }
        }

        if (focusedCamoField >= 0) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                focusedCamoField = -1;
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER) {
                handleCamoSave(focusedCamoField);
                focusedCamoField = -1;
                return true;
            }
            if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (focusedCamoField == 0 && !camoDescInput.isEmpty()) {
                    camoDescInput = camoDescInput.substring(0, camoDescInput.length() - 1);
                } else if (focusedCamoField == 1 && !camoIdInput.isEmpty()) {
                    camoIdInput = camoIdInput.substring(0, camoIdInput.length() - 1);
                } else if (focusedCamoField == 2 && !camoNameInput.isEmpty()) {
                    camoNameInput = camoNameInput.substring(0, camoNameInput.length() - 1);
                }
                return true;
            }
            if (key == GLFW.GLFW_KEY_V && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
                String clip = MinecraftClient.getInstance().keyboard.getClipboard();
                if (clip != null && !clip.isEmpty()) {
                    clip = clip.replace("\r", "").replace("\n", " ");
                    appendToFocusedCamoField(clip);
                }
                return true;
            }
            return true;
        }

        if (searchFocused) {
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER) {
                searchFocused = false;
                return true;
            }
            if (key == GLFW.GLFW_KEY_BACKSPACE && !searchText.isEmpty()) {
                searchText = searchText.substring(0, searchText.length() - 1);
                return true;
            }
            return true;
        }

        if (key == GLFW.GLFW_KEY_O || key == GLFW.GLFW_KEY_ESCAPE) {
            this.closing = true;
            return true;
        }

        return super.keyPressed(input);
    }

    private void appendToFocusedCamoField(String str) {
        if (focusedCamoField == 0 && camoDescInput.length() + str.length() <= 180) {
            camoDescInput += str;
        } else if (focusedCamoField == 1 && camoIdInput.length() + str.length() <= 64) {
            camoIdInput += str;
        } else if (focusedCamoField == 2 && camoNameInput.length() + str.length() <= 64) {
            camoNameInput += str;
        }
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (bindPopupModule != null) return true;
        if (focusedCamoField >= 0) {
            if (input.isValidChar()) {
                appendToFocusedCamoField(input.asString());
                return true;
            }
        }
        if (searchFocused) {
            if (input.isValidChar()) {
                searchText += input.asString();
                return true;
            }
        }
        return super.charTyped(input);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
