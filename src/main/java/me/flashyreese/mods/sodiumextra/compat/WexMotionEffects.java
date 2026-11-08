package me.flashyreese.mods.sodiumextra.compat;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

final class WexMotionEffects {
    static FeatureConfiguration.FeatureEntry circles;
    static FeatureConfiguration.FeatureEntry trails;
    private static final Map<PlayerEntity, Track> tracks = new HashMap<>();
    private static ClientWorld world;
    private static long tick;
    private static RenderLayer layer;

    private record Circle(Vec3d position, long tick) {}
    private record Trail(Vec3d from, Vec3d to, long tick) {}

    private static final class Track {
        Vec3d last;
        boolean grounded;
        final ArrayDeque<Circle> circles = new ArrayDeque<>();
        final ArrayDeque<Trail> trails = new ArrayDeque<>();
    }

    private WexMotionEffects() {}

    static void register() {
        circles = new FeatureConfiguration.FeatureEntry(
                FeatureIds.JUMP_CIRCLES, FeatureConfiguration.Category.VISUALS, false, -1, null);
        trails = new FeatureConfiguration.FeatureEntry(
                FeatureIds.TRAILS, FeatureConfiguration.Category.VISUALS, false, -1, null);
        FeatureConfiguration.ENTRIES.add(circles);
        FeatureConfiguration.ENTRIES.add(trails);
    }

    static void tick(MinecraftClient client) {
        tick++;
        if (client.world != world) {
            tracks.clear();
            world = client.world;
        }
        if (world == null || client.player == null || (!circles.isEnabled() && !trails.isEnabled())) {
            tracks.clear();
            return;
        }
        tracks.keySet().removeIf(player -> !world.getPlayers().contains(player));
        for (var player : world.getPlayers()) {
            var track = tracks.computeIfAbsent(player, ignored -> new Track());
            var position = player.getLerpedPos(1);
            int group = group(client, player);
            if (track.last != null) {
                double movement = track.last.squaredDistanceTo(position);
                if (movement > 16) track.trails.clear();
                if (movement > 0 && movement <= 16) {
                    if (circles.isEnabled() && WexMotionSettings.CIRCLES[group].enabled
                            && track.grounded && !player.isOnGround() && position.y > track.last.y) {
                        track.circles.add(new Circle(track.last, tick));
                    }
                    if (trails.isEnabled() && WexMotionSettings.TRAILS[group].enabled) {
                        track.trails.add(new Trail(track.last, position, tick));
                    }
                }
            }
            track.last = position;
            track.grounded = player.isOnGround();
            track.circles.removeIf(circle -> tick - circle.tick >= 20);
            track.trails.removeIf(trail -> tick - trail.tick >= 10);
        }
    }

    static void render(WorldRenderContext context) {
        if (tracks.isEmpty() || (!circles.isEnabled() && !trails.isEnabled())) return;
        var client = MinecraftClient.getInstance();
        if (client.world != world) return;
        var camera = client.gameRenderer.getCamera().getCameraPos();
        float delta = client.getRenderTickCounter().getTickProgress(false);
        var layer = layer();
        var consumers = context.consumers();
        var vertices = consumers.getBuffer(layer);
        var matrix = context.matrices().peek();
        for (var entry : tracks.entrySet()) {
            var player = entry.getKey();
            var track = entry.getValue();
            int group = group(client, player);
            var circleSettings = WexMotionSettings.CIRCLES[group];
            var trailSettings = WexMotionSettings.TRAILS[group];
            if (circles.isEnabled() && circleSettings.enabled) {
                for (var circle : track.circles) renderCircle(vertices, matrix, camera, circle, delta, circleSettings);
            }
            if (trails.isEnabled() && trailSettings.enabled
                    && !(player == client.player && client.options.getPerspective().isFirstPerson())) {
                renderTrail(vertices, matrix, camera, track, player.getEyeHeight(player.getPose()), delta, trailSettings);
            }
        }
        if (consumers instanceof VertexConsumerProvider.Immediate immediate) immediate.draw(layer);
    }

    private static int group(MinecraftClient client, PlayerEntity player) {
        if (player == client.player) return 0;
        return FriendsFeature.isFriend(player) ? 1 : 2;
    }

    private static void renderCircle(VertexConsumer vertices, MatrixStack.Entry matrix, Vec3d camera,
                                     Circle circle, float delta, WexMotionSettings.Style style) {
        float fade = Math.max(0, 1 - (tick - circle.tick + delta) / 20f);
        double radius = Math.sqrt(1 - fade * fade) * 0.6;
        var center = circle.position.subtract(camera).add(0, 0.2, 0);
        for (int i = 0; i < 360; i += 5) {
            var a = radial(i, radius);
            var b = radial(i + 5, radius);
            vertex(vertices, matrix, center.add(a), color(style, i / 360f, fade));
            vertex(vertices, matrix, center.add(a.multiply(1.4)), color(style, i / 360f, fade * 0.2f));
            vertex(vertices, matrix, center.add(b.multiply(1.4)), color(style, (i + 5) / 360f, fade * 0.2f));
            vertex(vertices, matrix, center.add(b), color(style, (i + 5) / 360f, fade));
        }
    }

    private static Vec3d radial(int degrees, double radius) {
        double radians = Math.toRadians(degrees);
        return new Vec3d(Math.cos(radians) * radius, 0, Math.sin(radians) * radius);
    }

    private static void renderTrail(VertexConsumer vertices, MatrixStack.Entry matrix, Vec3d camera,
                                    Track track, float height, float delta, WexMotionSettings.Style style) {
        Vec3d previous = null;
        int previousColor = 0;
        for (var trail : track.trails) {
            var position = trail.from.lerp(trail.to, delta).subtract(camera);
            float age = tick - trail.tick + delta;
            int color = color(style, age / 100f, Math.max(0, 1 - age / 10));
            if (previous != null) {
                vertex(vertices, matrix, previous, previousColor);
                vertex(vertices, matrix, previous.add(0, height, 0), previousColor);
                vertex(vertices, matrix, position.add(0, height, 0), color);
                vertex(vertices, matrix, position, color);
            }
            previous = position;
            previousColor = color;
        }
    }

    private static int color(WexMotionSettings.Style style, float hue, float fade) {
        float phase = (hue + (System.currentTimeMillis() % 3000) / 3000f) % 1f;
        if (phase > 0.5f) phase = 1 - phase;
        int rgb = style.rainbow ? Color.HSBtoRGB(phase + 0.5f, 0.7f, 1) : style.argb;
        int alpha = Math.round((style.argb >>> 24) * fade);
        return (alpha << 24) | (rgb & 0xFFFFFF);
    }

    private static void vertex(VertexConsumer vertices, MatrixStack.Entry matrix, Vec3d pos, int color) {
        vertices.vertex(matrix, (float) pos.x, (float) pos.y, (float) pos.z).color(color);
    }

    private static RenderLayer layer() {
        if (layer == null) {
            var pipeline = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
                    .withLocation(Identifier.of("movic", "pipeline/wex_motion"))
                    .withCull(false)
                    .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .build();
            layer = RenderLayer.of("movic_wex_motion", RenderSetup.builder(pipeline).build());
        }
        return layer;
    }
}
