package me.flashyreese.mods.sodiumextra.compat;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

final class ChinaHatFeature {
    private static final int SEGMENTS = 60;
    private static FeatureConfiguration.FeatureEntry feature;
    private static RenderLayer layer;

    private ChinaHatFeature() {}

    static void register() {
        feature = new FeatureConfiguration.FeatureEntry(
                FeatureIds.CHINA_HAT, FeatureConfiguration.Category.VISUALS, false, -1, null);
        FeatureConfiguration.ENTRIES.add(feature);
    }

    static void render(WorldRenderContext context) {
        if (feature == null || !feature.isEnabled()) return;
        var client = MinecraftClient.getInstance();
        var player = client.player;
        if (player == null || !player.isAlive() || player.isInvisible() || player.isSpectator()
                || client.getCameraEntity() != player || client.options.getPerspective().isFirstPerson()) return;

        var pose = player.getPose();
        if (pose != EntityPose.STANDING && pose != EntityPose.CROUCHING) return;

        float delta = client.getRenderTickCounter().getTickProgress(false);
        var position = player.getLerpedPos(delta).subtract(client.gameRenderer.getCamera().getCameraPos());
        float scale = player.getScale();
        float brimHeight = (player.getEquippedStack(EquipmentSlot.HEAD).isEmpty() ? 0.24f : 0.36f) * scale;

        var matrices = context.matrices();
        matrices.push();
        try {
            matrices.translate(position.x, position.y + player.getEyeHeight(pose), position.z);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-player.getLerpedYaw(delta)));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(player.getLerpedPitch(delta)));
            matrices.translate(0, brimHeight, 0);

            var renderLayer = getLayer();
            var consumers = context.consumers();
            var vertices = consumers.getBuffer(renderLayer);
            var entry = matrices.peek();
            vertices.vertex(entry, 0, 0.30f * scale, 0).color(0xE78033CC);
            float radius = player.getWidth();
            for (int i = 0; i <= SEGMENTS; i++) {
                double angle = 2 * Math.PI * i / SEGMENTS;
                vertices.vertex(entry, (float) Math.cos(angle) * radius, 0,
                        (float) Math.sin(angle) * radius).color(0xBB8033CC);
            }
            if (consumers instanceof VertexConsumerProvider.Immediate immediate) immediate.draw(renderLayer);
        } finally {
            matrices.pop();
        }
    }

    private static RenderLayer getLayer() {
        if (layer == null) {
            var pipeline = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
                    .withLocation(Identifier.of("movic", "pipeline/china_hat"))
                    .withVertexFormat(VertexFormats.POSITION_COLOR, VertexFormat.DrawMode.TRIANGLE_FAN)
                    .withCull(false)
                    .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .build();
            layer = RenderLayer.of("movic_china_hat", RenderSetup.builder(pipeline).build());
        }
        return layer;
    }
}
