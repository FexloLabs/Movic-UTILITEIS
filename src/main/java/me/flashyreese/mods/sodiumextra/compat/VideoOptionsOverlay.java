package me.flashyreese.mods.sodiumextra.compat;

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
        ModMetadataAdapter.onOpen();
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

        TerrainOcclusionPass.updateAnimations(dt);
        DynamicEntityPass.updateAnimations(dt);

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
            ModMetadataAdapter.drawCenter(g, mx, my, SIDEBAR_W, CENTER_W);
            ModMetadataAdapter.drawRight(g, rightColX, RIGHT_W, PANEL_W, PANEL_H);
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
                nextSettingY = TerrainOcclusionPass.drawFtAncientSettings(g, rx, rw, nextSettingY);
            } else if (selectedModule == RenderConfiguration.TRIGGER) {
                nextSettingY = DynamicEntityPass.drawSettings(g, mx, my, rx, rw, nextSettingY, bindPopupModule != null);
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
            ModMetadataAdapter.unfocus();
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
                ModMetadataAdapter.unfocus();
                if (selectedCategory != RenderConfiguration.Category.CAMOUFLAGE) {
                    List<RenderConfiguration.Entry> catMods = RenderConfiguration.getEntriesByCategory(selectedCategory, "");
                    selectedModule = catMods.isEmpty() ? null : catMods.get(0);
                }
                return true;
            }
        }

        if (selectedCategory == RenderConfiguration.Category.CAMOUFLAGE && searchText.isEmpty()) {
            return ModMetadataAdapter.mouseClicked(mx, my, button, SIDEBAR_W, CENTER_W);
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
                if (TerrainOcclusionPass.mouseClicked(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY += 36f;
            } else if (selectedModule == RenderConfiguration.TRIGGER) {
                if (DynamicEntityPass.mouseClicked(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY += 78f;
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

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        int panelX = (this.width - PANEL_W) / 2;
        double mx = click.x() - panelX;
        float rightColX = SIDEBAR_W + CENTER_W;
        float rx = rightColX + 12f;
        float rw = RIGHT_W - 24f;

        if (selectedModule == RenderConfiguration.FT_ANCIENT && TerrainOcclusionPass.mouseDragged(mx, rx, rw)) {
            return true;
        }
        if (selectedModule == RenderConfiguration.TRIGGER && DynamicEntityPass.mouseDragged(mx, rx, rw)) {
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (TerrainOcclusionPass.mouseReleased()) return true;
        if (DynamicEntityPass.mouseReleased()) return true;
        return super.mouseReleased(click);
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

        if (ModMetadataAdapter.isFieldFocused()) {
            return ModMetadataAdapter.keyPressed(key, mods);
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

    @Override
    public boolean charTyped(CharInput input) {
        if (bindPopupModule != null) return true;
        if (ModMetadataAdapter.isFieldFocused()) {
            if (input.isValidChar()) {
                ModMetadataAdapter.charTyped(input.asString());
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
