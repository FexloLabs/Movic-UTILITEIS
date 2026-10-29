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
        SOUL_SPARKS,
        SPARK_SIZE,
        SPARK_COUNT,
        SPARK_SPEED,
        SQUARE_SIZE,
        SQUARE_SPEED,
        CYLINDER_SIZE,
        CYLINDER_SPEED,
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
    private static float animSoulSparksPct = -1f;
    private static float animSparkSizePct = -1f;
    private static float animSparkCountPct = -1f;
    private static float animSparkSpeedPct = -1f;
    private static float animSquareSizePct = -1f;
    private static float animSquareSpeedPct = -1f;
    private static float animCylinderSizePct = -1f;
    private static float animCylinderSpeedPct = -1f;

    private DynamicParticlePass() {}

    public static void registerEntries() {
        RenderConfiguration.TARGET_ESP = new RenderConfiguration.Entry(
                "m4", RenderConfiguration.Category.VISUALS, false, -1, null);
        RenderConfiguration.ENTRIES.add(RenderConfiguration.TARGET_ESP);
        initDynamicLighting();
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

    private static boolean dynamicLightRegistered = false;

    private static void initDynamicLighting() {
        if (dynamicLightRegistered) return;
        dynamicLightRegistered = true;
        try {
            Class<?> handlersClass = Class.forName("dev.lambdaurora.lambdynlights.api.DynamicLightHandlers");
            Class<?> handlerInterface = Class.forName("dev.lambdaurora.lambdynlights.api.DynamicLightHandler");
            java.lang.reflect.Method registerMethod = handlersClass.getMethod("registerDynamicLightHandler", net.minecraft.entity.EntityType.class, handlerInterface);

            Object handler = java.lang.reflect.Proxy.newProxyInstance(
                handlersClass.getClassLoader(),
                new Class<?>[]{handlerInterface},
                (proxy, method, args) -> {
                    if ("getLuminance".equals(method.getName())) {
                        Object entity = args[0];
                        if (entity == lastTarget && lastTarget != null && renderAlpha > 0.05f) {
                            return 15; // Максимальная яркость динамического освещения цели и души
                        }
                        return 0;
                    }
                    if ("isWaterSensitive".equals(method.getName())) {
                        return false;
                    }
                    return null;
                }
            );

            for (java.lang.reflect.Field f : net.minecraft.entity.EntityType.class.getFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && net.minecraft.entity.EntityType.class.isAssignableFrom(f.getType())) {
                    try {
                        Object et = f.get(null);
                        if (et instanceof net.minecraft.entity.EntityType) {
                            registerMethod.invoke(null, et, handler);
                        }
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
    }

    private static RenderLayer getLayer() {
        if (particleLayer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/dynamic_particle_esp"))
                    .withCull(false)
                    .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                    .withDepthWrite(true)
                    .withBlend(BlendFunction.TRANSLUCENT)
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
        } else if (mode == RenderConfiguration.TargetEspMode.CYLINDER) {
            renderCylinder(vc, entry, right, up, relX, relY, relZ, w, h, fade);
        }

        if (consumers instanceof VertexConsumerProvider.Immediate imm) {
            imm.draw(layer);
        }
    }

    // === 1. ДУШИ: ИДЕАЛЬНЫЙ СВЕТЯЩИЙСЯ 3D ШАР С ДЛИННЫМ ВЫТЯНУТЫМ ХВОСТОМ, РАЗРЯДАМИ И ИСКРАМИ ===
    private static void renderSouls(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                   float relX, float relY, float relZ, float w, float h, float fade) {
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        float scale = RenderConfiguration.soulSize;
        float radius = (w * 0.75f + 0.35f) * scale;
        double centerY = relY + h * 0.5;
        double speed = RenderConfiguration.soulSpeed;
        int count = Math.max(1, RenderConfiguration.soulCount);

        int baseColor = RenderConfiguration.getTargetEspColor(RenderConfiguration.TargetEspMode.SOULS, time);
        int baseR = (baseColor >> 16) & 0xFF;
        int baseG = (baseColor >> 8) & 0xFF;
        int baseB = baseColor & 0xFF;

        float headRadius = 0.17f * scale; // Радиус идеального 3D шара
        int tailSegments = 45; // 45 сегментов для длинного, грациозно вытянутого шлейфа
        int radialFacets = 32; // 32 грани для идеально гладкой геометрии без полигональности

        // Вектор света
        float lx = 0.35f, ly = 0.90f, lz = 0.25f;
        float lLen = (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
        lx /= lLen; ly /= lLen; lz /= lLen;

        for (int i = 0; i < count; i++) {
            double phase = i * (Math.PI * 2.0 / count);
            // Шаг времени для длинного вытянутого шлейфа (хвост охватывает 120-160 градусов орбиты!)
            double stepDt = 0.024 / Math.max(0.5, speed);

            // 1. Осевые точки траектории движения (от идеального шара-головы к кончику хвоста)
            float[] spineX = new float[tailSegments + 1];
            float[] spineY = new float[tailSegments + 1];
            float[] spineZ = new float[tailSegments + 1];

            for (int k = 0; k <= tailSegments; k++) {
                double t_k = time - k * stepDt;
                double angle_k = t_k * speed * 2.4 + phase;
                double orbitR_k = radius * (1.0 + 0.06 * Math.sin(t_k * 3.0 + i * 2.1));
                double vertOff_k = Math.sin(angle_k * 1.5 + i * 1.2) * (h * 0.35);

                spineX[k] = relX + (float) (Math.cos(angle_k) * orbitR_k);
                spineY[k] = (float) (centerY + vertOff_k);
                spineZ[k] = relZ + (float) (Math.sin(angle_k) * orbitR_k);
            }

            // 2. ОТРИСОВКА ИДЕАЛЬНОГО 3D ШАРА НА ПЕРЕДНЕМ ПЛАНЕ (Голова души)
            drawPerfectSphere(vc, entry, spineX[0], spineY[0], spineZ[0], headRadius,
                    lx, ly, lz, baseR, baseG, baseB, fade);

            // 3. ОТРИСОВКА ДЛИННОГО ВЫТЯНУТОГО ХВОСТА (Плавный монотонный 32-гранный шлейф)
            drawElongatedTail(vc, entry, spineX, spineY, spineZ, tailSegments, radialFacets, headRadius,
                    lx, ly, lz, baseR, baseG, baseB, fade);

            // 4. Зигзагообразные дуги молний вокруг шара и вдоль шлейфа
            drawLightningDischarges(vc, entry, right, up, spineX, spineY, spineZ, headRadius, scale, time, i, fade, baseR, baseG, baseB);

            // 5. Рой электрических искр вокруг вытянутого тела (регулируется слайдером)
            drawElectricSparks(vc, entry, right, up, spineX, spineY, spineZ, headRadius, scale, time, i, fade);
        }
    }

    // === ИДЕАЛЬНЫЙ 3D ШАР: ГЕОМЕТРИЧЕСКИ ТОЧНАЯ UV-СФЕРА С ОСЛЕПИТЕЛЬНО ПЛАЗМЕННЫМ ЦЕНТРОМ ===
    private static void drawPerfectSphere(VertexConsumer vc, MatrixStack.Entry entry,
                                          float cx, float cy, float cz, float radius,
                                          float lx, float ly, float lz,
                                          int baseR, int baseG, int baseB, float fade) {
        int latBands = 16;
        int lonBands = 32;

        float[][] sx = new float[latBands + 1][lonBands + 1];
        float[][] sy = new float[latBands + 1][lonBands + 1];
        float[][] sz = new float[latBands + 1][lonBands + 1];
        int[][] sCol = new int[latBands + 1][lonBands + 1];

        int alpha = (int) Math.min(255, 255 * fade);

        for (int lat = 0; lat <= latBands; lat++) {
            double theta = lat * Math.PI / latBands; // 0 to PI
            float sinTheta = (float) Math.sin(theta);
            float cosTheta = (float) Math.cos(theta);

            for (int lon = 0; lon <= lonBands; lon++) {
                double phi = lon * 2.0 * Math.PI / lonBands; // 0 to 2PI
                float sinPhi = (float) Math.sin(phi);
                float cosPhi = (float) Math.cos(phi);

                float nx = cosPhi * sinTheta;
                float ny = cosTheta;
                float nz = sinPhi * sinTheta;

                sx[lat][lon] = cx + radius * nx;
                sy[lat][lon] = cy + radius * ny;
                sz[lat][lon] = cz + radius * nz;

                // Точное освещение с бликом и короной
                float diff = Math.max(0f, nx * lx + ny * ly + nz * lz);
                float ex = -sx[lat][lon], ey = -sy[lat][lon], ez = -sz[lat][lon];
                float eLen = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
                if (eLen > 1.0e-5f) { ex /= eLen; ey /= eLen; ez /= eLen; }

                float viewDot = Math.max(0f, nx * ex + ny * ey + nz * ez);
                float hotSpot = (float) Math.pow(viewDot, 1.8);
                float rimGlow = (float) Math.pow(1.0f - viewDot, 2.2);

                int cR = Math.min(255, (int) (baseR * (0.80f + 0.35f * diff + 0.40f * rimGlow) + 255f * (0.75f * hotSpot)));
                int cG = Math.min(255, (int) (baseG * (0.80f + 0.35f * diff + 0.40f * rimGlow) + 255f * (0.75f * hotSpot)));
                int cB = Math.min(255, (int) (baseB * (0.80f + 0.35f * diff + 0.40f * rimGlow) + 255f * (0.75f * hotSpot)));

                sCol[lat][lon] = (alpha << 24) | (cR << 16) | (cG << 8) | cB;
            }
        }

        // Квады внешней светящейся сферы
        for (int lat = 0; lat < latBands; lat++) {
            for (int lon = 0; lon < lonBands; lon++) {
                int nextLon = lon + 1;
                int nextLat = lat + 1;

                vc.vertex(entry, sx[lat][lon], sy[lat][lon], sz[lat][lon]).color(sCol[lat][lon]);
                vc.vertex(entry, sx[lat][nextLon], sy[lat][nextLon], sz[lat][nextLon]).color(sCol[lat][nextLon]);
                vc.vertex(entry, sx[nextLat][nextLon], sy[nextLat][nextLon], sz[nextLat][nextLon]).color(sCol[nextLat][nextLon]);
                vc.vertex(entry, sx[nextLat][lon], sy[nextLat][lon], sz[nextLat][lon]).color(sCol[nextLat][lon]);
            }
        }

        // Внутреннее раскалённое белое ядро плазмы (55% радиуса, 100% светимость)
        float coreR = radius * 0.55f;
        int coreAlpha = (int) Math.min(255, 240 * fade);
        int coreCol = (coreAlpha << 24) | 0xFFFFFF;

        int cLatBands = 8;
        int cLonBands = 16;
        for (int lat = 0; lat < cLatBands; lat++) {
            double theta1 = lat * Math.PI / cLatBands;
            double theta2 = (lat + 1) * Math.PI / cLatBands;
            float st1 = (float) Math.sin(theta1), ct1 = (float) Math.cos(theta1);
            float st2 = (float) Math.sin(theta2), ct2 = (float) Math.cos(theta2);

            for (int lon = 0; lon < cLonBands; lon++) {
                double phi1 = lon * 2.0 * Math.PI / cLonBands;
                double phi2 = (lon + 1) * 2.0 * Math.PI / cLonBands;
                float sp1 = (float) Math.sin(phi1), cp1 = (float) Math.cos(phi1);
                float sp2 = (float) Math.sin(phi2), cp2 = (float) Math.cos(phi2);

                vc.vertex(entry, cx + coreR * cp1 * st1, cy + coreR * ct1, cz + coreR * sp1 * st1).color(coreCol);
                vc.vertex(entry, cx + coreR * cp2 * st1, cy + coreR * ct1, cz + coreR * sp2 * st1).color(coreCol);
                vc.vertex(entry, cx + coreR * cp2 * st2, cy + coreR * ct2, cz + coreR * sp2 * st2).color(coreCol);
                vc.vertex(entry, cx + coreR * cp1 * st2, cy + coreR * ct2, cz + coreR * sp1 * st2).color(coreCol);
            }
        }
    }

    // === ДЛИННЫЙ ВЫТЯНУТЫЙ ХВОСТ: ПЛАВНО СУЖАЮЩИЙСЯ 32-ГРАННЫЙ ОБТЕКАЕМЫЙ ШЛЕЙФ ===
    private static void drawElongatedTail(VertexConsumer vc, MatrixStack.Entry entry,
                                          float[] spineX, float[] spineY, float[] spineZ,
                                          int segments, int radialFacets, float headRadius,
                                          float lx, float ly, float lz,
                                          int baseR, int baseG, int baseB, float fade) {
        float[][] ringX = new float[segments + 1][radialFacets];
        float[][] ringY = new float[segments + 1][radialFacets];
        float[][] ringZ = new float[segments + 1][radialFacets];
        int[][] ringCol = new int[segments + 1][radialFacets];

        for (int k = 0; k <= segments; k++) {
            float u = (float) k / (float) segments; // 0.0 at head -> 1.0 at tail end
            // Идеальное непрерывное аэродинамическое сужение от радиуса шара до кончика
            float r_k = Math.max(0.002f, headRadius * (float) Math.pow(1.0f - u, 1.35));

            float tx, ty, tz;
            if (k == 0) {
                tx = spineX[0] - spineX[1]; ty = spineY[0] - spineY[1]; tz = spineZ[0] - spineZ[1];
            } else if (k == segments) {
                tx = spineX[segments - 1] - spineX[segments]; ty = spineY[segments - 1] - spineY[segments]; tz = spineZ[segments - 1] - spineZ[segments];
            } else {
                tx = spineX[k - 1] - spineX[k + 1]; ty = spineY[k - 1] - spineY[k + 1]; tz = spineZ[k - 1] - spineZ[k + 1];
            }
            float tLen = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tLen < 1.0e-5f) { tx = 1f; ty = 0f; tz = 0f; } else { tx /= tLen; ty /= tLen; tz /= tLen; }

            float refX = 0f, refY = 1f, refZ = 0f;
            if (Math.abs(ty) > 0.95f) { refX = 1f; refY = 0f; refZ = 0f; }
            float ux = ty * refZ - tz * refY, uy = tz * refX - tx * refZ, uz = tx * refY - ty * refX;
            float uLen = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            if (uLen < 1.0e-5f) { ux = 1f; uy = 0f; uz = 0f; } else { ux /= uLen; uy /= uLen; uz /= uLen; }

            float vx = ty * uz - tz * uy, vy = tz * ux - tx * uz, vz = tx * uy - ty * ux;

            // Плавное угасание прозрачности к кончику хвоста
            float tailAlpha = (float) (Math.pow(1.0f - u, 1.30)) * fade;
            int alphaVal = (int) Math.min(255, 255 * tailAlpha);

            for (int m = 0; m < radialFacets; m++) {
                double angle = m * (Math.PI * 2.0 / radialFacets);
                float cosA = (float) Math.cos(angle);
                float sinA = (float) Math.sin(angle);

                float nx = ux * cosA + vx * sinA;
                float ny = uy * cosA + vy * sinA;
                float nz = uz * cosA + vz * sinA;

                ringX[k][m] = spineX[k] + nx * r_k;
                ringY[k][m] = spineY[k] + ny * r_k;
                ringZ[k][m] = spineZ[k] + nz * r_k;

                float diff = Math.max(0f, nx * lx + ny * ly + nz * lz);
                float ex = -ringX[k][m], ey = -ringY[k][m], ez = -ringZ[k][m];
                float eLen = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
                if (eLen > 1.0e-5f) { ex /= eLen; ey /= eLen; ez /= eLen; }

                float viewDot = Math.max(0f, nx * ex + ny * ey + nz * ez);
                float hotSpot = (float) Math.pow(viewDot, 1.8) * (1.0f - u * 0.7f);
                float rimGlow = (float) Math.pow(1.0f - viewDot, 2.2);

                int cR = Math.min(255, (int) (baseR * (0.80f + 0.35f * diff + 0.40f * rimGlow) + 255f * (0.70f * hotSpot)));
                int cG = Math.min(255, (int) (baseG * (0.80f + 0.35f * diff + 0.40f * rimGlow) + 255f * (0.75f * hotSpot)));
                int cB = Math.min(255, (int) (baseB * (0.80f + 0.35f * diff + 0.40f * rimGlow) + 255f * (0.75f * hotSpot)));

                ringCol[k][m] = (alphaVal << 24) | (cR << 16) | (cG << 8) | cB;
            }
        }

        // Рендерим квады вытянутого тела хвоста
        for (int k = 0; k < segments; k++) {
            int nextK = k + 1;
            for (int m = 0; m < radialFacets; m++) {
                int nextM = (m + 1) % radialFacets;
                vc.vertex(entry, ringX[k][m], ringY[k][m], ringZ[k][m]).color(ringCol[k][m]);
                vc.vertex(entry, ringX[k][nextM], ringY[k][nextM], ringZ[k][nextM]).color(ringCol[k][nextM]);
                vc.vertex(entry, ringX[nextK][nextM], ringY[nextK][nextM], ringZ[nextK][nextM]).color(ringCol[nextK][nextM]);
                vc.vertex(entry, ringX[nextK][m], ringY[nextK][m], ringZ[nextK][m]).color(ringCol[nextK][m]);
            }
        }
    }

    // === 4. ЦИЛИНДР (ИЗ WEXSIDE): ПЛАВНО КОЛЕБЛЮЩИЙСЯ ГРАДИЕНТНЫЙ НЕОНОВЫЙ ЦИЛИНДР ===
    private static void renderCylinder(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                      float relX, float relY, float relZ, float w, float h, float fade) {
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        float scale = RenderConfiguration.cylinderSize;
        float speed = RenderConfiguration.cylinderSpeed;
        float radius = (float) (Math.max(w, 0.1) * 0.85f) * scale;

        int color = RenderConfiguration.getTargetEspColor(RenderConfiguration.TargetEspMode.CYLINDER, time);
        int cR = (color >> 16) & 0xFF;
        int cG = (color >> 8) & 0xFF;
        int cB = color & 0xFF;

        double d = time * speed * 2.2;
        double d2 = Math.abs(1.0 + Math.sin(d - 0.45)) * 0.5;
        double d3 = Math.abs(1.0 + Math.sin(d)) * 0.5;

        float yBottom = relY + (float) (d2 * h);
        float yTop = relY + (float) (d3 * h);

        int nTop = Math.max(0, Math.min(255, Math.round(fade * 255.0f * 0.85f)));
        int nBottom = Math.max(0, Math.min(255, Math.round(fade * 255.0f * 0.08f)));

        int colTop = (nTop << 24) | (cR << 16) | (cG << 8) | cB;
        int colBottom = (nBottom << 24) | (cR << 16) | (cG << 8) | cB;
        int edgeCol = ((int) Math.min(255, 255 * fade) << 24) | (Math.min(255, (int)(cR * 1.2f)) << 16) | (Math.min(255, (int)(cG * 1.2f)) << 8) | Math.min(255, (int)(cB * 1.2f));

        int slices = 180;
        for (int i = 0; i < slices; i++) {
            float a1 = (float) (Math.PI * 2.0 * i / slices);
            float a2 = (float) (Math.PI * 2.0 * (i + 1) / slices);

            float x1 = relX + (float) Math.cos(a1) * radius;
            float z1 = relZ + (float) Math.sin(a1) * radius;
            float x2 = relX + (float) Math.cos(a2) * radius;
            float z2 = relZ + (float) Math.sin(a2) * radius;

            // Градиентное полотно цилиндра (как в Вексайде)
            vc.vertex(entry, x1, yTop, z1).color(colTop);
            vc.vertex(entry, x1, yBottom, z1).color(colBottom);
            vc.vertex(entry, x2, yBottom, z2).color(colBottom);
            vc.vertex(entry, x2, yTop, z2).color(colTop);

            // Обратная сторона цилиндра для видимости изнутри
            vc.vertex(entry, x2, yTop, z2).color(colTop);
            vc.vertex(entry, x2, yBottom, z2).color(colBottom);
            vc.vertex(entry, x1, yBottom, z1).color(colBottom);
            vc.vertex(entry, x1, yTop, z1).color(colTop);

            // Яркий контур по верхней и нижней кромке
            float edgeThick = 0.015f * scale;
            vc.vertex(entry, x1, yTop + edgeThick, z1).color(edgeCol);
            vc.vertex(entry, x1, yTop - edgeThick, z1).color(edgeCol);
            vc.vertex(entry, x2, yTop - edgeThick, z2).color(edgeCol);
            vc.vertex(entry, x2, yTop + edgeThick, z2).color(edgeCol);
        }
    }

    // === ДУГИ МОЛНИЙ ВОКРУГ ШАРОВОЙ МОЛНИИ ===
    private static void drawLightningDischarges(VertexConsumer vc, MatrixStack.Entry entry,
                                                Vector3f right, Vector3f up,
                                                float[] spineX, float[] spineY, float[] spineZ,
                                                float bulbR, float scale, double time, int soulIdx,
                                                float fade, int baseR, int baseG, int baseB) {
        int arcCount = 4;
        int colWhite = ((int) Math.min(255, 255 * fade) << 24) | 0xFFFFFF;
        int colNeon = ((int) Math.min(255, 255 * fade) << 24) | (Math.min(255, baseR + 80) << 16) | (Math.min(255, baseG + 80) << 8) | Math.min(255, baseB + 80);

        for (int a = 0; a < arcCount; a++) {
            long tickFrame = (long) (time * 24.0) + a * 97L + soulIdx * 313L;
            double startAngle = (a * (Math.PI * 2.0 / arcCount)) + Math.sin(tickFrame * 0.4) * 0.8;
            float startR = bulbR * (1.05f + 0.12f * (float) Math.sin(tickFrame * 0.7));

            float curX = spineX[1] + (right.x * (float) Math.cos(startAngle) + up.x * (float) Math.sin(startAngle)) * startR;
            float curY = spineY[1] + (right.y * (float) Math.cos(startAngle) + up.y * (float) Math.sin(startAngle)) * startR;
            float curZ = spineZ[1] + (right.z * (float) Math.cos(startAngle) + up.z * (float) Math.sin(startAngle)) * startR;

            int segments = 5;
            float arcW = 0.014f * scale;

            for (int s = 0; s < segments; s++) {
                int targetK = Math.min(spineX.length - 1, 1 + (s + 1) * 3);
                double segAngle = startAngle + (s + 1) * 0.45 * (a % 2 == 0 ? 1 : -1);
                float targetR = bulbR * (0.85f - s * 0.12f);

                double seed = tickFrame * 17.0 + s * 43.0 + a * 101.0;
                float kinkX = (float) Math.sin(seed * 1.3) * (0.040f * scale);
                float kinkY = (float) Math.cos(seed * 2.1) * (0.040f * scale);
                float kinkZ = (float) Math.sin(seed * 3.7) * (0.040f * scale);

                float nextX = spineX[targetK] + (right.x * (float) Math.cos(segAngle) + up.x * (float) Math.sin(segAngle)) * targetR + kinkX;
                float nextY = spineY[targetK] + (right.y * (float) Math.cos(segAngle) + up.y * (float) Math.sin(segAngle)) * targetR + kinkY;
                float nextZ = spineZ[targetK] + (right.z * (float) Math.cos(segAngle) + up.z * (float) Math.sin(segAngle)) * targetR + kinkZ;

                float px = up.x * arcW, py = up.y * arcW, pz = up.z * arcW;
                int col = (s % 2 == 0) ? colWhite : colNeon;

                vc.vertex(entry, curX - px, curY - py, curZ - pz).color(col);
                vc.vertex(entry, curX + px, curY + py, curZ + pz).color(col);
                vc.vertex(entry, nextX + px, nextY + py, nextZ + pz).color(col);
                vc.vertex(entry, nextX - px, nextY - py, nextZ - pz).color(col);

                curX = nextX; curY = nextY; curZ = nextZ;
            }
        }
    }

    // === БОЛЬШОЙ РОЙ ЭЛЕКТРИЧЕСКИХ ИСКР (РЕГУЛИРУЕТСЯ СЛАЙДЕРОМ) ===
    private static void drawElectricSparks(VertexConsumer vc, MatrixStack.Entry entry,
                                           Vector3f right, Vector3f up,
                                           float[] spineX, float[] spineY, float[] spineZ,
                                           float bulbR, float scale, double time, int soulIdx, float fade) {
        int sparkCount = RenderConfiguration.soulSparks;
        if (sparkCount <= 0) return;

        for (int sp = 0; sp < sparkCount; sp++) {
            double spSeed = (time * 16.0 + sp * 43.7 + soulIdx * 257.0);
            long spLife = (long) spSeed;
            float spProgress = (float) (spSeed - spLife); // 0.0 -> 1.0

            // Искра рождается вдоль вытянутого тела
            int birthK = Math.min(spineX.length - 1, (int) (((spLife * 7 + sp * 3) % spineX.length)));
            float bx = spineX[birthK];
            float by = spineY[birthK];
            float bz = spineZ[birthK];

            // Направление электрического вылета искры
            float spAngle = (float) (((spLife * 13 + sp * 17) % 360) * (Math.PI / 180.0));
            float spPitch = (float) (((spLife * 29 + sp * 11) % 180 - 90) * (Math.PI / 180.0));
            float spSpeed = 0.25f + (float) (((spLife * 19 + sp * 7) % 100) / 100.0f) * 0.35f;

            float dist = bulbR + spProgress * spSpeed * scale;
            float sx = bx + (float) (Math.cos(spAngle) * Math.cos(spPitch)) * dist;
            float sy = by + (float) Math.sin(spPitch) * dist;
            float sz = bz + (float) (Math.sin(spAngle) * Math.cos(spPitch)) * dist;

            // Лёгкий электрический излом траектории искры
            float sparkJitter = (float) Math.sin(time * 30.0 + sp * 5.0) * (0.015f * scale);
            sx += right.x * sparkJitter;
            sy += up.y * sparkJitter;

            float spAlpha = (1.0f - (float) Math.pow(spProgress, 1.4)) * fade;
            if (spAlpha > 0.02f) {
                int spCol = ((int) Math.min(255, 255 * spAlpha) << 24) | 0xFFFFFF; // Ослепительно белая вспышка
                float ss = (0.010f + 0.006f * (1.0f - spProgress)) * scale;

                // Квадратная яркая искра
                vc.vertex(entry, sx - right.x * ss, sy - right.y * ss, sz - right.z * ss).color(spCol);
                vc.vertex(entry, sx + right.x * ss, sy + right.y * ss, sz + right.z * ss).color(spCol);
                vc.vertex(entry, sx + up.x * ss, sy + up.y * ss, sz + up.z * ss).color(spCol);
                vc.vertex(entry, sx - up.x * ss, sy - up.y * ss, sz - up.z * ss).color(spCol);
            }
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

        // Полная непрозрачность (alpha = 255): сквозь каплю нельзя ничего увидеть!
        int a0 = (int) Math.min(255, 255 * alpha0);
        int a1 = (int) Math.min(255, 255 * alpha1);

        // 3D объёмное освещение: центральный освещённый гребень капли (ярче) и плавно затенённые края
        int rCenter0 = Math.min(255, (int) (r * 1.15f)), gCenter0 = Math.min(255, (int) (g * 1.15f)), bCenter0 = Math.min(255, (int) (b * 1.15f));
        int rCenter1 = Math.min(255, (int) (r * 1.15f)), gCenter1 = Math.min(255, (int) (g * 1.15f)), bCenter1 = Math.min(255, (int) (b * 1.15f));

        int rEdge0 = (int) (r * 0.65f), gEdge0 = (int) (g * 0.65f), bEdge0 = (int) (b * 0.65f);
        int rEdge1 = (int) (r * 0.65f), gEdge1 = (int) (g * 0.65f), bEdge1 = (int) (b * 0.65f);

        int colCenter0 = (a0 << 24) | (rCenter0 << 16) | (gCenter0 << 8) | bCenter0;
        int colCenter1 = (a1 << 24) | (rCenter1 << 16) | (gCenter1 << 8) | bCenter1;
        int colEdge0 = (a0 << 24) | (rEdge0 << 16) | (gEdge0 << 8) | bEdge0;
        int colEdge1 = (a1 << 24) | (rEdge1 << 16) | (gEdge1 << 8) | bEdge1;

        float l0x = p0x - side0.x * w0, l0y = p0y - side0.y * w0, l0z = p0z - side0.z * w0;
        float r0x = p0x + side0.x * w0, r0y = p0y + side0.y * w0, r0z = p0z + side0.z * w0;

        float l1x = p1x - side1.x * w1, l1y = p1y - side1.y * w1, l1z = p1z - side1.z * w1;
        float r1x = p1x + side1.x * w1, r1y = p1y + side1.y * w1, r1z = p1z + side1.z * w1;

        // Левое крыло (100% непрозрачное, затенённое к левому краю для объёма)
        vc.vertex(entry, l0x, l0y, l0z).color(colEdge0);
        vc.vertex(entry, p0x, p0y, p0z).color(colCenter0);
        vc.vertex(entry, p1x, p1y, p1z).color(colCenter1);
        vc.vertex(entry, l1x, l1y, l1z).color(colEdge1);

        // Правое крыло (100% непрозрачное, затенённое к правому краю для объёма)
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

        float targetSoulCount = (RenderConfiguration.soulCount - 1f) / (6f - 1f);
        targetSoulCount = Math.max(0f, Math.min(1f, targetSoulCount));
        animSoulCountPct = (animSoulCountPct < 0f) ? targetSoulCount : GlyphAtlasBuffer.approach(animSoulCountPct, targetSoulCount, speed);

        float targetSoulSpeed = (RenderConfiguration.soulSpeed - 0.5f) / (3.0f - 0.5f);
        targetSoulSpeed = Math.max(0f, Math.min(1f, targetSoulSpeed));
        animSoulSpeedPct = (animSoulSpeedPct < 0f) ? targetSoulSpeed : GlyphAtlasBuffer.approach(animSoulSpeedPct, targetSoulSpeed, speed);

        float targetSoulSparks = RenderConfiguration.soulSparks / 60.0f;
        targetSoulSparks = Math.max(0f, Math.min(1f, targetSoulSparks));
        animSoulSparksPct = (animSoulSparksPct < 0f) ? targetSoulSparks : GlyphAtlasBuffer.approach(animSoulSparksPct, targetSoulSparks, speed);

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

        float targetCylinderSize = (RenderConfiguration.cylinderSize - 0.5f) / (2.5f - 0.5f);
        targetCylinderSize = Math.max(0f, Math.min(1f, targetCylinderSize));
        animCylinderSizePct = (animCylinderSizePct < 0f) ? targetCylinderSize : GlyphAtlasBuffer.approach(animCylinderSizePct, targetCylinderSize, speed);

        float targetCylinderSpeed = (RenderConfiguration.cylinderSpeed - 0.5f) / (3.0f - 0.5f);
        targetCylinderSpeed = Math.max(0f, Math.min(1f, targetCylinderSpeed));
        animCylinderSpeedPct = (animCylinderSpeedPct < 0f) ? targetCylinderSpeed : GlyphAtlasBuffer.approach(animCylinderSpeedPct, targetCylinderSpeed, speed);
    }

    public static float getSettingsHeight(float startY) {
        int sliderCount = (RenderConfiguration.targetEspMode == RenderConfiguration.TargetEspMode.SQUARE ||
                           RenderConfiguration.targetEspMode == RenderConfiguration.TargetEspMode.CYLINDER) ? 2 :
                          (RenderConfiguration.targetEspMode == RenderConfiguration.TargetEspMode.SOULS) ? 4 : 3;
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
            y = drawSlider(g, rx, rw, y, StrVault.MODE_SPARKS(),
                    String.valueOf(RenderConfiguration.soulSparks),
                    animSoulSparksPct, activeDrag == DraggingSlider.SOUL_SPARKS);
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
        } else if (mode == RenderConfiguration.TargetEspMode.CYLINDER) {
            y = drawSlider(g, rx, rw, y, StrVault.SIZE_LBL(),
                    String.format(Locale.ROOT, "%.1fx", RenderConfiguration.cylinderSize),
                    animCylinderSizePct, activeDrag == DraggingSlider.CYLINDER_SIZE);
            y = drawSlider(g, rx, rw, y, StrVault.SPEED_LBL(),
                    String.format(Locale.ROOT, "%.1fx", RenderConfiguration.cylinderSpeed),
                    animCylinderSpeedPct, activeDrag == DraggingSlider.CYLINDER_SPEED);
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
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SOUL_SPARKS)) return true;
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
        } else if (mode == RenderConfiguration.TargetEspMode.CYLINDER) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.CYLINDER_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.CYLINDER_SPEED)) return true;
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
                RenderConfiguration.soulCount = Math.round(1 + pct * 5f);
            }
            case SOUL_SPEED -> {
                RenderConfiguration.soulSpeed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case SOUL_SPARKS -> {
                RenderConfiguration.soulSparks = Math.round(pct * 60f);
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
            case CYLINDER_SIZE -> {
                RenderConfiguration.cylinderSize = Math.round((0.5f + pct * 2.0f) * 10f) / 10f;
            }
            case CYLINDER_SPEED -> {
                RenderConfiguration.cylinderSpeed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case COLOR_HUE -> {
                int newCol = Color.HSBtoRGB(pct, 0.9f, 1.0f) & 0xFFFFFF;
                RenderConfiguration.setTargetEspColor(RenderConfiguration.targetEspMode, newCol);
            }
            default -> {}
        }
    }
}
