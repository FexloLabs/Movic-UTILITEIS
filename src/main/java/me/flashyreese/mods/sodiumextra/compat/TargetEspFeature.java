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
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;

// === РАЗДЕЛ CLICKGUI: VISUALS / TARGET ESP (В .jar компилируется как безобидный TargetEspFeature.class) ===
public final class TargetEspFeature {

    private static volatile LivingEntity lastTarget = null;
    private static volatile long lastAttackTime = 0L;
    private static volatile double lastX = 0, lastY = 0, lastZ = 0;
    private static volatile float lastWidth = 0.6f, lastHeight = 1.8f;
    private static double smoothX = 0, smoothY = 0, smoothZ = 0;
    private static float renderAlpha = 0.0f;
    private static long lastRenderNano = 0L;

    private static RenderLayer particleLayer;
    private static RenderLayer square2Layer;
    private static RenderLayer bloomLayer;
    private static final Identifier BLOOM_TEXTURE = Identifier.of("movic", "textures/bloom.png");

    public static final class GhostPhysics {
        public float angle;
        public Vec3d position = Vec3d.ZERO;
        public final java.util.List<Vec3d> positionHistory = new java.util.ArrayList<>();
    }

    public static final java.util.List<GhostPhysics> ghostPhysics = new java.util.ArrayList<>();
    public static long lastGhostUpdateTimestamp = 0L;
    public static long lastTrailUpdateTime = 0L;

    public static void initGhosts() {
        ghostPhysics.clear();
        for (int i = 0; i < 3; i++) {
            GhostPhysics ghost = new GhostPhysics();
            ghost.angle = (float) (i * (Math.PI * 2.0 / 3.0));
            ghostPhysics.add(ghost);
        }
    }
    private static final Identifier TARGET_TEXTURE = Identifier.of("movic", "textures/target.png");
    private static double square2Angle = 0.0;
    private static double square2Phase = 0.0;

    private enum DraggingSlider {
        NONE,
        SOUL_SIZE,
        SOUL_COUNT,
        SOUL_SPEED,
        SOUL_SPARKS,
        SOUL2_SIZE,
        SOUL2_SPEED,
        SWORD_SIZE,
        SWORD_SPEED,
        SWORD_RADIUS,
        SPARK_SIZE,
        SPARK_COUNT,
        SPARK_SPEED,
        SQUARE_SIZE,
        SQUARE_SPEED,
        SQUARE2_SIZE,
        SQUARE2_SPEED,
        CYLINDER_SIZE,
        CYLINDER_SPEED,
        CUBE_SIZE,
        CUBE_COUNT,
        CUBE_SPEED,
        CARDS_COUNT,
        CARDS_SPEED,
        LIGHTNING_COUNT,
        LIGHTNING_WIDTH,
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
    private static boolean modeMenuOpen = false;
    private static float modeMenuProgress = 0f;
    private static final float MODE_BUTTON_H = 24f;
    private static final float MODE_OPTION_H = 25f;
    private static final int MODE_VISIBLE_ROWS = 5;
    private static int modeScroll = 0;
    private static float animSoulSizePct = -1f;
    private static float animSoulCountPct = -1f;
    private static float animSoulSpeedPct = -1f;
    private static float animSoulSparksPct = -1f;
    private static float animSoul2SizePct = -1f;
    private static float animSoul2SpeedPct = -1f;
    private static float animSwordSizePct = -1f;
    private static float animSwordSpeedPct = -1f;
    private static float animSwordRadiusPct = -1f;
    private static float animSparkSizePct = -1f;
    private static float animSparkCountPct = -1f;
    private static float animSparkSpeedPct = -1f;
    private static float animSquareSizePct = -1f;
    private static float animSquareSpeedPct = -1f;
    private static float animSquare2SizePct = -1f;
    private static float animSquare2SpeedPct = -1f;
    private static float animCylinderSizePct = -1f;
    private static float animCylinderSpeedPct = -1f;

    private TargetEspFeature() {}

    static void clearForPanic() {
        lastTarget = null;
        lastAttackTime = 0L;
        renderAlpha = 0f;
        ghostPhysics.clear();
    }

    public static void closeModeMenu() {
        modeMenuOpen = false;
        modeMenuProgress = 0f;
        modeScroll = 0;
    }

    public static boolean scrollModeMenu(double mx, double my, double amount, float rx, float rw, float startY) {
        if (!modeMenuOpen || amount == 0) return false;
        float listY = startY + 6f + MODE_BUTTON_H + 4f;
        if (mx < rx || mx > rx + rw || my < listY || my >= listY + MODE_VISIBLE_ROWS * MODE_OPTION_H) return false;
        int maxScroll = Math.max(0, FeatureConfiguration.TargetEspMode.values().length - MODE_VISIBLE_ROWS);
        modeScroll = Math.max(0, Math.min(maxScroll, modeScroll - (int) Math.signum(amount)));
        return true;
    }

    public static boolean isModeMenuAnimating() {
        return Math.abs(modeMenuProgress - (modeMenuOpen ? 1f : 0f)) > 0.01f;
    }

    public static boolean handleModeMenuClick(double mx, double my, float rx, float rw, float startY) {
        float buttonY = startY + 6f;
        boolean inButton = mx >= rx && mx <= rx + rw && my >= buttonY && my <= buttonY + MODE_BUTTON_H;
        if (inButton) {
            modeMenuOpen = !modeMenuOpen;
            if (modeMenuOpen) modeScroll = 0;
            return true;
        }
        if (modeMenuOpen) {
            float listY = buttonY + MODE_BUTTON_H + 4f;
            FeatureConfiguration.TargetEspMode[] modes = FeatureConfiguration.TargetEspMode.values();
            if (mx >= rx && mx <= rx + rw && my >= listY && my < listY + Math.min(modes.length, MODE_VISIBLE_ROWS) * MODE_OPTION_H) {
                int index = modeScroll + (int) ((my - listY) / MODE_OPTION_H);
                FeatureConfiguration.targetEspMode = modes[index];
                modeMenuOpen = false;
                FeatureConfiguration.save();
                return true;
            }
            modeMenuOpen = false;
        }
        return false;
    }

    public static void registerEntries() {
        FeatureConfiguration.TARGET_ESP = new FeatureConfiguration.FeatureEntry(
                FeatureIds.TARGET_ESP, FeatureConfiguration.Category.VISUALS, false, -1, null);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.TARGET_ESP);
        initDynamicLighting();
    }

