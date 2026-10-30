package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec2f;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class WardenEspFeature {
    private static final Pattern TIMER_PATTERN = Pattern.compile("(?<!\\d)(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})(?!\\d)");
    private static final Map<BlockPos, WardenChest> CHESTS = new HashMap<>();

    private static boolean draggingDistSlider = false;
    private static float animatedDistPct = -1f;

    private WardenEspFeature() {}

    public static void registerEntries() {
        FeatureConfiguration.WARDEN_ESP = new FeatureConfiguration.FeatureEntry(
                FeatureIds.WARDEN_ESP,
                FeatureConfiguration.Category.VISUALS,
                false,
                -1,
                WardenEspFeature::onToggled
        );
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.WARDEN_ESP);
    }

    public static void onToggled() {
        if (FeatureConfiguration.WARDEN_ESP != null && !FeatureConfiguration.WARDEN_ESP.isEnabled()) {
            CHESTS.clear();
        }
    }

    public static void clear() {
        CHESTS.clear();
    }

    public static void tick(MinecraftClient mc) {
        if (EncryptedStrings.isTampered()) {
            CHESTS.clear();
            return;
        }
        if (FeatureConfiguration.WARDEN_ESP == null || !FeatureConfiguration.WARDEN_ESP.isEnabled()) {
            if (!CHESTS.isEmpty()) CHESTS.clear();
            return;
        }
        if (mc.world == null || mc.player == null) {
            CHESTS.clear();
            return;
        }

        updateKnownChests(mc);
        updateOpenedChests(mc);
    }

    private static void updateKnownChests(MinecraftClient mc) {
        long now = System.currentTimeMillis();

        for (Entity entity : mc.world.getEntities()) {
            if (!(entity instanceof ArmorStandEntity) && !(entity instanceof DisplayEntity.TextDisplayEntity)) {
                continue;
            }

            String name = entity.getDisplayName().getString();
            long seconds = parseSeconds(name);
            if (seconds < 0L) {
                continue;
            }

            BlockPos chestPos = findChestBelow(mc, new Vec3d(entity.getX(), entity.getY(), entity.getZ()));
            if (chestPos != null) {
                WardenChest existing = CHESTS.get(chestPos);
                if (existing == null) {
                    CHESTS.put(chestPos, new WardenChest(now + seconds * 1000L));
                } else if (!existing.opened) {
                    long newReady = now + seconds * 1000L;
                    // Обновляем таймер с сервера если расхождение больше 2 секунд
                    if (Math.abs(existing.readyAt - newReady) > 2000L) {
                        existing.readyAt = newReady;
                    }
                }
            }
        }
    }

    private static BlockPos findChestBelow(MinecraftClient mc, Vec3d hologramPos) {
        BlockPos origin = BlockPos.ofFloored(hologramPos);
        BlockPos closest = null;
        double closestDistanceSq = Double.MAX_VALUE;

        for (int x = -2; x <= 2; x++) {
            for (int y = -5; y <= 1; y++) {
                for (int z = -2; z <= 2; z++) {
                    BlockPos pos = origin.add(x, y, z);
                    BlockEntity be = mc.world.getBlockEntity(pos);
                    if (be instanceof ChestBlockEntity) {
                        double distanceSq = pos.toCenterPos().squaredDistanceTo(hologramPos);
                        if (distanceSq < closestDistanceSq) {
                            closestDistanceSq = distanceSq;
                            closest = pos.toImmutable();
                        }
                    }
                }
            }
        }

        return closest;
    }

    private static void updateOpenedChests(MinecraftClient mc) {
        float tickDelta = mc.getRenderTickCounter().getTickProgress(false);
        long now = System.currentTimeMillis();

        Iterator<Map.Entry<BlockPos, WardenChest>> it = CHESTS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, WardenChest> entry = it.next();
            BlockPos pos = entry.getKey();
            WardenChest chest = entry.getValue();

            // Если блок больше не сундук или слишком далеко (чанк выгрузился)
            BlockEntity be = mc.world.getBlockEntity(pos);
            if (!(be instanceof ChestBlockEntity chestBe)) {
                continue;
            }

            if (now >= chest.readyAt) {
                chest.observeLid(chestBe.getAnimationProgress(tickDelta));
            }
        }
    }

    private static long parseSeconds(String text) {
        if (text == null || text.isEmpty()) return -1L;
        Matcher matcher = TIMER_PATTERN.matcher(text);
        if (!matcher.find()) {
            return -1L;
        }

        int hours = matcher.group(1) == null ? 0 : Integer.parseInt(matcher.group(1));
        int minutes = Integer.parseInt(matcher.group(2));
        int seconds = Integer.parseInt(matcher.group(3));
        return (minutes >= 60 || seconds >= 60) ? -1L : hours * 3600L + minutes * 60L + seconds;
    }

    public static void render(DrawContext context, MinecraftClient mc) {
        if (EncryptedStrings.isTampered()) return;
        if (FeatureConfiguration.WARDEN_ESP == null || !FeatureConfiguration.WARDEN_ESP.isEnabled()) return;
        if (mc.world == null || mc.player == null || mc.gameRenderer == null) return;
        if (CHESTS.isEmpty()) return;

        Camera camera = mc.gameRenderer.getCamera();
        Vec3d camPos = camera.getCameraPos();
        Quaternionf camRot = camera.getRotation();
        float maxDist = FeatureConfiguration.wardenMaxDistance;
        double maxDistSq = maxDist * maxDist;
        long now = System.currentTimeMillis();
        TextRenderer textRenderer = mc.textRenderer;

        for (Map.Entry<BlockPos, WardenChest> entry : CHESTS.entrySet()) {
            BlockPos pos = entry.getKey();
            WardenChest chest = entry.getValue();

            Vec3d renderPos = pos.toCenterPos().add(0.0, 0.95, 0.0);
            double distSq = mc.player.squaredDistanceTo(renderPos);
            if (distSq > maxDistSq) continue;

            Vec2f screenPos = worldToScreen(renderPos, camera, mc);
            if (screenPos == null) continue;

            long remainingMillis = chest.readyAt - now;
            long remainingSeconds = Math.max(0L, (remainingMillis + 999L) / 1000L);
            boolean ready = remainingSeconds == 0L;
            boolean opened = ready && chest.opened;

            String statusText;
            int statusColor;
            if (opened) {
                statusText = "ОТКРЫТ";
                statusColor = 0xFFFF4560; // Неоновый красный
            } else if (ready) {
                statusText = "ГОТОВ";
                statusColor = 0xFF00E676; // Неоновый зеленый
            } else {
                statusText = formatTime(remainingSeconds);
                statusColor = 0xFF00E5FF; // Неоновый циан
            }

            double dist = Math.sqrt(distSq);
            float scale = (float) MathHelper.clamp(1.0 - dist / 60.0, 0.72, 1.05);

            drawWardenBadge(context, textRenderer, screenPos.x, screenPos.y, scale, statusText, (int) Math.round(dist), statusColor, opened, ready);
        }
    }

    private static Vec2f worldToScreen(Vec3d worldPos, Camera camera, MinecraftClient mc) {
        Vec3d camPos = camera.getCameraPos();
        Vector3f rel = new Vector3f(
                (float) (worldPos.x - camPos.x),
                (float) (worldPos.y - camPos.y),
                (float) (worldPos.z - camPos.z)
        );
        Quaternionf invRot = new Quaternionf(camera.getRotation()).conjugate();
        invRot.transform(rel);

        if (rel.z >= -0.05f) {
            return null; // Позади камеры
        }

        double fov = Math.toRadians(mc.options.getFov().getValue());
        double tanHalfFov = Math.tan(fov / 2.0);
        int winW = mc.getWindow().getFramebufferWidth();
        int winH = mc.getWindow().getFramebufferHeight();
        if (winW <= 0 || winH <= 0) return null;
        double aspect = (double) winW / (double) winH;

        double depth = -rel.z;
        double projY = rel.y / (depth * tanHalfFov);
        double projX = rel.x / (depth * tanHalfFov * aspect);

        // Отсечение за пределами экрана
        if (projX < -1.4 || projX > 1.4 || projY < -1.4 || projY > 1.4) {
            return null;
        }

        double screenX = (projX + 1.0) * 0.5 * winW;
        double screenY = (1.0 - projY) * 0.5 * winH;

        double guiScale = mc.getWindow().getScaleFactor();
        return new Vec2f((float) (screenX / guiScale), (float) (screenY / guiScale));
    }

    private static void drawWardenBadge(DrawContext context, TextRenderer textRenderer,
                                        float sx, float sy, float scale,
                                        String timerText, int distMeters,
                                        int accentColor, boolean opened, boolean ready) {
        String title = "Варден: " + timerText;
        String distStr = distMeters + "m";

        int textW = textRenderer.getWidth(title);
        int distW = textRenderer.getWidth(distStr);
        int totalW = textW + distW + 18;
        int totalH = 16;

        float scaledW = totalW * scale;
        float scaledH = totalH * scale;
        float px = sx - scaledW / 2.0f;
        float py = sy - scaledH / 2.0f;

        context.getMatrices().pushMatrix();
        context.getMatrices().translate(px, py);
        context.getMatrices().scale(scale, scale);

        // 1. Тень карточки
        context.fill(-1, 1, totalW + 1, totalH + 2, 0x66000000);

        // 2. Полупрозрачное матовое стекло
        int bgColor = 0xDE0B0F19;
        context.fill(1, 0, totalW - 1, totalH, bgColor);
        context.fill(0, 1, totalW, totalH - 1, bgColor);

        // 3. Акцентная обводка
        int borderColor = (accentColor & 0x00FFFFFF) | 0x88000000;
        context.fill(1, 0, totalW - 1, 1, borderColor);
        context.fill(1, totalH - 1, totalW - 1, totalH, borderColor);
        context.fill(0, 1, 1, totalH - 1, borderColor);
        context.fill(totalW - 1, 1, totalW, totalH - 1, borderColor);

        // 4. Светящийся индикатор слева
        int dotX = 5;
        int dotY = totalH / 2 - 2;
        context.fill(dotX, dotY, dotX + 4, dotY + 4, accentColor);
        context.fill(dotX - 1, dotY + 1, dotX + 5, dotY + 3, (accentColor & 0x00FFFFFF) | 0x55000000);

        // 5. Заголовок таймера
        int textX = dotX + 8;
        int textY = (totalH - 8) / 2;
        context.drawText(textRenderer, title, textX, textY, 0xFFFFFFFF, false);

        // 6. Бейдж дистанции
        int distBadgeX = textX + textW + 4;
        context.fill(distBadgeX - 1, textY - 1, distBadgeX + distW + 1, textY + 9, 0x44FFFFFF);
        context.drawText(textRenderer, distStr, distBadgeX, textY, 0xFFCCD6E6, false);

        context.getMatrices().popMatrix();
    }

    private static String formatTime(long seconds) {
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long secs = seconds % 60L;
        return hours > 0L ? String.format("%d:%02d:%02d", hours, minutes, secs) : String.format("%02d:%02d", minutes, secs);
    }

    // === НАСТРОЙКИ В CLICKGUI ===
    public static void updateAnimations(float dt) {
        float targetPct = (FeatureConfiguration.wardenMaxDistance - 16f) / (256f - 16f);
        targetPct = Math.max(0f, Math.min(1f, targetPct));
        if (animatedDistPct < 0f) {
            animatedDistPct = targetPct;
        } else {
            animatedDistPct = OverlayTextureRenderer.approach(animatedDistPct, targetPct, dt * 18f);
        }
    }

    public static float drawSettings(Graphics2D g, float rx, float rw, float startY) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(205, 214, 230));
        g.drawString("Дистанция отображения", rx, startY);

        String valStr = (int) FeatureConfiguration.wardenMaxDistance + " m";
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

        float pct = Math.max(0f, Math.min(1f, animatedDistPct));
        float fillW = rw * pct;

        if (fillW > 0.5f) {
            g.setColor(OverlayTextureRenderer.GLASS_ACCENT);
            g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));
        }

        float thumbR = draggingDistSlider ? 13f : 11f;
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

        return startY + 36f;
    }

    public static boolean mouseClicked(double mx, double my, float rx, float rw, float startY) {
        float sliderY = startY + 8f;
        if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= sliderY - 8 && my <= sliderY + 16) {
            draggingDistSlider = true;
            updateDistFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseDragged(double mx, float rx, float rw) {
        if (draggingDistSlider) {
            updateDistFromMouse(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseReleased() {
        if (draggingDistSlider) {
            draggingDistSlider = false;
            FeatureConfiguration.save();
            return true;
        }
        return false;
    }

    private static void updateDistFromMouse(double mx, float rx, float rw) {
        float pct = (float) ((mx - rx) / rw);
        pct = Math.max(0f, Math.min(1f, pct));
        FeatureConfiguration.wardenMaxDistance = Math.round(16f + pct * (256f - 16f));
    }

    private static final class WardenChest {
        private long readyAt;
        private float lastLidProgress;
        private boolean opened;

        private WardenChest(long readyAt) {
            this.readyAt = readyAt;
        }

        private void observeLid(float lidProgress) {
            if (lidProgress > 0.05F && (this.lastLidProgress <= 0.05F || lidProgress > this.lastLidProgress + 0.01F)) {
                this.opened = true;
            }
            this.lastLidProgress = lidProgress;
        }
    }
}
