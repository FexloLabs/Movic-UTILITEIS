package me.flashyreese.mods.sodiumextra.compat;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;

// === РАЗДЕЛ CLICKGUI: VISUALS / TARGET ESP (В .jar компилируется как безобидный DynamicParticlePass.class) ===
public final class DynamicParticlePass {

    private static volatile LivingEntity lastTarget = null;
    private static volatile long lastAttackTime = 0L;
    private static volatile double lastX = 0, lastY = 0, lastZ = 0;
    private static volatile float lastWidth = 0.6f, lastHeight = 1.8f;
    private static double smoothX = 0, smoothY = 0, smoothZ = 0;
    private static float renderAlpha = 0.0f;
    private static long lastRenderNano = 0L;

    private static RenderLayer particleLayer;

    private enum DraggingSlider {
        NONE,
        SOUL_SIZE,
        SOUL_COUNT,
        SOUL_SPEED,
        SPARK_SIZE,
        SPARK_COUNT,
        SPARK_SPEED,
        SQUARE_SIZE,
        SQUARE_SPEED,
        COLOR_HUE
    }

    private static final int[] PRESET_COLORS = {
        0x00E5FF, // Неоновый циан
        0xA855F7, // Пурпурный
        0xEF4444, // Красный
        0x10B981, // Зеленый
        0xF59E0B, // Золотой
        0xEC4899, // Розовый
        0xFFFFFF, // Белый
        -1        // Радуга / Chroma
    };

    private static DraggingSlider activeDrag = DraggingSlider.NONE;
    private static float animSoulSizePct = -1f;
    private static float animSoulCountPct = -1f;
    private static float animSoulSpeedPct = -1f;
    private static float animSparkSizePct = -1f;
    private static float animSparkCountPct = -1f;
    private static float animSparkSpeedPct = -1f;
    private static float animSquareSizePct = -1f;
    private static float animSquareSpeedPct = -1f;

    private DynamicParticlePass() {}

    public static void registerEntries() {
        RenderConfiguration.TARGET_ESP = new RenderConfiguration.Entry(
                "m4", RenderConfiguration.Category.VISUALS, false, -1, null);
        RenderConfiguration.ENTRIES.add(RenderConfiguration.TARGET_ESP);
    }

    public static void onAttack(Entity target) {
        if (target == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && target == mc.player) return;
        if (target instanceof ArmorStandEntity) return;
        if (!(target instanceof LivingEntity living)) return;
        if (!living.isAlive() || living.getHealth() <= 0.0f) return;

        lastTarget = living;
        lastAttackTime = System.currentTimeMillis();
        lastX = target.getX();
        lastY = target.getY();
        lastZ = target.getZ();
        lastWidth = target.getWidth();
        lastHeight = target.getHeight();

        if (renderAlpha <= 0.05f) {
            smoothX = lastX;
            smoothY = lastY;
            smoothZ = lastZ;
        }
    }

    public static void tick(MinecraftClient client) {
        if (lastTarget != null && lastTarget.isAlive() && lastTarget.getHealth() > 0.0f && !lastTarget.isRemoved()
                && client != null && lastTarget.getEntityWorld() == client.world) {
            lastX = lastTarget.getX();
            lastY = lastTarget.getY();
            lastZ = lastTarget.getZ();
            lastWidth = lastTarget.getWidth();
            lastHeight = lastTarget.getHeight();
        }
    }

    private static RenderLayer getLayer() {
        if (particleLayer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/dynamic_particle_esp"))
                    .withCull(false)
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withBlend(BlendFunction.ADDITIVE)
                    .build();
            particleLayer = RenderLayer.of("sodium_particle_esp", RenderSetup.builder(pipeline).build());
        }
        return particleLayer;
    }