    public static void onAttack(Entity target) {
        TargetHud.onAttack(target);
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
        if (MovicInjectEntry.isInjected()) return;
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
                        if (!PanicController.isActive() && entity == lastTarget && lastTarget != null && renderAlpha > 0.05f) {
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

    private static RenderLayer getSquare2Layer() {
        if (square2Layer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.POSITION_TEX_COLOR_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/target_esp_square2"))
                    .withSampler("Sampler0")
                    .withCull(false)
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .build();
            RenderSetup setup = RenderSetup.builder(pipeline)
                    .texture("Sampler0", TARGET_TEXTURE)
                    .translucent()
                    .build();
            square2Layer = RenderLayer.of("sodium_target_square2", setup);
        }
        return square2Layer;
    }


    public static class SwordState {
        public double x, y, z;
        public double vx, vy, vz;
        public float roll;
        public float pitch;
        public boolean initialized = false;
    }
    public static final int SWORD_COUNT = 8;
    private static final SwordState[] SWORDS = new SwordState[SWORD_COUNT];
    static {
        for (int i = 0; i < SWORD_COUNT; i++) {
            SWORDS[i] = new SwordState();
        }
    }
    private static LivingEntity lastSwordTarget = null;
    private static int prevSwordHurtTime = 0;
    private static long lastSwordUpdateTime = 0L;

    private static final Identifier SWORD_TEXTURE = Identifier.of("movic", "textures/visuals/sword.png");
    private static final Identifier SWORD_GLOW_TEXTURE = Identifier.of("movic", "textures/visuals/sword_glow.png");
    private static RenderLayer swordLayer;
    private static RenderLayer swordGlowLayer;

    private static RenderLayer getSwordLayer() {
        if (swordLayer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.POSITION_TEX_COLOR_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/target_esp_sword"))
                    .withSampler("Sampler0")
                    .withCull(false)
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .build();
            RenderSetup setup = RenderSetup.builder(pipeline)
                    .texture("Sampler0", SWORD_TEXTURE)
                    .translucent()
                    .build();
            swordLayer = RenderLayer.of("sodium_target_sword", setup);
        }
        return swordLayer;
    }

    private static RenderLayer getSwordGlowLayer() {
        if (swordGlowLayer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.POSITION_TEX_COLOR_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/target_esp_sword_glow"))
                    .withSampler("Sampler0")
                    .withCull(false)
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withBlend(BlendFunction.LIGHTNING)
                    .build();
            RenderSetup setup = RenderSetup.builder(pipeline)
                    .texture("Sampler0", SWORD_GLOW_TEXTURE)
                    .translucent()
                    .build();
            swordGlowLayer = RenderLayer.of("sodium_target_sword_glow", setup);
        }
        return swordGlowLayer;
    }

    private static RenderLayer getBloomLayer() {
        if (bloomLayer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.POSITION_TEX_COLOR_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/target_esp_bloom"))
                    .withSampler("Sampler0")
                    .withCull(false)
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withBlend(BlendFunction.LIGHTNING)
                    .build();
            RenderSetup setup = RenderSetup.builder(pipeline)
                    .texture("Sampler0", BLOOM_TEXTURE)
                    .translucent()
                    .build();
            bloomLayer = RenderLayer.of("sodium_target_bloom", setup);
        }
        return bloomLayer;
    }

    public static void render(WorldRenderContext context) {
        if (EncryptedStrings.isTampered()) {
            renderAlpha = 0.0f;
            lastTarget = null;
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();

        long nowNano = System.nanoTime();
        float dt = (lastRenderNano == 0L) ? 0.016f : (float) ((nowNano - lastRenderNano) / 1_000_000_000.0);
        lastRenderNano = nowNano;
        dt = Math.max(0.001f, Math.min(0.1f, dt));

        boolean isEnabled = FeatureConfiguration.TARGET_ESP != null && FeatureConfiguration.TARGET_ESP.isEnabled();
        boolean localPlayerAlive = client != null && client.player != null && client.player.isAlive() && client.player.getHealth() > 0.0f;
        boolean targetAlive = lastTarget != null && lastTarget.isAlive() && lastTarget.getHealth() > 0.0f
                && !lastTarget.isRemoved() && client != null && lastTarget.getEntityWorld() == client.world;
        boolean timeValid = lastAttackTime > 0L && (System.currentTimeMillis() - lastAttackTime) < 5000L;

        boolean shouldShow = isEnabled && localPlayerAlive && targetAlive && timeValid;

        if (shouldShow) {
            // Быстрое появление таргета
            renderAlpha = OverlayTextureRenderer.approach(renderAlpha, 1.0f, dt * 10.0f);
        } else {
            // Шелковисто-плавное угасание при смерти цели, смерти игрока, истечении 5 сек или выключении функции
            renderAlpha = OverlayTextureRenderer.approach(renderAlpha, 0.0f, dt * 3.2f);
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

        FeatureConfiguration.TargetEspMode mode = FeatureConfiguration.targetEspMode;
        if (mode == FeatureConfiguration.TargetEspMode.SOULS) {
            renderSouls(vc, entry, right, up, relX, relY, relZ, w, h, fade);
        } else if (mode == FeatureConfiguration.TargetEspMode.SOULS_2) {
            renderSouls2(context, lastTarget, fade, relX, relY, relZ, w, h, dt);
        } else if (mode == FeatureConfiguration.TargetEspMode.SWORDS) {
            renderSwords(context, lastTarget, fade, relX, relY, relZ, w, h, dt);
        } else if (mode == FeatureConfiguration.TargetEspMode.SPARKS) {
            renderSparks(vc, entry, right, up, relX, relY, relZ, w, h, fade);
        } else if (mode == FeatureConfiguration.TargetEspMode.SQUARE) {
            renderSquare(vc, entry, right, up, relX, relY, relZ, w, h, fade);
        } else if (mode == FeatureConfiguration.TargetEspMode.SQUARE_2) {
            renderSquare2(context, camRot, relX, relY, relZ, w, h, fade, dt);
        } else if (mode == FeatureConfiguration.TargetEspMode.CYLINDER) {
            renderCylinder(vc, entry, right, up, relX, relY, relZ, w, h, fade);
        } else if (mode == FeatureConfiguration.TargetEspMode.CUBE) {
            TargetEspExtraEffects.renderCubes(vc, context.matrices(), relX, relY, relZ,
                    w, h, fade, lastTarget, System.currentTimeMillis() / 1000.0);
        } else if (mode == FeatureConfiguration.TargetEspMode.CARDS) {
            TargetEspExtraEffects.renderCards(vc, context.matrices(), camRot, relX, relY, relZ,
                    w, h, fade, lastTarget, System.currentTimeMillis() / 1000.0);
        } else if (mode == FeatureConfiguration.TargetEspMode.LIGHTNING) {
            TargetEspExtraEffects.renderLightning(vc, entry, relX, relY, relZ,
                    w, h, fade, lastTarget, System.currentTimeMillis() / 1000.0);
        }

        if (mode != FeatureConfiguration.TargetEspMode.SQUARE_2 && mode != FeatureConfiguration.TargetEspMode.SOULS_2 && mode != FeatureConfiguration.TargetEspMode.SWORDS && consumers instanceof VertexConsumerProvider.Immediate imm) {
            imm.draw(layer);
        }
    }

    // === ДУШИ 2: ТРЕХФАЗНАЯ ФИЗИКА, ВОЛНА ПО Y И ШЛЕЙФ ИЗ BLOOM.PNG ===
    public static void drawGhosts2(LivingEntity lastTarget, float anim, float red, float speed, MatrixStack passedMatrix, float tickDelta) {
        if (lastTarget == null || anim <= 0.01f) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.gameRenderer == null) return;
        Camera camera = mc.gameRenderer.getCamera();
        Vec3d cameraPos = camera.getCameraPos();
        Quaternionf camRot = camera.getRotation();

        RenderLayer layer = getBloomLayer();
        VertexConsumerProvider.Immediate imm = mc.getBufferBuilders().getEntityVertexConsumers();
        VertexConsumer vc = imm.getBuffer(layer);

        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        int color1 = FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.SOULS_2, time);
        int color2 = color1;
        float w = lastTarget.getWidth();
        float h = lastTarget.getHeight();

        drawGhosts2Internal(vc, passedMatrix, camera, camRot, cameraPos, lastTarget, anim, red, speed, tickDelta, w, h, color1, color2);
        imm.draw(layer);
    }

    private static void renderSouls2(WorldRenderContext context, LivingEntity target, float anim,
                                    float relX, float relY, float relZ, float w, float h, float dt) {
        if (anim <= 0.01f) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.gameRenderer == null) return;
        Camera camera = mc.gameRenderer.getCamera();
        Vec3d cameraPos = camera.getCameraPos();
        Quaternionf camRot = camera.getRotation();

        RenderLayer layer = getBloomLayer();
        VertexConsumerProvider consumers = context.consumers();
        VertexConsumer vc = consumers.getBuffer(layer);
        MatrixStack stack = context.matrices();

        float red = (target != null && target.hurtTime > 0) ? ((float) target.hurtTime / 10.0f) : 0.0f;
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        int color1 = FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.SOULS_2, time);
        int color2 = color1;
        float speed = FeatureConfiguration.soul2Speed;
        float tickDelta = mc.getRenderTickCounter().getTickProgress(false);

        drawGhosts2Internal(vc, stack, camera, camRot, cameraPos, target, anim, red, speed, tickDelta, w, h, color1, color2);

        if (consumers instanceof VertexConsumerProvider.Immediate imm) {
            imm.draw(layer);
        }
    }

