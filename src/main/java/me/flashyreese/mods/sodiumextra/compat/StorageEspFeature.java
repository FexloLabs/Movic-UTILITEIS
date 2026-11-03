package me.flashyreese.mods.sodiumextra.compat;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.entity.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import java.util.*;

final class StorageEspFeature {
    private record Target(BlockPos pos, int kind) {}
    private static final List<Target> targets = new ArrayList<>();
    private static final RenderLayer[] lines = new RenderLayer[2], fills = new RenderLayer[2];
    private static final int[][] FACES={{0,1,2,3},{4,7,6,5},{0,4,5,1},{1,5,6,2},{2,6,7,3},{3,7,4,0}};
    private static final int[][] EDGES={{0,1},{1,2},{2,3},{3,0},{4,5},{5,6},{6,7},{7,4},{0,4},{1,5},{2,6},{3,7}};
    private static ClientWorld world;
    private static int ticks;
    private StorageEspFeature() {}
    static void clear() { targets.clear(); world = null; ticks = 0; }

    static void tick(MinecraftClient client) {
        if (!FeatureConfiguration.STORAGE_ESP.isEnabled() || client.world == null || client.player == null) { clear(); return; }
        if (world != client.world) { clear(); world = client.world; }
        if (++ticks % 10 != 1) return;
        targets.clear();
        double max = StorageEspOptions.distance * StorageEspOptions.distance;
        for (BlockEntity entity : world.getBlockEntities()) {
            if (entity.isRemoved() || client.player.squaredDistanceTo(entity.getPos().toCenterPos()) > max) continue;
            int kind = entity instanceof ChestBlockEntity || entity instanceof EnderChestBlockEntity ? 0 : entity instanceof ShulkerBoxBlockEntity ? 1 : entity instanceof BarrelBlockEntity ? 2 : -1;
            if (kind >= 0) targets.add(new Target(entity.getPos().toImmutable(), kind));
        }
    }

    private static boolean allowed(int kind) { return kind == 0 ? StorageEspOptions.chests : kind == 1 ? StorageEspOptions.shulkers : StorageEspOptions.barrels; }
    private static int color(int kind) { return kind == 0 ? StorageEspOptions.chestColor : kind == 1 ? StorageEspOptions.shulkerColor : StorageEspOptions.barrelColor; }
    private static RenderLayer layer(boolean fill) {
        int index = StorageEspOptions.throughWalls ? 1 : 0;
        RenderLayer[] cache = fill ? fills : lines;
        if (cache[index] == null) {
            RenderPipeline.Builder builder = RenderPipeline.builder(fill ? RenderPipelines.POSITION_COLOR_SNIPPET : RenderPipelines.RENDERTYPE_LINES_SNIPPET)
                    .withLocation(Identifier.of("movic", "pipeline/storage_" + (fill ? "fill_" : "lines_") + index))
                    .withDepthTestFunction(index == 1 ? DepthTestFunction.NO_DEPTH_TEST : DepthTestFunction.LEQUAL_DEPTH_TEST)
                    .withDepthWrite(false).withCull(false).withBlend(BlendFunction.TRANSLUCENT);
            cache[index] = RenderLayer.of("movic_storage_" + fill + index, RenderSetup.builder(builder.build()).translucent().build());
        }
        return cache[index];
    }

    static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!FeatureConfiguration.STORAGE_ESP.isEnabled() || client.player == null || client.world != world || targets.isEmpty()) return;
        Vec3d camera = client.gameRenderer.getCamera().getCameraPos();
        MatrixStack.Entry matrix = context.matrices().peek();
        int passes = StorageEspOptions.fill ? 2 : 1;
        for (int pass = 0; pass < passes; pass++) {
            boolean fill = passes == 2 && pass == 0;
            VertexConsumer vertices = context.consumers().getBuffer(layer(fill));
            for (Target target : targets) {
                if (!allowed(target.kind) || client.player.squaredDistanceTo(target.pos.toCenterPos()) > StorageEspOptions.distance * StorageEspOptions.distance) continue;
                double inset = target.kind == 0 ? 0.0625 : 0.002;
                float x0 = (float) (target.pos.getX() + inset - camera.x), x1 = (float) (target.pos.getX() + 1 - inset - camera.x);
                float z0 = (float) (target.pos.getZ() + inset - camera.z), z1 = (float) (target.pos.getZ() + 1 - inset - camera.z);
                float y0 = (float) (target.pos.getY() - camera.y), y1 = y0 + (target.kind == 0 ? 0.875f : 1f);
                drawBox(vertices, matrix, x0, y0, z0, x1, y1, z1, (fill ? 0x28000000 : 0xEE000000) | color(target.kind), fill);
            }
        }
    }

    private static void drawBox(VertexConsumer vc, MatrixStack.Entry m, float x0, float y0, float z0, float x1, float y1, float z1, int color, boolean fill) {
        float[][] points = {{x0,y0,z0},{x1,y0,z0},{x1,y0,z1},{x0,y0,z1},{x0,y1,z0},{x1,y1,z0},{x1,y1,z1},{x0,y1,z1}};
        int[][] indices = fill ? FACES : EDGES;
        for (int[] face : indices) {
            float[] a = points[face[0]], b = points[face[1]];
            float dx = b[0]-a[0], dy=b[1]-a[1], dz=b[2]-a[2], length=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
            for (int index : face) {
                float[] p = points[index];
                VertexConsumer vertex = vc.vertex(m, p[0], p[1], p[2]).color(color);
                if (!fill) vertex.normal(m, dx/length, dy/length, dz/length).lineWidth(2f);
            }
        }
    }
}