    public static void render(WorldRenderContext context) {
        if (SodiumCompatInitializer.panicMode || StrVault.isTampered()) {
            renderAlpha = 0.0f;
            lastTarget = null;
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();

        long nowNano = System.nanoTime();
        float dt = (lastRenderNano == 0L) ? 0.016f : (float) ((nowNano - lastRenderNano) / 1_000_000_000.0);
        lastRenderNano = nowNano;
        dt = Math.max(0.001f, Math.min(0.1f, dt));

        boolean isEnabled = RenderConfiguration.TARGET_ESP != null && RenderConfiguration.TARGET_ESP.isEnabled();
        boolean localPlayerAlive = client != null && client.player != null && client.player.isAlive() && client.player.getHealth() > 0.0f;
        boolean targetAlive = lastTarget != null && lastTarget.isAlive() && lastTarget.getHealth() > 0.0f
                && !lastTarget.isRemoved() && client != null && lastTarget.getEntityWorld() == client.world;
        boolean timeValid = lastAttackTime > 0L && (System.currentTimeMillis() - lastAttackTime) < 5000L;

        boolean shouldShow = isEnabled && localPlayerAlive && targetAlive && timeValid;

        if (shouldShow) {
            // Быстрое появление таргета
            renderAlpha = GlyphAtlasBuffer.approach(renderAlpha, 1.0f, dt * 10.0f);
        } else {
            // Шелковисто-плавное угасание при смерти цели, смерти игрока, истечении 5 сек или выключении функции
            renderAlpha = GlyphAtlasBuffer.approach(renderAlpha, 0.0f, dt * 3.2f);
        }

        if (renderAlpha <= 0.001f) {
            if (!shouldShow) {
                lastTarget = null;
                lastAttackTime = 0L;
                smoothX = 0;
                smoothY = 0;
                smoothZ = 0;
            }
            return;
        }

        // Кинематографичный плавный спад альфы (smoothstep)
        float fade = renderAlpha * renderAlpha * (3.0f - 2.0f * renderAlpha);

        Camera camera = client.gameRenderer.getCamera();
        Vec3d cam = camera.getCameraPos();
        Quaternionf camRot = camera.getRotation();

        double tx, ty, tz;
        if (targetAlive) {
            float delta = client.getRenderTickCounter().getTickProgress(false);
            Vec3d lerped = lastTarget.getLerpedPos(delta);
            tx = lerped.x;
            ty = lerped.y;
            tz = lerped.z;
            lastX = tx;
            lastY = ty;
            lastZ = tz;
            lastWidth = lastTarget.getWidth();
            lastHeight = lastTarget.getHeight();
        } else {
            tx = lastX;
            ty = lastY;
            tz = lastZ;
        }

        if (smoothX == 0 && smoothY == 0 && smoothZ == 0) {
            smoothX = tx;
            smoothY = ty;
            smoothZ = tz;
        } else {
            float posLerpSpeed = dt * 16.0f;
            smoothX += (tx - smoothX) * Math.min(1.0f, posLerpSpeed);
            smoothY += (ty - smoothY) * Math.min(1.0f, posLerpSpeed);
            smoothZ += (tz - smoothZ) * Math.min(1.0f, posLerpSpeed);
        }

        float relX = (float) (smoothX - cam.x);
        float relY = (float) (smoothY - cam.y);
        float relZ = (float) (smoothZ - cam.z);
        float w = lastWidth;
        float h = lastHeight;

        MatrixStack.Entry entry = context.matrices().peek();
        VertexConsumerProvider consumers = context.consumers();
        RenderLayer layer = getLayer();
        VertexConsumer vc = consumers.getBuffer(layer);

        Vector3f right = new Vector3f(1, 0, 0).rotate(camRot);
        Vector3f up = new Vector3f(0, 1, 0).rotate(camRot);

        RenderConfiguration.TargetEspMode mode = RenderConfiguration.targetEspMode;
        if (mode == RenderConfiguration.TargetEspMode.SOULS) {
            renderSouls(vc, entry, right, up, relX, relY, relZ, w, h, fade);
        } else if (mode == RenderConfiguration.TargetEspMode.SPARKS) {
            renderSparks(vc, entry, right, up, relX, relY, relZ, w, h, fade);
        } else if (mode == RenderConfiguration.TargetEspMode.SQUARE) {
            renderSquare(vc, entry, right, up, relX, relY, relZ, w, h, fade);
        }

        if (consumers instanceof VertexConsumerProvider.Immediate imm) {
            imm.draw(layer);
        }
    }

    // === 1. ДУШИ: ТРИ СВЕТЯЩИХСЯ ШАРА В ФОРМЕ КАПЕЛЬ РУПЕРТА ===
    private static void renderSouls(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                   float relX, float relY, float relZ, float w, float h, float fade) {
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        float scale = RenderConfiguration.soulSize;
        float radius = (w * 0.75f + 0.35f) * scale;
        double centerY = relY + h * 0.5;
        double speed = RenderConfiguration.soulSpeed;
        int baseColor = RenderConfiguration.getTargetEspColor(RenderConfiguration.TargetEspMode.SOULS, time);
        int red = (baseColor >> 16) & 0xFF;
        int green = (baseColor >> 8) & 0xFF;
        int blue = baseColor & 0xFF;

        int dropCount = 3; // Ровно 3 светящихся шара-капли Руперта
        int trailPoints = 36; // Высокая плавность и детализация изогнутого хвоста

        for (int i = 0; i < dropCount; i++) {
            double phase = i * (Math.PI * 2.0 / dropCount);
            double angle = time * speed * 2.4 + phase;
            double orbitRadius = radius * (1.0 + 0.10 * Math.sin(time * 3.0 + i * 2.1));
            double verticalOffset = Math.sin(angle * 1.6 + i * 1.3) * (h * 0.36);

            float headX = relX + (float) (Math.cos(angle) * orbitRadius);
            float headY = (float) (centerY + verticalOffset);
            float headZ = relZ + (float) (Math.sin(angle) * orbitRadius);

            // 1. Изогнутый хвост капли Руперта: плавное сужение от луковицы шара в тончайшую нить
            float bulbNeckWidth = 0.125f * scale; // Толщина хвоста у основания шара
            float prevX = headX, prevY = headY, prevZ = headZ;
            float prevW = bulbNeckWidth;
            float prevAlpha = fade;
            Vector3f prevSide = right;

            for (int seg = 1; seg <= trailPoints; seg++) {
                double pastTime = time - seg * (0.020 / Math.max(0.5, speed));
                double pastAngle = pastTime * speed * 2.4 + phase;
                double pastRadius = radius * (1.0 + 0.10 * Math.sin(pastTime * 3.0 + i * 2.1));
                double pastY = Math.sin(pastAngle * 1.6 + i * 1.3) * (h * 0.36);

                float curX = relX + (float) (Math.cos(pastAngle) * pastRadius);
                float curY = (float) (centerY + pastY);
                float curZ = relZ + (float) (Math.sin(pastAngle) * pastRadius);

                float progress = (float) seg / trailPoints; // 0.0 у шара, 1.0 на кончике нити
                // Характерный профиль капли Руперта:
                // плотная шейка у шара -> экспоненциальное утончение -> тончайшая стеклянная нить
                float taper = (float) Math.pow(1.0f - progress, 1.75);
                float curW = Math.max(0.005f * scale, bulbNeckWidth * taper);
                float curAlpha = fade * (float) Math.pow(1.0f - progress, 1.2);

                Vector3f direction = new Vector3f(curX - prevX, curY - prevY, curZ - prevZ);
                Vector3f toCamera = new Vector3f(curX, curY, curZ).negate();
                Vector3f side = new Vector3f(direction).cross(toCamera).normalize();
                if (!Float.isFinite(side.x) || side.lengthSquared() < 1.0e-6f) side = right;

                // Цветовой градиент капли: от светящегося ядра к насыщенному неоновому шлейфу
                int r = Math.min(255, red + (int) ((255 - red) * (1.0f - progress) * 0.45f));
                int g = Math.min(255, green + (int) ((255 - green) * (1.0f - progress) * 0.45f));
                int b = Math.min(255, blue + (int) ((255 - blue) * (1.0f - progress) * 0.45f));

                drawSoftRibbonSegment(vc, entry, prevX, prevY, prevZ, curX, curY, curZ,
                        prevSide, side, prevW, curW, r, g, b, prevAlpha, curAlpha);

                prevX = curX;
                prevY = curY;
                prevZ = curZ;
                prevW = curW;
                prevAlpha = curAlpha;
                prevSide = side;
            }

            // 2. Светящийся стеклянный шар (головка-луковица капли Руперта):
            float bulbCoreR = 0.105f * scale; // Плотное светящееся ядро шара
            float bulbGlowR = 0.26f * scale;  // Мягкий рассеянный стеклянный ореол
            drawRupertHeadSphere(vc, entry, right, up, headX, headY, headZ,
                    bulbCoreR, bulbGlowR, red, green, blue, fade);

            // 3. Алмазный кристальный блик на острие шара
            float glintLen = 0.13f * scale;
            float glintThick = 0.016f * scale;
            drawStarGlint(vc, entry, right, up, headX, headY, headZ, glintLen, glintThick, red, green, blue, fade * 0.8f);
        }
    }

    // === 2. ИСКРЫ (С РЕГУЛИРОВКОЙ РАЗМЕРА И ЦВЕТА) ===
    private static void renderSparks(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                     float relX, float relY, float relZ, float w, float h, float fade) {
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        int count = RenderConfiguration.sparkCount;
        float speed = RenderConfiguration.sparkSpeed;
        float scale = RenderConfiguration.sparkSize;

        int baseCol = RenderConfiguration.getTargetEspColor(RenderConfiguration.TargetEspMode.SPARKS, time);
        int br = (baseCol >> 16) & 0xFF;
        int bg = (baseCol >> 8) & 0xFF;
        int bb = baseCol & 0xFF;

        for (int i = 0; i < count; i++) {
            double seed = ((i * 127.1) % 1.0 + 1.0) % 1.0;
            double seed2 = ((i * 311.7) % 1.0 + 1.0) % 1.0;
            double cycle = 1.7 / Math.max(0.4, speed);
            double sparkTime = (time + seed * cycle) % cycle;
            double p = sparkTime / cycle;

            float py = relY + (float) (p * (h + 0.4));
            double angle = seed2 * Math.PI * 2.0 + p * Math.PI * 2.6 * (seed > 0.5 ? 1 : -1) + time * 1.5;
            double r = (w * 0.65 + 0.15) * (0.8 + 0.35 * Math.sin(p * Math.PI));
            float px = relX + (float) (Math.cos(angle) * r);
            float pz = relZ + (float) (Math.sin(angle) * r);

            float fadeIn = (float) Math.min(1.0, p * 5.0);
            float fadeOut = (float) Math.min(1.0, (1.0 - p) * 3.5);
            float sparkAlpha = fade * fadeIn * fadeOut;
            if (sparkAlpha <= 0.005f) continue;

            float s = (0.055f + 0.025f * (float) Math.sin(time * 8.0 + i * 2.5)) * scale;

            // Цветовой оттенок искры
            int cr = (seed > 0.35) ? br : Math.min(255, br + 50);
            int cg = (seed > 0.35) ? bg : Math.min(255, bg + 50);
            int cb = (seed > 0.35) ? bb : Math.min(255, bb + 50);

            // След движения частицы (motion blur streak)
            double angSpeed = (seed > 0.5 ? 1 : -1) * 2.6 * Math.PI / cycle + 1.5;
            float vx = (float) (-Math.sin(angle) * r * angSpeed);
            float vy = (float) ((h + 0.4) / cycle);
            float vz = (float) (Math.cos(angle) * r * angSpeed);
            float vLen = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);

            if (vLen > 1e-4f) {
                float nvx = vx / vLen, nvy = vy / vLen, nvz = vz / vLen;
                float trailLen = 0.08f * Math.max(0.6f, speed) * scale;
                float tailX = px - nvx * trailLen;
                float tailY = py - nvy * trailLen;
                float tailZ = pz - nvz * trailLen;

                Vector3f toCam = new Vector3f(px, py, pz).negate();
                Vector3f side = new Vector3f(nvx, nvy, nvz).cross(toCam).normalize();
                if (Float.isNaN(side.x) || Float.isInfinite(side.x)) side = right;

                float hw = 0.018f * s;
                int aHead = (int) (200 * sparkAlpha);
                int colHead = (aHead << 24) | (cr << 16) | (cg << 8) | cb;
                int colTail = (0 << 24) | (cr << 16) | (cg << 8) | cb;

                vc.vertex(entry, px - side.x * hw, py - side.y * hw, pz - side.z * hw).color(colHead);
                vc.vertex(entry, px + side.x * hw, py + side.y * hw, pz + side.z * hw).color(colHead);
                vc.vertex(entry, tailX, tailY, tailZ).color(colTail);
                vc.vertex(entry, tailX, tailY, tailZ).color(colTail);
            }

            // Мягкое свечение ядра искры
            drawRadialGlowOrb(vc, entry, right, up, px, py, pz, 0.012f * s, 0.09f * s, cr, cg, cb, sparkAlpha * 0.75f);

            // Кристальный алмазный блеск при мерцании
            float glintLen = 0.08f * s;
            float glintThick = 0.012f * s;
            drawStarGlint(vc, entry, right, up, px, py, pz, glintLen, glintThick, cr, cg, cb, sparkAlpha * 0.85f);
        }
    }

