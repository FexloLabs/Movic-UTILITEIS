package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class CosmeticsFeature {
    // Списки доступных косметических предметов
    public static final String[] WINGS_NAMES = {
            "Angel Wings", "Baby Dragon", "Bro9i Trident", "Dark Wings",
            "Blue Dragon", "Easter Wings", "Fluger Wings", "Ghoul Wings",
            "Pulse Wings", "Rocker Wings", "Spider Wings", "Vulcano Wings", "Wota Wings"
    };

    public static final String[] CAPES_NAMES = {
            "Akvi4 Cape", "Bro9i Cape", "Dark Cape", "Diamond Sword",
            "Fluger Cape", "Glitch Cape", "Sweatgod Cape", "Pulse Cape"
    };

    public static final String[] HATS_NAMES = {
            "Пингвин", "Броненосец", "Медведь", "Маска Bro9i",
            "Цыпленок", "Лягушка", "Листик", "Нимб", "Овечка"
    };

    public static final String[] PETS_NAMES = {
            "Ангелочек", "Пчелка", "Алмазный пет", "Тортик",
            "Демоненок", "Редиска", "Fluger Pet"
    };

    public static final String[] BODYWEAR_NAMES = {
            "Катана на спину", "Рюкзак Лягушка", "Рюкзак Стрит",
            "Рюкзак Спорт", "Рюкзак Тактик"
    };

    public static final String[] EMOTES_NAMES = {
            "Backflip", "Kazotsky Kick", "Clap", "Dab",
            "Dance 1", "Dance 2", "Die", "Facepalm", "Twerk"
    };

    private static boolean draggingSlider = false;
    private static int activeSliderId = 0; // 1: wingScale, 2: wingSpeed, 3: hatScale, 4: petDist
    private static float animWingScale = -1f;
    private static float animWingSpeed = -1f;
    private static float animPetDist = -1f;
    private static float animHatScale = -1f;

    // Анимация активной эмоции
    private static long emoteStartMs = 0L;
    private static String activeEmoteName = null;

    private CosmeticsFeature() {}

    public static void registerEntries() {
        FeatureConfiguration.COSMETICS_WINGS = new FeatureConfiguration.FeatureEntry(
                FeatureIds.COSMETICS_WINGS, FeatureConfiguration.Category.COSMETICS, false, -1, null);
        FeatureConfiguration.COSMETICS_CAPES = new FeatureConfiguration.FeatureEntry(
                FeatureIds.COSMETICS_CAPES, FeatureConfiguration.Category.COSMETICS, false, -1, null);
        FeatureConfiguration.COSMETICS_HATS = new FeatureConfiguration.FeatureEntry(
                FeatureIds.COSMETICS_HATS, FeatureConfiguration.Category.COSMETICS, false, -1, null);
        FeatureConfiguration.COSMETICS_PETS = new FeatureConfiguration.FeatureEntry(
                FeatureIds.COSMETICS_PETS, FeatureConfiguration.Category.COSMETICS, false, -1, null);
        FeatureConfiguration.COSMETICS_BODYWEAR = new FeatureConfiguration.FeatureEntry(
                FeatureIds.COSMETICS_BODYWEAR, FeatureConfiguration.Category.COSMETICS, false, -1, null);
        FeatureConfiguration.COSMETICS_EMOTES = new FeatureConfiguration.FeatureEntry(
                FeatureIds.COSMETICS_EMOTES, FeatureConfiguration.Category.COSMETICS, false, -1, null);

        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.COSMETICS_WINGS);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.COSMETICS_CAPES);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.COSMETICS_HATS);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.COSMETICS_PETS);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.COSMETICS_BODYWEAR);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.COSMETICS_EMOTES);
    }

    public static void playEmote(String emote) {
        activeEmoteName = emote;
        emoteStartMs = System.currentTimeMillis();
    }

    public static String activeEmote() {
        if (activeEmoteName == null || System.currentTimeMillis() - emoteStartMs > 5000L) return null;
        return activeEmoteName;
    }

    public static float emoteTime() {
        return (System.currentTimeMillis() - emoteStartMs) / 1000f;
    }

    public static void updateAnimations(float dt) {
        float speed = dt * 18f;

        float targetWingScale = (FeatureConfiguration.wingScale - 0.5f) / (2.5f - 0.5f);
        targetWingScale = Math.max(0f, Math.min(1f, targetWingScale));
        animWingScale = (animWingScale < 0f) ? targetWingScale : OverlayTextureRenderer.approach(animWingScale, targetWingScale, speed);

        float targetWingSpeed = (FeatureConfiguration.wingSpeed - 0.5f) / (3.0f - 0.5f);
        targetWingSpeed = Math.max(0f, Math.min(1f, targetWingSpeed));
        animWingSpeed = (animWingSpeed < 0f) ? targetWingSpeed : OverlayTextureRenderer.approach(animWingSpeed, targetWingSpeed, speed);

        float targetHatScale = (FeatureConfiguration.hatScale - 0.5f) / (2.0f - 0.5f);
        targetHatScale = Math.max(0f, Math.min(1f, targetHatScale));
        animHatScale = (animHatScale < 0f) ? targetHatScale : OverlayTextureRenderer.approach(animHatScale, targetHatScale, speed);

        float targetPetDist = (FeatureConfiguration.petDistance - 0.5f) / (3.0f - 0.5f);
        targetPetDist = Math.max(0f, Math.min(1f, targetPetDist));
        animPetDist = (animPetDist < 0f) ? targetPetDist : OverlayTextureRenderer.approach(animPetDist, targetPetDist, speed);
    }

    public static float drawSettings(Graphics2D g, int mx, int my, float rx, float rw, float startY,
                                     FeatureConfiguration.FeatureEntry module, boolean popupOpen) {
        float y = startY;

        if (module == FeatureConfiguration.COSMETICS_WINGS) {
            y = drawItemSelector(g, mx, my, rx, rw, y, "Модель крыльев", WINGS_NAMES, FeatureConfiguration.selectedWingIndex, popupOpen);
            y = drawSlider(g, rx, rw, y, "Масштаб крыльев",
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.wingScale),
                    animWingScale, activeSliderId == 1);
            y = drawSlider(g, rx, rw, y, "Скорость взмахов",
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.wingSpeed),
                    animWingSpeed, activeSliderId == 2);
        } else if (module == FeatureConfiguration.COSMETICS_CAPES) {
            y = drawItemSelector(g, mx, my, rx, rw, y, "Выбор плаща", CAPES_NAMES, FeatureConfiguration.selectedCapeIndex, popupOpen);

            // Кнопка Физика развевания
            float btnH = 24f;
            boolean hov = !popupOpen && mx >= rx && mx <= rx + rw && my >= y && my <= y + btnH;
            OverlayTextureRenderer.drawGlassPill(g, rx, y, rw, btnH, 7f, FeatureConfiguration.capePhysics ? 0.85f : (hov ? 0.3f : 0.12f));

            g.setFont(OverlayTextureRenderer.FONT_SMALL);
            g.setColor(FeatureConfiguration.capePhysics ? Color.WHITE : new Color(175, 185, 205));
            String text = "Физика развевания: " + (FeatureConfiguration.capePhysics ? "Включена" : "Отключена");
            int tw = g.getFontMetrics().stringWidth(text);
            g.drawString(text, rx + (rw - tw) / 2f, y + 16f);
            y += btnH + 12f;
        } else if (module == FeatureConfiguration.COSMETICS_HATS) {
            y = drawItemSelector(g, mx, my, rx, rw, y, "Головной убор", HATS_NAMES, FeatureConfiguration.selectedHatIndex, popupOpen);
            y = drawSlider(g, rx, rw, y, "Размер шляпы",
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.hatScale),
                    animHatScale, activeSliderId == 3);
        } else if (module == FeatureConfiguration.COSMETICS_PETS) {
            y = drawItemSelector(g, mx, my, rx, rw, y, "Выбор питомца", PETS_NAMES, FeatureConfiguration.selectedPetIndex, popupOpen);
            y = drawSlider(g, rx, rw, y, "Дистанция орбиты",
                    String.format(Locale.ROOT, "%.1fm", FeatureConfiguration.petDistance),
                    animPetDist, activeSliderId == 4);
        } else if (module == FeatureConfiguration.COSMETICS_BODYWEAR) {
            y = drawItemSelector(g, mx, my, rx, rw, y, "Предмет на спину", BODYWEAR_NAMES, FeatureConfiguration.selectedBodywearIndex, popupOpen);
        } else if (module == FeatureConfiguration.COSMETICS_EMOTES) {
            y = drawItemSelector(g, mx, my, rx, rw, y, "Выбор эмоции", EMOTES_NAMES, FeatureConfiguration.selectedEmoteIndex, popupOpen);

            // Кнопка воспроизведения
            float btnH = 26f;
            boolean hov = !popupOpen && mx >= rx && mx <= rx + rw && my >= y && my <= y + btnH;
            OverlayTextureRenderer.drawGlassPill(g, rx, y, rw, btnH, 8f, hov ? 0.9f : 0.45f);

            g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
            g.setColor(Color.WHITE);
            String playText = "Воспроизвести: " + EMOTES_NAMES[FeatureConfiguration.selectedEmoteIndex];
            int tw = g.getFontMetrics().stringWidth(playText);
            g.drawString(playText, rx + (rw - tw) / 2f, y + 17f);
            y += btnH + 12f;
        }

        return y;
    }

    private static float drawItemSelector(Graphics2D g, int mx, int my, float rx, float rw, float y,
                                          String label, String[] items, int selectedIdx, boolean popupOpen) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(label, rx, y);

        String curName = (selectedIdx >= 0 && selectedIdx < items.length) ? items[selectedIdx] : "Нет";
        int nameW = g.getFontMetrics().stringWidth(curName);
        g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
        g.drawString(curName, rx + rw - nameW, y);

        float btnY = y + 8f;
        float btnH = 24f;
        float navW = 24f;

        // Кнопка Влево
        boolean hovLeft = !popupOpen && mx >= rx && mx <= rx + navW && my >= btnY && my <= btnY + btnH;
        OverlayTextureRenderer.drawGlassPill(g, rx, btnY, navW, btnH, 6f, hovLeft ? 0.4f : 0.15f);
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(Color.WHITE);
        g.drawString("<", rx + 9f, btnY + 16f);

        // Центральная плашка с текущим предметом
        float centerW = rw - navW * 2f - 8f;
        float centerX = rx + navW + 4f;
        OverlayTextureRenderer.drawGlassPill(g, centerX, btnY, centerW, btnH, 6f, 0.22f);
        g.setFont(OverlayTextureRenderer.FONT_SMALL);
        g.setColor(new Color(240, 245, 255));
        int strW = g.getFontMetrics().stringWidth(curName);
        g.drawString(curName, centerX + (centerW - strW) / 2f, btnY + 16f);

        // Кнопка Вправо
        float rightX = rx + rw - navW;
        boolean hovRight = !popupOpen && mx >= rightX && mx <= rightX + navW && my >= btnY && my <= btnY + btnH;
        OverlayTextureRenderer.drawGlassPill(g, rightX, btnY, navW, btnH, 6f, hovRight ? 0.4f : 0.15f);
        g.setColor(Color.WHITE);
        g.drawString(">", rightX + 9f, btnY + 16f);

        return btnY + btnH + 14f;
    }

    private static float drawSlider(Graphics2D g, float rx, float rw, float y,
                                    String label, String valueStr, float animPct, boolean dragging) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(label, rx, y);

        int vw = g.getFontMetrics().stringWidth(valueStr);
        g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
        g.drawString(valueStr, rx + rw - vw, y);

        float sliderY = y + 8f;
        float sliderH = 6f;
        g.setColor(new Color(0, 0, 0, 75));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));
        g.setColor(new Color(255, 255, 255, 18));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

        float pct = Math.max(0f, Math.min(1f, animPct));
        float fillW = rw * pct;
        if (fillW > 0.5f) {
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));
        }

        float thumbR = dragging ? 13f : 11f;
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

        return y + 36f;
    }

    public static boolean mouseClicked(double mx, double my, float rx, float rw, float startY,
                                       FeatureConfiguration.FeatureEntry module) {
        float y = startY;

        if (module == FeatureConfiguration.COSMETICS_WINGS) {
            if (handleItemSelectorClick(mx, my, rx, rw, y, WINGS_NAMES.length, 0)) return true;
            y += 46f;
            if (checkSlider(mx, my, rx, rw, y, 1)) return true;
            y += 36f;
            if (checkSlider(mx, my, rx, rw, y, 2)) return true;
            return false;
        } else if (module == FeatureConfiguration.COSMETICS_CAPES) {
            if (handleItemSelectorClick(mx, my, rx, rw, y, CAPES_NAMES.length, 1)) return true;
            y += 46f;
            float btnH = 24f;
            if (mx >= rx && mx <= rx + rw && my >= y && my <= y + btnH) {
                FeatureConfiguration.capePhysics = !FeatureConfiguration.capePhysics;
                FeatureConfiguration.save();
                return true;
            }
            return false;
        } else if (module == FeatureConfiguration.COSMETICS_HATS) {
            if (handleItemSelectorClick(mx, my, rx, rw, y, HATS_NAMES.length, 2)) return true;
            y += 46f;
            if (checkSlider(mx, my, rx, rw, y, 3)) return true;
            return false;
        } else if (module == FeatureConfiguration.COSMETICS_PETS) {
            if (handleItemSelectorClick(mx, my, rx, rw, y, PETS_NAMES.length, 3)) return true;
            y += 46f;
            if (checkSlider(mx, my, rx, rw, y, 4)) return true;
            return false;
        } else if (module == FeatureConfiguration.COSMETICS_BODYWEAR) {
            return handleItemSelectorClick(mx, my, rx, rw, y, BODYWEAR_NAMES.length, 4);
        } else if (module == FeatureConfiguration.COSMETICS_EMOTES) {
            if (handleItemSelectorClick(mx, my, rx, rw, y, EMOTES_NAMES.length, 5)) return true;
            y += 46f;
            float btnH = 26f;
            if (mx >= rx && mx <= rx + rw && my >= y && my <= y + btnH) {
                playEmote(EMOTES_NAMES[FeatureConfiguration.selectedEmoteIndex]);
                return true;
            }
            return false;
        }
        return false;
    }

    private static boolean handleItemSelectorClick(double mx, double my, float rx, float rw, float y, int maxCount, int type) {
        float btnY = y + 8f;
        float btnH = 24f;
        float navW = 24f;
        if (my >= btnY && my <= btnY + btnH) {
            // Клик влево
            if (mx >= rx && mx <= rx + navW) {
                changeIndex(type, -1, maxCount);
                return true;
            }
            // Клик вправо
            float rightX = rx + rw - navW;
            if (mx >= rightX && mx <= rightX + navW) {
                changeIndex(type, 1, maxCount);
                return true;
            }
        }
        return false;
    }

    private static void changeIndex(int type, int delta, int maxCount) {
        switch (type) {
            case 0 -> {
                int cur = FeatureConfiguration.selectedWingIndex + delta;
                if (cur < 0) cur = maxCount - 1;
                if (cur >= maxCount) cur = 0;
                FeatureConfiguration.selectedWingIndex = cur;
            }
            case 1 -> {
                int cur = FeatureConfiguration.selectedCapeIndex + delta;
                if (cur < 0) cur = maxCount - 1;
                if (cur >= maxCount) cur = 0;
                FeatureConfiguration.selectedCapeIndex = cur;
            }
            case 2 -> {
                int cur = FeatureConfiguration.selectedHatIndex + delta;
                if (cur < 0) cur = maxCount - 1;
                if (cur >= maxCount) cur = 0;
                FeatureConfiguration.selectedHatIndex = cur;
            }
            case 3 -> {
                int cur = FeatureConfiguration.selectedPetIndex + delta;
                if (cur < 0) cur = maxCount - 1;
                if (cur >= maxCount) cur = 0;
                FeatureConfiguration.selectedPetIndex = cur;
            }
            case 4 -> {
                int cur = FeatureConfiguration.selectedBodywearIndex + delta;
                if (cur < 0) cur = maxCount - 1;
                if (cur >= maxCount) cur = 0;
                FeatureConfiguration.selectedBodywearIndex = cur;
            }
            case 5 -> {
                int cur = FeatureConfiguration.selectedEmoteIndex + delta;
                if (cur < 0) cur = maxCount - 1;
                if (cur >= maxCount) cur = 0;
                FeatureConfiguration.selectedEmoteIndex = cur;
            }
        }
        FeatureConfiguration.save();
    }

    private static boolean checkSlider(double mx, double my, float rx, float rw, float y, int sliderId) {
        float sliderY = y + 8f;
        if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= sliderY - 8 && my <= sliderY + 16) {
            draggingSlider = true;
            activeSliderId = sliderId;
            updateSliderDrag(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseDragged(double mx, float rx, float rw) {
        if (draggingSlider && activeSliderId > 0) {
            updateSliderDrag(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseReleased() {
        if (draggingSlider) {
            draggingSlider = false;
            activeSliderId = 0;
            FeatureConfiguration.save();
            return true;
        }
        return false;
    }

    private static void updateSliderDrag(double mx, float rx, float rw) {
        float pct = (float) ((mx - rx) / rw);
        pct = Math.max(0f, Math.min(1f, pct));

        switch (activeSliderId) {
            case 1 -> FeatureConfiguration.wingScale = Math.round((0.5f + pct * 2.0f) * 10f) / 10f;
            case 2 -> FeatureConfiguration.wingSpeed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            case 3 -> FeatureConfiguration.hatScale = Math.round((0.5f + pct * 1.5f) * 10f) / 10f;
            case 4 -> FeatureConfiguration.petDistance = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
        }
    }

    public static float getSettingsHeight(FeatureConfiguration.FeatureEntry module, float startY) {
        if (module == FeatureConfiguration.COSMETICS_WINGS) {
            return startY + 46f + 36f * 2 + 10f;
        } else if (module == FeatureConfiguration.COSMETICS_CAPES) {
            return startY + 46f + 24f + 14f;
        } else if (module == FeatureConfiguration.COSMETICS_HATS) {
            return startY + 46f + 36f + 10f;
        } else if (module == FeatureConfiguration.COSMETICS_PETS) {
            return startY + 46f + 36f + 10f;
        } else if (module == FeatureConfiguration.COSMETICS_BODYWEAR) {
            return startY + 46f + 10f;
        } else if (module == FeatureConfiguration.COSMETICS_EMOTES) {
            return startY + 46f + 26f + 14f;
        }
        return startY + 40f;
    }
}