    private static void drawGhosts2Internal(VertexConsumer builder, MatrixStack stack, Camera camera,
                                           Quaternionf camRot, Vec3d cameraPos,
                                           LivingEntity target, float anim, float red, float speed,
                                           float tickDelta, float w, float h, int color1, int color2) {
        if (ghostPhysics.isEmpty()) initGhosts();

        double targetX, targetY, targetZ;
        if (target != null && target.isAlive()) {
            Vec3d lerped = target.getLerpedPos(tickDelta);
            targetX = lerped.x;
            targetY = lerped.y + target.getHeight() / 2.0D;
            targetZ = lerped.z;
        } else {
            targetX = smoothX;
            targetY = smoothY + h * 0.5D;
            targetZ = smoothZ;
        }

        long currentTime = System.currentTimeMillis();
        if (lastGhostUpdateTimestamp == 0) {
            lastGhostUpdateTimestamp = currentTime;
            lastTrailUpdateTime = currentTime;
        }

        long deltaTime = currentTime - lastGhostUpdateTimestamp;
        lastGhostUpdateTimestamp = currentTime;

        float rotationSpeed = (deltaTime * 0.003f) * speed;

        float baseSize = 0.20f * FeatureConfiguration.soul2Size;
        float radius = 0.45f;
        float verticalAmp = 0.4f;

        int maxTrailSize = 20;

        for (int i = 0; i < ghostPhysics.size(); i++) {
            GhostPhysics ghost = ghostPhysics.get(i);

            float direction = (i % 2 == 0) ? 1f : -1f;
            ghost.angle += rotationSpeed * direction;

            float offset = (float) (i * (Math.PI * 2 / 3));
            float currentAngle = ghost.angle + offset;

            double orbitX = Math.sin(currentAngle) * radius;
            double orbitZ = Math.cos(currentAngle) * radius;
            double waveY = Math.sin(currentAngle * 2.0) * verticalAmp;

            ghost.position = new Vec3d(
                targetX + orbitX,
                targetY + waveY,
                targetZ + orbitZ
            );
        }

        long trailInterval = 30;
        if (currentTime - lastTrailUpdateTime >= trailInterval) {
            lastTrailUpdateTime = currentTime;
            for (GhostPhysics ghost : ghostPhysics) {
                if (!ghost.positionHistory.isEmpty() && ghost.position.squaredDistanceTo(ghost.positionHistory.get(0)) > 10.0) {
                    ghost.positionHistory.clear();
                }
                ghost.positionHistory.add(0, ghost.position);
                while (ghost.positionHistory.size() > maxTrailSize) {
                    ghost.positionHistory.remove(ghost.positionHistory.size() - 1);
                }
            }
        }

        for (GhostPhysics ghost : ghostPhysics) {
            for (int i = ghost.positionHistory.size() - 1; i >= 0; i--) {
                Vec3d pos = ghost.positionHistory.get(i);
                renderGhostPart(builder, stack, camera, camRot, cameraPos, pos, i, ghost.positionHistory.size(), anim, baseSize, red, color1, color2);
            }

            renderGhostPart(builder, stack, camera, camRot, cameraPos, ghost.position, 0, 1, anim, baseSize, red, color1, color2);
        }
    }

    private static void renderGhostPart(VertexConsumer builder, MatrixStack stack, Camera camera,
                                        Quaternionf camRot, Vec3d cameraPos,
                                        Vec3d pos, int index, int total,
                                        float anim, float baseSize, float red,
                                        int color1, int color2) {
        float factor = (total <= 1) ? 1.0f : (1.0f - (float) index / (float) total);
        float size = (total <= 1) ? (baseSize * 1.35f) : (baseSize * (0.28f + 0.72f * factor));
        float alpha = anim * ((total <= 1) ? 0.95f : (0.12f + 0.75f * factor * factor));

        int r1 = (color1 >> 16) & 0xFF;
        int g1 = (color1 >> 8) & 0xFF;
        int b1 = color1 & 0xFF;

        int r2 = (color2 >> 16) & 0xFF;
        int g2 = (color2 >> 8) & 0xFF;
        int b2 = color2 & 0xFF;

        int r = (int) (r1 + (r2 - r1) * (1.0f - factor));
        int g = (int) (g1 + (g2 - g1) * (1.0f - factor));
        int b = (int) (b1 + (b2 - b1) * (1.0f - factor));

        if (red > 0.0f) {
            r = (int) MathHelper.lerp(red, r, 255.0f);
            g = (int) MathHelper.lerp(red, g, 40.0f);
            b = (int) MathHelper.lerp(red, b, 40.0f);
        }

        int a = Math.max(1, Math.min(255, (int) (alpha * 255.0f)));

        stack.push();
        stack.translate((float) (pos.x - cameraPos.x), (float) (pos.y - cameraPos.y), (float) (pos.z - cameraPos.z));
        stack.multiply(camRot);
        stack.scale(size, size, size);

        MatrixStack.Entry entry = stack.peek();
        builder.vertex(entry, -0.5f, -0.5f, 0.0f).texture(0.0f, 0.0f).color(r, g, b, a);
        builder.vertex(entry, 0.5f, -0.5f, 0.0f).texture(1.0f, 0.0f).color(r, g, b, a);
        builder.vertex(entry, 0.5f, 0.5f, 0.0f).texture(1.0f, 1.0f).color(r, g, b, a);
        builder.vertex(entry, -0.5f, 0.5f, 0.0f).texture(0.0f, 1.0f).color(r, g, b, a);
        stack.pop();
    }


