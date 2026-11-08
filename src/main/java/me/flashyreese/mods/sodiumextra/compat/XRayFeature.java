package me.flashyreese.mods.sodiumextra.compat;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicBoolean;

public final class XRayFeature {
    public static FeatureConfiguration.FeatureEntry entry;

    public record OreTarget(BlockPos pos, XRaySettings.Ore ore) {}

    private static final Map<Block, XRaySettings.Ore> BLOCK_TO_ORE = new HashMap<>();
    static {
        for (XRaySettings.Ore ore : XRaySettings.Ore.values()) {
            for (Block block : ore.blocks) {
                BLOCK_TO_ORE.put(block, ore);
            }
        }
    }

    private static final ThreadPoolExecutor WORKER_POOL = FeatureExecutors.worker("Sodium-XRay-Worker-0");
    private static final AtomicBoolean WORKER_BUSY = new AtomicBoolean(false);
    private static volatile List<OreTarget> targets = new ArrayList<>();
    private static int tickCounter = 0;
    private static final int RESCAN_TICKS = 15;

    private static RenderLayer fillLayer;
    private static RenderLayer outlineLayer;

    private XRayFeature() {}

    public static void register() {
        entry = new FeatureConfiguration.FeatureEntry(
                FeatureIds.XRAY, FeatureConfiguration.Category.VISUALS, false, -1, XRayFeature::onToggled);
        FeatureConfiguration.ENTRIES.add(entry);
        FeatureConfiguration.XRAY = entry;
    }

    public static void onToggled() {
        if (entry != null && !entry.isEnabled()) {
            clearTargets();
        } else {
            requestImmediateRescan();
        }
    }

    public static void clearTargets() {
        if (!targets.isEmpty()) {
            targets = new ArrayList<>();
        }
    }

    public static void shutdownForPanic() {
        clearTargets();
        FeatureExecutors.stop(WORKER_POOL);
    }

    public static void requestImmediateRescan() {
        tickCounter = RESCAN_TICKS;
    }

    public static boolean isTargetOreState(BlockState state) {
        if (state == null) return false;
        XRaySettings.Ore ore = BLOCK_TO_ORE.get(state.getBlock());
        return ore != null && XRaySettings.isSelected(ore);
    }

    public static void tick(MinecraftClient client) {
        if (PanicController.isActive()) return;
        if (entry == null || !entry.isEnabled() || client.world == null || client.player == null) {
            clearTargets();
            return;
        }

        if (++tickCounter >= RESCAN_TICKS) {
            tickCounter = 0;
            if (WORKER_BUSY.compareAndSet(false, true)) {
                final World world = client.world;
                final double px = client.player.getX();
                final double py = client.player.getY();
                final double pz = client.player.getZ();
                final int radius = XRaySettings.distance;

                WORKER_POOL.execute(() -> {
                    try {
                        List<OreTarget> found = scanChunks(world, px, py, pz, radius);
                        if (entry.isEnabled() && MinecraftClient.getInstance().world == world) {
                            targets = found;
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        WORKER_BUSY.set(false);
                    }
                });
            }
        }
    }

    private static List<OreTarget> scanChunks(World world, double px, double py, double pz, int radius) {
        List<OreTarget> found = new ArrayList<>();
        int minCx = ((int) Math.floor(px - radius)) >> 4;
        int maxCx = ((int) Math.floor(px + radius)) >> 4;
        int minCz = ((int) Math.floor(pz - radius)) >> 4;
        int maxCz = ((int) Math.floor(pz + radius)) >> 4;
        double radiusSq = (double) radius * radius;
        int minY = world.getBottomY();

        for (int cx = minCx; cx <= maxCx; cx++) {
            if (Thread.currentThread().isInterrupted() || PanicController.isActive()) return List.of();
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (Thread.currentThread().isInterrupted() || PanicController.isActive()) return List.of();
                WorldChunk chunk = world.getChunkManager().getWorldChunk(cx, cz);
                if (chunk == null) continue;
                ChunkSection[] sections = chunk.getSectionArray();
                for (int si = 0; si < sections.length; si++) {
                    ChunkSection section = sections[si];
                    if (section == null || section.isEmpty()) continue;
                    if (!section.hasAny(XRayFeature::isTargetOreState)) continue;

                    int baseY = minY + si * 16;
                    for (int x = 0; x < 16; x++) {
                        int wx = (cx << 4) + x;
                        for (int y = 0; y < 16; y++) {
                            int wy = baseY + y;
                            for (int z = 0; z < 16; z++) {
                                int wz = (cz << 4) + z;
                                double dx = wx + 0.5 - px;
                                double dy = wy + 0.5 - py;
                                double dz = wz + 0.5 - pz;
                                if (dx * dx + dy * dy + dz * dz > radiusSq) continue;

                                BlockState state = section.getBlockState(x, y, z);
                                XRaySettings.Ore ore = BLOCK_TO_ORE.get(state.getBlock());
                                if (ore != null && XRaySettings.isSelected(ore)) {
                                    found.add(new OreTarget(new BlockPos(wx, wy, wz), ore));
                                    if (found.size() >= 4096) return found;
                                }
                            }
                        }
                    }
                }
            }
        }
        return found;
    }

    private static RenderLayer outlineLayer() {
        if (outlineLayer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.RENDERTYPE_LINES_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/xray_outline"))
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .build();
            outlineLayer = RenderLayer.of("sodium_xray_outline", RenderSetup.builder(pipeline).build());
        }
        return outlineLayer;
    }

