package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Geometry for the three additional Target ESP modes. Coordinates are camera-relative. */
final class TargetEspExtraEffects {
    private static final List<Bolt> BOLTS = new ArrayList<>();
    private static int boltTargetId = -1;
    private static long lastBoltSpawn;

    private record Bolt(List<Vec3d> points, List<List<Vec3d>> branches, long born, long life, float phase) {}

    private TargetEspExtraEffects() {}

    static void renderCubes(VertexConsumer vc, MatrixStack matrices, float x, float y, float z,
                            float width, float height, float alpha, LivingEntity target, double time) {
        int color = hitColor(FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.CUBE, time), target);
        double orbit = time * 1.8 * FeatureConfiguration.cubeSpeed;
        for (int i = 0; i < FeatureConfiguration.cubeCount; i++) {
            double seed = i * 2.39996323;
            double angle = orbit + seed;
            float radius = width * 0.5f + 0.25f + 0.12f * (float) Math.sin(i * 3.1);
            float cy = height * (0.1f + 0.85f * fract(i * 0.618034f))
                    + 0.09f * (float) Math.sin(time * 2.3 + i);
            matrices.push();
            matrices.translate(x + Math.cos(angle) * radius, y + cy, z + Math.sin(angle) * radius);
            matrices.multiply(new Quaternionf().rotateY((float) ((time * 4 * FeatureConfiguration.cubeSpeed + i) % (Math.PI * 2)))
                    .rotateX((float) ((time * 1.5 * FeatureConfiguration.cubeSpeed + i * 0.4) % (Math.PI * 2))));
            float s = FeatureConfiguration.cubeSize * 0.5f * (0.8f + 0.4f * fract(i * 0.37f));
            MatrixStack.Entry entry = matrices.peek();
            face(vc, entry, -s, -s, s, s, -s, s, s, s, s, -s, s, s, shade(color, 1f, alpha * 0.65f));
            face(vc, entry, s, -s, -s, -s, -s, -s, -s, s, -s, s, s, -s, shade(color, 0.7f, alpha * 0.65f));
            face(vc, entry, -s, -s, -s, -s, -s, s, -s, s, s, -s, s, -s, shade(color, 0.8f, alpha * 0.65f));
            face(vc, entry, s, -s, s, s, -s, -s, s, s, -s, s, s, s, shade(color, 0.85f, alpha * 0.65f));
            face(vc, entry, -s, s, s, s, s, s, s, s, -s, -s, s, -s, shade(color, 1.2f, alpha * 0.65f));
            face(vc, entry, -s, -s, -s, s, -s, -s, s, -s, s, -s, -s, s, shade(color, 0.6f, alpha * 0.65f));
            matrices.pop();
        }
    }

    static void renderCards(VertexConsumer vc, MatrixStack matrices, Quaternionf cameraRotation,
                            float x, float y, float z, float width, float height, float alpha,
                            LivingEntity target, double time) {
        int accent = hitColor(FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.CARDS, time), target);
        float radius = width * 0.9f + 0.55f;
        int count = FeatureConfiguration.cardsCount;
        for (int i = 0; i < count; i++) {
            double angle = time * 0.9 * FeatureConfiguration.cardsSpeed + i * Math.PI * 2.0 / count;
            matrices.push();
            matrices.translate(x + Math.cos(angle) * radius,
                    y + height * 0.55f + 0.12f * Math.sin(time * 2.1 + i * 1.7),
                    z + Math.sin(angle) * radius);
            matrices.multiply(new Quaternionf(cameraRotation).rotateZ((float) (Math.sin(time * 1.3 + i) * 0.2)));
            float size = Math.max(0.6f, Math.min(1.6f, height / 1.8f));
            matrices.scale(size, size, size);
            MatrixStack.Entry e = matrices.peek();
            rect(vc, e, -0.31f, -0.44f, 0.31f, 0.44f, 0f, shade(accent, 1f, alpha));
            rect(vc, e, -0.29f, -0.42f, 0.29f, 0.42f, 0.001f, argb(245, 242, 232, alpha));
            rect(vc, e, -0.26f, -0.39f, 0.26f, 0.39f, 0.002f, shade(accent, 1f, alpha * 0.18f));
            rect(vc, e, -0.245f, -0.375f, 0.245f, 0.375f, 0.003f, argb(250, 248, 242, alpha));
            int suit = i % 4;
            int suitColor = (suit == 1 || suit == 2) ? argb(216, 38, 58, alpha) : argb(22, 22, 28, alpha);
            suit(vc, e, suit, 0f, 0f, 0.16f, suitColor);
            suit(vc, e, suit, -0.19f, 0.30f, 0.055f, suitColor);
            suit(vc, e, suit, 0.19f, -0.30f, 0.055f, suitColor);
            matrices.pop();
        }
    }

    private static void suit(VertexConsumer vc, MatrixStack.Entry e, int type,
                             float x, float y, float size, int color) {
        float z = 0.005f;
        if (type == 2) {
            face(vc, e, x, y + size, z, x + size * 0.75f, y, z,
                    x, y - size, z, x - size * 0.75f, y, z, color);
        } else if (type == 1 || type == 0) {
            float sign = type == 1 ? 1f : -1f;
            circle(vc, e, x - size * 0.33f, y + sign * size * 0.28f, size * 0.4f, z, color);
            circle(vc, e, x + size * 0.33f, y + sign * size * 0.28f, size * 0.4f, z, color);
            face(vc, e, x - size * 0.72f, y + sign * size * 0.26f, z,
                    x + size * 0.72f, y + sign * size * 0.26f, z,
                    x, y - sign * size, z, x, y - sign * size, z, color);
            if (type == 0) rect(vc, e, x - size * 0.1f, y - size, x + size * 0.1f, y - size * 0.45f, z, color);
        } else {
            circle(vc, e, x, y + size * 0.35f, size * 0.38f, z, color);
            circle(vc, e, x - size * 0.4f, y - size * 0.13f, size * 0.38f, z, color);
            circle(vc, e, x + size * 0.4f, y - size * 0.13f, size * 0.38f, z, color);
            rect(vc, e, x - size * 0.1f, y - size, x + size * 0.1f, y, z, color);
        }
    }

    private static void circle(VertexConsumer vc, MatrixStack.Entry e, float x, float y, float radius, float z, int color) {
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6.0, b = (i + 1) * Math.PI / 6.0;
            face(vc, e, x, y, z, x + radius * (float) Math.cos(a), y + radius * (float) Math.sin(a), z,
                    x + radius * (float) Math.cos(b), y + radius * (float) Math.sin(b), z, x, y, z, color);
        }
    }

    static void renderLightning(VertexConsumer vc, MatrixStack.Entry entry, float x, float y, float z,
                                float width, float height, float alpha, LivingEntity target, double time) {
        long now = System.currentTimeMillis();
        int targetId = target == null ? -1 : target.getId();
        if (targetId != boltTargetId) {
            BOLTS.clear();
            boltTargetId = targetId;
            lastBoltSpawn = 0L;
        }
        if (now - lastBoltSpawn > 70L && BOLTS.size() < FeatureConfiguration.lightningCount * 2) {
            BOLTS.add(spawnBolt(width, height, now));
            lastBoltSpawn = now;
        }
        BOLTS.removeIf(b -> now - b.born > b.life);
        int base = hitColor(FeatureConfiguration.getTargetEspColor(FeatureConfiguration.TargetEspMode.LIGHTNING, time), target);
        for (Bolt bolt : BOLTS) {
            float progress = Math.min(1f, (now - bolt.born) / (float) bolt.life);
            float fade = (progress < 0.18f ? progress / 0.18f : (1f - progress) / 0.82f)
                    * (0.78f + 0.22f * (float) Math.sin(now * 0.045f + bolt.phase)) * alpha;
            for (int pass = 0; pass < 3; pass++) {
                float thickness = pass == 0 ? 0.045f : pass == 1 ? 0.018f : 0.006f;
                float opacity = pass == 0 ? 0.18f : pass == 1 ? 0.42f : 0.9f;
                int color = pass == 2 ? shade(base, 1.5f, fade * opacity) : shade(base, 1f, fade * opacity);
                float scaledWidth = thickness * FeatureConfiguration.lightningWidth;
                ribbon(vc, entry, x, y, z, bolt.points, scaledWidth, color);
                for (List<Vec3d> branch : bolt.branches) {
                    ribbon(vc, entry, x, y, z, branch, scaledWidth * 0.7f, color);
                }
            }
        }
    }

    private static Bolt spawnBolt(float width, float height, long now) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(Math.PI * 2);
        Vec3d start = new Vec3d(Math.cos(angle) * width * 0.35,
                0.15 + random.nextDouble() * Math.max(0.2, height - 0.4),
                Math.sin(angle) * width * 0.35);
        Vec3d end = start.add((random.nextDouble() - 0.5) * 0.8,
                (random.nextDouble() - 0.3) * 0.7,
                (random.nextDouble() - 0.5) * 0.8);
        List<Vec3d> points = new ArrayList<>();
        for (int i = 0; i <= 8; i++) {
            double t = i / 8.0;
            Vec3d p = start.lerp(end, t);
            if (i > 0 && i < 8) p = p.add((random.nextDouble() - 0.5) * 0.14,
                    (random.nextDouble() - 0.5) * 0.14, (random.nextDouble() - 0.5) * 0.14);
            points.add(p);
        }
        List<List<Vec3d>> branches = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Vec3d anchor = points.get(2 + random.nextInt(5));
            branches.add(List.of(anchor, anchor.add((random.nextDouble() - 0.5) * 0.3,
                    (random.nextDouble() - 0.5) * 0.3, (random.nextDouble() - 0.5) * 0.3)));
        }
        return new Bolt(points, branches, now, 140L + random.nextLong(160L), random.nextFloat() * 6.28f);
    }

    private static void ribbon(VertexConsumer vc, MatrixStack.Entry e, float x, float y, float z,
                               List<Vec3d> points, float width, int color) {
        for (int i = 0; i + 1 < points.size(); i++) {
            Vec3d a = points.get(i).add(x, y, z);
            Vec3d b = points.get(i + 1).add(x, y, z);
            Vec3d segment = b.subtract(a);
            Vec3d side = segment.crossProduct(a.add(b).multiply(0.5));
            if (side.lengthSquared() < 1e-8) side = segment.crossProduct(new Vec3d(0, 1, 0));
            if (side.lengthSquared() < 1e-8) continue;
            side = side.normalize().multiply(width * 0.5);
            face(vc, e, (float) (a.x - side.x), (float) (a.y - side.y), (float) (a.z - side.z),
                    (float) (a.x + side.x), (float) (a.y + side.y), (float) (a.z + side.z),
                    (float) (b.x + side.x), (float) (b.y + side.y), (float) (b.z + side.z),
                    (float) (b.x - side.x), (float) (b.y - side.y), (float) (b.z - side.z), color);
        }
    }

    private static int hitColor(int color, LivingEntity target) {
        float hurt = target == null ? 0f : Math.min(1f, target.hurtTime / 10f);
        int r = (int) (((color >> 16) & 255) * (1f - hurt) + 255 * hurt);
        int g = (int) (((color >> 8) & 255) * (1f - hurt) + 50 * hurt);
        int b = (int) ((color & 255) * (1f - hurt) + 50 * hurt);
        return (r << 16) | (g << 8) | b;
    }

    private static int shade(int color, float scale, float alpha) {
        return argb(Math.min(255, (int) (((color >> 16) & 255) * scale)),
                Math.min(255, (int) (((color >> 8) & 255) * scale)),
                Math.min(255, (int) ((color & 255) * scale)), alpha);
    }

    private static int argb(int r, int g, int b, float alpha) {
        return ((int) (Math.max(0f, Math.min(1f, alpha)) * 255) << 24) | (r << 16) | (g << 8) | b;
    }

    private static float fract(float value) { return value - (float) Math.floor(value); }

    private static void rect(VertexConsumer vc, MatrixStack.Entry e, float x0, float y0,
                             float x1, float y1, float z, int color) {
        face(vc, e, x0, y0, z, x1, y0, z, x1, y1, z, x0, y1, z, color);
    }

    private static void face(VertexConsumer vc, MatrixStack.Entry e,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3, int color) {
        vc.vertex(e, x0, y0, z0).color(color);
        vc.vertex(e, x1, y1, z1).color(color);
        vc.vertex(e, x2, y2, z2).color(color);
        vc.vertex(e, x3, y3, z3).color(color);
    }
}
