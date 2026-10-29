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

// === РАЗДЕЛ CLICKGUI: VISUALS / TARGET ESP (В .jar компилируется как безобидный DynamicParticlePass.class) ===
public final class DynamicParticlePass {

    private static volatile LivingEntity lastTarget = null;
    private static volatile long lastAttackTime = 0L;
    private static volatile double lastX = 0, lastY = 0, lastZ = 0;
    private static volatile float lastWidth = 0.6f, lastHeight = 1.8f;

    private static RenderLayer particleLayer;

    private enum DraggingSlider {
        NONE,
        SOUL_SIZE,
        SOUL_COUNT,
        SOUL_SPEED,
        SPARK_COUNT,
        SPARK_SPEED,
        SQUARE_SIZE,
        SQUARE_SPEED
    }

    private static DraggingSlider activeDrag = DraggingSlider.NONE;
    private static float animSoulSizePct = -1f;
    private static float animSoulCountPct = -1f;
    private static float animSoulSpeedPct = -1f;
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

        lastTarget = living;
        lastAttackTime = System.currentTimeMillis();
        lastX = target.getX();
        lastY = target.getY();
        lastZ = target.getZ();
        lastWidth = target.getWidth();
        lastHeight = target.getHeight();
    }

    public static void tick(MinecraftClient client) {
        if (lastTarget != null && lastTarget.isAlive() && !lastTarget.isRemoved()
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
        if (SodiumCompatInitializer.panicMode || StrVault.isTampered()) return;
        if (RenderConfiguration.TARGET_ESP == null || !RenderConfiguration.TARGET_ESP.isEnabled()) return;

        long elapsed = System.currentTimeMillis() - lastAttackTime;
        if (lastAttackTime <= 0L || elapsed >= 5000L) return;

        // Плавное 5-секундное угасание: от 4.0 до 5.0 секунд альфа плавно переходит в 0 (smoothstep)
        float fade = 1.0f;
        if (elapsed > 4000L) {
            float t = (5000L - elapsed) / 1000.0f;
            fade = Math.max(0.0f, Math.min(1.0f, t * t * (3.0f - 2.0f * t)));
        }
        if (fade <= 0.001f) return;

        MinecraftClient client = MinecraftClient.getInstance();
        Camera camera = client.gameRenderer.getCamera();
        Vec3d cam = camera.getCameraPos();
        Quaternionf camRot = camera.getRotation();

        double tx, ty, tz;
        if (lastTarget != null && lastTarget.isAlive() && !lastTarget.isRemoved()
                && client != null && lastTarget.getEntityWorld() == client.world) {
            float delta = client.getRenderTickCounter().getTickProgress(false);
            Vec3d lerped = lastTarget.getLerpedPos(delta);
            tx = lerped.x;
            ty = lerped.y;
            tz = lerped.z;
            lastX = tx;
            lastY = ty;
            lastZ = tz;
        } else {
            tx = lastX;
            ty = lastY;
            tz = lastZ;
        }

        float relX = (float) (tx - cam.x);
        float relY = (float) (ty - cam.y);
        float relZ = (float) (tz - cam.z);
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

    private static void renderSouls(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                   float relX, float relY, float relZ, float w, float h, float fade) {
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        int count = RenderConfiguration.soulCount;
        float speed = RenderConfiguration.soulSpeed;
        float scale = RenderConfiguration.soulSize;
        double baseRadius = (w * 0.85 + 0.35) * scale;
        double centerRelY = relY + h * 0.5;

        for (int i = 0; i < count; i++) {
            double phase = (2.0 * Math.PI * i) / count;
            double curAngle = time * speed * 2.3 + phase;
            double curR = baseRadius * (1.0 + 0.12 * Math.sin(time * 3.2 + i * 1.7));
            double curYOff = Math.sin(curAngle * 1.5 + i * 1.1) * (h * 0.36);

            float curSx = relX + (float) (Math.cos(curAngle) * curR);
            float curSy = (float) (centerRelY + curYOff);
            float curSz = relZ + (float) (Math.sin(curAngle) * curR);

            // Шлейф / Лента души (12 сегментов)
            float prevSx = curSx, prevSy = curSy, prevSz = curSz;
            float prevW = 0.13f * scale;
            for (int seg = 1; seg <= 12; seg++) {
                double pastTime = time - seg * (0.038 / Math.max(0.5, speed));
                double pastAngle = pastTime * speed * 2.3 + phase;
                double pastR = baseRadius * (1.0 + 0.12 * Math.sin(pastTime * 3.2 + i * 1.7));
                double pastYOff = Math.sin(pastAngle * 1.5 + i * 1.1) * (h * 0.36);

                float segSx = relX + (float) (Math.cos(pastAngle) * pastR);
                float segSy = (float) (centerRelY + pastYOff);
                float segSz = relZ + (float) (Math.sin(pastAngle) * pastR);

                float segPct = 1.0f - (float) seg / 12.0f;
                float segW = (0.02f + 0.11f * segPct) * scale;
                int segAlpha = (int) (190.0f * segPct * fade);

                float segDx = segSx - prevSx, segDy = segSy - prevSy, segDz = segSz - prevSz;
                Vector3f segDir = new Vector3f(segDx, segDy, segDz);
                Vector3f toCam = new Vector3f(prevSx, prevSy, prevSz).negate();
                Vector3f side = new Vector3f(segDir).cross(toCam).normalize();
                if (Float.isNaN(side.x) || Float.isInfinite(side.x)) side = right;

                int rCol = (int) (50 + 180 * (1f - segPct));
                int gCol = (int) (190 + 65 * segPct);
                int bCol = 255;
                int col = (segAlpha << 24) | (rCol << 16) | (gCol << 8) | bCol;

                vc.vertex(entry, prevSx - side.x * prevW, prevSy - side.y * prevW, prevSz - side.z * prevW).color(col);
                vc.vertex(entry, prevSx + side.x * prevW, prevSy + side.y * prevW, prevSz + side.z * prevW).color(col);
                vc.vertex(entry, segSx + side.x * segW, segSy + side.y * segW, segSz + side.z * segW).color(col);
                vc.vertex(entry, segSx - side.x * segW, segSy - side.y * segW, segSz - side.z * segW).color(col);

                prevSx = segSx;
                prevSy = segSy;
                prevSz = segSz;
                prevW = segW;
            }

            // Голова души (многослойное аддитивное сияние)
            drawBillboardQuad(vc, entry, right, up, curSx, curSy, curSz, 0.08f * scale, 0.08f * scale, 255, 255, 255, (int) (255 * fade));
            drawBillboardQuad(vc, entry, right, up, curSx, curSy, curSz, 0.22f * scale, 0.22f * scale, 0, 230, 255, (int) (155 * fade));
            drawBillboardQuad(vc, entry, right, up, curSx, curSy, curSz, 0.45f * scale, 0.45f * scale, 170, 80, 255, (int) (75 * fade));
        }
    }

    private static void renderSparks(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                     float relX, float relY, float relZ, float w, float h, float fade) {
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        int count = RenderConfiguration.sparkCount;
        float speed = RenderConfiguration.sparkSpeed;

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

            float s = 0.05f + 0.025f * (float) Math.sin(time * 9.0 + i * 2.0);
            int aCore = (int) (245 * sparkAlpha);
            int aGlow = (int) (75 * sparkAlpha);

            int cr = (seed > 0.4) ? 255 : 80;
            int cg = (seed > 0.4) ? 215 : 230;
            int cb = (seed > 0.4) ? 70 : 255;

            drawBillboardQuad(vc, entry, right, up, px, py, pz, s, s, 255, 255, 240, aCore);
            drawBillboardQuad(vc, entry, right, up, px, py, pz, s * 2.8f, s * 2.8f, cr, cg, cb, aGlow);
        }
    }

    private static void renderSquare(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                     float relX, float relY, float relZ, float w, float h, float fade) {
        double time = (System.currentTimeMillis() % 10000000L) / 1000.0;
        float size = RenderConfiguration.squareSize;
        float speed = RenderConfiguration.squareSpeed;

        double osc = 0.5 + 0.5 * Math.sin(time * speed * 2.2);
        float ringY = relY + 0.1f + (float) (osc * (h - 0.2));
        double rotAngle = time * speed * 1.6;
        float radius = (w * 0.85f + 0.25f) * size;

        float[] cx = new float[4];
        float[] cz = new float[4];
        for (int k = 0; k < 4; k++) {
            double a = rotAngle + k * (Math.PI / 2.0);
            cx[k] = relX + (float) (Math.cos(a) * radius);
            cz[k] = relZ + (float) (Math.sin(a) * radius);
        }

        float halfThick = 0.026f;
        int edgeAlpha = (int) (225 * fade);
        int edgeColor = (edgeAlpha << 24) | (0x00 << 16) | (0xE5 << 8) | 0xFF; // Неоновый циан
        int glowAlpha = (int) (55 * fade);
        int glowColor = (glowAlpha << 24) | (0x7C << 16) | (0x4D << 8) | 0xFF; // Фиолетовое свечение

        for (int k = 0; k < 4; k++) {
            int next = (k + 1) % 4;
            float x1 = cx[k], z1 = cz[k];
            float x2 = cx[next], z2 = cz[next];
            float dx = x2 - x1, dz = z2 - z1;
            float len = (float) Math.sqrt(dx * dx + dz * dz);
            if (len < 1e-4f) continue;
            float nx = -dz / len, nz = dx / len;

            // Чёткая неоновая линия
            vc.vertex(entry, x1 - nx * halfThick, ringY, z1 - nz * halfThick).color(edgeColor);
            vc.vertex(entry, x2 - nx * halfThick, ringY, z2 - nz * halfThick).color(edgeColor);
            vc.vertex(entry, x2 + nx * halfThick, ringY, z2 + nz * halfThick).color(edgeColor);
            vc.vertex(entry, x1 + nx * halfThick, ringY, z1 + nz * halfThick).color(edgeColor);

            // Мягкое свечение вокруг линии
            float gw = halfThick * 3.5f;
            vc.vertex(entry, x1 - nx * gw, ringY, z1 - nz * gw).color(glowColor);
            vc.vertex(entry, x2 - nx * gw, ringY, z2 - nz * gw).color(glowColor);
            vc.vertex(entry, x2 + nx * gw, ringY, z2 + nz * gw).color(glowColor);
            vc.vertex(entry, x1 + nx * gw, ringY, z1 + nz * gw).color(glowColor);
        }

        // Голографическая полупрозрачная грань
        int faceAlpha = (int) (24 * fade);
        int faceColor = (faceAlpha << 24) | (0x00 << 16) | (0xB0 << 8) | 0xFF;
        vc.vertex(entry, cx[0], ringY, cz[0]).color(faceColor);
        vc.vertex(entry, cx[1], ringY, cz[1]).color(faceColor);
        vc.vertex(entry, cx[2], ringY, cz[2]).color(faceColor);
        vc.vertex(entry, cx[3], ringY, cz[3]).color(faceColor);

        // 4 Угловых световых маячка
        for (int k = 0; k < 4; k++) {
            drawBillboardQuad(vc, entry, right, up, cx[k], ringY, cz[k], 0.06f, 0.06f, 255, 255, 255, (int) (255 * fade));
            drawBillboardQuad(vc, entry, right, up, cx[k], ringY, cz[k], 0.18f, 0.18f, 0, 220, 255, (int) (130 * fade));
        }

        // Внутренний вращающийся ромб
        double rotAngle2 = -time * speed * 1.3 + Math.PI / 4.0;
        float radius2 = radius * 0.65f;
        float ringY2 = ringY + (float) Math.sin(time * speed * 3.0) * 0.06f;
        float[] cx2 = new float[4];
        float[] cz2 = new float[4];
        for (int k = 0; k < 4; k++) {
            double a = rotAngle2 + k * (Math.PI / 2.0);
            cx2[k] = relX + (float) (Math.cos(a) * radius2);
            cz2[k] = relZ + (float) (Math.sin(a) * radius2);
        }
        int edgeColor2 = ((int) (165 * fade) << 24) | (0xB3 << 16) | (0x88 << 8) | 0xFF;
        for (int k = 0; k < 4; k++) {
            int next = (k + 1) % 4;
            float x1 = cx2[k], z1 = cz2[k];
            float x2 = cx2[next], z2 = cz2[next];
            float dx = x2 - x1, dz = z2 - z1;
            float len = (float) Math.sqrt(dx * dx + dz * dz);
            if (len < 1e-4f) continue;
            float nx = -dz / len, nz = dx / len;
            vc.vertex(entry, x1 - nx * 0.016f, ringY2, z1 - nz * 0.016f).color(edgeColor2);
            vc.vertex(entry, x2 - nx * 0.016f, ringY2, z2 - nz * 0.016f).color(edgeColor2);
            vc.vertex(entry, x2 + nx * 0.016f, ringY2, z2 + nz * 0.016f).color(edgeColor2);
            vc.vertex(entry, x1 + nx * 0.016f, ringY2, z1 + nz * 0.016f).color(edgeColor2);
        }
    }

    private static void drawBillboardQuad(VertexConsumer vc, MatrixStack.Entry entry, Vector3f right, Vector3f up,
                                          float cx, float cy, float cz, float hw, float hh, int r, int g, int b, int a) {
        int col = (Math.max(0, Math.min(255, a)) << 24)
                | (Math.max(0, Math.min(255, r)) << 16)
                | (Math.max(0, Math.min(255, g)) << 8)
                | Math.max(0, Math.min(255, b));

        vc.vertex(entry, cx - right.x * hw - up.x * hh, cy - right.y * hw - up.y * hh, cz - right.z * hw - up.z * hh).color(col);
        vc.vertex(entry, cx + right.x * hw - up.x * hh, cy + right.y * hw - up.y * hh, cz + right.z * hw - up.z * hh).color(col);
        vc.vertex(entry, cx + right.x * hw + up.x * hh, cy + right.y * hw + up.y * hh, cz + right.z * hw + up.z * hh).color(col);
        vc.vertex(entry, cx - right.x * hw + up.x * hh, cy - right.y * hw + up.y * hh, cz - right.z * hw + up.z * hh).color(col);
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

        return y;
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
        } else if (mode == RenderConfiguration.TargetEspMode.SPARKS) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SPARK_COUNT)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SPARK_SPEED)) return true;
        } else if (mode == RenderConfiguration.TargetEspMode.SQUARE) {
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SQUARE_SIZE)) return true;
            y += 36f;
            if (checkSliderClick(mx, my, rx, rw, y, DraggingSlider.SQUARE_SPEED)) return true;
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
            default -> {}
        }
    }
}