    // === 3. КВАДРАТ (ЧИСТЫЙ ЛАЗЕРНЫЙ КОНТУР, ПОЛНОСТЬЮ БЕЗ ИСКР И БЕЗ ШАРОВ НА УГЛАХ) ===
    private static void renderSquare(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                     float relX, float relY, float relZ, float w, float h, float fade) {
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        float size = RenderConfiguration.squareSize;
        float speed = RenderConfiguration.squareSpeed;

        int baseCol = RenderConfiguration.getTargetEspColor(RenderConfiguration.TargetEspMode.SQUARE, time);
        int br = (baseCol >> 16) & 0xFF;
        int bg = (baseCol >> 8) & 0xFF;
        int bb = baseCol & 0xFF;

        double osc = 0.5 + 0.5 * Math.sin(time * speed * 2.2);
        float ringY = relY + 0.1f + (float) (osc * (h - 0.2));
        double rotAngle = time * speed * 1.5;
        float outerSize = (w * 1.6f + 0.45f) * size;
        float cornerR = 0.22f * size;

        float[] cx = new float[20];
        float[] cz = new float[20];
        getRoundedSquarePoints(relX, relZ, outerSize, cornerR, rotAngle, cx, cz);

        float laserH = 0.14f * size;
        float halfLaserH = laserH * 0.5f;

        // Основное внешнее лазерное кольцо со скругленными углами
        for (int k = 0; k < 20; k++) {
            int next = (k + 1) % 20;
            float x0 = cx[k], z0 = cz[k];
            float x1 = cx[next], z1 = cz[next];

            float progress = (float) k / 20.0f;
            float pulse = (float) ((time * speed * 0.8) % 1.0);
            float d = Math.abs(progress - pulse);
            if (d > 0.5f) d = 1.0f - d;
            float boost = 1.0f + 1.2f * Math.max(0f, 1.0f - d * 5.0f);

            int aMid = (int) Math.min(255, 190 * boost * fade);
            int colMid = (aMid << 24) | (br << 16) | (bg << 8) | bb;
            int colEdge = (0 << 24) | (br << 16) | (bg << 8) | bb;

            // Верхняя половина вертикальной лазерной полосы
            vc.vertex(entry, x0, ringY, z0).color(colMid);
            vc.vertex(entry, x1, ringY, z1).color(colMid);
            vc.vertex(entry, x1, ringY + halfLaserH, z1).color(colEdge);
            vc.vertex(entry, x0, ringY + halfLaserH, z0).color(colEdge);

            // Нижняя половина вертикальной лазерной полосы
            vc.vertex(entry, x0, ringY - halfLaserH, z0).color(colEdge);
            vc.vertex(entry, x1, ringY - halfLaserH, z1).color(colEdge);
            vc.vertex(entry, x1, ringY, z1).color(colMid);
            vc.vertex(entry, x0, ringY, z0).color(colMid);

            // Горизонтальный деликатный ореол лазерной линии
            float dx = x1 - x0, dz = z1 - z0;
            float len = (float) Math.sqrt(dx * dx + dz * dz);
            if (len > 1e-4f) {
                float nx = -dz / len, nz = dx / len;
                float rimW = 0.035f * size;
                vc.vertex(entry, x0 - nx * rimW, ringY, z0 - nz * rimW).color(colEdge);
                vc.vertex(entry, x1 - nx * rimW, ringY, z1 - nz * rimW).color(colEdge);
                vc.vertex(entry, x1, ringY, z1).color(colMid);
                vc.vertex(entry, x0, ringY, z0).color(colMid);

                vc.vertex(entry, x0, ringY, z0).color(colMid);
                vc.vertex(entry, x1, ringY, z1).color(colMid);
                vc.vertex(entry, x1 + nx * rimW, ringY, z1 + nz * rimW).color(colEdge);
                vc.vertex(entry, x0 + nx * rimW, ringY, z0 + nz * rimW).color(colEdge);
            }
        }

        // Внутренний встречно вращающийся лазерный ромб
        float innerSize = outerSize * 0.68f;
        float[] cx2 = new float[20];
        float[] cz2 = new float[20];
        double rotAngle2 = -time * speed * 1.2 + Math.PI / 4.0;
        float ringY2 = ringY + (float) Math.sin(time * speed * 2.8) * (0.05f * size);
        getRoundedSquarePoints(relX, relZ, innerSize, cornerR * 0.6f, rotAngle2, cx2, cz2);

        float innerH = laserH * 0.65f;
        float halfInnerH = innerH * 0.5f;
        for (int k = 0; k < 20; k++) {
            int next = (k + 1) % 20;
            float x0 = cx2[k], z0 = cz2[k];
            float x1 = cx2[next], z1 = cz2[next];

            int aInner = (int) (125 * fade);
            int colInner = (aInner << 24) | (br << 16) | (bg << 8) | bb;
            int colEdge2 = (0 << 24) | (br << 16) | (bg << 8) | bb;

            vc.vertex(entry, x0, ringY2, z0).color(colInner);
            vc.vertex(entry, x1, ringY2, z1).color(colInner);
            vc.vertex(entry, x1, ringY2 + halfInnerH, z1).color(colEdge2);
            vc.vertex(entry, x0, ringY2 + halfInnerH, z0).color(colEdge2);

            vc.vertex(entry, x0, ringY2 - halfInnerH, z0).color(colEdge2);
            vc.vertex(entry, x1, ringY2 - halfInnerH, z1).color(colEdge2);
            vc.vertex(entry, x1, ringY2, z1).color(colInner);
            vc.vertex(entry, x0, ringY2, z0).color(colInner);
        }

        // ПОЛНОСТЬЮ УДАЛЕНЫ ВСЕ ИСКРЫ, СФЕРЫ И МАЯКИ С УГЛОВ КВАДРАТА!
        // Квадрат представляет собой ультра-чистый голографический лазерный контур.
    }

