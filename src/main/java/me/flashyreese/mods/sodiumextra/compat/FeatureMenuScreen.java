package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.awt.geom.*;
import java.util.List;

public class FeatureMenuScreen extends Screen {
    private static final int PANEL_W = 680;
    private static final int PANEL_H = 430;
    private static final int PAD = 24;
    private static final int CANVAS_W = PANEL_W + PAD * 2;
    private static final int CANVAS_H = PANEL_H + PAD * 2;

    private static final int SIDEBAR_W = 152;
    private static final int CENTER_W = 312;
    private static final int RIGHT_W = PANEL_W - SIDEBAR_W - CENTER_W;
    private static final float CORNER_RADIUS = 16f;

    private static OverlayTextureRenderer canvas;

    private static FeatureConfiguration.Category selectedCategory = FeatureConfiguration.Category.COMBAT;
    private static FeatureConfiguration.FeatureEntry selectedModule = FeatureConfiguration.TRIGGER_BOT;
    private static float catIndicatorY = 50f;
    private static float categorySwitchAnim = 1f;

    private boolean searchFocused = false;
    private float searchFocusAnim = 0f;
    private String searchText = "";

    private float openAnim = 0f;
    private boolean closing = false;
    private long lastFrameNano = System.nanoTime();
    private long lastCanvasUploadNano = 0L;
    private int lastHoverRegion = Integer.MIN_VALUE;
    private boolean canvasDirty = true;
    private boolean redrawPending = true;
    private long lastCursorBlink = 0L;

    private FeatureConfiguration.FeatureEntry bindPopupModule = null;
    private FeatureConfiguration.FeatureEntry lastPopupModule = null;
    private float popupAnim = 0f;
    private float bindBtnHover = 0f;
    private boolean waitingForKey = false;

    public FeatureMenuScreen() {
        super(Text.literal("Options"));
    }

    @Override
    protected void init() {
        if (canvas == null) {
            canvas = new OverlayTextureRenderer("video_overlay", CANVAS_W, CANVAS_H);
        } else {
            canvas.ensureSize(CANVAS_W, CANVAS_H);
        }
        if (selectedModule == null) {
            selectedModule = FeatureConfiguration.TRIGGER_BOT;
        }
        TargetEspFeature.closeModeMenu();
        WatermarkHud.closeMenu();
        CombatSettingsController.closeAimTargetMenu();
        ModMetadataEditor.onOpen();
        canvasDirty = true;
        lastFrameNano = System.nanoTime();
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        float alpha = OverlayTextureRenderer.easeOutCubic(openAnim);
        // Мягкое затемнение игрового мира
        context.fillGradient(0, 0, this.width, this.height,
                new Color(5, 8, 16, Math.round(135 * alpha)).getRGB(),
                new Color(8, 14, 26, Math.round(180 * alpha)).getRGB());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);

