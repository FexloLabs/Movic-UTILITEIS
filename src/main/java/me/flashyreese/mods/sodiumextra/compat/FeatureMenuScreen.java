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

    private static final int SIDEBAR_W = 64;
    private static final int CENTER_W = 400;
    private static final int RIGHT_W = PANEL_W - SIDEBAR_W - CENTER_W;
    private static final int CONTENT_W = PANEL_W - SIDEBAR_W;
    private static final float CORNER_RADIUS = 16f;

    private static OverlayTextureRenderer canvas;

    private static FeatureConfiguration.Category selectedCategory = FeatureConfiguration.Category.COMBAT;
    private static FeatureConfiguration.FeatureEntry selectedModule = FeatureConfiguration.TRIGGER_BOT;
    private FeatureConfiguration.FeatureEntry expandedModule;
    private float expandProgress;
    private boolean collapsingSettings;
    private float listScroll;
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
    private boolean waitingForKey = false;
    private boolean draggingPanel = false;
    private double panelDragX;
    private double panelDragY;

    private int panelX() {
        int center = (this.width - PANEL_W) / 2;
        if (this.width < PANEL_W) return center;
        return Math.round(Math.max(0, Math.min(this.width - PANEL_W, center + FeatureConfiguration.menuOffsetX)));
    }

    private int panelY() {
        int center = (this.height - PANEL_H) / 2;
        if (this.height < PANEL_H) return center;
        return Math.round(Math.max(0, Math.min(this.height - PANEL_H, center + FeatureConfiguration.menuOffsetY)));
    }

    public FeatureMenuScreen() {
        super(Text.literal("Options"));
    }

    private float settingsHeight(FeatureConfiguration.FeatureEntry m) {
        if (m == FeatureConfiguration.TRIGGER_BOT) return 140f;
        if (m == FeatureConfiguration.AIM_ASSIST) return CombatSettingsController.getAimAssistSettingsHeight(0f);
        if (m == FeatureConfiguration.TARGET_ESP) return TargetEspFeature.getSettingsHeight(0f);
        if (m == FeatureConfiguration.AUTO_TOOL) return 36f;
        if (m == FeatureConfiguration.NAME_TAGS) return 36f;
        if (m == TestAura.entry) return TestAuraSettings.height();
        if (m == AutoSwapFeature.entry) return AutoSwapSettings.height();
        if (m == TestAura2.entry) return TestAura2Settings.height();
        if (m == TestSilentAura.entry) return TestSilentAuraSettings.height();
        if (m == SpinBotFeature.entry) return SpinBotFeature.settingsHeight();
        if (m == XRayFeature.entry) return XRaySettings.height();
        if (m == WexEsp.entry) return WexEsp.OPTIONS.height();
        if (m == NoOverlayFeature.entry) return NoOverlayFeature.HEIGHT;
        if (WexMotionSettings.forModule(m) != null) return WexMotionSettings.HEIGHT;
        if (m == FeatureConfiguration.WATERMARK) return WatermarkHud.getSettingsHeight(0f);
        if (m == FeatureConfiguration.NO_DELAY) return NoDelayFeature.getSettingsHeight(0f);
        if (m == FeatureConfiguration.TARGET_HUD) return TargetHud.getSettingsHeight(0f);
        if (m == FeatureConfiguration.AUCTION_HELPER) return AuctionHelperSettings.getHeight();
        if (m == FeatureConfiguration.ANCIENT_DEBRIS) return 72f;
        if (m == FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY
                || m == FeatureConfiguration.PLAYER_DIRECTION_INDICATOR) return 36f;
        return 0f;
    }

    private float rowHeight(FeatureConfiguration.FeatureEntry m) {
        return 28f + (m == expandedModule && settingsHeight(m)>0f ? (settingsHeight(m) + 34f) * expandProgress : 0f);
    }

    private float rowY(List<FeatureConfiguration.FeatureEntry> modules, int index) {
        float y = 48f - listScroll;
        for (int i = 0; i < index; i++) y += rowHeight(modules.get(i));
        return y;
    }

    private float settingsY(List<FeatureConfiguration.FeatureEntry> modules, FeatureConfiguration.FeatureEntry module) {
        int index = modules.indexOf(module);
        return index < 0 ? -1f : rowY(modules, index) + 54f;
    }

    private float maxListScroll(List<FeatureConfiguration.FeatureEntry> modules) {
        float height = 0f;
        for (FeatureConfiguration.FeatureEntry m : modules) height += rowHeight(m);
        return Math.max(0f, height - (PANEL_H - 56f));
    }

    private void clampListScroll(List<FeatureConfiguration.FeatureEntry> modules) {
        listScroll = Math.max(0f, Math.min(listScroll, maxListScroll(modules)));
    }

    @Override
    protected void init() {
        NameTagsSettings.cancelDrag();
        FriendsPanel.unfocus();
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
        CombatSettingsController.closeTriggerMenu();
        ModMetadataEditor.onOpen();
        canvasDirty = true;
        lastFrameNano = System.nanoTime();
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        float alpha = OverlayTextureRenderer.easeOutCubic(openAnim);
        // Мягкое затемнение игрового мира
        context.fillGradient(0, 0, this.width, this.height,
                new Color(0, 0, 0, Math.round(110 * alpha)).getRGB(),
                new Color(0, 0, 0, Math.round(110 * alpha)).getRGB());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (PanicController.isActive()) {
            super.close();
            return;
        }
        renderBackground(context, mouseX, mouseY, delta);

        if (canvas == null) {
            canvas = new OverlayTextureRenderer("video_overlay", CANVAS_W, CANVAS_H);
        } else {
            canvas.ensureSize(CANVAS_W, CANVAS_H);
        }

        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0f, (now - lastFrameNano) / 1_000_000_000f));
        lastFrameNano = now;

        int panelX = panelX();
        int panelY = panelY();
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
        long redrawInterval = 16_666_667L;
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
            return my >= 50 && my < 50 + FeatureConfiguration.Category.values().length * 32
                    ? 100 + (my - 50) / 32 : 1;
        }
        if (mx >= SIDEBAR_W && selectedCategory != FeatureConfiguration.Category.CAMOUFLAGE) {
            var modules = FeatureConfiguration.getEntriesByCategory(selectedCategory, searchText);
            float y = 48f - listScroll;
            for (int i = 0; i < modules.size(); i++) {
                if (my >= y && my < y + 28f) return 200 + i;
                y += rowHeight(modules.get(i));
            }
            if (expandedModule == null) return 2;
            return 1_000 + (mx / 6) * 100 + my / 6;
        }
        // Settings and camouflage controls have smaller hit targets.
        return 1_000 + (mx / 6) * 100 + my / 6;
    }

    private boolean updateAnimations(float dt, int mx, int my) {
        boolean animating = false;
        float speed = dt * 10f;
        if (expandedModule != null && collapsingSettings) {
            expandProgress = OverlayTextureRenderer.approach(expandProgress, 0f, dt * 14f);
            animating = true;
            if (expandProgress < 0.01f) {
                expandedModule = null;
                expandProgress = 0f;
                collapsingSettings = false;
            }
        } else if (expandedModule != null && expandProgress < 0.999f) {
            expandProgress = OverlayTextureRenderer.approach(expandProgress, 1f, dt * 12f);
            animating = true;
        }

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

        List<FeatureConfiguration.FeatureEntry> visibleMods = FeatureConfiguration.getEntriesByCategory(selectedCategory, searchText);
        FeatureConfiguration.FeatureEntry hoveredModule = null;
        if (selectedCategory != FeatureConfiguration.Category.CAMOUFLAGE && bindPopupModule == null
                && mx >= SIDEBAR_W + 6 && mx < PANEL_W - 10 && my >= 48 && my < PANEL_H - 8) {
            for (int i = 0; i < visibleMods.size(); i++) {
                float row = rowY(visibleMods, i);
                if (my >= row && my < row + 28f) {
                    hoveredModule = visibleMods.get(i);
                    break;
                }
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

        if (searchFocused || FriendsPanel.focused()) {
            long nowBlink = System.currentTimeMillis() / 500L;
            if (nowBlink != lastCursorBlink) {
                lastCursorBlink = nowBlink;
                animating = true;
            }
        }

        return animating;
    }

    private void drawGui(Graphics2D g, int mx, int my) {
        float r = CORNER_RADIUS + 4f;

        OverlayTextureRenderer.drawGlass(g, 0f, 0f, PANEL_W, PANEL_H, r, 1f, 1.2f);

        Shape outerClip = new RoundRectangle2D.Float(0, 0, PANEL_W, PANEL_H, r, r);
        Shape oldClip = g.getClip();
        g.clip(outerClip);

        g.setColor(new Color(10, 10, 10));
        g.fillRect(0, 0, SIDEBAR_W, PANEL_H);

        // Вертикальные разделительные линии (1px, ультратонкие и аккуратные)
        g.setColor(new Color(255, 255, 255, 16));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new Line2D.Float(SIDEBAR_W, 14, SIDEBAR_W, PANEL_H - 14));

        int rightColX = SIDEBAR_W + CENTER_W;

        // Compact brand mark, with the full header kept inside the icon rail.
        AffineTransform brandTransform = g.getTransform();
        g.translate(8f, 10f);
        g.scale(0.76, 0.76);
        OverlayTextureRenderer.drawEliteHeader(g, 0f, 26f);
        g.setTransform(brandTransform);

        if (searchText.isEmpty()) {
            OverlayTextureRenderer.drawGlassPill(g, 8f, catIndicatorY + 1f, SIDEBAR_W - 16f, 30f, 18f, 1f);
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(9f, catIndicatorY + 6f, 3f, 20f, 2f, 2f));
        }

        FeatureConfiguration.Category[] categories = FeatureConfiguration.Category.values();
        float catStartY = 50f;
        float catRowH = 32f;

        for (int i = 0; i < categories.length; i++) {
            FeatureConfiguration.Category cat = categories[i];
            float cy = catStartY + i * catRowH;
            boolean active = (selectedCategory == cat && (searchText.isEmpty() || cat == FeatureConfiguration.Category.FRIENDS));
            boolean hovered = bindPopupModule == null && mx >= 4 && mx < SIDEBAR_W - 4 && my >= cy && my < cy + catRowH;

            if (!active && hovered) {
                OverlayTextureRenderer.drawGlassPill(g, 8f, cy + 2f, SIDEBAR_W - 16f, catRowH - 4f, 9f, 0.2f);
            }

            Color iconColor = active ? new Color(250, 252, 255) : (hovered ? new Color(210, 220, 240) : new Color(130, 138, 155));
            Color textColor = active ? new Color(255, 255, 255) : (hovered ? new Color(225, 232, 245) : new Color(140, 148, 164));
            Color countColor = active ? new Color(195, 210, 235) : new Color(105, 112, 128);

            float iconX = (SIDEBAR_W - 11f) / 2f;
            float iconY = cy + 10f;
            switch (cat) {
                case COMBAT -> OverlayTextureRenderer.drawCombatIcon(g, iconX, iconY, iconColor);
                case VISUALS -> OverlayTextureRenderer.drawVisualsIcon(g, iconX, iconY, iconColor);
                case MISC -> OverlayTextureRenderer.drawMiscIcon(g, iconX, iconY, iconColor);
                case TEST -> {
                    g.setColor(iconColor);
                    g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
                    g.drawString("TEST", (SIDEBAR_W - g.getFontMetrics().stringWidth("TEST")) / 2f, cy + 20f);
                }
                case AUTO_PVE -> OverlayTextureRenderer.drawPveIcon(g, iconX, iconY, iconColor);
                case HUD -> OverlayTextureRenderer.drawHudIcon(g, iconX, iconY, iconColor);
                case CAMOUFLAGE -> OverlayTextureRenderer.drawCamouflageIcon(g, iconX, iconY, iconColor);
                case FRIENDS -> {
                    FriendsPanel.drawIcon(g,iconX-2,iconY-4,iconColor);
                }
            }

        }

        // --- ЦЕНТРАЛЬНАЯ КОЛОНКА (ПОИСК И МОДУЛИ) ---
        float searchX = SIDEBAR_W + 12f;
        float searchY = 12f;
        float searchW = CONTENT_W - 24f;
        float searchH = 26f;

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
            g.drawString(selectedCategory==FeatureConfiguration.Category.FRIENDS?"Поиск друзей...":EncryptedStrings.SEARCH_PH(), searchX + 26f, searchY + 17.5f);
        } else {
            g.setColor(new Color(248, 250, 255));
            String cursor = (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0) ? "|" : "";
            g.drawString(searchText + cursor, searchX + 26f, searchY + 17.5f);
        }

        if (selectedCategory == FeatureConfiguration.Category.FRIENDS) {
            FriendsPanel.draw(g,mx,my,SIDEBAR_W,CONTENT_W,searchText);
        } else if (selectedCategory == FeatureConfiguration.Category.CAMOUFLAGE && searchText.isEmpty()) {
            ModMetadataEditor.drawCenter(g, mx, my, SIDEBAR_W, CENTER_W);
            ModMetadataEditor.drawRight(g, rightColX, RIGHT_W, PANEL_W, PANEL_H);
        } else {
            List<FeatureConfiguration.FeatureEntry> modules = FeatureConfiguration.getEntriesByCategory(selectedCategory, searchText);
            clampListScroll(modules);
            String totalStr = String.valueOf(modules.size());
            g.setFont(OverlayTextureRenderer.FONT_SMALL);
            g.setColor(new Color(125, 135, 150));
            int tw = g.getFontMetrics().stringWidth(totalStr);
            g.drawString(totalStr, searchX + searchW - 10f - tw, searchY + 17.5f);

            float modRowH = 28f;
            float cEase = OverlayTextureRenderer.easeOutCubic(categorySwitchAnim);
            float listSlideOffset = (1f - cEase) * 6f;
            Shape listClip = g.getClip();
            g.clip(new Rectangle2D.Float(SIDEBAR_W + 4f, 44f, CONTENT_W - 8f, PANEL_H - 52f));

            for (int i = 0; i < modules.size(); i++) {
                FeatureConfiguration.FeatureEntry m = modules.get(i);
                float myRow = rowY(modules, i) + listSlideOffset;
                boolean isSelected = (expandedModule == m);
                float tAnim = m.toggleAnim;
                float hAnim = m.hoverAnim;

                float rowLight = Math.min(1f, 0.28f * hAnim + (isSelected ? 0.3f : 0f));
                if (rowLight > 0.01f || tAnim > 0.01f) {
                    OverlayTextureRenderer.drawGlassPill(g, SIDEBAR_W + 8f, myRow + 1f, CONTENT_W - 16f, modRowH - 2f, 18f, rowLight);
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

                if (isSelected && settingsHeight(m) > 0f && expandProgress > 0.01f) {
                    float settingY = myRow + 54f;
                    Shape expandedClip = g.getClip();
                    g.clip(new Rectangle2D.Float(SIDEBAR_W + 16f, myRow + 28f,
                            CONTENT_W - 32f, (settingsHeight(m) + 34f) * expandProgress));
                    g.setColor(new Color(13, 13, 13));
                    g.fill(new RoundRectangle2D.Float(SIDEBAR_W + 16f, myRow + 30f,
                            CONTENT_W - 32f, settingsHeight(m) + 30f, 9f, 9f));
                    drawExpandedSettings(g, mx, my, m, settingY);
                    g.setClip(expandedClip);
                }
            }
            if (bindPopupModule == null && expandedModule == FeatureConfiguration.WATERMARK
                    && modules.contains(expandedModule)) {
                WatermarkHud.drawMenuOverlay(g, mx, my, SIDEBAR_W + 28f,
                        CONTENT_W - 56f, settingsY(modules, expandedModule));
            }
            g.setClip(listClip);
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
            String title = "Клавиша: " + activePopMod.getName();
            int tWidth = g.getFontMetrics().stringWidth(title);
            g.drawString(title, popX + (popW - tWidth) / 2f, popY + 24f);

            float keyBoxX = popX + 20f;
            float keyBoxY = popY + 36f;
            float keyBoxW = popW - 40f;
            float keyBoxH = 32f;

            float wp = waitingForKey ? 1f : 0f;
            OverlayTextureRenderer.drawGlassPill(g, keyBoxX, keyBoxY, keyBoxW, keyBoxH, 12f, waitingForKey ? 0.35f + 0.4f * wp : 0.05f);

            String keyText = waitingForKey
                    ? EncryptedStrings.PRESS_KEY()
                    : ("Клавиша: " + FeatureConfiguration.getKeyName(activePopMod.keybind));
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

    private void drawExpandedSettings(Graphics2D g, int mx, int my,
                                      FeatureConfiguration.FeatureEntry module, float y) {
        float rx = SIDEBAR_W + 28f;
        float rw = CONTENT_W - 56f;
        if (module == FeatureConfiguration.ANCIENT_DEBRIS) {
            VisualFeatureSettings.drawFtAncientSettings(g, rx, rw, y);
        } else if (module == FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY) {
            VisualFeatureSettings.drawInvisibleSeeSettings(g, rx, rw, y);
        } else if (module == FeatureConfiguration.PLAYER_DIRECTION_INDICATOR) {
            PlayerDirectionIndicator.drawSettings(g, rx, rw, y);
        } else if (module == FeatureConfiguration.TRIGGER_BOT) {
            CombatSettingsController.drawTriggerSettings(g, mx, my, rx, rw, y, bindPopupModule != null);
        } else if (module == FeatureConfiguration.AIM_ASSIST) {
            CombatSettingsController.drawAimAssistSettings(g, mx, my, rx, rw, y, bindPopupModule != null);
            if (bindPopupModule == null) CombatSettingsController.drawAimTargetMenuOverlay(g, mx, my, rx, rw, y);
        } else if (module == FeatureConfiguration.TARGET_ESP) {
            TargetEspFeature.drawSettings(g, mx, my, rx, rw, y, bindPopupModule != null);
        } else if (module == AutoSwapFeature.entry) {
            AutoSwapSettings.draw(g,mx,my,rx,rw,y);
        } else if (module == FeatureConfiguration.AUTO_TOOL) {
            AutoToolSettings.draw(g,rx,rw,y);
        } else if (module == TestAura.entry) {
            TestAuraSettings.draw(g, rx, y);
        } else if (module == TestAura2.entry) {
            TestAura2Settings.draw(g, rx, y);
        } else if (module == TestSilentAura.entry) {
            TestSilentAuraSettings.draw(g, rx, y);
        } else if (module == SpinBotFeature.entry) {
            SpinBotFeature.draw(g, rx, rw, y);
        } else if (module == XRayFeature.entry) {
            XRaySettings.draw(g, rx, y);
        } else if (module == WexEsp.entry) {
            WexEsp.OPTIONS.draw(g, rx, rw, y);
        } else if (module == NoOverlayFeature.entry) {
            NoOverlayFeature.draw(g, rx, rw, y);
        } else if (WexMotionSettings.forModule(module) != null) {
            WexMotionSettings.draw(WexMotionSettings.forModule(module), g, rx, rw, y);
        } else if (module == FeatureConfiguration.NAME_TAGS) {
            NameTagsSettings.draw(g,rx,rw,y);
        } else if (module == FeatureConfiguration.WATERMARK) {
            WatermarkHud.drawSettings(g, mx, my, rx, rw, y);
        } else if (module == FeatureConfiguration.NO_DELAY) {
            NoDelayFeature.drawSettings(g, rx, rw, y);
        } else if (module == FeatureConfiguration.TARGET_HUD) {
            TargetHud.drawSettings(g, mx, my, rx, rw, y);
        } else if (module == FeatureConfiguration.AUCTION_HELPER) {
            AuctionHelperSettings.draw(g, rx, rw, y);
        }
    }
    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        canvasDirty = true;
        int panelX = panelX();
        int panelY = panelY();
        double mx = click.x() - panelX;
        double my = click.y() - panelY;
        int button = click.button();

        if (button == 0 && bindPopupModule == null && mx >= 0 && mx < SIDEBAR_W && my >= 0 && my < 46f) {
            draggingPanel = true;
            panelDragX = mx;
            panelDragY = my;
            return true;
        }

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

        float searchX = SIDEBAR_W + 12f;
        float searchY = 12f;
        float searchW = CONTENT_W - 24f;
        float searchH = 26f;
        if (mx >= searchX && mx <= searchX + searchW && my >= searchY && my <= searchY + searchH) {
            searchFocused = true;
            FriendsPanel.unfocus();
            ModMetadataEditor.unfocus();
            if (button == 1) searchText = "";
            clampListScroll(FeatureConfiguration.getEntriesByCategory(selectedCategory, searchText));
            return true;
        }
        searchFocused = false;

        FeatureConfiguration.Category[] categories = FeatureConfiguration.Category.values();
        for (int i = 0; i < categories.length; i++) {
            float cy = 50f + i * 32f;
            if (mx >= 4 && mx < SIDEBAR_W - 4 && my >= cy && my < cy + 32f) {
                if (selectedCategory != categories[i]) {
                    selectedCategory = categories[i];
                    categorySwitchAnim = 0f;
                    searchText = "";
                    expandedModule = null;
                    collapsingSettings = false;
                    expandProgress = 0f;
                    AuctionHelperSettings.unfocus();
                    listScroll = 0f;
                    TargetEspFeature.closeModeMenu();
                    WatermarkHud.closeMenu();
                    CombatSettingsController.closeAimTargetMenu();
                    CombatSettingsController.closeTriggerMenu();
                    ModMetadataEditor.unfocus();
                    FriendsPanel.unfocus();
                }
                return true;
            }
        }

        if (selectedCategory == FeatureConfiguration.Category.FRIENDS) return FriendsPanel.click(mx,my,button,SIDEBAR_W,CONTENT_W);
        if (selectedCategory == FeatureConfiguration.Category.CAMOUFLAGE && searchText.isEmpty()) {
            return ModMetadataEditor.mouseClicked(mx, my, button, SIDEBAR_W, CENTER_W);
        }

        List<FeatureConfiguration.FeatureEntry> modules = FeatureConfiguration.getEntriesByCategory(selectedCategory, searchText);
        clampListScroll(modules);
        if (expandedModule != null && modules.contains(expandedModule)) {
            float sy = settingsY(modules, expandedModule);
            float rx = SIDEBAR_W + 28f;
            float rw = CONTENT_W - 56f;
            if (expandedModule == FeatureConfiguration.TARGET_ESP
                    && TargetEspFeature.handleModeMenuClick(mx, my, rx, rw, sy)) return true;
            if (expandedModule == FeatureConfiguration.WATERMARK
                    && WatermarkHud.handleMenuClick(mx, my, button, rx, rw, sy)) return true;
            if (button == 0 && expandedModule == FeatureConfiguration.AIM_ASSIST
                    && CombatSettingsController.handleAimTargetMenuClick(mx, my, rx, rw, sy)) return true;
        }
        if (mx < SIDEBAR_W + 6 || mx >= PANEL_W - 10 || my < 48f || my >= PANEL_H - 8f) {
            return super.mouseClicked(click, doubled);
        }

        for (int i = 0; i < modules.size(); i++) {
            FeatureConfiguration.FeatureEntry m = modules.get(i);
            float row = rowY(modules, i);
            if (my >= row && my < row + 28f) {
                if (button == 0 && mx <= SIDEBAR_W + 28f) {
                    m.favorite = !m.favorite;
                    FeatureConfiguration.save();
                } else if (button == 0) {
                    m.toggle();
                    selectedModule = m;
                } else if (button == 1) {
                    if(settingsHeight(m)<=0f)return true;
                    if (expandedModule == m && !collapsingSettings) {
                        collapsingSettings = true;
                    } else if (expandedModule == m) {
                        collapsingSettings = false;
                    } else {
                        expandedModule = m;
                        expandProgress = 0f;
                        collapsingSettings = false;
                    }
                    AuctionHelperSettings.unfocus();
                    selectedModule = m;
                    TargetEspFeature.closeModeMenu();
                    WatermarkHud.closeMenu();
                    CombatSettingsController.closeAimTargetMenu();
                    CombatSettingsController.closeTriggerMenu();
                    clampListScroll(modules);
                } else if (button == 2) {
                    selectedModule = m;
                    bindPopupModule = m;
                    waitingForKey = true;
                }
                return true;
            }
        }

        if (expandedModule != null && !collapsingSettings && expandProgress > 0.95f && modules.contains(expandedModule)) {
            float sy = settingsY(modules, expandedModule);
            if (my >= sy - 6f && my < sy + settingsHeight(expandedModule) + 6f) {
                float rx = SIDEBAR_W + 28f;
                float rw = CONTENT_W - 56f;
                if (expandedModule == FeatureConfiguration.ANCIENT_DEBRIS)
                    return button == 0 && VisualFeatureSettings.mouseClicked(mx, my, rx, rw, sy);
                if (expandedModule == FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY)
                    return VisualFeatureSettings.mouseClickedInvis(mx, my, rx, rw, sy);
                if (expandedModule == FeatureConfiguration.PLAYER_DIRECTION_INDICATOR)
                    return PlayerDirectionIndicator.mouseClicked(mx, my, rx, rw, sy);
                if (expandedModule == FeatureConfiguration.TRIGGER_BOT)
                    return button == 0 && CombatSettingsController.mouseClickedTrigger(mx, my, rx, rw, sy);
                if (expandedModule == FeatureConfiguration.AIM_ASSIST)
                    return CombatSettingsController.mouseClickedAimAssist(mx, my, rx, rw, sy);
                if (expandedModule == FeatureConfiguration.TARGET_ESP)
                    return TargetEspFeature.mouseClicked(mx, my, rx, rw, sy);
                if (expandedModule == FeatureConfiguration.AUTO_TOOL)
                    return AutoToolSettings.click(mx,my,button,rx,rw,sy);
                if (expandedModule == TestAura.entry) return TestAuraSettings.click(mx, my, button, rx, sy);
                if (expandedModule == AutoSwapFeature.entry) return AutoSwapSettings.click(mx,my,button,rx,rw,sy);
                if (expandedModule == TestAura2.entry) return TestAura2Settings.click(mx, my, button, rx, sy);
                if (expandedModule == TestSilentAura.entry) return TestSilentAuraSettings.click(mx, my, button, rx, sy);
                if (expandedModule == SpinBotFeature.entry) return SpinBotFeature.click(mx, my, button, rx, rw, sy);
                if (expandedModule == XRayFeature.entry) return XRaySettings.click(mx, my, button, rx, sy);
                if (expandedModule == WexEsp.entry) return WexEsp.OPTIONS.click(mx, my, button, rx, rw, sy);
                if (expandedModule == NoOverlayFeature.entry) return NoOverlayFeature.click(mx, my, button, rx, rw, sy);
                var motionStyles = WexMotionSettings.forModule(expandedModule);
                if (motionStyles != null) return WexMotionSettings.click(motionStyles, mx, my, button, rx, rw, sy);
                if (expandedModule == FeatureConfiguration.NAME_TAGS)
                    return NameTagsSettings.click(mx,my,button,rx,rw,sy);
                if (expandedModule == FeatureConfiguration.TARGET_HUD)
                    return TargetHud.mouseClicked(mx, my, rx, rw, sy);
                if (expandedModule == FeatureConfiguration.NO_DELAY)
                    return NoDelayFeature.mouseClicked(mx, my, button, rx, rw, sy);
                if (expandedModule == FeatureConfiguration.AUCTION_HELPER)
                    return AuctionHelperSettings.click(mx, my, rx, rw, sy);
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        redrawPending = true;
        if (draggingPanel) {
            int centerX = (this.width - PANEL_W) / 2;
            int centerY = (this.height - PANEL_H) / 2;
            if (this.width >= PANEL_W) FeatureConfiguration.menuOffsetX =
                    (float) Math.max(-centerX, Math.min(this.width - PANEL_W - centerX, click.x() - panelDragX - centerX));
            if (this.height >= PANEL_H) FeatureConfiguration.menuOffsetY =
                    (float) Math.max(-centerY, Math.min(this.height - PANEL_H - centerY, click.y() - panelDragY - centerY));
            return true;
        }
        int panelX = panelX();
        double mx = click.x() - panelX;
        float rx = SIDEBAR_W + 28f;
        float rw = CONTENT_W - 56f;
        if (expandedModule == FeatureConfiguration.ANCIENT_DEBRIS && VisualFeatureSettings.mouseDragged(mx, rx, rw)) return true;
        if (expandedModule == FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY && VisualFeatureSettings.mouseDraggedInvis(mx, rx, rw)) return true;
        if (expandedModule == FeatureConfiguration.PLAYER_DIRECTION_INDICATOR && PlayerDirectionIndicator.mouseDragged(mx, rx, rw)) return true;
        if (expandedModule == FeatureConfiguration.TRIGGER_BOT && CombatSettingsController.mouseDraggedTrigger(mx, rx, rw)) return true;
        if (expandedModule == FeatureConfiguration.AIM_ASSIST && CombatSettingsController.mouseDraggedAimAssist(mx, rx, rw)) return true;
        if (expandedModule == FeatureConfiguration.TARGET_ESP && TargetEspFeature.mouseDragged(mx, rx, rw)) return true;
        if (expandedModule == FeatureConfiguration.NAME_TAGS && NameTagsSettings.drag(mx,rx,rw)) return true;
        if (expandedModule == FeatureConfiguration.NO_DELAY && NoDelayFeature.mouseDragged(mx, rx, rw)) return true;
        if (expandedModule == FeatureConfiguration.AUCTION_HELPER && AuctionHelperSettings.drag(mx, rx, rw)) return true;
        if (expandedModule == SpinBotFeature.entry && SpinBotFeature.mouseDragged(mx, rx, rw)) return true;
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        canvasDirty = true;
        if (draggingPanel) {
            draggingPanel = false;
            FeatureConfiguration.save();
            return true;
        }
        if (VisualFeatureSettings.mouseReleased()) return true;
        if (VisualFeatureSettings.mouseReleasedInvis()) return true;
        if (PlayerDirectionIndicator.mouseReleased()) return true;
        if (CombatSettingsController.mouseReleased()) return true;
        if (TargetEspFeature.mouseReleased()) return true;
        if (NameTagsSettings.release()) return true;
        if (NoDelayFeature.mouseReleased()) return true;
        if (AuctionHelperSettings.release()) return true;
        if (SpinBotFeature.mouseReleased()) return true;
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if(selectedCategory==FeatureConfiguration.Category.FRIENDS) { FriendsPanel.scroll(verticalAmount); canvasDirty=true; return true; }
        double mx = mouseX - panelX();
        double my = mouseY - panelY();
        if (bindPopupModule != null || selectedCategory == FeatureConfiguration.Category.CAMOUFLAGE) {
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        List<FeatureConfiguration.FeatureEntry> modules = FeatureConfiguration.getEntriesByCategory(selectedCategory, searchText);
        if (expandedModule == FeatureConfiguration.TARGET_ESP && modules.contains(expandedModule)) {
            float sy = settingsY(modules, expandedModule);
            if (TargetEspFeature.scrollModeMenu(mx, my, verticalAmount,
                    SIDEBAR_W + 28f, CONTENT_W - 56f, sy)) {
                canvasDirty = true;
                return true;
            }
        }
        if (expandedModule == FeatureConfiguration.WATERMARK && modules.contains(expandedModule)) {
            float sy = settingsY(modules, expandedModule);
            if (WatermarkHud.scrollMenu(mx, my, verticalAmount,
                    SIDEBAR_W + 28f, CONTENT_W - 56f, sy)) {
                canvasDirty = true;
                return true;
            }
        }
        if (mx >= SIDEBAR_W && mx < PANEL_W && my >= 44f && my < PANEL_H - 8f) {
            listScroll = Math.max(0f, Math.min(maxListScroll(modules), listScroll - (float) verticalAmount * 32f));
            canvasDirty = true;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        canvasDirty = true;
        int key = input.key();
        int mods = input.modifiers();
        if(selectedCategory==FeatureConfiguration.Category.FRIENDS && FriendsPanel.key(key,mods,
                key==GLFW.GLFW_KEY_V && (mods & GLFW.GLFW_MOD_CONTROL)!=0 ? client.keyboard.getClipboard() : "")) return true;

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

        if (expandedModule == AutoSwapFeature.entry && AutoSwapSettings.keyPressed(key)) return true;
        if (expandedModule == FeatureConfiguration.AUCTION_HELPER && AuctionHelperSettings.keyPressed(key)) return true;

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
        if(selectedCategory==FeatureConfiguration.Category.FRIENDS && input.isValidChar() && FriendsPanel.type(input.asString()))return true;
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
        if (expandedModule == FeatureConfiguration.AUCTION_HELPER && input.isValidChar()
                && AuctionHelperSettings.charTyped(input.asString())) return true;
        return super.charTyped(input);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