    private static RenderLayer fillLayer() {
        if (fillLayer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/xray_fill"))
                    .withCull(false)
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .build();
            fillLayer = RenderLayer.of("sodium_xray_fill", RenderSetup.builder(pipeline).translucent().build());
        }
        return fillLayer;
    }

    public static void render(WorldRenderContext context) {
        if (PanicController.isActive()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (entry == null || !entry.isEnabled() || client.player == null || targets.isEmpty()) {
            return;
        }

        Camera camera = client.gameRenderer.getCamera();
        Vec3d cam = camera.getCameraPos();
        MatrixStack.Entry entry = context.matrices().peek();
        VertexConsumerProvider consumers = context.consumers();

        double maxDist = XRaySettings.distance;
        double maxDistSq = maxDist * maxDist;
        XRaySettings.Mode mode = XRaySettings.mode;

        if (mode == XRaySettings.Mode.BOTH || mode == XRaySettings.Mode.FILL) {
            RenderLayer fill = fillLayer();
            VertexConsumer fillVertices = consumers.getBuffer(fill);
            for (OreTarget target : targets) {
                BlockPos pos = target.pos();
                if (pos.getSquaredDistance(cam.x, cam.y, cam.z) > maxDistSq) continue;
                drawFill(fillVertices, entry, (float)(pos.getX() - cam.x), (float)(pos.getY() - cam.y), (float)(pos.getZ() - cam.z), target.ore().fillColor);
            }
            if (consumers instanceof VertexConsumerProvider.Immediate imm) imm.draw(fill);
        }

        if (mode == XRaySettings.Mode.BOTH || mode == XRaySettings.Mode.OUTLINE || mode == XRaySettings.Mode.TRACERS) {
            RenderLayer outline = outlineLayer();
            VertexConsumer lines = consumers.getBuffer(outline);
            org.joml.Vector3f start = new org.joml.Vector3f(0, 0, -0.35f).rotate(camera.getRotation());

            for (OreTarget target : targets) {
                BlockPos pos = target.pos();
                if (pos.getSquaredDistance(cam.x, cam.y, cam.z) > maxDistSq) continue;
                float x = (float)(pos.getX() - cam.x);
                float y = (float)(pos.getY() - cam.y);
                float z = (float)(pos.getZ() - cam.z);

                if (mode != XRaySettings.Mode.TRACERS) {
                    drawOutline(lines, entry, x, y, z, target.ore().outlineColor);
                }
                if (mode == XRaySettings.Mode.TRACERS) {
                    line(lines, entry, start.x, start.y, start.z, x + 0.5f, y + 0.5f, z + 0.5f, target.ore().outlineColor, target.ore().outlineColor);
                }
            }
            if (consumers instanceof VertexConsumerProvider.Immediate imm) imm.draw(outline);
        }
    }

    private static void drawFill(VertexConsumer vc, MatrixStack.Entry entry, float x, float y, float z, int color) {
        float x0 = x - 0.005f, y0 = y - 0.005f, z0 = z - 0.005f;
        float x1 = x + 1.005f, y1 = y + 1.005f, z1 = z + 1.005f;
        quad(vc, entry, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, color, color, color, color);
        quad(vc, entry, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1, color, color, color, color);
        quad(vc, entry, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1, color, color, color, color);
        quad(vc, entry, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, color, color, color, color);
        quad(vc, entry, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, color, color, color, color);
        quad(vc, entry, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, color, color, color, color);
    }

    private static void quad(VertexConsumer vc, MatrixStack.Entry entry,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             int c0, int c1, int c2, int c3) {
        vc.vertex(entry, x0, y0, z0).color(c0);
        vc.vertex(entry, x1, y1, z1).color(c1);
        vc.vertex(entry, x2, y2, z2).color(c2);
        vc.vertex(entry, x3, y3, z3).color(c3);
    }

    private static void drawOutline(VertexConsumer vc, MatrixStack.Entry entry, float x, float y, float z, int color) {
        float x0 = x - 0.008f, y0 = y - 0.008f, z0 = z - 0.008f;
        float x1 = x + 1.008f, y1 = y + 1.008f, z1 = z + 1.008f;
        line(vc, entry, x0, y0, z0, x1, y0, z0, color, color);
        line(vc, entry, x1, y0, z0, x1, y0, z1, color, color);
        line(vc, entry, x1, y0, z1, x0, y0, z1, color, color);
        line(vc, entry, x0, y0, z1, x0, y0, z0, color, color);
        line(vc, entry, x0, y1, z0, x1, y1, z0, color, color);
        line(vc, entry, x1, y1, z0, x1, y1, z1, color, color);
        line(vc, entry, x1, y1, z1, x0, y1, z1, color, color);
        line(vc, entry, x0, y1, z1, x0, y1, z0, color, color);
        line(vc, entry, x0, y0, z0, x0, y1, z0, color, color);
        line(vc, entry, x1, y0, z0, x1, y1, z0, color, color);
        line(vc, entry, x1, y0, z1, x1, y1, z1, color, color);
        line(vc, entry, x0, y0, z1, x0, y1, z1, color, color);
    }

    private static void line(VertexConsumer vc, MatrixStack.Entry entry,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             int startColor, int endColor) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1e-4f) return;
        vc.vertex(entry, x0, y0, z0).color(startColor)
                .normal(entry, dx / length, dy / length, dz / length).lineWidth(2.0f);
        vc.vertex(entry, x1, y1, z1).color(endColor)
                .normal(entry, dx / length, dy / length, dz / length).lineWidth(2.0f);
    }
}