        if (canvas == null) {
            canvas = new OverlayTextureRenderer("video_overlay", CANVAS_W, CANVAS_H);
        } else {
            canvas.ensureSize(CANVAS_W, CANVAS_H);
        }

        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0f, (now - lastFrameNano) / 1_000_000_000f));
        lastFrameNano = now;

        int panelX = (this.width - PANEL_W) / 2;
        int panelY = (this.height - PANEL_H) / 2;
        int relMouseX = mouseX - panelX;
        int relMouseY = mouseY - panelY;

        int hoverRegion = getHoverRegion(relMouseX, relMouseY);
        boolean hoverChanged = hoverRegion != lastHoverRegion;
        lastHoverRegion = hoverRegion;

        boolean animating = updateAnimations(dt, relMouseX, relMouseY);

        if (closing && openAnim <= 0.01f) {
            super.close();
            return;
        }

        boolean needRedraw = hoverChanged || animating || canvasDirty;
        if (needRedraw) redrawPending = true;
        // Java2D rasterization and GL upload are expensive; the cached texture is cheap to draw.
        long redrawInterval = animating ? 22_000_000L : 33_000_000L;
        if (redrawPending && (canvasDirty || now - lastCanvasUploadNano >= redrawInterval)) {
            canvasDirty = false;
            redrawPending = false;
            lastCanvasUploadNano = now;
            Graphics2D g = canvas.begin();
            float alpha = OverlayTextureRenderer.easeOutCubic(openAnim);
            float scale = 0.97f + 0.03f * OverlayTextureRenderer.easeOutCubic(openAnim);

            g.translate(PAD + PANEL_W / 2.0, PAD + PANEL_H / 2.0);
            g.scale(scale, scale);
            g.translate(-PANEL_W / 2.0, -PANEL_H / 2.0);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));

            drawGui(g, relMouseX, relMouseY);
            canvas.upload();
        }

        canvas.drawToScreen(context, panelX - PAD, panelY - PAD);
    }

    private int getHoverRegion(int mx, int my) {
        if (bindPopupModule != null) return 0;
        if (mx < 0 || my < 0 || mx >= PANEL_W || my >= PANEL_H) return -1;
        if (mx < SIDEBAR_W) {
            return my >= 50 && my < 50 + 6 * 32
                    ? 100 + (my - 50) / 32 : 1;
        }
        if (mx < SIDEBAR_W + CENTER_W && selectedCategory != FeatureConfiguration.Category.CAMOUFLAGE) {
            return my >= 48 && my < PANEL_H - 32 ? 200 + (my - 48) / 28 : 2;
        }
        // Settings and camouflage controls have smaller hit targets.
        return 1_000 + (mx / 6) * 100 + my / 6;
    }

    private boolean updateAnimations(float dt, int mx, int my) {
        boolean animating = false;
        float speed = dt * 10f;

        if (closing) {
            float oldOpen = openAnim;
            openAnim = OverlayTextureRenderer.approach(openAnim, 0f, dt * 10f);
            if (Math.abs(openAnim - oldOpen) > 0.001f) animating = true;
        } else {
            float oldOpen = openAnim;
            openAnim = OverlayTextureRenderer.approach(openAnim, 1f, dt * 9f);
            if (Math.abs(openAnim - oldOpen) > 0.001f) animating = true;
        }

        int catIdx = selectedCategory.ordinal();
        float targetCatY = 50f + catIdx * 32f;
        if (Math.abs(catIndicatorY - targetCatY) > 0.05f) {
            catIndicatorY = OverlayTextureRenderer.approach(catIndicatorY, targetCatY, dt * 12f);
            animating = true;
        } else {
            catIndicatorY = targetCatY;
        }

        if (categorySwitchAnim < 0.999f) {
            categorySwitchAnim = OverlayTextureRenderer.approach(categorySwitchAnim, 1f, dt * 12f);
            animating = true;
        }

        float targetSearchFocus = searchFocused ? 1f : 0f;
        if (Math.abs(searchFocusAnim - targetSearchFocus) > 0.01f) {
            searchFocusAnim = OverlayTextureRenderer.approach(searchFocusAnim, targetSearchFocus, dt * 14f);
            animating = true;
        } else {
            searchFocusAnim = targetSearchFocus;
        }

        int rightColX = SIDEBAR_W + CENTER_W;
        List<FeatureConfiguration.FeatureEntry> visibleMods = FeatureConfiguration.getEntriesByCategory(selectedCategory, searchText);
        float modStartY = 48f;
        float modRowH = 28f;

        FeatureConfiguration.FeatureEntry hoveredModule = null;
        if (selectedCategory != FeatureConfiguration.Category.CAMOUFLAGE && bindPopupModule == null
                && mx >= SIDEBAR_W + 6 && mx < rightColX - 10) {
            int hoverIndex = (int) ((my - modStartY) / modRowH);
            if (hoverIndex >= 0 && hoverIndex < visibleMods.size()
                    && my >= modStartY + hoverIndex * modRowH) {
                hoveredModule = visibleMods.get(hoverIndex);
            }
        }
        for (FeatureConfiguration.FeatureEntry m : FeatureConfiguration.ENTRIES) {
            float targetToggle = m.isEnabled() ? 1f : 0f;
            if (Math.abs(m.toggleAnim - targetToggle) > 0.005f) {
                m.toggleAnim = OverlayTextureRenderer.approach(m.toggleAnim, targetToggle, speed);
                animating = true;
            } else {
                m.toggleAnim = targetToggle;
            }

            float targetHeart = m.favorite ? 1f : 0f;
            if (Math.abs(m.heartAnim - targetHeart) > 0.005f) {
                m.heartAnim = OverlayTextureRenderer.approach(m.heartAnim, targetHeart, speed);
                animating = true;
            } else {
                m.heartAnim = targetHeart;
            }

            float targetHover = (m == hoveredModule) ? 1f : 0f;
            if (Math.abs(m.hoverAnim - targetHover) > 0.005f) {
                m.hoverAnim = OverlayTextureRenderer.approach(m.hoverAnim, targetHover, dt * 12f);
                animating = true;
            } else {
                m.hoverAnim = targetHover;
            }
        }

        VisualFeatureSettings.updateAnimations(dt);
        CombatSettingsController.updateAnimations(dt);
        if (CombatSettingsController.isAimTargetMenuAnimating()) animating = true;
        TargetEspFeature.updateAnimations(dt);
        if (TargetEspFeature.isModeMenuAnimating()) animating = true;
        if (WatermarkHud.updateMenuAnimation(dt)) animating = true;
        PlayerDirectionIndicator.updateAnimations(dt);
        WardenEspFeature.updateAnimations(dt);
        CosmeticsFeature.updateAnimations(dt);

        if (bindPopupModule != null) {
            lastPopupModule = bindPopupModule;
            if (popupAnim < 0.999f) {
                popupAnim = OverlayTextureRenderer.approach(popupAnim, 1f, dt * 12f);
                animating = true;
            }
        } else {
            if (popupAnim > 0.001f) {
                popupAnim = OverlayTextureRenderer.approach(popupAnim, 0f, dt * 12f);
                animating = true;
                if (popupAnim <= 0.001f) {
                    lastPopupModule = null;
                }
            }
        }

        if (searchFocused) {
            long nowBlink = System.currentTimeMillis() / 500L;
            if (nowBlink != lastCursorBlink) {
                lastCursorBlink = nowBlink;
                animating = true;
            }
        }
        if (waitingForKey) {
            animating = true;
        }

        return animating;
    }

    private void drawGui(Graphics2D g, int mx, int my) {
        float r = CORNER_RADIUS + 4f;

        OverlayTextureRenderer.drawGlass(g, 0f, 0f, PANEL_W, PANEL_H, r, 1f, 1.2f);

        Shape outerClip = new RoundRectangle2D.Float(0, 0, PANEL_W, PANEL_H, r, r);
        Shape oldClip = g.getClip();
        g.clip(outerClip);

        g.setColor(new Color(22, 29, 38));
        g.fillRect(0, 0, SIDEBAR_W, PANEL_H);

        g.setColor(new Color(20, 27, 36));
        g.fillRect(SIDEBAR_W + CENTER_W, 0, RIGHT_W, PANEL_H);

        // Вертикальные разделительные линии (1px, ультратонкие и аккуратные)
        g.setColor(new Color(255, 255, 255, 16));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new Line2D.Float(SIDEBAR_W, 14, SIDEBAR_W, PANEL_H - 14));

        int rightColX = SIDEBAR_W + CENTER_W;
        g.setColor(new Color(255, 255, 255, 12));
        g.draw(new Line2D.Float(rightColX, 14, rightColX, PANEL_H - 14));

        // Brand header.
        OverlayTextureRenderer.drawEliteHeader(g, 16f, 26f);

        if (searchText.isEmpty()) {
            g.setColor(new Color(43, 62, 78));
            g.fill(new RoundRectangle2D.Float(8f, catIndicatorY + 1f, SIDEBAR_W - 16f, 30f, 9f, 9f));
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(9f, catIndicatorY + 6f, 3f, 20f, 2f, 2f));
        }

        FeatureConfiguration.Category[] categories = FeatureConfiguration.Category.values();
        float catStartY = 50f;
        float catRowH = 32f;

        for (int i = 0; i < categories.length; i++) {
            FeatureConfiguration.Category cat = categories[i];
            float cy = catStartY + i * catRowH;
            boolean active = (selectedCategory == cat && searchText.isEmpty());
            boolean hovered = bindPopupModule == null && mx >= 4 && mx < SIDEBAR_W - 4 && my >= cy && my < cy + catRowH;

            if (!active && hovered) {
                OverlayTextureRenderer.drawGlassPill(g, 8f, cy + 2f, SIDEBAR_W - 16f, catRowH - 4f, 9f, 0.2f);
            }

            Color iconColor = active ? new Color(250, 252, 255) : (hovered ? new Color(210, 220, 240) : new Color(130, 138, 155));
            Color textColor = active ? new Color(255, 255, 255) : (hovered ? new Color(225, 232, 245) : new Color(140, 148, 164));
            Color countColor = active ? new Color(195, 210, 235) : new Color(105, 112, 128);

            float iconX = 18f;
            float iconY = cy + 10f;
            switch (cat) {
                case COMBAT -> OverlayTextureRenderer.drawCombatIcon(g, iconX, iconY, iconColor);
                case VISUALS -> OverlayTextureRenderer.drawVisualsIcon(g, iconX, iconY, iconColor);
                case MISC -> OverlayTextureRenderer.drawMiscIcon(g, iconX, iconY, iconColor);
                case AUTO_PVE -> OverlayTextureRenderer.drawPveIcon(g, iconX, iconY, iconColor);
                case HUD -> OverlayTextureRenderer.drawHudIcon(g, iconX, iconY, iconColor);
                case COSMETICS -> OverlayTextureRenderer.drawCosmeticsIcon(g, iconX, iconY, iconColor);
                case CAMOUFLAGE -> OverlayTextureRenderer.drawCamouflageIcon(g, iconX, iconY, iconColor);
            }

            g.setFont(active ? OverlayTextureRenderer.FONT_CATEGORY_ACTIVE : OverlayTextureRenderer.FONT_CATEGORY);
            g.setColor(textColor);
            g.drawString(cat.getDisplayName(), 36f, cy + 20f);

            String countStr = String.valueOf(FeatureConfiguration.getCategoryCount(cat));
            g.setFont(OverlayTextureRenderer.FONT_SMALL);
            g.setColor(countColor);
            int cw = g.getFontMetrics().stringWidth(countStr);
            g.drawString(countStr, SIDEBAR_W - 16f - cw, cy + 20f);
        }

        // --- ЦЕНТРАЛЬНАЯ КОЛОНКА (ПОИСК И МОДУЛИ) ---
        float searchX = SIDEBAR_W + 12f;
        float searchY = 12f;
        float searchW = CENTER_W - 24f;
        float searchH = 26f;

        g.setColor(new Color(13, 18, 25));
        g.fill(new RoundRectangle2D.Float(searchX, searchY, searchW, searchH, 13f, 13f));
        OverlayTextureRenderer.drawGlassPill(g, searchX, searchY, searchW, searchH, 13f, 0.08f + 0.45f * searchFocusAnim);
        if (searchFocusAnim > 0.02f) {
            g.setColor(OverlayTextureRenderer.accentAlpha(80 * searchFocusAnim));
            g.setStroke(new BasicStroke(1.2f));
            g.draw(new RoundRectangle2D.Float(searchX, searchY, searchW, searchH, 13f, 13f));
        }

        OverlayTextureRenderer.drawSearchIcon(g, searchX + 10f, searchY + 8.5f, new Color(145, 155, 172));

        g.setFont(OverlayTextureRenderer.FONT_SEARCH);
        if (searchText.isEmpty() && !searchFocused) {
            g.setColor(new Color(115, 124, 140));
            g.drawString(EncryptedStrings.SEARCH_PH(), searchX + 26f, searchY + 17.5f);
        } else {
            g.setColor(new Color(248, 250, 255));
            String cursor = (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0) ? "|" : "";
            g.drawString(searchText + cursor, searchX + 26f, searchY + 17.5f);
        }

        if (selectedCategory == FeatureConfiguration.Category.CAMOUFLAGE && searchText.isEmpty()) {
            ModMetadataEditor.drawCenter(g, mx, my, SIDEBAR_W, CENTER_W);
            ModMetadataEditor.drawRight(g, rightColX, RIGHT_W, PANEL_W, PANEL_H);
        } else {
            List<FeatureConfiguration.FeatureEntry> modules = FeatureConfiguration.getEntriesByCategory(selectedCategory, searchText);
            String totalStr = String.valueOf(modules.size());
            g.setFont(OverlayTextureRenderer.FONT_SMALL);
            g.setColor(new Color(125, 135, 150));
            int tw = g.getFontMetrics().stringWidth(totalStr);
            g.drawString(totalStr, searchX + searchW - 10f - tw, searchY + 17.5f);

            float modStartY = 48f;
            float modRowH = 28f;
            float cEase = OverlayTextureRenderer.easeOutCubic(categorySwitchAnim);
            float listSlideOffset = (1f - cEase) * 6f;

            for (int i = 0; i < modules.size(); i++) {
                FeatureConfiguration.FeatureEntry m = modules.get(i);
                float myRow = modStartY + i * modRowH + listSlideOffset;
                boolean isSelected = (selectedModule == m);
                float tAnim = m.toggleAnim;
                float hAnim = m.hoverAnim;

                float rowLight = Math.min(1f, 0.28f * hAnim + (isSelected ? 0.3f : 0f));
                if (rowLight > 0.01f || tAnim > 0.01f) {
                    g.setColor(OverlayTextureRenderer.lerpColor(new Color(30, 39, 50), new Color(42, 59, 74), rowLight));
                    g.fill(new RoundRectangle2D.Float(SIDEBAR_W + 8f, myRow + 1f, CENTER_W - 16f, modRowH - 2f, 8f, 8f));
                }
                if (tAnim > 0.01f) {
                    float barH = 15f * OverlayTextureRenderer.easeOutBack(tAnim);
                    float barY = myRow + (modRowH - barH) / 2f;
                    g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
                    g.fill(new RoundRectangle2D.Float(SIDEBAR_W + 11f, barY, 2.6f, barH, 2f, 2f));
                }

                // Иконка избранного (Heart)
                Color heartColor = OverlayTextureRenderer.lerpColor(new Color(115, 124, 140), new Color(255, 125, 160), m.heartAnim);
                OverlayTextureRenderer.drawHeartIcon(g, SIDEBAR_W + 16f, myRow + 9.5f, m.favorite, heartColor);

                // Плавный сдвиг текста строки при наведении (+3px)
                float textSlideX = SIDEBAR_W + 32f + 3.0f * hAnim;
                g.setFont(tAnim > 0.5f ? OverlayTextureRenderer.FONT_MODULE_ACTIVE : OverlayTextureRenderer.FONT_MODULE);
                Color baseColor = OverlayTextureRenderer.lerpColor(new Color(150, 160, 178), new Color(215, 224, 240), hAnim);
                Color finalTextColor = OverlayTextureRenderer.lerpColor(baseColor, new Color(255, 255, 255), tAnim);
                g.setColor(finalTextColor);
                g.drawString(m.getName(), textSlideX, myRow + 18.5f);

                // Переключатель и бинд справа строки
                float rightEdge = rightColX - 16f;

                float swW = 28f;
                float swH = 15f;
                float swX = rightEdge - swW;
                float swY = myRow + (modRowH - swH) / 2f;
                OverlayTextureRenderer.drawGlassToggle(g, swX, swY, swW, swH, tAnim);

                rightEdge -= (swW + 8f);

                if (m.keybind >= 0) {
                    String keyBadge = "[" + FeatureConfiguration.getKeyName(m.keybind) + "]";
                    g.setFont(OverlayTextureRenderer.FONT_SMALL);
                    int kw = g.getFontMetrics().stringWidth(keyBadge);
                    g.setColor(new Color(130, 140, 158));
                    g.drawString(keyBadge, rightEdge - kw, myRow + 18f);
                }
            }

            drawModuleRightColumn(g, mx, my, rightColX);
        }

        // --- МОДАЛЬНОЕ ОКНО БИНДА (KEYBIND POPUP) ---
        FeatureConfiguration.FeatureEntry activePopMod = bindPopupModule != null ? bindPopupModule : lastPopupModule;
        if (activePopMod != null && popupAnim > 0.01f) {
            float pAlpha = OverlayTextureRenderer.easeOutCubic(popupAnim);
            float pScale = 0.90f + 0.10f * OverlayTextureRenderer.easeOutBack(popupAnim);

            g.setColor(new Color(6, 8, 12, Math.round(185 * pAlpha)));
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

            OverlayTextureRenderer.drawGlass(g, popX, popY, popW, popH, 16f, 1.15f, 1.2f);

            g.setFont(OverlayTextureRenderer.FONT_POPUP_TITLE);
            g.setColor(new Color(250, 252, 255));
            String title = "Bind: " + activePopMod.getName();
            int tWidth = g.getFontMetrics().stringWidth(title);
            g.drawString(title, popX + (popW - tWidth) / 2f, popY + 24f);

            float keyBoxX = popX + 20f;
            float keyBoxY = popY + 36f;
            float keyBoxW = popW - 40f;
            float keyBoxH = 32f;

            float wp = waitingForKey ? (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 220.0)) : 0f;
            OverlayTextureRenderer.drawGlassPill(g, keyBoxX, keyBoxY, keyBoxW, keyBoxH, 12f, waitingForKey ? 0.35f + 0.4f * wp : 0.05f);

            String keyText = waitingForKey
                    ? EncryptedStrings.PRESS_KEY()
                    : ("Key: " + FeatureConfiguration.getKeyName(activePopMod.keybind) + " (click to change)");
            g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
            g.setColor(waitingForKey ? new Color(225, 235, 255) : new Color(205, 215, 230));
            int ktw = g.getFontMetrics().stringWidth(keyText);
            g.drawString(keyText, keyBoxX + (keyBoxW - ktw) / 2f, keyBoxY + 20.5f);

            float modeY = popY + 82f;
            float modeW = (keyBoxW - 10f) / 2f;
            float modeH = 28f;

            boolean isHold = activePopMod.bindMode == FeatureConfiguration.BindMode.HOLD;
            OverlayTextureRenderer.drawGlassPill(g, keyBoxX, modeY, modeW, modeH, 11f, isHold ? 0.9f : 0.05f);
            g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
            g.setColor(isHold ? new Color(255, 255, 255) : new Color(165, 175, 195));
            String holdStr = EncryptedStrings.HOLD_LBL();
            int hw = g.getFontMetrics().stringWidth(holdStr);
            g.drawString(holdStr, keyBoxX + (modeW - hw) / 2f, modeY + 18.5f);

            float toggleBtnX = keyBoxX + modeW + 10f;
            boolean isToggle = activePopMod.bindMode == FeatureConfiguration.BindMode.TOGGLE;
            OverlayTextureRenderer.drawGlassPill(g, toggleBtnX, modeY, modeW, modeH, 11f, isToggle ? 0.9f : 0.05f);
            g.setColor(isToggle ? new Color(255, 255, 255) : new Color(165, 175, 195));
            String togStr = EncryptedStrings.TOGGLE_LBL();
            int tgw = g.getFontMetrics().stringWidth(togStr);
            g.drawString(togStr, toggleBtnX + (modeW - tgw) / 2f, modeY + 18.5f);

            g.setComposite(oldComp);
            g.setTransform(oldTx);
        }

        g.setClip(oldClip);
        OverlayTextureRenderer.drawGlassRim(g, 0f, 0f, PANEL_W, PANEL_H, r, 1f);
    }

    private void drawModuleRightColumn(Graphics2D g, int mx, int my, int rightColX) {
        float rx = rightColX + 14f;
        float rw = RIGHT_W - 28f;

        if (selectedModule != null) {
            float tAnim = selectedModule.toggleAnim;

            float toggleRowY = 46f;
            g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
            g.setColor(OverlayTextureRenderer.lerpColor(new Color(160, 170, 190), new Color(250, 252, 255), tAnim));
            g.drawString(EncryptedStrings.ENABLED_LBL(), rx, toggleRowY + 16f);

            float swW = 32f;
            float swH = 16f;
            float swX = rx + rw - swW;
            float swY = toggleRowY + 2f;

            OverlayTextureRenderer.drawGlassToggle(g, swX, swY, swW, swH, tAnim);

            float nextSettingY = 82f;
            if (selectedModule == FeatureConfiguration.ANCIENT_DEBRIS) {
                nextSettingY = VisualFeatureSettings.drawFtAncientSettings(g, rx, rw, nextSettingY);
            } else if (selectedModule == FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY) {
                nextSettingY = VisualFeatureSettings.drawInvisibleSeeSettings(g, rx, rw, nextSettingY);
            } else if (selectedModule == FeatureConfiguration.PLAYER_DIRECTION_INDICATOR) {
                nextSettingY = PlayerDirectionIndicator.drawSettings(g, rx, rw, nextSettingY);
            } else if (selectedModule == FeatureConfiguration.TRIGGER_BOT) {
                nextSettingY = CombatSettingsController.drawTriggerSettings(g, mx, my, rx, rw, nextSettingY, bindPopupModule != null);
            } else if (selectedModule == FeatureConfiguration.AIM_ASSIST) {
                nextSettingY = CombatSettingsController.drawAimAssistSettings(g, mx, my, rx, rw, nextSettingY, bindPopupModule != null);
            } else if (selectedModule == FeatureConfiguration.TARGET_ESP) {
                nextSettingY = TargetEspFeature.drawSettings(g, mx, my, rx, rw, nextSettingY, bindPopupModule != null);
            } else if (selectedModule == FeatureConfiguration.WATERMARK) {
                nextSettingY = WatermarkHud.drawSettings(g, mx, my, rx, rw, nextSettingY);
            } else if (selectedModule == FeatureConfiguration.TARGET_HUD) {
                nextSettingY = TargetHud.drawSettings(g, mx, my, rx, rw, nextSettingY);
            } else if (selectedModule == FeatureConfiguration.WARDEN_ESP) {
                nextSettingY = WardenEspFeature.drawSettings(g, rx, rw, nextSettingY);
            } else if (selectedModule != null && selectedModule.category == FeatureConfiguration.Category.COSMETICS) {
                nextSettingY = CosmeticsFeature.drawSettings(g, mx, my, rx, rw, nextSettingY, selectedModule, bindPopupModule != null);
            }

            g.setFont(OverlayTextureRenderer.FONT_SMALL);
            g.setColor(new Color(150, 160, 180));
            String bindInfo = "Bind: " + FeatureConfiguration.getKeyName(selectedModule.keybind) + " (" + selectedModule.bindMode.getDisplayName() + ")";
            g.drawString(bindInfo, rx, nextSettingY + 4f);

            float bindBtnY = nextSettingY + 12f;
            float bindBtnH = 24f;
            boolean hoverBindBtn = bindPopupModule == null && mx >= rx && mx <= rx + rw && my >= bindBtnY && my <= bindBtnY + bindBtnH;
            bindBtnHover = OverlayTextureRenderer.approach(bindBtnHover, hoverBindBtn ? 1f : 0f, 0.3f);
            OverlayTextureRenderer.drawGlassPill(g, rx, bindBtnY, rw, bindBtnH, 10f, 0.1f + 0.7f * bindBtnHover);

            g.setFont(OverlayTextureRenderer.FONT_SMALL);
            g.setColor(hoverBindBtn ? new Color(250, 252, 255) : new Color(185, 195, 215));
            String btnLabel = EncryptedStrings.BIND_BTN();
            int blw = g.getFontMetrics().stringWidth(btnLabel);
            g.drawString(btnLabel, rx + (rw - blw) / 2f, bindBtnY + 16f);

            float descDividerY = PANEL_H - 86f;
            g.setColor(new Color(255, 255, 255, 14));
            g.setStroke(new BasicStroke(1.0f));
            g.draw(new Line2D.Float(rightColX + 10f, descDividerY, PANEL_W - 10f, descDividerY));

            OverlayTextureRenderer.drawSpacedText(
                    g,
                    selectedModule.getName().toUpperCase(),
                    rx,
                    descDividerY + 18f,
                    1.2f,
                    OverlayTextureRenderer.FONT_DESC_TITLE,
                    new Color(150, 160, 180)
            );

            List<String> wrapped = OverlayTextureRenderer.wrapText(g, selectedModule.getDescription(), OverlayTextureRenderer.FONT_DESC_BODY, rw);
            g.setFont(OverlayTextureRenderer.FONT_DESC_BODY);
            g.setColor(new Color(180, 190, 208));
            float lineY = descDividerY + 35f;
            for (String line : wrapped) {
                g.drawString(line, rx, lineY);
                lineY += 14.5f;
            }
            if (selectedModule == FeatureConfiguration.WATERMARK && bindPopupModule == null) {
                WatermarkHud.drawMenuOverlay(g, mx, my, rx, rw, 82f);
            }
            if (selectedModule == FeatureConfiguration.AIM_ASSIST && bindPopupModule == null) {
                CombatSettingsController.drawAimTargetMenuOverlay(g, mx, my, rx, rw, 82f);
            }
        }
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        canvasDirty = true;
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
                bindPopupModule.bindMode = FeatureConfiguration.BindMode.HOLD;
                FeatureConfiguration.save();
                return true;
            }
            if (mx >= toggleBtnX && mx <= toggleBtnX + modeW && my >= modeY && my <= modeY + modeH) {
                bindPopupModule.bindMode = FeatureConfiguration.BindMode.TOGGLE;
                FeatureConfiguration.save();
                return true;
            }
            if (mx < popX || mx > popX + popW || my < popY || my > popY + popH) {
                bindPopupModule = null;
                waitingForKey = false;
                return true;
            }
            return true;
        }

        if (selectedCategory != FeatureConfiguration.Category.CAMOUFLAGE
                && selectedModule == FeatureConfiguration.TARGET_ESP
                && TargetEspFeature.handleModeMenuClick(mx, my, SIDEBAR_W + CENTER_W + 14f,
                RIGHT_W - 28f, 82f)) {
            return true;
        }
        if (selectedCategory == FeatureConfiguration.Category.HUD
                && selectedModule == FeatureConfiguration.WATERMARK
                && WatermarkHud.handleMenuClick(mx, my, button, SIDEBAR_W + CENTER_W + 14f,
                RIGHT_W - 28f, 82f)) {
            return true;
        }
        if (button == 0 && selectedModule == FeatureConfiguration.AIM_ASSIST
                && CombatSettingsController.handleAimTargetMenuClick(mx, my,
                SIDEBAR_W + CENTER_W + 14f, RIGHT_W - 28f, 82f)) {
            return true;
        }

        float searchX = SIDEBAR_W + 12f;
        float searchY = 12f;
        float searchW = CENTER_W - 24f;
        float searchH = 26f;
        if (mx >= searchX && mx <= searchX + searchW && my >= searchY && my <= searchY + searchH) {
            searchFocused = true;
            ModMetadataEditor.unfocus();
            if (button == 1) {
                searchText = "";
            }
            return true;
        } else {
            searchFocused = false;
        }

        FeatureConfiguration.Category[] categories = FeatureConfiguration.Category.values();
        float catStartY = 50f;
        float catRowH = 32f;
        for (int i = 0; i < categories.length; i++) {
            float cy = catStartY + i * catRowH;
            if (mx >= 4 && mx < SIDEBAR_W - 4 && my >= cy && my < cy + catRowH) {
                if (selectedCategory != categories[i]) {
                    selectedCategory = categories[i];
                    categorySwitchAnim = 0f;
                    searchText = "";
                    ModMetadataEditor.unfocus();
                    if (selectedCategory != FeatureConfiguration.Category.CAMOUFLAGE) {
                        List<FeatureConfiguration.FeatureEntry> catMods = FeatureConfiguration.getEntriesByCategory(selectedCategory, "");
                        selectedModule = catMods.isEmpty() ? null : catMods.get(0);
                    }
                }
                return true;
            }
        }

        if (selectedCategory == FeatureConfiguration.Category.CAMOUFLAGE && searchText.isEmpty()) {
            return ModMetadataEditor.mouseClicked(mx, my, button, SIDEBAR_W, CENTER_W);
        }

        int rightColX = SIDEBAR_W + CENTER_W;
        List<FeatureConfiguration.FeatureEntry> modules = FeatureConfiguration.getEntriesByCategory(selectedCategory, searchText);
        float modStartY = 48f;
        float modRowH = 28f;
        for (int i = 0; i < modules.size(); i++) {
            FeatureConfiguration.FeatureEntry m = modules.get(i);
            float myRow = modStartY + i * modRowH;
            if (mx >= SIDEBAR_W + 6 && mx < rightColX - 10 && my >= myRow && my < myRow + modRowH) {
                if (button == 0 && mx >= SIDEBAR_W + 10 && mx <= SIDEBAR_W + 28) {
                    m.favorite = !m.favorite;
                    FeatureConfiguration.save();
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
            if (selectedModule == FeatureConfiguration.ANCIENT_DEBRIS) {
                if (VisualFeatureSettings.mouseClicked(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY += 36f;
            } else if (selectedModule == FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY) {
                if (VisualFeatureSettings.mouseClickedInvis(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY += 36f;
            } else if (selectedModule == FeatureConfiguration.PLAYER_DIRECTION_INDICATOR) {
                if (PlayerDirectionIndicator.mouseClicked(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY += 36f;
            } else if (selectedModule == FeatureConfiguration.TRIGGER_BOT) {
                if (CombatSettingsController.mouseClickedTrigger(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY += 78f;
            } else if (selectedModule == FeatureConfiguration.AIM_ASSIST) {
                if (CombatSettingsController.mouseClickedAimAssist(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY = CombatSettingsController.getAimAssistSettingsHeight(nextSettingY);
            } else if (selectedModule == FeatureConfiguration.TARGET_ESP) {
                if (TargetEspFeature.mouseClicked(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY = TargetEspFeature.getSettingsHeight(nextSettingY);
            } else if (selectedModule == FeatureConfiguration.WATERMARK) {
                nextSettingY = WatermarkHud.getSettingsHeight(nextSettingY);
            } else if (selectedModule == FeatureConfiguration.TARGET_HUD) {
                if (TargetHud.mouseClicked(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY = TargetHud.getSettingsHeight(nextSettingY);
            } else if (selectedModule == FeatureConfiguration.WARDEN_ESP) {
                if (WardenEspFeature.mouseClicked(mx, my, rx, rw, nextSettingY)) return true;
                nextSettingY += 36f;
            } else if (selectedModule != null && selectedModule.category == FeatureConfiguration.Category.COSMETICS) {
                if (CosmeticsFeature.mouseClicked(mx, my, rx, rw, nextSettingY, selectedModule)) return true;
                nextSettingY = CosmeticsFeature.getSettingsHeight(selectedModule, nextSettingY);
            }

            float bindBtnY = nextSettingY + 12f;
            float bindBtnH = 24f;
            if (mx >= rx && mx <= rx + rw && my >= bindBtnY && my <= bindBtnY + bindBtnH) {
                TargetEspFeature.closeModeMenu();
                WatermarkHud.closeMenu();
                CombatSettingsController.closeAimTargetMenu();
                bindPopupModule = selectedModule;
                waitingForKey = true;
                return true;
            }
        }

        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        redrawPending = true;
        int panelX = (this.width - PANEL_W) / 2;
        double mx = click.x() - panelX;
        float rightColX = SIDEBAR_W + CENTER_W;
        float rx = rightColX + 14f;
        float rw = RIGHT_W - 28f;

        if (selectedModule == FeatureConfiguration.ANCIENT_DEBRIS && VisualFeatureSettings.mouseDragged(mx, rx, rw)) {
            return true;
        }
        if (selectedModule == FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY && VisualFeatureSettings.mouseDraggedInvis(mx, rx, rw)) {
            return true;
        }
        if (selectedModule == FeatureConfiguration.PLAYER_DIRECTION_INDICATOR && PlayerDirectionIndicator.mouseDragged(mx, rx, rw)) {
            return true;
        }
        if (selectedModule == FeatureConfiguration.TRIGGER_BOT && CombatSettingsController.mouseDraggedTrigger(mx, rx, rw)) {
            return true;
        }
        if (selectedModule == FeatureConfiguration.AIM_ASSIST && CombatSettingsController.mouseDraggedAimAssist(mx, rx, rw)) {
            return true;
        }
        if (selectedModule == FeatureConfiguration.TARGET_ESP && TargetEspFeature.mouseDragged(mx, rx, rw)) {
            return true;
        }
        if (selectedModule == FeatureConfiguration.WARDEN_ESP && WardenEspFeature.mouseDragged(mx, rx, rw)) {
            return true;
        }
        if (selectedModule != null && selectedModule.category == FeatureConfiguration.Category.COSMETICS && CosmeticsFeature.mouseDragged(mx, rx, rw)) {
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        canvasDirty = true;
        if (VisualFeatureSettings.mouseReleased()) return true;
        if (VisualFeatureSettings.mouseReleasedInvis()) return true;
        if (PlayerDirectionIndicator.mouseReleased()) return true;
        if (CombatSettingsController.mouseReleased()) return true;
        if (TargetEspFeature.mouseReleased()) return true;
        if (WardenEspFeature.mouseReleased()) return true;
        if (CosmeticsFeature.mouseReleased()) return true;
        return super.mouseReleased(click);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        canvasDirty = true;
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
                FeatureConfiguration.save();
                return true;
            } else if (key == GLFW.GLFW_KEY_ESCAPE) {
                bindPopupModule = null;
                return true;
            }
        }

        if (ModMetadataEditor.isFieldFocused()) {
            return ModMetadataEditor.keyPressed(key, mods);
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
        canvasDirty = true;
        if (bindPopupModule != null) return true;
        if (ModMetadataEditor.isFieldFocused()) {
            if (input.isValidChar()) {
                ModMetadataEditor.charTyped(input.asString());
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