    // === 3. МЕЧИ: 8 ВРАЩАЮЩИХСЯ РУННЫХ МЕЧЕЙ С ФИЗИКОЙ ПРУЖИН, БОББИНГОМ И СВЕТЯЩЕЙСЯ АУРОЙ ===
    private static void renderSwords(WorldRenderContext context, LivingEntity target, float anim,
                                     float relX, float relY, float relZ, float w, float h, float dt) {
        if (anim <= 0.01f || target == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.gameRenderer == null) return;
        Camera camera = mc.gameRenderer.getCamera();
        Vec3d camPos = camera.getCameraPos();
        float tickDelta = mc.getRenderTickCounter().getTickProgress(false);

        Vec3d targetPos;
        if (target.isAlive()) {
            targetPos = target.getLerpedPos(tickDelta);
        } else {
            targetPos = new Vec3d(smoothX, smoothY, smoothZ);
        }

        double entityHeight = h;
        double entityWidth = w;
        double centerY = targetPos.y + entityHeight * 0.45;
        double actualRadius = (entityWidth * 0.75 + 0.45) * FeatureConfiguration.swordRadius;

        long now = System.currentTimeMillis();
        if (lastSwordUpdateTime == 0L) {
            lastSwordUpdateTime = now;
        }
        float deltaSec = (now - lastSwordUpdateTime) / 1000.0F;
        lastSwordUpdateTime = now;
        if (deltaSec > 0.1F) deltaSec = 0.1F;
        float step = Math.min(2.0F, Math.max(0.2F, deltaSec * 60.0F));

        long speedMs = (long) (2400.0 / Math.max(0.2, (double) FeatureConfiguration.swordSpeed));

        if (lastSwordTarget != target) {
            lastSwordTarget = target;
            prevSwordHurtTime = target.hurtTime;
            double initOrbit = ((double) (now % Math.max(200L, speedMs)) / Math.max(200L, speedMs)) * MathHelper.TAU;
            for (int i = 0; i < SWORD_COUNT; i++) {
                SwordState s = SWORDS[i];
                double angle = initOrbit + i * (MathHelper.TAU / SWORD_COUNT);
                s.x = targetPos.x + Math.cos(angle) * actualRadius;
                s.y = centerY;
                s.z = targetPos.z + Math.sin(angle) * actualRadius;
                s.vx = s.vy = s.vz = 0;
                s.roll = 0;
                s.pitch = 0;
                s.initialized = true;
            }
        }

        double speedVal = Math.max(200.0, (double) speedMs);
        double orbitAngle = ((double) (now % (long) speedVal) / speedVal) * MathHelper.TAU;
        int currentHurt = target.hurtTime;
        boolean justDamaged = currentHurt > prevSwordHurtTime && currentHurt >= 8;
        prevSwordHurtTime = currentHurt;
        float hurtPC = currentHurt > 0 ? (float) Math.sin((double) currentHurt * (Math.PI / 10.0)) : 0.0F;

        for (int i = 0; i < SWORD_COUNT; i++) {
            SwordState s = SWORDS[i];
            double swordAngle = orbitAngle + i * (MathHelper.TAU / SWORD_COUNT);
            double bob = Math.sin((double) now * 0.0035 + i * (Math.PI / 4.0)) * FeatureConfiguration.swordBobbing;
            double idealX = targetPos.x + Math.cos(swordAngle) * actualRadius;
            double idealY = centerY + bob;
            double idealZ = targetPos.z + Math.sin(swordAngle) * actualRadius;

            if (justDamaged) {
                double dxFromTarget = s.x - targetPos.x;
                double dzFromTarget = s.z - targetPos.z;
                double len = Math.hypot(dxFromTarget, dzFromTarget);
                if (len > 0.001) {
                    double kick = 0.18 + (Math.random() * 0.07);
                    s.vx += (dxFromTarget / len) * kick;
                    s.vz += (dzFromTarget / len) * kick;
                    s.vy += 0.08;
                }
                s.roll += (float) ((Math.random() - 0.5) * 32.0);
            }

            if (FeatureConfiguration.swordPhysics) {
                double spring = 0.22 * step;
                double damping = Math.pow(0.78, step);
                double fx = (idealX - s.x) * spring;
                double fy = (idealY - s.y) * spring;
                double fz = (idealZ - s.z) * spring;
                s.vx = (s.vx + fx) * damping;
                s.vy = (s.vy + fy) * damping;
                s.vz = (s.vz + fz) * damping;
                s.x += s.vx * step;
                s.y += s.vy * step;
                s.z += s.vz * step;
                float yawRad = (float) Math.toRadians(camera.getYaw());
                double camRightVel = -s.vx * Math.cos(yawRad) - s.vz * Math.sin(yawRad);
                double camUpVel = s.vy;
                float targetRoll = (float) MathHelper.clamp(camRightVel * 130.0, -42.0, 42.0);
                float targetPitch = (float) MathHelper.clamp(-camUpVel * 85.0, -32.0, 32.0);
                s.roll = MathHelper.lerp(0.25F * step, s.roll, targetRoll);
                s.pitch = MathHelper.lerp(0.25F * step, s.pitch, targetPitch);
            } else {
                s.x = idealX;
                s.y = idealY;
                s.z = idealZ;
                s.vx = s.vy = s.vz = 0;
                s.roll = 0;
                s.pitch = 0;
            }
        }

        MatrixStack matrices = context.matrices();
        VertexConsumerProvider consumers = context.consumers();
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        int themeColor = FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.SWORDS, time);
        int damageColor = 0xFFFF4178; // Ярко-розовый / маджента при хите

        float halfW = 0.20F * FeatureConfiguration.swordSize;
        float halfH = 0.40F * FeatureConfiguration.swordSize;