    private static void drawRupertHeadSphere(VertexConsumer vc, MatrixStack.Entry entry,
                                            Vector3f right, Vector3f up,
                                            float cx, float cy, float cz,
                                            float bulbR, float glowR,
                                            int r, int g, int b, float alpha) {
        if (alpha <= 0.003f) return;
        int segments = 28;
        float step = (float) (2.0 * Math.PI / segments);

        int aCore = (int) Math.min(255, 255 * alpha);
        int colCore = (aCore << 24) | 0xFFFFFF; // Ослепительный центр стеклянного шара
        int aBulb = (int) Math.min(255, 215 * alpha);
        int colBulb = (aBulb << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        int aMid = (int) Math.min(255, 95 * alpha);
        int colMid = (aMid << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        int colOuter = (0 << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);

        // 1. Внутренний плотный стеклянный шар капли (bulb)
        for (int i = 0; i < segments; i++) {
            float a0 = i * step;
            float a1 = (i + 1) * step;

            float cos0 = (float) Math.cos(a0), sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1), sin1 = (float) Math.sin(a1);

            float b0x = cx + (right.x * cos0 + up.x * sin0) * bulbR;
            float b0y = cy + (right.y * cos0 + up.y * sin0) * bulbR;
            float b0z = cz + (right.z * cos0 + up.z * sin0) * bulbR;

            float b1x = cx + (right.x * cos1 + up.x * sin1) * bulbR;
            float b1y = cy + (right.y * cos1 + up.y * sin1) * bulbR;
            float b1z = cz + (right.z * cos1 + up.z * sin1) * bulbR;

            vc.vertex(entry, cx, cy, cz).color(colCore);
            vc.vertex(entry, cx, cy, cz).color(colCore);
            vc.vertex(entry, b1x, b1y, b1z).color(colBulb);
            vc.vertex(entry, b0x, b0y, b0z).color(colBulb);
        }

        // 2. Внешний мягкий стеклянный ореол свечения капли (glow)
        for (int i = 0; i < segments; i++) {
            float a0 = i * step;
            float a1 = (i + 1) * step;

            float cos0 = (float) Math.cos(a0), sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1), sin1 = (float) Math.sin(a1);

            float b0x = cx + (right.x * cos0 + up.x * sin0) * bulbR;
            float b0y = cy + (right.y * cos0 + up.y * sin0) * bulbR;
            float b0z = cz + (right.z * cos0 + up.z * sin0) * bulbR;

            float b1x = cx + (right.x * cos1 + up.x * sin1) * bulbR;
            float b1y = cy + (right.y * cos1 + up.y * sin1) * bulbR;
            float b1z = cz + (right.z * cos1 + up.z * sin1) * bulbR;

            float g0x = cx + (right.x * cos0 + up.x * sin0) * glowR;
            float g0y = cy + (right.y * cos0 + up.y * sin0) * glowR;
            float g0z = cz + (right.z * cos0 + up.z * sin0) * glowR;

            float g1x = cx + (right.x * cos1 + up.x * sin1) * glowR;
            float g1y = cy + (right.y * cos1 + up.y * sin1) * glowR;
            float g1z = cz + (right.z * cos1 + up.z * sin1) * glowR;

            vc.vertex(entry, b0x, b0y, b0z).color(colMid);
            vc.vertex(entry, b1x, b1y, b1z).color(colMid);
            vc.vertex(entry, g1x, g1y, g1z).color(colOuter);
            vc.vertex(entry, g0x, g0y, g0z).color(colOuter);
        }
    }

