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
    private static final int PANEL_W = 680;
    private static final int PANEL_H = 430;
    private static final int PAD = 24;
    private static final int CANVAS_W = PANEL_W + PAD * 2;
    private static final int CANVAS_H = PANEL_H + PAD * 2;

    private static final int SIDEBAR_W = 152;
    private static final int CENTER_W = 312;
    private static final int RIGHT_W = PANEL_W - SIDEBAR_W - CENTER_W;
    private static final float CORNER_RADIUS = 18f;

    private static GlyphAtlasBuffer canvas;

    private static RenderConfiguration.Category selectedCategory = RenderConfiguration.Category.COMBAT;
    private static RenderConfiguration.Entry selectedModule = RenderConfiguration.TRIGGER;
    private static float catIndicatorY = 50f;
    private static float categorySwitchAnim = 1f;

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
        float alpha = GlyphAtlasBuffer.easeOutCubic(openAnim);
        context.fill(0, 0, this.width, this.height, new Color(0, 0, 0, Math.round(145 * alpha)).getRGB());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);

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
                : (0.91f + 0.09f * GlyphAtlasBuffer.easeOutBack(openAnim));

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
        float targetCatY = 50f + catIdx * 32f;
        catIndicatorY = GlyphAtlasBuffer.approach(catIndicatorY, targetCatY, dt * 18f);

        categorySwitchAnim = GlyphAtlasBuffer.approach(categorySwitchAnim, 1f, dt * 14f);

        int rightColX = SIDEBAR_W + CENTER_W;
        List<RenderConfiguration.Entry> visibleMods = RenderConfiguration.getEntriesByCategory(selectedCategory, searchText);
        float modStartY = 48f;
        float modRowH = 28f;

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
        DynamicParticlePass.updateAnimations(dt);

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
        // Мягкая внешняя тень окна (стиль Nursultan / Celestial)
        g.setColor(new Color(0, 0, 0, 45));
        g.fill(new RoundRectangle2D.Float(-4f, -4f, PANEL_W + 8f, PANEL_H + 8f, CORNER_RADIUS + 4f, CORNER_RADIUS + 4f));
        g.setColor(new Color(0, 0, 0, 80));
        g.fill(new RoundRectangle2D.Float(-2f, -2f, PANEL_W + 4f, PANEL_H + 4f, CORNER_RADIUS + 2f, CORNER_RADIUS + 2f));

        Shape outerClip = new RoundRectangle2D.Float(0, 0, PANEL_W, PANEL_H, CORNER_RADIUS, CORNER_RADIUS);
        g.setClip(outerClip);

        // --- ЛЕВАЯ ПАНЕЛЬ (ВКЛАДКИ РАЗДЕЛОВ) ---
        Area leftArea = new Area(outerClip);
        leftArea.intersect(new Area(new Rectangle2D.Float(0, 0, SIDEBAR_W, PANEL_H)));
        g.setClip(leftArea);
        g.setColor(new Color(15, 16, 21, 245));
        g.fillRect(0, 0, SIDEBAR_W, PANEL_H);

        // --- ЦЕНТРАЛЬНАЯ И ПРАВАЯ ОБЛАСТЬ (СПИСОК ФУНКЦИЙ И НАСТРОЙКИ) ---
        Area mainArea = new Area(outerClip);
        mainArea.intersect(new Area(new Rectangle2D.Float(SIDEBAR_W, 0, PANEL_W - SIDEBAR_W, PANEL_H)));
        g.setClip(mainArea);
        g.setColor(new Color(11, 12, 16, 240));
        g.fillRect(SIDEBAR_W, 0, PANEL_W - SIDEBAR_W, PANEL_H);

        g.setClip(outerClip);

        // Разделительные тонкие линии между колонками
        g.setColor(new Color(255, 255, 255, 14));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new Line2D.Float(SIDEBAR_W, 0, SIDEBAR_W, PANEL_H));

        int rightColX = SIDEBAR_W + CENTER_W;
        g.draw(new Line2D.Float(rightColX, 0, rightColX, PANEL_H));

        // --- ЗАГОЛОВОК СЛЕВА СВЕРХУ: MovicDLC В ЭЛИТНОМ СТИЛЕ ---
        GlyphAtlasBuffer.drawEliteHeader(g, 16f, 26f);

        // --- ПЛАВНЫЙ ИНДИКАТОР ВЫБРАННОГО РАЗДЕЛА (СЕРЕБРИСТО-СЕРЫЙ АКЦЕНТ) ---
        if (searchText.isEmpty()) {
            // Мягкая серебряная подложка активной вкладки
            g.setColor(new Color(255, 255, 255, 14));
            g.fill(new RoundRectangle2D.Float(8f, catIndicatorY + 1f, SIDEBAR_W - 16f, 30f, 7f, 7f));

            // Светящаяся серебристая полоска-акцент слева
            g.setColor(new Color(225, 232, 248, 55));
            g.fill(new RoundRectangle2D.Float(9f, catIndicatorY + 4f, 5.5f, 24f, 3f, 3f));
            g.setColor(new Color(230, 236, 250));
            g.fill(new RoundRectangle2D.Float(9.5f, catIndicatorY + 6f, 3f, 20f, 2f, 2f));
        }

        RenderConfiguration.Category[] categories = RenderConfiguration.Category.values();
        float catStartY = 50f;
        float catRowH = 32f;

        for (int i = 0; i < categories.length; i++) {
            RenderConfiguration.Category cat = categories[i];
            float cy = catStartY + i * catRowH;
            boolean active = (selectedCategory == cat && searchText.isEmpty());
            boolean hovered = bindPopupModule == null && mx >= 4 && mx < SIDEBAR_W - 4 && my >= cy && my < cy + catRowH;

            if (!active && hovered) {
                g.setColor(new Color(255, 255, 255, 9));
                g.fill(new RoundRectangle2D.Float(8f, cy + 2f, SIDEBAR_W - 16f, catRowH - 4f, 6f, 6f));
            }

            Color iconColor = active ? new Color(245, 248, 255) : (hovered ? new Color(215, 222, 236) : new Color(135, 142, 156));
            Color textColor = active ? new Color(248, 250, 255) : (hovered ? new Color(220, 226, 238) : new Color(145, 152, 166));
            Color countColor = active ? new Color(205, 214, 230) : new Color(110, 116, 130);

            float iconX = 18f;
            float iconY = cy + 10f;
            switch (cat) {
                case COMBAT -> GlyphAtlasBuffer.drawCombatIcon(g, iconX, iconY, iconColor);
                case VISUALS -> GlyphAtlasBuffer.drawVisualsIcon(g, iconX, iconY, iconColor);
                case MISC -> GlyphAtlasBuffer.drawMiscIcon(g, iconX, iconY, iconColor);
                case AUTO_PVE -> GlyphAtlasBuffer.drawPveIcon(g, iconX, iconY, iconColor);
                case HUD -> GlyphAtlasBuffer.drawHudIcon(g, iconX, iconY, iconColor);
                case CAMOUFLAGE -> GlyphAtlasBuffer.drawCamouflageIcon(g, iconX, iconY, iconColor);
            }

            g.setFont(active ? GlyphAtlasBuffer.FONT_CATEGORY_ACTIVE : GlyphAtlasBuffer.FONT_CATEGORY);
            g.setColor(textColor);
            g.drawString(cat.getDisplayName(), 36f, cy + 20f);

            String countStr = String.valueOf(RenderConfiguration.getCategoryCount(cat));
            g.setFont(GlyphAtlasBuffer.FONT_SMALL);
            g.setColor(countColor);
            int cw = g.getFontMetrics().stringWidth(countStr);
            g.drawString(countStr, SIDEBAR_W - 16f - cw, cy + 20f);
        }

        // --- ЦЕНТРАЛЬНАЯ КОЛОНКА (ПОИСК И СПИСОК ФУНКЦИЙ) ---
        float searchX = SIDEBAR_W + 12f;
        float searchY = 12f;
        float searchW = CENTER_W - 24f;
        float searchH = 26f;

        g.setColor(new Color(18, 20, 26, 245));
        g.fill(new RoundRectangle2D.Float(searchX, searchY, searchW, searchH, 8f, 8f));
        g.setColor(searchFocused ? new Color(215, 222, 238, 170) : new Color(60, 65, 78, 110));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(searchX, searchY, searchW, searchH, 8f, 8f));

        GlyphAtlasBuffer.drawSearchIcon(g, searchX + 10f, searchY + 8.5f, new Color(145, 152, 168));

        g.setFont(GlyphAtlasBuffer.FONT_SEARCH);
        if (searchText.isEmpty() && !searchFocused) {
            g.setColor(new Color(120, 128, 142));
            g.drawString(StrVault.SEARCH_PH(), searchX + 26f, searchY + 17.5f);
        } else {
            g.setColor(new Color(245, 248, 255));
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
            g.setColor(new Color(130, 138, 152));
            int tw = g.getFontMetrics().stringWidth(totalStr);
            g.drawString(totalStr, searchX + searchW - 10f - tw, searchY + 17.5f);

            float modStartY = 48f;
            float modRowH = 28f;
            float cEase = GlyphAtlasBuffer.easeOutCubic(categorySwitchAnim);
            float listSlideOffset = (1f - cEase) * 6f;

            for (int i = 0; i < modules.size(); i++) {
                RenderConfiguration.Entry m = modules.get(i);
                float myRow = modStartY + i * modRowH + listSlideOffset;
                boolean isSelected = (selectedModule == m);
                float tAnim = m.toggleAnim;
                float hAnim = m.hoverAnim;

                // Плавная подсветка строки при наведении мыши и выборе
                int rowAlpha = Math.round(18 * hAnim + (isSelected ? 14 : 6));
                if (rowAlpha > 0) {
                    g.setColor(new Color(255, 255, 255, rowAlpha));
                    g.fill(new RoundRectangle2D.Float(SIDEBAR_W + 8f, myRow + 1f, CENTER_W - 16f, modRowH - 2f, 7f, 7f));
                }

                if (isSelected || hAnim > 0.05f) {
                    g.setColor(new Color(215, 222, 238, Math.round(35 * hAnim + (isSelected ? 45 : 0))));
                    g.setStroke(new BasicStroke(1.0f));
                    g.draw(new RoundRectangle2D.Float(SIDEBAR_W + 8f, myRow + 1f, CENTER_W - 16f, modRowH - 2f, 7f, 7f));
                }

                // Плавная серебристая полоска-индикатор слева при активации функции
                if (tAnim > 0.01f) {
                    float barH = 15f * GlyphAtlasBuffer.easeOutBack(tAnim);
                    float barY = myRow + (modRowH - barH) / 2f;
                    g.setColor(new Color(225, 232, 248, Math.round(230 * tAnim)));
                    g.fill(new RoundRectangle2D.Float(SIDEBAR_W + 9f, barY, 2.6f, barH, 2f, 2f));
                }

                // Иконка избранного (Heart)
                Color heartColor = GlyphAtlasBuffer.lerpColor(new Color(90, 96, 110), new Color(225, 232, 248), m.heartAnim);
                GlyphAtlasBuffer.drawHeartIcon(g, SIDEBAR_W + 16f, myRow + 9.5f, m.favorite, heartColor);

                // Плавный сдвиг текста строки при наведении (+3px)
                float textSlideX = SIDEBAR_W + 32f + 3.0f * hAnim;
                g.setFont(tAnim > 0.5f ? GlyphAtlasBuffer.FONT_MODULE_ACTIVE : GlyphAtlasBuffer.FONT_MODULE);
                Color baseColor = GlyphAtlasBuffer.lerpColor(new Color(155, 162, 178), new Color(210, 218, 234), hAnim);
                Color finalTextColor = GlyphAtlasBuffer.lerpColor(baseColor, new Color(248, 250, 255), tAnim);
                g.setColor(finalTextColor);
                g.drawString(m.getName(), textSlideX, myRow + 18.5f);

                // Переключатель и бинд справа строки
                float rightEdge = rightColX - 16f;

                // Плавный переключатель (Toggle Switch в стиле Nursultan)
                float swW = 30f;
                float swH = 15f;
                float swX = rightEdge - swW;
                float swY = myRow + (modRowH - swH) / 2f;

                // Свечение переключателя при включении
                if (tAnim > 0.05f) {
                    g.setColor(new Color(225, 232, 248, Math.round(55 * tAnim)));
                    g.fill(new RoundRectangle2D.Float(swX - 2f, swY - 2f, swW + 4f, swH + 4f, swH + 4f, swH + 4f));
                }

                // Дорожка переключателя (плавно меняет цвет с графитового на серебристо-серый)
                Color trackColor = GlyphAtlasBuffer.lerpColor(new Color(30, 32, 40), new Color(215, 222, 238), tAnim);
                g.setColor(trackColor);
                g.fill(new RoundRectangle2D.Float(swX, swY, swW, swH, swH, swH));

                if (tAnim <= 0.05f) {
                    g.setColor(new Color(60, 65, 78, 140));
                    g.setStroke(new BasicStroke(1.0f));
                    g.draw(new RoundRectangle2D.Float(swX, swY, swW, swH, swH, swH));
                }

                // Ползунок плавно двигается (easeOutCubic)
                float knobD = swH - 4f;
                float knobX = swX + 2f + (swW - swH) * GlyphAtlasBuffer.easeOutCubic(tAnim);
                Color knobColor = GlyphAtlasBuffer.lerpColor(new Color(130, 136, 150), Color.WHITE, tAnim);
                g.setColor(knobColor);
                g.fill(new Ellipse2D.Float(knobX, swY + 2f, knobD, knobD));

                rightEdge -= (swW + 8f);

                if (m.keybind >= 0) {
                    String keyBadge = "[" + RenderConfiguration.getKeyName(m.keybind) + "]";
                    g.setFont(GlyphAtlasBuffer.FONT_SMALL);
                    int kw = g.getFontMetrics().stringWidth(keyBadge);
                    g.setColor(new Color(135, 144, 160));
                    g.drawString(keyBadge, rightEdge - kw, myRow + 18f);
                }
            }

            drawModuleRightColumn(g, mx, my, rightColX);
        }

        // Нижняя строка подсказок
        float cmdDividerY = PANEL_H - 32f;
        g.setColor(new Color(255, 255, 255, 12));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new Line2D.Float(SIDEBAR_W + 10f, cmdDividerY, rightColX - 10f, cmdDividerY));

        g.setFont(GlyphAtlasBuffer.FONT_SMALL);
        g.setColor(new Color(125, 134, 150));
        g.drawString(StrVault.CMD_LINE(), SIDEBAR_W + 14f, PANEL_H - 12f);

        // --- МОДАЛЬНОЕ ОКНО БИНДА (KEYBIND POPUP) ---
        RenderConfiguration.Entry activePopMod = bindPopupModule != null ? bindPopupModule : lastPopupModule;
        if (activePopMod != null && popupAnim > 0.01f) {
            float pAlpha = GlyphAtlasBuffer.easeOutCubic(popupAnim);
            float pScale = 0.88f + 0.12f * GlyphAtlasBuffer.easeOutBack(popupAnim);

            g.setColor(new Color(8, 9, 12, Math.round(180 * pAlpha)));
            g.fillRect(0, 0, PANEL_W, PANEL_H);

            AffineTransform oldTx = g.getTransform();
            Composite oldComp = g.getComposite();
            g.translate(PANEL_W / 2.0, PANEL_H / 2.0);
            g.scale(pScale, pScale);
            g.translate(-PANEL_W / 2.0, -PANEL_H / 2.0);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, pAlpha))));

            float popW = 244f;
            float popH = 132f;
            float popX = (PANEL_W - popW) / 2f;
            float popY = (PANEL_H - popH) / 2f;

            g.setColor(new Color(18, 20, 26, 252));
            g.fill(new RoundRectangle2D.Float(popX, popY, popW, popH, 12f, 12f));

            g.setColor(new Color(205, 215, 235, 180));
            g.setStroke(new BasicStroke(1.2f));
            g.draw(new RoundRectangle2D.Float(popX, popY, popW, popH, 12f, 12f));

            g.setFont(GlyphAtlasBuffer.FONT_POPUP_TITLE);
            g.setColor(new Color(245, 248, 255));
            String title = "Bind: " + activePopMod.getName();
            int tWidth = g.getFontMetrics().stringWidth(title);
            g.drawString(title, popX + (popW - tWidth) / 2f, popY + 24f);

            float keyBoxX = popX + 20f;
            float keyBoxY = popY + 36f;
            float keyBoxW = popW - 40f;
            float keyBoxH = 32f;

            g.setColor(waitingForKey ? new Color(34, 38, 48) : new Color(14, 16, 22));
            g.fill(new RoundRectangle2D.Float(keyBoxX, keyBoxY, keyBoxW, keyBoxH, 8f, 8f));
            g.setColor(waitingForKey ? new Color(215, 222, 238) : new Color(60, 66, 80));
            g.setStroke(new BasicStroke(1.1f));
            g.draw(new RoundRectangle2D.Float(keyBoxX, keyBoxY, keyBoxW, keyBoxH, 8f, 8f));

            String keyText = waitingForKey
                    ? StrVault.PRESS_KEY()
                    : ("Key: " + RenderConfiguration.getKeyName(activePopMod.keybind) + " (click to change)");
            g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
            g.setColor(waitingForKey ? new Color(225, 232, 248) : new Color(205, 212, 226));
            int ktw = g.getFontMetrics().stringWidth(keyText);
            g.drawString(keyText, keyBoxX + (keyBoxW - ktw) / 2f, keyBoxY + 20.5f);

            float modeY = popY + 82f;
            float modeW = (keyBoxW - 10f) / 2f;
            float modeH = 28f;

            boolean isHold = activePopMod.bindMode == RenderConfiguration.BindMode.HOLD;
            g.setColor(isHold ? new Color(215, 222, 238) : new Color(22, 24, 30));
            g.fill(new RoundRectangle2D.Float(keyBoxX, modeY, modeW, modeH, 7f, 7f));
            g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
            g.setColor(isHold ? new Color(16, 18, 24) : new Color(160, 168, 185));
            String holdStr = StrVault.HOLD_LBL();
            int hw = g.getFontMetrics().stringWidth(holdStr);
            g.drawString(holdStr, keyBoxX + (modeW - hw) / 2f, modeY + 18.5f);

            float toggleBtnX = keyBoxX + modeW + 10f;
            boolean isToggle = activePopMod.bindMode == RenderConfiguration.BindMode.TOGGLE;
            g.setColor(isToggle ? new Color(215, 222, 238) : new Color(22, 24, 30));
            g.fill(new RoundRectangle2D.Float(toggleBtnX, modeY, modeW, modeH, 7f, 7f));
            g.setColor(isToggle ? new Color(16, 18, 24) : new Color(160, 168, 185));
            String togStr = StrVault.TOGGLE_LBL();
            int tgw = g.getFontMetrics().stringWidth(togStr);
            g.drawString(togStr, toggleBtnX + (modeW - tgw) / 2f, modeY + 18.5f);

            g.setComposite(oldComp);
            g.setTransform(oldTx);
        }

        // Внешняя тонкая рамка со скруглёнными углами (акцент серебристо-серый)
        g.setClip(null);
        g.setColor(new Color(195, 205, 225, 48));
        g.setStroke(new BasicStroke(1.2f));
        g.draw(new RoundRectangle2D.Float(0.6f, 0.6f, PANEL_W - 1.2f, PANEL_H - 1.2f, CORNER_RADIUS, CORNER_RADIUS));
    }

    private void drawModuleRightColumn(Graphics2D g, int mx, int my, int rightColX) {
        float rx = rightColX + 14f;
        float rw = RIGHT_W - 28f;

        // --- СПРАВА СВЕРХУ НАДПИСЬ MOVIC В СТИЛЕ NURSULTAN / CELESTIAL ---
        g.setFont(GlyphAtlasBuffer.FONT_BRAND);
        String brandTitle = "Movic";
        int bw = g.getFontMetrics().stringWidth(brandTitle);
        float brandRightX = rightColX + RIGHT_W - 18f;

        // Элегантная серебристо-белая надпись Movic
        g.setColor(new Color(245, 248, 255));
        g.drawString(brandTitle, brandRightX - bw, 26f);

        // Серебристый бейдж рядом с Movic
        g.setFont(GlyphAtlasBuffer.FONT_BRAND_BADGE);
        String clientBadge = "CLIENT";
        int cbw = g.getFontMetrics().stringWidth(clientBadge);
        float badgeBoxW = cbw + 10f;
        float badgeBoxX = brandRightX - bw - badgeBoxW - 8f;
        g.setColor(new Color(255, 255, 255, 14));
        g.fill(new RoundRectangle2D.Float(badgeBoxX, 15f, badgeBoxW, 15f, 4f, 4f));
        g.setColor(new Color(195, 205, 225, 60));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(badgeBoxX, 15f, badgeBoxW, 15f, 4f, 4f));
        g.setColor(new Color(185, 194, 212));
        g.drawString(clientBadge, badgeBoxX + 5f, 26f);

        if (selectedModule != null) {
            float tAnim = selectedModule.toggleAnim;

            float toggleRowY = 46f;
            g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
            g.setColor(GlyphAtlasBuffer.lerpColor(new Color(165, 174, 192), new Color(245, 248, 255), tAnim));
            g.drawString(StrVault.ENABLED_LBL(), rx, toggleRowY + 16f);

            float swW = 34f;
            float swH = 17f;
            float swX = rx + rw - swW;
            float swY = toggleRowY + 2f;

            if (tAnim > 0.02f) {
                g.setColor(new Color(225, 232, 248, Math.round(55 * tAnim)));
                g.fill(new RoundRectangle2D.Float(swX - 2f, swY - 2f, swW + 4f, swH + 4f, swH + 4f, swH + 4f));
            }

            Color trackColor = GlyphAtlasBuffer.lerpColor(new Color(30, 34, 42), new Color(215, 222, 238), tAnim);
            g.setColor(trackColor);
            g.fill(new RoundRectangle2D.Float(swX, swY, swW, swH, swH, swH));

            if (tAnim <= 0.05f) {
                g.setColor(new Color(60, 66, 80, 140));
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(swX, swY, swW, swH, swH, swH));
            }

            float knobDiameter = swH - 4f;
            float knobX = swX + 2f + (swW - swH) * GlyphAtlasBuffer.easeOutCubic(tAnim);
            Color knobColor = GlyphAtlasBuffer.lerpColor(new Color(130, 136, 150), Color.WHITE, tAnim);
            g.setColor(knobColor);
            g.fill(new Ellipse2D.Float(knobX, swY + 2f, knobDiameter, knobDiameter));

            float nextSettingY = 82f;
            if (selectedModule == RenderConfiguration.FT_ANCIENT) {
                nextSettingY = TerrainOcclusionPass.drawFtAncientSettings(g, rx, rw, nextSettingY);
            } else if (selectedModule == RenderConfiguration.TRIGGER) {
                nextSettingY = DynamicEntityPass.drawTriggerSettings(g, mx, my, rx, rw, nextSettingY, bindPopupModule != null);
            } else if (selectedModule == RenderConfiguration.AIM_ASSIST) {
                nextSettingY = DynamicEntityPass.drawAimAssistSettings(g, mx, my, rx, rw, nextSettingY, bindPopupModule != null);
            } else if (selectedModule == RenderConfiguration.TARGET_ESP) {
                nextSettingY = DynamicParticlePass.drawSettings(g, mx, my, rx, rw, nextSettingY, bindPopupModule != null);
            }

            g.setFont(GlyphAtlasBuffer.FONT_SMALL);
            g.setColor(new Color(155, 164, 182));
            String bindInfo = "Bind: " + RenderConfiguration.getKeyName(selectedModule.keybind) + " (" + selectedModule.bindMode.getDisplayName() + ")";
            g.drawString(bindInfo, rx, nextSettingY + 4f);

            float bindBtnY = nextSettingY + 12f;
            float bindBtnH = 24f;
            boolean hoverBindBtn = bindPopupModule == null && mx >= rx && mx <= rx + rw && my >= bindBtnY && my <= bindBtnY + bindBtnH;
            g.setColor(hoverBindBtn ? new Color(38, 42, 52) : new Color(22, 24, 30));
            g.fill(new RoundRectangle2D.Float(rx, bindBtnY, rw, bindBtnH, 7f, 7f));
            g.setColor(hoverBindBtn ? new Color(205, 215, 235, 180) : new Color(70, 76, 92, 130));
            g.setStroke(new BasicStroke(1.0f));
            g.draw(new RoundRectangle2D.Float(rx, bindBtnY, rw, bindBtnH, 7f, 7f));

            g.setFont(GlyphAtlasBuffer.FONT_SMALL);
            g.setColor(hoverBindBtn ? new Color(245, 248, 255) : new Color(190, 198, 215));
            String btnLabel = StrVault.BIND_BTN();
            int blw = g.getFontMetrics().stringWidth(btnLabel);
            g.drawString(btnLabel, rx + (rw - blw) / 2f, bindBtnY + 16f);

            float descDividerY = PANEL_H - 86f;
            g.setColor(new Color(255, 255, 255, 14));
            g.setStroke(new BasicStroke(1.0f));
            g.draw(new Line2D.Float(rightColX + 10f, descDividerY, PANEL_W - 10f, descDividerY));

            GlyphAtlasBuffer.drawSpacedText(
                    g,
                    selectedModule.getName().toUpperCase(),
                    rx,
                    descDividerY + 18f,
                    1.2f,
                    GlyphAtlasBuffer.FONT_DESC_TITLE,
                    new Color(155, 164, 182)
            );

            List<String> wrapped = GlyphAtlasBuffer.wrapText(g, selectedModule.getDescription(), GlyphAtlasBuffer.FONT_DESC_BODY, rw);
            g.setFont(GlyphAtlasBuffer.FONT_DESC_BODY);
            g.setColor(new Color(185, 194, 210));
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
            float popW = 244f;
            float popH = 132f;
            float popX = (PANEL_W - popW) / 2f;
            float popY = (PANEL_H - popH) / 2f;

            float keyBoxX = popX + 20f;
            float keyBoxY = popY + 36f;
            float keyBoxW = popW - 40f;
            float keyBoxH = 32f;

            float modeY = popY + 82f;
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
        float searchY = 12f;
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
        float catRowH = 32f;
        for (int i = 0; i < categories.length; i++) {
            float cy = catStartY + i * catRowH;
            if (mx >= 4 && mx < SIDEBAR_W - 4 && my >= cy && my < cy + catRowH) {
                if (selectedCategory != categories[i]) {
                    selectedCategory = categories[i];
                    categorySwitchAnim = 0f;
                    searchText = "";
                    ModMetadataAdapter.unfocus();
                    if (selectedCategory != RenderConfiguration.Category.CAMOUFLAGE) {
                        List<RenderConfiguration.Entry> catMods = RenderConfiguration.getEntriesByCategory(selectedCategory, "");
                        selectedModule = catMods.isEmpty() ? null : catMods.get(0);
                    }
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
        float modRowH = 28f;
        for (int i = 0; i < modules.size(); i++) {
            RenderConfiguration.Entry m = modules.get(i);
            float myRow = modStartY + i * modRowH;
            if (mx >= SIDEBAR_W + 6 && mx < rightColX - 10 && my >= myRow && my < myRow + modRowH) {
                if (button == 0 && mx >= SIDEBAR_W + 10 && mx <= SIDEBAR_W + 28) {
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
            float rx = rightColX + 14f;
            float rw = RIGHT_W - 28f;

            float toggleRowY = 46f;
            if (mx >= rx && mx <= rx + rw && my >= toggleRowY && my <= toggleRowY + 22f) {
                selectedModule.toggle();
                return true;
            }

            float nextSettingY = 82f;
            if (selectedModule == RenderConfiguration.FT_ANCIENT) {
                if (TerrainOcclusionPass.mouseClicked(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY += 36f;
            } else if (selectedModule == RenderConfiguration.TRIGGER) {
                if (DynamicEntityPass.mouseClickedTrigger(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY += 78f;
            } else if (selectedModule == RenderConfiguration.AIM_ASSIST) {
                if (DynamicEntityPass.mouseClickedAimAssist(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY = DynamicEntityPass.getAimAssistSettingsHeight(nextSettingY);
            } else if (selectedModule == RenderConfiguration.TARGET_ESP) {
                if (DynamicParticlePass.mouseClicked(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY = DynamicParticlePass.getSettingsHeight(nextSettingY);
            }

            float bindBtnY = nextSettingY + 12f;
            float bindBtnH = 24f;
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
        float rx = rightColX + 14f;
        float rw = RIGHT_W - 28f;

        if (selectedModule == RenderConfiguration.FT_ANCIENT && TerrainOcclusionPass.mouseDragged(mx, rx, rw)) {
            return true;
        }
        if (selectedModule == RenderConfiguration.TRIGGER && DynamicEntityPass.mouseDraggedTrigger(mx, rx, rw)) {
            return true;
        }
        if (selectedModule == RenderConfiguration.AIM_ASSIST && DynamicEntityPass.mouseDraggedAimAssist(mx, rx, rw)) {
            return true;
        }
        if (selectedModule == RenderConfiguration.TARGET_ESP && DynamicParticlePass.mouseDragged(mx, rx, rw)) {
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (TerrainOcclusionPass.mouseReleased()) return true;
        if (DynamicEntityPass.mouseReleased()) return true;
        if (DynamicParticlePass.mouseReleased()) return true;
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