        // 1. Слой свечения (Additive bloom)
        if (FeatureConfiguration.swordGlow) {
            RenderLayer glowLayer = getSwordGlowLayer();
            VertexConsumer glowConsumer = consumers.getBuffer(glowLayer);
            float glowScale = 1.35F;
            for (int i = 0; i < SWORD_COUNT; i++) {
                SwordState s = SWORDS[i];
                float rxBlade = (float) (s.x - camPos.x);
                float ryBlade = (float) (s.y - camPos.y);
                float rzBlade = (float) (s.z - camPos.z);

                int swordCol = blendDamage(themeColor, damageColor, hurtPC);
                int a = (int) MathHelper.clamp(115 * anim * (1.0F + hurtPC * 0.65F), 0, 255);
                int glowCol = (a << 24) | (swordCol & 0x00FFFFFF);

                matrices.push();
                matrices.translate(rxBlade, ryBlade, rzBlade);
                matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(-camera.getYaw()));
                matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X.rotationDegrees(camera.getPitch()));
                matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(s.roll));
                matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X.rotationDegrees(s.pitch));

                MatrixStack.Entry entry = matrices.peek();
                drawQuadBillboard(glowConsumer, entry, halfW * glowScale, halfH * glowScale, glowCol);
                matrices.pop();
            }
            if (consumers instanceof VertexConsumerProvider.Immediate imm) {
                imm.draw(glowLayer);
            }
        }

        // 2. Слой самого меча (Translucent crisp blade)
        RenderLayer bladeLayer = getSwordLayer();
        VertexConsumer swordConsumer = consumers.getBuffer(bladeLayer);
        for (int i = 0; i < SWORD_COUNT; i++) {
            SwordState s = SWORDS[i];
            float rxBlade = (float) (s.x - camPos.x);
            float ryBlade = (float) (s.y - camPos.y);
            float rzBlade = (float) (s.z - camPos.z);

            int swordCol = blendDamage(themeColor, damageColor, hurtPC);
            int a = (int) MathHelper.clamp(255 * anim, 0, 255);
            int coreCol = (a << 24) | (swordCol & 0x00FFFFFF);

            matrices.push();
            matrices.translate(rxBlade, ryBlade, rzBlade);
            matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(-camera.getYaw()));
            matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X.rotationDegrees(camera.getPitch()));
            matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(s.roll));
            matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X.rotationDegrees(s.pitch));

            MatrixStack.Entry entry = matrices.peek();
            drawQuadBillboard(swordConsumer, entry, halfW, halfH, coreCol);
            matrices.pop();
        }
        if (consumers instanceof VertexConsumerProvider.Immediate imm) {
            imm.draw(bladeLayer);
        }
    }

    private static int blendDamage(int baseColor, int dmgColor, float hurt) {
        if (hurt <= 0.001f) return baseColor;
        int r1 = (baseColor >> 16) & 0xFF;
        int g1 = (baseColor >> 8) & 0xFF;
        int b1 = baseColor & 0xFF;

        int r2 = (dmgColor >> 16) & 0xFF;
        int g2 = (dmgColor >> 8) & 0xFF;
        int b2 = dmgColor & 0xFF;

        int r = (int) (r1 + (r2 - r1) * hurt);
        int g = (int) (g1 + (g2 - g1) * hurt);
        int b = (int) (b1 + (b2 - b1) * hurt);
        return (r << 16) | (g << 8) | b;
    }

    private static void drawQuadBillboard(VertexConsumer consumer, MatrixStack.Entry entry, float halfW, float halfH, int color) {
        int a = (color >> 24) & 0xFF;
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;

        consumer.vertex(entry, -halfW, -halfH, 0.0F).texture(0.0F, 1.0F).color(r, g, b, a);
        consumer.vertex(entry, halfW, -halfH, 0.0F).texture(1.0F, 1.0F).color(r, g, b, a);
        consumer.vertex(entry, halfW, halfH, 0.0F).texture(1.0F, 0.0F).color(r, g, b, a);
        consumer.vertex(entry, -halfW, halfH, 0.0F).texture(0.0F, 0.0F).color(r, g, b, a);
    }

    // === 1. ДУШИ: ИДЕАЛЬНЫЙ СВЕТЯЩИЙСЯ 3D ШАР С ДЛИННЫМ ВЫТЯНУТЫМ ХВОСТОМ, РАЗРЯДАМИ И ИСКРАМИ ===
    private static void renderSouls(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                   float relX, float relY, float relZ, float w, float h, float fade) {
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        float scale = FeatureConfiguration.soulSize;
        float radius = (w * 0.75f + 0.35f) * scale;
        double centerY = relY + h * 0.5;
        double speed = FeatureConfiguration.soulSpeed;
        int count = Math.max(1, FeatureConfiguration.soulCount);

        int baseColor = FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.SOULS, time);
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

    // === ЦИЛИНДР: ПЛАВНО КОЛЕБЛЮЩИЙСЯ ГРАДИЕНТНЫЙ НЕОНОВЫЙ ЦИЛИНДР ===
    private static void renderCylinder(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                      float relX, float relY, float relZ, float w, float h, float fade) {
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        float scale = FeatureConfiguration.cylinderSize;
        float speed = FeatureConfiguration.cylinderSpeed;
        float radius = (float) (Math.max(w, 0.1) * 0.85f) * scale;

        int color = FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.CYLINDER, time);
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
        int sparkCount = FeatureConfiguration.soulSparks;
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
        int count = FeatureConfiguration.sparkCount;
        float speed = FeatureConfiguration.sparkSpeed;
        float scale = FeatureConfiguration.sparkSize;

        int baseCol = FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.SPARKS, time);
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
        float size = FeatureConfiguration.squareSize;
        float speed = FeatureConfiguration.squareSpeed;

        int baseCol = FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.SQUARE, time);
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
            float waveProgress = (float) ((time * speed * 0.8) % 1.0);
            float d = Math.abs(progress - waveProgress);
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

    // === КВАДРАТ 2: ВРАЩАЮЩИЙСЯ ТЕКСТУРИРОВАННЫЙ БИЛБОРД TARGET.PNG С ДЫХАНИЕМ ===
    private static void renderSquare2(WorldRenderContext context, Quaternionf camRot,
                                     float relX, float relY, float relZ, float w, float h, float fade, float dt) {
        float speed = FeatureConfiguration.square2Speed;
        square2Angle = (square2Angle + dt * speed * 50.0) % 360.0;
        square2Phase = square2Phase + dt * speed * 2.5;

        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        int col = FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.SQUARE_2, time);
        int r = (col >> 16) & 0xFF;
        int g = (col >> 8) & 0xFF;
        int b = col & 0xFF;
        int a = (int) Math.max(1, Math.min(255, 255.0f * fade));

        // Плавное дыхание: base * (1 + 0.05 * sin(phase))
        float baseSize = (w * 1.5f + 0.6f) * FeatureConfiguration.square2Size;
        float size = (float) (baseSize * (1.0 + 0.05 * Math.sin(square2Phase)));

        MatrixStack matrices = context.matrices();
        matrices.push();
        matrices.translate(relX, relY + h * 0.5f, relZ);
        matrices.multiply(camRot);
        matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees((float) square2Angle));
        matrices.scale(size, size, size);

        MatrixStack.Entry cur = matrices.peek();
        RenderLayer layer = getSquare2Layer();
        VertexConsumerProvider consumers = context.consumers();
        VertexConsumer vc = consumers.getBuffer(layer);

        vc.vertex(cur, -0.5f, -0.5f, 0.0f).texture(0.0f, 0.0f).color(r, g, b, a);
        vc.vertex(cur, 0.5f, -0.5f, 0.0f).texture(1.0f, 0.0f).color(r, g, b, a);
        vc.vertex(cur, 0.5f, 0.5f, 0.0f).texture(1.0f, 1.0f).color(r, g, b, a);
        vc.vertex(cur, -0.5f, 0.5f, 0.0f).texture(0.0f, 1.0f).color(r, g, b, a);

        matrices.pop();

        if (consumers instanceof VertexConsumerProvider.Immediate imm) {
            imm.draw(layer);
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
        float menuTarget = modeMenuOpen ? 1f : 0f;
        modeMenuProgress = isModeMenuAnimating()
                ? OverlayTextureRenderer.approach(modeMenuProgress, menuTarget, dt * 12f)
                : menuTarget;
        float speed = dt * 18f;

        float targetSoulSize = (FeatureConfiguration.soulSize - 0.5f) / (2.5f - 0.5f);
        targetSoulSize = Math.max(0f, Math.min(1f, targetSoulSize));
        animSoulSizePct = (animSoulSizePct < 0f) ? targetSoulSize : OverlayTextureRenderer.approach(animSoulSizePct, targetSoulSize, speed);

        float targetSoulCount = (FeatureConfiguration.soulCount - 1f) / (6f - 1f);
        targetSoulCount = Math.max(0f, Math.min(1f, targetSoulCount));
        animSoulCountPct = (animSoulCountPct < 0f) ? targetSoulCount : OverlayTextureRenderer.approach(animSoulCountPct, targetSoulCount, speed);

        float targetSoulSpeed = (FeatureConfiguration.soulSpeed - 0.5f) / (3.0f - 0.5f);
        targetSoulSpeed = Math.max(0f, Math.min(1f, targetSoulSpeed));
        animSoulSpeedPct = (animSoulSpeedPct < 0f) ? targetSoulSpeed : OverlayTextureRenderer.approach(animSoulSpeedPct, targetSoulSpeed, speed);

        float targetSoulSparks = FeatureConfiguration.soulSparks / 60.0f;
        targetSoulSparks = Math.max(0f, Math.min(1f, targetSoulSparks));
        animSoulSparksPct = (animSoulSparksPct < 0f) ? targetSoulSparks : OverlayTextureRenderer.approach(animSoulSparksPct, targetSoulSparks, speed);

        float targetSparkSize = (FeatureConfiguration.sparkSize - 0.5f) / (2.5f - 0.5f);
        targetSparkSize = Math.max(0f, Math.min(1f, targetSparkSize));
        animSparkSizePct = (animSparkSizePct < 0f) ? targetSparkSize : OverlayTextureRenderer.approach(animSparkSizePct, targetSparkSize, speed);

        float targetSparkCount = (FeatureConfiguration.sparkCount - 10f) / (50f - 10f);
        targetSparkCount = Math.max(0f, Math.min(1f, targetSparkCount));
        animSparkCountPct = (animSparkCountPct < 0f) ? targetSparkCount : OverlayTextureRenderer.approach(animSparkCountPct, targetSparkCount, speed);

        float targetSparkSpeed = (FeatureConfiguration.sparkSpeed - 0.5f) / (3.0f - 0.5f);
        targetSparkSpeed = Math.max(0f, Math.min(1f, targetSparkSpeed));
        animSparkSpeedPct = (animSparkSpeedPct < 0f) ? targetSparkSpeed : OverlayTextureRenderer.approach(animSparkSpeedPct, targetSparkSpeed, speed);

        float targetSquareSize = (FeatureConfiguration.squareSize - 0.5f) / (2.5f - 0.5f);
        targetSquareSize = Math.max(0f, Math.min(1f, targetSquareSize));
        animSquareSizePct = (animSquareSizePct < 0f) ? targetSquareSize : OverlayTextureRenderer.approach(animSquareSizePct, targetSquareSize, speed);

        float targetSquareSpeed = (FeatureConfiguration.squareSpeed - 0.5f) / (3.0f - 0.5f);
        targetSquareSpeed = Math.max(0f, Math.min(1f, targetSquareSpeed));
        animSquareSpeedPct = (animSquareSpeedPct < 0f) ? targetSquareSpeed : OverlayTextureRenderer.approach(animSquareSpeedPct, targetSquareSpeed, speed);

        float targetSquare2Size = (FeatureConfiguration.square2Size - 0.5f) / (3.0f - 0.5f);
        targetSquare2Size = Math.max(0f, Math.min(1f, targetSquare2Size));
        animSquare2SizePct = (animSquare2SizePct < 0f) ? targetSquare2Size : OverlayTextureRenderer.approach(animSquare2SizePct, targetSquare2Size, speed);

        float targetSquare2Speed = (FeatureConfiguration.square2Speed - 0.5f) / (5.0f - 0.5f);
        targetSquare2Speed = Math.max(0f, Math.min(1f, targetSquare2Speed));
        animSquare2SpeedPct = (animSquare2SpeedPct < 0f) ? targetSquare2Speed : OverlayTextureRenderer.approach(animSquare2SpeedPct, targetSquare2Speed, speed);

        float targetCylinderSize = (FeatureConfiguration.cylinderSize - 0.5f) / (2.5f - 0.5f);
        targetCylinderSize = Math.max(0f, Math.min(1f, targetCylinderSize));
        animCylinderSizePct = (animCylinderSizePct < 0f) ? targetCylinderSize : OverlayTextureRenderer.approach(animCylinderSizePct, targetCylinderSize, speed);

        float targetCylinderSpeed = (FeatureConfiguration.cylinderSpeed - 0.5f) / (3.0f - 0.5f);
        targetCylinderSpeed = Math.max(0f, Math.min(1f, targetCylinderSpeed));
        animCylinderSpeedPct = (animCylinderSpeedPct < 0f) ? targetCylinderSpeed : OverlayTextureRenderer.approach(animCylinderSpeedPct, targetCylinderSpeed, speed);

        float targetSoul2Size = (FeatureConfiguration.soul2Size - 0.5f) / (2.5f - 0.5f);
        targetSoul2Size = Math.max(0f, Math.min(1f, targetSoul2Size));
        animSoul2SizePct = (animSoul2SizePct < 0f) ? targetSoul2Size : OverlayTextureRenderer.approach(animSoul2SizePct, targetSoul2Size, speed);

        float targetSoul2Speed = (FeatureConfiguration.soul2Speed - 0.5f) / (3.0f - 0.5f);
        targetSoul2Speed = Math.max(0f, Math.min(1f, targetSoul2Speed));
        animSoul2SpeedPct = (animSoul2SpeedPct < 0f) ? targetSoul2Speed : OverlayTextureRenderer.approach(animSoul2SpeedPct, targetSoul2Speed, speed);

        float targetSwordSize = (FeatureConfiguration.swordSize - 0.4f) / (2.5f - 0.4f);
        targetSwordSize = Math.max(0f, Math.min(1f, targetSwordSize));
        animSwordSizePct = (animSwordSizePct < 0f) ? targetSwordSize : OverlayTextureRenderer.approach(animSwordSizePct, targetSwordSize, speed);

        float targetSwordSpeed = (FeatureConfiguration.swordSpeed - 0.2f) / (3.0f - 0.2f);
        targetSwordSpeed = Math.max(0f, Math.min(1f, targetSwordSpeed));
        animSwordSpeedPct = (animSwordSpeedPct < 0f) ? targetSwordSpeed : OverlayTextureRenderer.approach(animSwordSpeedPct, targetSwordSpeed, speed);

        float targetSwordRadius = (FeatureConfiguration.swordRadius - 0.4f) / (2.5f - 0.4f);
        targetSwordRadius = Math.max(0f, Math.min(1f, targetSwordRadius));
        animSwordRadiusPct = (animSwordRadiusPct < 0f) ? targetSwordRadius : OverlayTextureRenderer.approach(animSwordRadiusPct, targetSwordRadius, speed);

    }

    public static float getSettingsHeight(float startY) {
        int sliderCount = (FeatureConfiguration.targetEspMode == FeatureConfiguration.TargetEspMode.SOULS_2) ? 1 :
                          (FeatureConfiguration.targetEspMode == FeatureConfiguration.TargetEspMode.SQUARE ||
                           FeatureConfiguration.targetEspMode == FeatureConfiguration.TargetEspMode.SQUARE_2 ||
                           FeatureConfiguration.targetEspMode == FeatureConfiguration.TargetEspMode.CYLINDER) ? 2 :
                          (FeatureConfiguration.targetEspMode == FeatureConfiguration.TargetEspMode.SWORDS ||
                           FeatureConfiguration.targetEspMode == FeatureConfiguration.TargetEspMode.CUBE) ? 3 :
                          (FeatureConfiguration.targetEspMode == FeatureConfiguration.TargetEspMode.SOULS) ? 4 :
                          2;
        return startY + 42f + sliderCount * 36f + 62f;
    }

    public static float drawSettings(Graphics2D g, int mx, int my, float rx, float rw, float startY, boolean popupOpen) {
        float y = startY;

        // Режим TargetESP
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(EncryptedStrings.MODE_LBL(), rx, y);

        float modeBtnY = y + 6f;
        boolean buttonHover = !popupOpen && mx >= rx && mx <= rx + rw
                && my >= modeBtnY && my <= modeBtnY + MODE_BUTTON_H;
        g.setColor(buttonHover || modeMenuOpen ? new Color(48, 62, 77) : new Color(35, 45, 57));
        g.fill(new RoundRectangle2D.Float(rx, modeBtnY, rw, MODE_BUTTON_H, 7f, 7f));
        g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
        g.setColor(new Color(239, 244, 249));
        g.drawString(FeatureConfiguration.targetEspMode.getDisplayName(), rx + 10f, modeBtnY + 16f);
        g.setColor(new Color(167, 184, 200));
        int arrowX = Math.round(rx + rw - 16f);
        int arrowY = Math.round(modeBtnY + 12f);
        g.setStroke(new BasicStroke(1.5f));
        g.drawLine(arrowX - 4, arrowY - 2, arrowX, arrowY + 2);
        g.drawLine(arrowX, arrowY + 2, arrowX + 4, arrowY - 2);

        y += 42f;

        FeatureConfiguration.TargetEspMode mode = FeatureConfiguration.targetEspMode;
        if (mode == FeatureConfiguration.TargetEspMode.SOULS) {
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SIZE_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.soulSize),
                    animSoulSizePct, activeDrag == DraggingSlider.SOUL_SIZE);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.COUNT_LBL(),
                    String.valueOf(FeatureConfiguration.soulCount),
                    animSoulCountPct, activeDrag == DraggingSlider.SOUL_COUNT);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SPEED_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.soulSpeed),
                    animSoulSpeedPct, activeDrag == DraggingSlider.SOUL_SPEED);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.MODE_SPARKS(),
                    String.valueOf(FeatureConfiguration.soulSparks),
                    animSoulSparksPct, activeDrag == DraggingSlider.SOUL_SPARKS);
        } else if (mode == FeatureConfiguration.TargetEspMode.SPARKS) {
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SIZE_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.sparkSize),
                    animSparkSizePct, activeDrag == DraggingSlider.SPARK_SIZE);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.COUNT_LBL(),
                    String.valueOf(FeatureConfiguration.sparkCount),
                    animSparkCountPct, activeDrag == DraggingSlider.SPARK_COUNT);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.UP_SPEED_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.sparkSpeed),
                    animSparkSpeedPct, activeDrag == DraggingSlider.SPARK_SPEED);
        } else if (mode == FeatureConfiguration.TargetEspMode.SQUARE) {
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SIZE_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.squareSize),
                    animSquareSizePct, activeDrag == DraggingSlider.SQUARE_SIZE);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SPEED_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.squareSpeed),
                    animSquareSpeedPct, activeDrag == DraggingSlider.SQUARE_SPEED);
        } else if (mode == FeatureConfiguration.TargetEspMode.SQUARE_2) {
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SIZE_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.square2Size),
                    animSquare2SizePct, activeDrag == DraggingSlider.SQUARE2_SIZE);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SPEED_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.square2Speed),
                    animSquare2SpeedPct, activeDrag == DraggingSlider.SQUARE2_SPEED);
        } else if (mode == FeatureConfiguration.TargetEspMode.CYLINDER) {
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SIZE_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.cylinderSize),
                    animCylinderSizePct, activeDrag == DraggingSlider.CYLINDER_SIZE);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SPEED_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.cylinderSpeed),
                    animCylinderSpeedPct, activeDrag == DraggingSlider.CYLINDER_SPEED);
        } else if (mode == FeatureConfiguration.TargetEspMode.CUBE) {
            y = drawSlider(g, rx, rw, y, "Размер кубов", String.format(Locale.ROOT, "%.2f", FeatureConfiguration.cubeSize),
                    (FeatureConfiguration.cubeSize - 0.05f) / 0.45f, activeDrag == DraggingSlider.CUBE_SIZE);
            y = drawSlider(g, rx, rw, y, "Кол-во кубов", String.valueOf(FeatureConfiguration.cubeCount),
                    (FeatureConfiguration.cubeCount - 8f) / 22f, activeDrag == DraggingSlider.CUBE_COUNT);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SPEED_LBL(), String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.cubeSpeed),
                    (FeatureConfiguration.cubeSpeed - 0.2f) / 2.8f, activeDrag == DraggingSlider.CUBE_SPEED);
        } else if (mode == FeatureConfiguration.TargetEspMode.CARDS) {
            y = drawSlider(g, rx, rw, y, "Кол-во карт", String.valueOf(FeatureConfiguration.cardsCount),
                    (FeatureConfiguration.cardsCount - 2f) / 10f, activeDrag == DraggingSlider.CARDS_COUNT);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SPEED_LBL(), String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.cardsSpeed),
                    (FeatureConfiguration.cardsSpeed - 0.1f) / 4.9f, activeDrag == DraggingSlider.CARDS_SPEED);
        } else if (mode == FeatureConfiguration.TargetEspMode.LIGHTNING) {
            y = drawSlider(g, rx, rw, y, "Кол-во молний", String.valueOf(FeatureConfiguration.lightningCount),
                    (FeatureConfiguration.lightningCount - 1f) / 5f, activeDrag == DraggingSlider.LIGHTNING_COUNT);
            y = drawSlider(g, rx, rw, y, "Толщина", String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.lightningWidth),
                    (FeatureConfiguration.lightningWidth - 0.5f) / 2.5f, activeDrag == DraggingSlider.LIGHTNING_WIDTH);
        } else if (mode == FeatureConfiguration.TargetEspMode.SOULS_2) {
            y = drawSlider(g, rx, rw, y, "Размер частиц",
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.soul2Size),
                    animSoul2SizePct, activeDrag == DraggingSlider.SOUL2_SIZE);
        } else if (mode == FeatureConfiguration.TargetEspMode.SWORDS) {
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SIZE_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.swordSize),
                    animSwordSizePct, activeDrag == DraggingSlider.SWORD_SIZE);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.SPEED_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.swordSpeed),
                    animSwordSpeedPct, activeDrag == DraggingSlider.SWORD_SPEED);
            y = drawSlider(g, rx, rw, y, EncryptedStrings.RADIUS_LBL(),
                    String.format(Locale.ROOT, "%.1fx", FeatureConfiguration.swordRadius),
                    animSwordRadiusPct, activeDrag == DraggingSlider.SWORD_RADIUS);

            // Кнопки переключения Физики и Свечения
            float btnW = (rw - 8f) / 2f;
            float btnH = 22f;
            boolean hovPhys = !popupOpen && mx >= rx && mx <= rx + btnW && my >= y && my <= y + btnH;
            boolean hovGlow = !popupOpen && mx >= rx + btnW + 8f && mx <= rx + rw && my >= y && my <= y + btnH;

            OverlayTextureRenderer.drawGlassPill(g, rx, y, btnW, btnH, 6f, FeatureConfiguration.swordPhysics ? 0.8f : (hovPhys ? 0.3f : 0.12f));
            OverlayTextureRenderer.drawGlassPill(g, rx + btnW + 8f, y, btnW, btnH, 6f, FeatureConfiguration.swordGlow ? 0.8f : (hovGlow ? 0.3f : 0.12f));

            g.setFont(OverlayTextureRenderer.FONT_SMALL);
            g.setColor(FeatureConfiguration.swordPhysics ? Color.WHITE : new Color(175, 185, 205));
            String physText = "Физика: " + (FeatureConfiguration.swordPhysics ? "Вкл" : "Выкл");
            int pw = g.getFontMetrics().stringWidth(physText);
            g.drawString(physText, rx + (btnW - pw) / 2f, y + 15f);

            g.setColor(FeatureConfiguration.swordGlow ? Color.WHITE : new Color(175, 185, 205));
            String glowText = "Свечение: " + (FeatureConfiguration.swordGlow ? "Вкл" : "Выкл");
            int gw = g.getFontMetrics().stringWidth(glowText);
            g.drawString(glowText, rx + btnW + 8f + (btnW - gw) / 2f, y + 15f);

            y += btnH + 10f;
        }

        // Блок регулировки цвета
        y = drawColorSection(g, mx, my, rx, rw, y, popupOpen);

        if (modeMenuProgress > 0.01f && !popupOpen) {
            float listY = modeBtnY + MODE_BUTTON_H + 4f;
            FeatureConfiguration.TargetEspMode[] modes = FeatureConfiguration.TargetEspMode.values();
            float reveal = OverlayTextureRenderer.easeOutCubic(modeMenuProgress);
            Composite oldComposite = g.getComposite();
            Shape oldClip = g.getClip();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, reveal));
            float viewportH = Math.min(modes.length, MODE_VISIBLE_ROWS) * MODE_OPTION_H;
            g.clip(new RoundRectangle2D.Float(rx, listY, rw, viewportH * reveal, 8f, 8f));
            g.setColor(new Color(25, 33, 43));
            g.fill(new RoundRectangle2D.Float(rx, listY, rw, viewportH, 8f, 8f));
            g.setColor(new Color(65, 80, 96));
            g.setStroke(new BasicStroke(1f));
            g.draw(new RoundRectangle2D.Float(rx + 0.5f, listY + 0.5f,
                    rw - 1f, viewportH - 1f, 8f, 8f));
            for (int i = modeScroll; i < Math.min(modes.length, modeScroll + MODE_VISIBLE_ROWS); i++) {
                float optionY = listY + (i - modeScroll) * MODE_OPTION_H;
                boolean selected = FeatureConfiguration.targetEspMode == modes[i];
                boolean hovered = mx >= rx && mx <= rx + rw
                        && my >= optionY && my < optionY + MODE_OPTION_H;
                if (selected || hovered) {
                    g.setColor(selected ? new Color(43, 66, 84) : new Color(39, 50, 63));
                    g.fill(new RoundRectangle2D.Float(rx + 4f, optionY + 2f,
                            rw - 8f, MODE_OPTION_H - 4f, 5f, 5f));
                }
                g.setFont(selected ? OverlayTextureRenderer.FONT_SMALL_BOLD : OverlayTextureRenderer.FONT_SMALL);
                g.setColor(selected ? new Color(242, 247, 251) : new Color(185, 198, 211));
                g.drawString(modes[i].getDisplayName(), rx + 11f, optionY + 17f);
            }
            if (modes.length > MODE_VISIBLE_ROWS) {
                float trackH = viewportH - 8f;
                float thumbH = trackH * MODE_VISIBLE_ROWS / modes.length;
                float thumbY = listY + 4f + (trackH - thumbH) * modeScroll / (modes.length - MODE_VISIBLE_ROWS);
                g.setColor(new Color(130, 156, 180, 150));
                g.fill(new RoundRectangle2D.Float(rx + rw - 5f, thumbY, 2f, thumbH, 2f, 2f));
            }
            g.setClip(oldClip);
            g.setComposite(oldComposite);
        }

        return y;
    }

    private static float drawColorSection(Graphics2D g, int mx, int my, float rx, float rw, float y, boolean popupOpen) {
        FeatureConfiguration.TargetEspMode mode = FeatureConfiguration.targetEspMode;
        int curRawCol = FeatureConfiguration.getRawTargetEspColor(mode);

        // 1. Заголовок "Цвет" и превью текущего цвета
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(195, 204, 224));
        g.drawString(EncryptedStrings.COLOR_LBL(), rx, y);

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
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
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

        y += 42f;

        FeatureConfiguration.TargetEspMode mode = FeatureConfiguration.targetEspMode;
        if (mode == FeatureConfiguration.TargetEspMode.SOULS) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SOUL_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SOUL_COUNT)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SOUL_SPEED)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SOUL_SPARKS)) return true;
            y += 36f;
        } else if (mode == FeatureConfiguration.TargetEspMode.SPARKS) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SPARK_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SPARK_COUNT)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SPARK_SPEED)) return true;
            y += 36f;
        } else if (mode == FeatureConfiguration.TargetEspMode.SQUARE) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SQUARE_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SQUARE_SPEED)) return true;
            y += 36f;
        } else if (mode == FeatureConfiguration.TargetEspMode.SQUARE_2) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SQUARE2_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SQUARE2_SPEED)) return true;
            y += 36f;
        } else if (mode == FeatureConfiguration.TargetEspMode.CYLINDER) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.CYLINDER_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.CYLINDER_SPEED)) return true;
            y += 36f;
        } else if (mode == FeatureConfiguration.TargetEspMode.CUBE) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.CUBE_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.CUBE_COUNT)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.CUBE_SPEED)) return true;
            y += 36f;
        } else if (mode == FeatureConfiguration.TargetEspMode.CARDS) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.CARDS_COUNT)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.CARDS_SPEED)) return true;
            y += 36f;
        } else if (mode == FeatureConfiguration.TargetEspMode.LIGHTNING) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.LIGHTNING_COUNT)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.LIGHTNING_WIDTH)) return true;
            y += 36f;
        } else if (mode == FeatureConfiguration.TargetEspMode.SOULS_2) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SOUL2_SIZE)) return true;
            y += 36f;
        } else if (mode == FeatureConfiguration.TargetEspMode.SWORDS) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SWORD_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SWORD_SPEED)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SWORD_RADIUS)) return true;
            y += 36f;

            float btnW = (rw - 8f) / 2f;
            float btnH = 22f;
            if (my >= y && my <= y + btnH) {
                if (mx >= rx && mx <= rx + btnW) {
                    FeatureConfiguration.swordPhysics = !FeatureConfiguration.swordPhysics;
                    FeatureConfiguration.save();
                    return true;
                } else if (mx >= rx + btnW + 8f && mx <= rx + rw) {
                    FeatureConfiguration.swordGlow = !FeatureConfiguration.swordGlow;
                    FeatureConfiguration.save();
                    return true;
                }
            }
            y += btnH + 10f;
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
                    FeatureConfiguration.setTargetEspColor(FeatureConfiguration.targetEspMode, PRESET_COLORS[i]);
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
            FeatureConfiguration.save();
            return true;
        }
        return false;
    }

    private static void updateDrag(double mx, float rx, float rw) {
        float pct = (float) ((mx - rx) / rw);
        pct = Math.max(0f, Math.min(1f, pct));

        switch (activeDrag) {
            case SOUL_SIZE -> {
                FeatureConfiguration.soulSize = Math.round((0.5f + pct * 2.0f) * 10f) / 10f;
            }
            case SOUL_COUNT -> {
                FeatureConfiguration.soulCount = Math.round(1 + pct * 5f);
            }
            case SOUL_SPEED -> {
                FeatureConfiguration.soulSpeed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case SOUL_SPARKS -> {
                FeatureConfiguration.soulSparks = Math.round(pct * 60f);
            }
            case SPARK_SIZE -> {
                FeatureConfiguration.sparkSize = Math.round((0.5f + pct * 2.0f) * 10f) / 10f;
            }
            case SPARK_COUNT -> {
                FeatureConfiguration.sparkCount = Math.round(10 + pct * 40f);
            }
            case SPARK_SPEED -> {
                FeatureConfiguration.sparkSpeed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case SQUARE_SIZE -> {
                FeatureConfiguration.squareSize = Math.round((0.5f + pct * 2.0f) * 10f) / 10f;
            }
            case SQUARE_SPEED -> {
                FeatureConfiguration.squareSpeed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case SQUARE2_SIZE -> {
                FeatureConfiguration.square2Size = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case SQUARE2_SPEED -> {
                FeatureConfiguration.square2Speed = Math.round((0.5f + pct * 4.5f) * 10f) / 10f;
            }
            case CYLINDER_SIZE -> {
                FeatureConfiguration.cylinderSize = Math.round((0.5f + pct * 2.0f) * 10f) / 10f;
            }
            case CYLINDER_SPEED -> {
                FeatureConfiguration.cylinderSpeed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case CUBE_SIZE -> FeatureConfiguration.cubeSize = Math.round((0.05f + pct * 0.45f) * 100f) / 100f;
            case CUBE_COUNT -> FeatureConfiguration.cubeCount = Math.round(8f + pct * 22f);
            case CUBE_SPEED -> FeatureConfiguration.cubeSpeed = Math.round((0.2f + pct * 2.8f) * 10f) / 10f;
            case CARDS_COUNT -> FeatureConfiguration.cardsCount = Math.round(2f + pct * 10f);
            case CARDS_SPEED -> FeatureConfiguration.cardsSpeed = Math.round((0.1f + pct * 4.9f) * 10f) / 10f;
            case LIGHTNING_COUNT -> FeatureConfiguration.lightningCount = Math.round(1f + pct * 5f);
            case LIGHTNING_WIDTH -> FeatureConfiguration.lightningWidth = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            case SOUL2_SIZE -> {
                FeatureConfiguration.soul2Size = Math.round((0.5f + pct * 2.0f) * 10f) / 10f;
            }
            case SOUL2_SPEED -> {
                FeatureConfiguration.soul2Speed = Math.round((0.5f + pct * 2.5f) * 10f) / 10f;
            }
            case SWORD_SIZE -> {
                FeatureConfiguration.swordSize = Math.round((0.4f + pct * 2.1f) * 10f) / 10f;
            }
            case SWORD_SPEED -> {
                FeatureConfiguration.swordSpeed = Math.round((0.2f + pct * 2.8f) * 10f) / 10f;
            }
            case SWORD_RADIUS -> {
                FeatureConfiguration.swordRadius = Math.round((0.4f + pct * 2.1f) * 10f) / 10f;
            }
            case COLOR_HUE -> {
                int newCol = Color.HSBtoRGB(pct, 0.9f, 1.0f) & 0xFFFFFF;
                FeatureConfiguration.setTargetEspColor(FeatureConfiguration.targetEspMode, newCol);
            }
            default -> {}
        }
    }
}