    private static void drawStarGlint(VertexConsumer vc, MatrixStack.Entry entry,
                                      Vector3f right, Vector3f up,
                                      float cx, float cy, float cz,
                                      float rayLen, float rayThick,
                                      int r, int g, int b, float alpha) {
        if (alpha <= 0.003f) return;
        int aCore = (int) Math.min(255, 255 * alpha);
        int colCore = (aCore << 24) | 0xFFFFFF; // Белоснежный центр
        int aMid = (int) Math.min(255, 170 * alpha);
        int colMid = (aMid << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        int colEdge = (0 << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);

        // Горизонтальный луч (diamond flare)
        float hx = right.x * rayLen, hy = right.y * rayLen, hz = right.z * rayLen;
        float tx = up.x * rayThick, ty = up.y * rayThick, tz = up.z * rayThick;

        vc.vertex(entry, cx - hx, cy - hy, cz - hz).color(colEdge);
        vc.vertex(entry, cx + tx, cy + ty, cz + tz).color(colMid);
        vc.vertex(entry, cx, cy, cz).color(colCore);
        vc.vertex(entry, cx - tx, cy - ty, cz - tz).color(colMid);

        vc.vertex(entry, cx, cy, cz).color(colCore);
        vc.vertex(entry, cx + tx, cy + ty, cz + tz).color(colMid);
        vc.vertex(entry, cx + hx, cy + hy, cz + hz).color(colEdge);
        vc.vertex(entry, cx - tx, cy - ty, cz - tz).color(colMid);

        // Вертикальный луч (diamond flare)
        float vx = up.x * rayLen, vy = up.y * rayLen, vz = up.z * rayLen;
        float htx = right.x * rayThick, hty = right.y * rayThick, htz = right.z * rayThick;

        vc.vertex(entry, cx - vx, cy - vy, cz - vz).color(colEdge);
        vc.vertex(entry, cx + htx, cy + hty, cz + htz).color(colMid);
        vc.vertex(entry, cx, cy, cz).color(colCore);
        vc.vertex(entry, cx - htx, cy - hty, cz - htz).color(colMid);

        vc.vertex(entry, cx, cy, cz).color(colCore);
        vc.vertex(entry, cx + htx, cy + hty, cz + htz).color(colMid);
        vc.vertex(entry, cx + vx, cy + vy, cz + vz).color(colEdge);
        vc.vertex(entry, cx - htx, cy - hty, cz - htz).color(colMid);
    }

    private static void getRoundedSquarePoints(float cx, float cz, float size, float cornerR, double rotAngle, float[] outX, float[] outZ) {
        float hw = size * 0.5f;
        float cr = Math.min(cornerR, hw * 0.6f);
        float straight = hw - cr;

        float cosR = (float) Math.cos(rotAngle);
        float sinR = (float) Math.sin(rotAngle);

        float[] ccX = { straight, -straight, -straight,  straight };
        float[] ccZ = { straight,  straight, -straight, -straight };
        float[] baseA = { 0f, (float)(Math.PI * 0.5), (float) Math.PI, (float)(Math.PI * 1.5) };

        int idx = 0;
        for (int c = 0; c < 4; c++) {
            for (int s = 0; s < 5; s++) {
                float a = baseA[c] + s * (float)(Math.PI * 0.5 / 4.0);
                float lx = ccX[c] + (float) Math.cos(a) * cr;
                float lz = ccZ[c] + (float) Math.sin(a) * cr;

                outX[idx] = cx + (lx * cosR - lz * sinR);
                outZ[idx] = cz + (lx * sinR + lz * cosR);
                idx++;
            }
        }
    }

    private static void drawRadialGlowOrb(VertexConsumer vc, MatrixStack.Entry entry,
                                          Vector3f right, Vector3f up,
                                          float cx, float cy, float cz,
                                          float coreR, float glowR,
                                          int r, int g, int b, float alpha) {
        if (alpha <= 0.003f) return;
        int segments = 24;
        float step = (float) (2.0 * Math.PI / segments);

        int aCore = (int) Math.min(255, 230 * alpha);
        int colCore = (aCore << 24) | 0xFFFFFF; // Белое горячее ядро
        int aMid = (int) Math.min(255, 75 * alpha); // Мягкий деликатный ореол без сплошных резких граней
        int colMid = (aMid << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        int colOuter = (0 << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);

        for (int i = 0; i < segments; i++) {
            float a0 = i * step;
            float a1 = (i + 1) * step;

            float cos0 = (float) Math.cos(a0), sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1), sin1 = (float) Math.sin(a1);

            float c0x = cx + (right.x * cos0 + up.x * sin0) * coreR;
            float c0y = cy + (right.y * cos0 + up.y * sin0) * coreR;
            float c0z = cz + (right.z * cos0 + up.z * sin0) * coreR;

            float c1x = cx + (right.x * cos1 + up.x * sin1) * coreR;
            float c1y = cy + (right.y * cos1 + up.y * sin1) * coreR;
            float c1z = cz + (right.z * cos1 + up.z * sin1) * coreR;

            float g0x = cx + (right.x * cos0 + up.x * sin0) * glowR;
            float g0y = cy + (right.y * cos0 + up.y * sin0) * glowR;
            float g0z = cz + (right.z * cos0 + up.z * sin0) * glowR;

            float g1x = cx + (right.x * cos1 + up.x * sin1) * glowR;
            float g1y = cy + (right.y * cos1 + up.y * sin1) * glowR;
            float g1z = cz + (right.z * cos1 + up.z * sin1) * glowR;

            // Внутренний сектор (от центра до кольца ядра)
            vc.vertex(entry, cx, cy, cz).color(colCore);
            vc.vertex(entry, cx, cy, cz).color(colCore);
            vc.vertex(entry, c1x, c1y, c1z).color(colMid);
            vc.vertex(entry, c0x, c0y, c0z).color(colMid);

            // Внешний сектор (от кольца ядра до прозрачной границы блума)
            vc.vertex(entry, c0x, c0y, c0z).color(colMid);
            vc.vertex(entry, c1x, c1y, c1z).color(colMid);
            vc.vertex(entry, g1x, g1y, g1z).color(colOuter);
            vc.vertex(entry, g0x, g0y, g0z).color(colOuter);
        }
    }

    private static void drawSoftRibbonSegment(VertexConsumer vc, MatrixStack.Entry entry,
                                              float p0x, float p0y, float p0z,
                                              float p1x, float p1y, float p1z,
                                              Vector3f side0, Vector3f side1,
                                              float w0, float w1,
                                              int r, int g, int b,
                                              float alpha0, float alpha1) {
        if (alpha0 <= 0.002f && alpha1 <= 0.002f) return;

        int aCenter0 = (int) (220 * alpha0);
        int aCenter1 = (int) (220 * alpha1);
        int colCenter0 = (aCenter0 << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        int colCenter1 = (aCenter1 << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);

        int colEdge0 = (0 << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        int colEdge1 = (0 << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);

        float l0x = p0x - side0.x * w0, l0y = p0y - side0.y * w0, l0z = p0z - side0.z * w0;
        float r0x = p0x + side0.x * w0, r0y = p0y + side0.y * w0, r0z = p0z + side0.z * w0;

        float l1x = p1x - side1.x * w1, l1y = p1y - side1.y * w1, l1z = p1z - side1.z * w1;
        float r1x = p1x + side1.x * w1, r1y = p1y + side1.y * w1, r1z = p1z + side1.z * w1;

        // Левое крыло (спадает от центра к левому краю до 0 альфы)
        vc.vertex(entry, l0x, l0y, l0z).color(colEdge0);
        vc.vertex(entry, p0x, p0y, p0z).color(colCenter0);
        vc.vertex(entry, p1x, p1y, p1z).color(colCenter1);
        vc.vertex(entry, l1x, l1y, l1z).color(colEdge1);

        // Правое крыло (спадает от центра к правому краю до 0 альфы)
        vc.vertex(entry, p0x, p0y, p0z).color(colCenter0);
        vc.vertex(entry, r0x, r0y, r0z).color(colEdge0);
        vc.vertex(entry, r1x, r1y, r1z).color(colEdge1);
        vc.vertex(entry, p1x, p1y, p1z).color(colCenter1);
    }

    // === CLICKGUI SETTINGS RENDERING ===

    public static void updateAnimations(float dt) {
        float speed = dt * 18f;

        float targetSoulSize = (RenderConfiguration.soulSize - 0.5f) / (2.5f - 0.5f);
        targetSoulSize = Math.max(0f, Math.min(1f, targetSoulSize));
        animSoulSizePct = (animSoulSizePct < 0f) ? targetSoulSize : GlyphAtlasBuffer.approach(animSoulSizePct, targetSoulSize, speed);

        float targetSoulCount = (RenderConfiguration.soulCount - 2f) / (6f - 2f);
        targetSoulCount = Math.max(0f, Math.min(1f, targetSoulCount));
        animSoulCountPct = (animSoulCountPct < 0f) ? targetSoulCount : GlyphAtlasBuffer.approach(animSoulCountPct, targetSoulCount, speed);

        float targetSoulSpeed = (RenderConfiguration.soulSpeed - 0.5f) / (3.0f - 0.5f);
        targetSoulSpeed = Math.max(0f, Math.min(1f, targetSoulSpeed));
        animSoulSpeedPct = (animSoulSpeedPct < 0f) ? targetSoulSpeed : GlyphAtlasBuffer.approach(animSoulSpeedPct, targetSoulSpeed, speed);

        float targetSparkSize = (RenderConfiguration.sparkSize - 0.5f) / (2.5f - 0.5f);
        targetSparkSize = Math.max(0f, Math.min(1f, targetSparkSize));
        animSparkSizePct = (animSparkSizePct < 0f) ? targetSparkSize : GlyphAtlasBuffer.approach(animSparkSizePct, targetSparkSize, speed);

        float targetSparkCount = (RenderConfiguration.sparkCount - 10f) / (50f - 10f);
        targetSparkCount = Math.max(0f, Math.min(1f, targetSparkCount));
        animSparkCountPct = (animSparkCountPct < 0f) ? targetSparkCount : GlyphAtlasBuffer.approach(animSparkCountPct, targetSparkCount, speed);

        float targetSparkSpeed = (RenderConfiguration.sparkSpeed - 0.5f) / (3.0f - 0.5f);
        targetSparkSpeed = Math.max(0f, Math.min(1f, targetSparkSpeed));
        animSparkSpeedPct = (animSparkSpeedPct < 0f) ? targetSparkSpeed : GlyphAtlasBuffer.approach(animSparkSpeedPct, targetSparkSpeed, speed);

        float targetSquareSize = (RenderConfiguration.squareSize - 0.5f) / (2.5f - 0.5f);
        targetSquareSize = Math.max(0f, Math.min(1f, targetSquareSize));
        animSquareSizePct = (animSquareSizePct < 0f) ? targetSquareSize : GlyphAtlasBuffer.approach(animSquareSizePct, targetSquareSize, speed);

        float targetSquareSpeed = (RenderConfiguration.squareSpeed - 0.5f) / (3.0f - 0.5f);
        targetSquareSpeed = Math.max(0f, Math.min(1f, targetSquareSpeed));
        animSquareSpeedPct = (animSquareSpeedPct < 0f) ? targetSquareSpeed : GlyphAtlasBuffer.approach(animSquareSpeedPct, targetSquareSpeed, speed);
    }

    public static float getSettingsHeight(float startY) {
        int sliderCount = (RenderConfiguration.targetEspMode == RenderConfiguration.TargetEspMode.SQUARE) ? 2 : 3;
        return startY + 42f + sliderCount * 36f + 62f;
    }

    public static float drawSettings(Graphics2D g, int mx, int my, float rx, float rw, float startY, boolean popupOpen) {
        float y = startY;

        // Режим TargetESP
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(StrVault.MODE_LBL(), rx, y);

        float modeBtnY = y + 6f;
        float modeBtnH = 22f;
        float gap = 4f;
        RenderConfiguration.TargetEspMode[] modes = RenderConfiguration.TargetEspMode.values();
        float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;

        for (int i = 0; i < modes.length; i++) {
            RenderConfiguration.TargetEspMode tm = modes[i];
            float bx = rx + i * (modeBtnW + gap);
            boolean active = (RenderConfiguration.targetEspMode == tm);
            boolean hov = !popupOpen && mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH;

            g.setColor(active ? new Color(218, 225, 238) : (hov ? new Color(38, 42, 52) : new Color(22, 24, 30)));
            g.fill(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 6f, 6f));
            if (!active) {
                g.setColor(hov ? new Color(150, 160, 180, 160) : new Color(60, 66, 80, 120));
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(bx, modeBtnY, modeBtnW, modeBtnH, 6f, 6f));
            }

            g.setFont(active ? GlyphAtlasBuffer.FONT_SMALL_BOLD : GlyphAtlasBuffer.FONT_SMALL);
            g.setColor(active ? new Color(16, 18, 24) : (hov ? new Color(230, 235, 248) : new Color(170, 178, 195)));
            String mName = tm.getDisplayName();
            int mw = g.getFontMetrics().stringWidth(mName);
            g.drawString(mName, bx + (modeBtnW - mw) / 2f, modeBtnY + 15f);
        }

        y += 42f;

        RenderConfiguration.TargetEspMode mode = RenderConfiguration.targetEspMode;
        if (mode == RenderConfiguration.TargetEspMode.SOULS) {
            y = drawSlider(g, rx, rw, y, StrVault.SIZE_LBL(),
                    String.format(Locale.ROOT, "%.1fx", RenderConfiguration.soulSize),
                    animSoulSizePct, activeDrag == DraggingSlider.SOUL_SIZE);
            y = drawSlider(g, rx, rw, y, StrVault.COUNT_LBL(),
                    String.valueOf(RenderConfiguration.soulCount),
                    animSoulCountPct, activeDrag == DraggingSlider.SOUL_COUNT);
            y = drawSlider(g, rx, rw, y, StrVault.SPEED_LBL(),
                    String.format(Locale.ROOT, "%.1fx", RenderConfiguration.soulSpeed),
                    animSoulSpeedPct, activeDrag == DraggingSlider.SOUL_SPEED);
        } else if (mode == RenderConfiguration.TargetEspMode.SPARKS) {
            y = drawSlider(g, rx, rw, y, StrVault.SIZE_LBL(),
                    String.format(Locale.ROOT, "%.1fx", RenderConfiguration.sparkSize),
                    animSparkSizePct, activeDrag == DraggingSlider.SPARK_SIZE);
            y = drawSlider(g, rx, rw, y, StrVault.COUNT_LBL(),
                    String.valueOf(RenderConfiguration.sparkCount),
                    animSparkCountPct, activeDrag == DraggingSlider.SPARK_COUNT);
            y = drawSlider(g, rx, rw, y, StrVault.UP_SPEED_LBL(),
                    String.format(Locale.ROOT, "%.1fx", RenderConfiguration.sparkSpeed),
                    animSparkSpeedPct, activeDrag == DraggingSlider.SPARK_SPEED);
        } else if (mode == RenderConfiguration.TargetEspMode.SQUARE) {
            y = drawSlider(g, rx, rw, y, StrVault.SIZE_LBL(),
                    String.format(Locale.ROOT, "%.1fx", RenderConfiguration.squareSize),
                    animSquareSizePct, activeDrag == DraggingSlider.SQUARE_SIZE);
            y = drawSlider(g, rx, rw, y, StrVault.SPEED_LBL(),
                    String.format(Locale.ROOT, "%.1fx", RenderConfiguration.squareSpeed),
                    animSquareSpeedPct, activeDrag == DraggingSlider.SQUARE_SPEED);
        }

        // Блок регулировки цвета
        y = drawColorSection(g, mx, my, rx, rw, y, popupOpen);

        return y;
    }

    private static float drawColorSection(Graphics2D g, int mx, int my, float rx, float rw, float y, boolean popupOpen) {
        RenderConfiguration.TargetEspMode mode = RenderConfiguration.targetEspMode;
        int curRawCol = RenderConfiguration.getRawTargetEspColor(mode);

        // 1. Заголовок "Цвет" и превью текущего цвета
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(StrVault.COLOR_LBL(), rx, y);

        float prevW = 32f;
        float prevH = 12f;
        float prevX = rx + rw - prevW;
        float prevY = y - 9f;

        if (curRawCol == -1) {
            // Превью радужного динамического градиента
            float[] fr = {0f, 0.25f, 0.5f, 0.75f, 1f};
            Color[] cr = {Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.MAGENTA};
            g.setPaint(new LinearGradientPaint(prevX, prevY, prevX + prevW, prevY, fr, cr));
            g.fill(new RoundRectangle2D.Float(prevX, prevY, prevW, prevH, 4f, 4f));
        } else {
            g.setColor(new Color(curRawCol & 0xFFFFFF));
            g.fill(new RoundRectangle2D.Float(prevX, prevY, prevW, prevH, 4f, 4f));
        }
        g.setColor(new Color(60, 66, 80, 160));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(prevX, prevY, prevW, prevH, 4f, 4f));

        y += 10f;

        // 2. Палитра пресетов (8 аккуратных плашек в 1 ряд)
        float swatchGap = 4f;
        float swatchW = (rw - swatchGap * (PRESET_COLORS.length - 1)) / PRESET_COLORS.length;
        float swatchH = 15f;
        float swatchY = y;

        for (int i = 0; i < PRESET_COLORS.length; i++) {
            int pCol = PRESET_COLORS[i];
            float sx = rx + i * (swatchW + swatchGap);
            boolean isSel = (curRawCol == pCol);
            boolean hov = !popupOpen && mx >= sx && mx <= sx + swatchW && my >= swatchY && my <= swatchY + swatchH;

            if (pCol == -1) {
                float[] fr = {0f, 0.33f, 0.66f, 1f};
                Color[] cr = {Color.RED, Color.GREEN, Color.CYAN, Color.MAGENTA};
                g.setPaint(new LinearGradientPaint(sx, swatchY, sx + swatchW, swatchY, fr, cr));
                g.fill(new RoundRectangle2D.Float(sx, swatchY, swatchW, swatchH, 4f, 4f));
            } else {
                g.setColor(new Color(pCol & 0xFFFFFF));
                g.fill(new RoundRectangle2D.Float(sx, swatchY, swatchW, swatchH, 4f, 4f));
            }

            if (isSel) {
                g.setColor(Color.WHITE);
                g.setStroke(new BasicStroke(1.8f));
                g.draw(new RoundRectangle2D.Float(sx - 0.5f, swatchY - 0.5f, swatchW + 1f, swatchH + 1f, 5f, 5f));
            } else if (hov) {
                g.setColor(new Color(255, 255, 255, 180));
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(sx, swatchY, swatchW, swatchH, 4f, 4f));
            } else {
                g.setColor(new Color(20, 24, 30, 140));
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(sx, swatchY, swatchW, swatchH, 4f, 4f));
            }
        }

        y += swatchH + 10f;

        // 3. Плавный слайдер спектра оттенков (Hue Slider)
        float hueY = y;
        float hueH = 6f;

        float[] frHue = {0.0f, 0.17f, 0.33f, 0.50f, 0.67f, 0.83f, 1.0f};
        Color[] crHue = {Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED};
        g.setPaint(new LinearGradientPaint(rx, hueY, rx + rw, hueY, frHue, crHue));
        g.fill(new RoundRectangle2D.Float(rx, hueY, rw, hueH, hueH, hueH));

        g.setColor(new Color(50, 56, 68, 120));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(rx, hueY, rw, hueH, hueH, hueH));

        // Позиция ползунка оттенка
        float huePct;
        if (curRawCol == -1) {
            huePct = (float) (((System.currentTimeMillis() % 4000L) / 4000.0));
        } else {
            int cr = (curRawCol >> 16) & 0xFF;
            int cg = (curRawCol >> 8) & 0xFF;
            int cb = curRawCol & 0xFF;
            float[] hsb = Color.RGBtoHSB(cr, cg, cb, null);
            huePct = hsb[0];
        }

        float thumbX = rx + rw * Math.max(0f, Math.min(1f, huePct));
        float thumbR = (activeDrag == DraggingSlider.COLOR_HUE) ? 12f : 10f;

        if (activeDrag == DraggingSlider.COLOR_HUE) {
            g.setColor(new Color(255, 255, 255, 60));
            g.fill(new Ellipse2D.Float(thumbX - 8f, hueY + hueH / 2f - 8f, 16f, 16f));
        }
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(thumbX - thumbR / 2f, hueY + hueH / 2f - thumbR / 2f, thumbR, thumbR));
        g.setColor(new Color(30, 34, 42));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new Ellipse2D.Float(thumbX - thumbR / 2f, hueY + hueH / 2f - thumbR / 2f, thumbR, thumbR));

        return y + 22f;
    }

    private static float drawSlider(Graphics2D g, float rx, float rw, float y, String label, String valStr, float pct, boolean dragging) {
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(label, rx, y);

        int dw = g.getFontMetrics().stringWidth(valStr);
        g.setColor(new Color(220, 228, 245));
        g.drawString(valStr, rx + rw - dw, y);

        float sliderY = y + 10f;
        float sliderH = 6f;
        g.setColor(new Color(22, 24, 30));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));
        g.setColor(new Color(55, 60, 72, 120));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(rx, sliderY, rw, sliderH, sliderH, sliderH));

        float clampedPct = Math.max(0f, Math.min(1f, pct));
        float fillW = rw * clampedPct;

        g.setColor(new Color(218, 225, 238));
        g.fill(new RoundRectangle2D.Float(rx, sliderY, fillW, sliderH, sliderH, sliderH));

        float thumbR = dragging ? 13f : 11f;
        if (dragging) {
            g.setColor(new Color(225, 232, 248, 65));
            g.fill(new Ellipse2D.Float(rx + fillW - 9f, sliderY + sliderH / 2f - 9f, 18f, 18f));
        }
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(rx + fillW - thumbR / 2f, sliderY + sliderH / 2f - thumbR / 2f, thumbR, thumbR));

        return y + 36f;
    }

    public static boolean mouseClicked(double mx, double my, float rx, float rw, float startY) {
        float y = startY;

        // Клик по режимам
        float modeBtnY = y + 6f;
        float modeBtnH = 22f;
        float gap = 4f;
        RenderConfiguration.TargetEspMode[] modes = RenderConfiguration.TargetEspMode.values();
        float modeBtnW = (rw - gap * (modes.length - 1)) / modes.length;

        for (int i = 0; i < modes.length; i++) {
            float bx = rx + i * (modeBtnW + gap);
            if (mx >= bx && mx <= bx + modeBtnW && my >= modeBtnY && my <= modeBtnY + modeBtnH) {
                RenderConfiguration.targetEspMode = modes[i];
                RenderConfiguration.save();
                return true;
            }
        }

        y += 42f;

        RenderConfiguration.TargetEspMode mode = RenderConfiguration.targetEspMode;
        if (mode == RenderConfiguration.TargetEspMode.SOULS) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SOUL_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SOUL_COUNT)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SOUL_SPEED)) return true;
            y += 36f;
        } else if (mode == RenderConfiguration.TargetEspMode.SPARKS) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SPARK_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SPARK_COUNT)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SPARK_SPEED)) return true;
            y += 36f;
        } else if (mode == RenderConfiguration.TargetEspMode.SQUARE) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SQUARE_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SQUARE_SPEED)) return true;
            y += 36f;
        }

        // Клик по палитре цветов пресетов
        float swatchGap = 4f;
        float swatchW = (rw - swatchGap * (PRESET_COLORS.length - 1)) / PRESET_COLORS.length;
        float swatchH = 15f;
        float swatchY = y + 10f;
        if (my >= swatchY && my <= swatchY + swatchH) {
            for (int i = 0; i < PRESET_COLORS.length; i++) {
                float sx = rx + i * (swatchW + swatchGap);
                if (mx >= sx && mx <= sx + swatchW) {
                    RenderConfiguration.setTargetEspColor(RenderConfiguration.targetEspMode, PRESET_COLORS[i]);
                    return true;
                }
            }
        }

        // Клик по слайдеру оттенка
        float hueY = swatchY + swatchH + 10f;
        if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= hueY - 8 && my <= hueY + 16) {
            activeDrag = DraggingSlider.COLOR_HUE;
            updateDrag(mx, rx, rw);
            return true;
        }

        return false;
    }

    private static boolean checkSliderClick(double mx, double my, float rx, float rw, float y, DraggingSlider slider) {
        float sliderY = y + 10f;
        if (mx >= rx - 6 && mx <= rx + rw + 6 && my >= sliderY - 8 && my <= sliderY + 16) {
            activeDrag = slider;
            updateDrag(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseDragged(double mx, float rx, float rw) {
        if (activeDrag != DraggingSlider.NONE) {
            updateDrag(mx, rx, rw);
            return true;
        }
        return false;
    }

    public static boolean mouseReleased() {
        if (activeDrag != DraggingSlider.NONE) {
            activeDrag = DraggingSlider.NONE;
            RenderConfiguration.save();
            return true;
        }
        return false;
    }

    private static void updateDrag(double mx, float rx, float rw) {
        float pct = (float) ((mx - rx) / rw);
        pct = Math.max(0f, Math.min(1f, pct));

        switch (activeDrag) {
            case SOUL_SIZE -> {
                RenderConfiguration.soulSize = Math.round((0.5f + pct * 2.0f) * 10f) / 10f;
            }
            case SOUL_COUNT -> {
                RenderConfiguration.soulCount = Math.round(2 + pct * 4f);
            }
            case SOUL_SPEED -> {
                RenderConfiguration.soulSpeed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case SPARK_SIZE -> {
                RenderConfiguration.sparkSize = Math.round((0.5f + pct * 2.0f) * 10f) / 10f;
            }
            case SPARK_COUNT -> {
                RenderConfiguration.sparkCount = Math.round(10 + pct * 40f);
            }
            case SPARK_SPEED -> {
                RenderConfiguration.sparkSpeed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case SQUARE_SIZE -> {
                RenderConfiguration.squareSize = Math.round((0.5f + pct * 2.0f) * 10f) / 10f;
            }
            case SQUARE_SPEED -> {
                RenderConfiguration.squareSpeed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case COLOR_HUE -> {
                int newCol = Color.HSBtoRGB(pct, 0.9f, 1.0f) & 0xFFFFFF;
                RenderConfiguration.setTargetEspColor(RenderConfiguration.targetEspMode, newCol);
            }
            default -> {}
        }
    }
}
