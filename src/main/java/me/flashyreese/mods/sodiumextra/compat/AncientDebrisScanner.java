package me.flashyreese.mods.sodiumextra.compat;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.platform.DepthTestFunction;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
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
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.EmptyBlockView;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AncientDebrisScanner {
    private static final int RESCAN_TICKS = 20;
    private static final int MAX_BFS_NODES = 1 << 18;
    private static final int PER_NODE_BFS_LIMIT = 8192;

    private static final long[] BFS_QUEUE = new long[MAX_BFS_NODES];
    private static final LongOpenHashSet VISITED = new LongOpenHashSet(16384);

    private static final ThreadPoolExecutor WORKER_POOL = FeatureExecutors.worker("Sodium-Chunk-Worker-0");
    private static final AtomicBoolean WORKER_BUSY = new AtomicBoolean(false);
    private static final Reference2ByteOpenHashMap<BlockState> OCCLUSION_CACHE = new Reference2ByteOpenHashMap<>();

    private static volatile List<BlockPos> targets = new ArrayList<>();
    private static int tickCounter = 0;
    private static final int FILL_BOTTOM = 0x48FF791C;
    private static final int FILL_TOP = 0x58FFE65B;
    private static final int OUTLINE_BOTTOM = 0xFFFF8A24;
    private static final int OUTLINE_TOP = 0xFFFFE45B;
    private static RenderLayer fillLayer;
    private static RenderLayer outlineLayer;

    private AncientDebrisScanner() {}

    public static void clearTargets() {
        if (!targets.isEmpty()) {
            targets = new ArrayList<>();
        }
    }

    public static void shutdownForPanic() {
        clearTargets();
        FeatureExecutors.stop(WORKER_POOL);
    }

    static void awaitStopped() throws InterruptedException {
        WORKER_POOL.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS);
    }

    public static void requestImmediateRescan() {
        tickCounter = RESCAN_TICKS;
    }

    private static RenderLayer outlineLayer() {
        if (outlineLayer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.RENDERTYPE_LINES_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/ancient_debris_outline"))
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .build();
            outlineLayer = RenderLayer.of("sodium_ancient_debris_outline", RenderSetup.builder(pipeline).build());
        }
        return outlineLayer;
    }

    private static RenderLayer fillLayer() {
        if (fillLayer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/ancient_debris_fill"))
                    .withCull(false)
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .build();
            fillLayer = RenderLayer.of("sodium_ancient_debris_fill",
                    RenderSetup.builder(pipeline).translucent().build());
        }
        return fillLayer;
    }

    public static void tick(MinecraftClient client) {
        if (PanicController.isActive()) return;
        boolean ftEnabled = !EncryptedStrings.isTampered()
                && FeatureConfiguration.ANCIENT_DEBRIS != null && FeatureConfiguration.ANCIENT_DEBRIS.isEnabled();
        if (!ftEnabled || client.world == null || client.player == null) {
            clearTargets();
            return;
        }

        if (++tickCounter >= RESCAN_TICKS) {
            tickCounter = 0;
            if (WORKER_BUSY.compareAndSet(false, true)) {
                final World world = client.world;
                final double px = client.player.getX(), py = client.player.getY(), pz = client.player.getZ();
                final BlockPos eye = BlockPos.ofFloored(client.player.getEyePos());
                final BlockPos feet = client.player.getBlockPos();
                final double radius = FeatureConfiguration.scanRange;
                WORKER_POOL.execute(() -> {
                    try {
                        List<BlockPos> result = evaluateChunkGraph(world, px, py, pz, eye, feet, radius);
                        if (FeatureConfiguration.ANCIENT_DEBRIS.isEnabled()
                                && MinecraftClient.getInstance().world == world) {
                            targets = result;
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        WORKER_BUSY.set(false);
                    }
                });
            }
        }
    }

    public static void render(WorldRenderContext context) {
        if (EncryptedStrings.isTampered()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (FeatureConfiguration.ANCIENT_DEBRIS == null || !FeatureConfiguration.ANCIENT_DEBRIS.isEnabled()
                || client.player == null || targets.isEmpty()) {
            return;
        }
        Camera camera = client.gameRenderer.getCamera();
        Vec3d cam = camera.getCameraPos();
        MatrixStack.Entry entry = context.matrices().peek();
        VertexConsumerProvider consumers = context.consumers();
        double maxDist=FeatureConfiguration.scanRange;
        double maxDistSq=maxDist*maxDist;
        int mode=FeatureConfiguration.ancientMode;
        if(mode!=1) {
            RenderLayer fill=fillLayer();
            VertexConsumer fillVertices=consumers.getBuffer(fill);
            for(BlockPos pos:targets) {
                if(pos.getSquaredDistance(cam.x,cam.y,cam.z)>maxDistSq) continue;
                drawFill(fillVertices,entry,(float)(pos.getX()-cam.x),(float)(pos.getY()-cam.y),(float)(pos.getZ()-cam.z));
            }
            if(consumers instanceof VertexConsumerProvider.Immediate imm) imm.draw(fill);
        }
        RenderLayer outline=outlineLayer();
        VertexConsumer lines=consumers.getBuffer(outline);
        org.joml.Vector3f start=new org.joml.Vector3f(0,0,-0.35f).rotate(camera.getRotation());
        for(BlockPos pos:targets) {
            if(pos.getSquaredDistance(cam.x,cam.y,cam.z)>maxDistSq) continue;
            float x=(float)(pos.getX()-cam.x),y=(float)(pos.getY()-cam.y),z=(float)(pos.getZ()-cam.z);
            if(mode!=1) drawOutline(lines,entry,x,y,z);
            if(mode!=0) line(lines,entry,start.x,start.y,start.z,x+0.5f,y+0.5f,z+0.5f,OUTLINE_BOTTOM,OUTLINE_TOP);
        }
        if(consumers instanceof VertexConsumerProvider.Immediate imm) imm.draw(outline);
    }

    private static void drawFill(VertexConsumer vc, MatrixStack.Entry entry, float x, float y, float z) {
        float x0 = x - 0.008f, y0 = y - 0.008f, z0 = z - 0.008f;
        float x1 = x + 1.008f, y1 = y + 1.008f, z1 = z + 1.008f;
        quad(vc, entry, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0,
                FILL_BOTTOM, FILL_BOTTOM, FILL_TOP, FILL_TOP);
        quad(vc, entry, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1,
                FILL_BOTTOM, FILL_BOTTOM, FILL_TOP, FILL_TOP);
        quad(vc, entry, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1,
                FILL_BOTTOM, FILL_BOTTOM, FILL_TOP, FILL_TOP);
        quad(vc, entry, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0,
                FILL_BOTTOM, FILL_BOTTOM, FILL_TOP, FILL_TOP);
        quad(vc, entry, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0,
                FILL_BOTTOM, FILL_BOTTOM, FILL_BOTTOM, FILL_BOTTOM);
        quad(vc, entry, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1,
                FILL_TOP, FILL_TOP, FILL_TOP, FILL_TOP);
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

    private static void drawOutline(VertexConsumer vc, MatrixStack.Entry entry, float x, float y, float z) {
        float x0 = x - 0.012f, y0 = y - 0.012f, z0 = z - 0.012f;
        float x1 = x + 1.012f, y1 = y + 1.012f, z1 = z + 1.012f;
        line(vc, entry, x0, y0, z0, x1, y0, z0, OUTLINE_BOTTOM, OUTLINE_BOTTOM);
        line(vc, entry, x1, y0, z0, x1, y0, z1, OUTLINE_BOTTOM, OUTLINE_BOTTOM);
        line(vc, entry, x1, y0, z1, x0, y0, z1, OUTLINE_BOTTOM, OUTLINE_BOTTOM);
        line(vc, entry, x0, y0, z1, x0, y0, z0, OUTLINE_BOTTOM, OUTLINE_BOTTOM);
        line(vc, entry, x0, y1, z0, x1, y1, z0, OUTLINE_TOP, OUTLINE_TOP);
        line(vc, entry, x1, y1, z0, x1, y1, z1, OUTLINE_TOP, OUTLINE_TOP);
        line(vc, entry, x1, y1, z1, x0, y1, z1, OUTLINE_TOP, OUTLINE_TOP);
        line(vc, entry, x0, y1, z1, x0, y1, z0, OUTLINE_TOP, OUTLINE_TOP);
        line(vc, entry, x0, y0, z0, x0, y1, z0, OUTLINE_BOTTOM, OUTLINE_TOP);
        line(vc, entry, x1, y0, z0, x1, y1, z0, OUTLINE_BOTTOM, OUTLINE_TOP);
        line(vc, entry, x1, y0, z1, x1, y1, z1, OUTLINE_BOTTOM, OUTLINE_TOP);
        line(vc, entry, x0, y0, z1, x0, y1, z1, OUTLINE_BOTTOM, OUTLINE_TOP);
    }

    private static void line(VertexConsumer vc, MatrixStack.Entry entry,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             int startColor, int endColor) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        vc.vertex(entry, x0, y0, z0).color(startColor)
                .normal(entry, dx / length, dy / length, dz / length).lineWidth(2.5f);
        vc.vertex(entry, x1, y1, z1).color(endColor)
                .normal(entry, dx / length, dy / length, dz / length).lineWidth(2.5f);
    }

    private static WorldChunk lastChunk;
    private static int lastCx = Integer.MIN_VALUE, lastCz = Integer.MIN_VALUE;

    private static boolean isNonOccluding(World world, BlockPos pos) {
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        if (cx != lastCx || cz != lastCz) {
            lastChunk = world.getChunkManager().getWorldChunk(cx, cz);
            lastCx = cx;
            lastCz = cz;
        }
        if (lastChunk == null) return false;
        BlockState state = lastChunk.getBlockState(pos);
        if (state.isAir()) return true;
        byte cached = OCCLUSION_CACHE.getOrDefault(state, (byte) -1);
        if (cached != -1) return cached == 1;
        boolean passable;
        try {
            passable = state.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty();
        } catch (Throwable t) {
            passable = false;
        }
        OCCLUSION_CACHE.put(state, (byte) (passable ? 1 : 0));
        return passable;
    }

    private static List<BlockPos> evaluateChunkGraph(World world, double px, double py, double pz,
                                                     BlockPos eyeBlock, BlockPos feetBlock, double maxDistance) {
        lastChunk = null;
        lastCx = lastCz = Integer.MIN_VALUE;
        List<BlockPos> candidates = new ArrayList<>();
        int pcx = feetBlock.getX() >> 4;
        int pcz = feetBlock.getZ() >> 4;
        int minY = world.getBottomY();
        int radiusChunks = Math.max(1, (int) Math.ceil(maxDistance / 16.0));
        double maxDistSq = maxDistance * maxDistance;
        BlockPos.Mutable p = new BlockPos.Mutable();
        BlockPos.Mutable n = new BlockPos.Mutable();

        for (int cx = pcx - radiusChunks; cx <= pcx + radiusChunks; cx++) {
            if (Thread.currentThread().isInterrupted() || PanicController.isActive()) return List.of();
            for (int cz = pcz - radiusChunks; cz <= pcz + radiusChunks; cz++) {
                if (Thread.currentThread().isInterrupted() || PanicController.isActive()) return List.of();
                WorldChunk chunk = world.getChunkManager().getWorldChunk(cx, cz);
                if (chunk == null) continue;
                ChunkSection[] sections = chunk.getSectionArray();
                for (int si = 0; si < sections.length; si++) {
                    ChunkSection section = sections[si];
                    if (section == null || section.isEmpty()
                            || !section.hasAny(s -> s.isOf(Blocks.ANCIENT_DEBRIS))) continue;
                    int baseY = minY + si * 16;
                    for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                        if (!section.getBlockState(x, y, z).isOf(Blocks.ANCIENT_DEBRIS)) continue;
                        p.set((cx << 4) + x, baseY + y, (cz << 4) + z);
                        if (p.getSquaredDistance(px, py, pz) > maxDistSq) continue;
                        for (Direction d : Direction.values()) {
                            n.set(p).move(d);
                            if (isNonOccluding(world, n)) {
                                candidates.add(p.toImmutable());
                                break;
                            }
                        }
                    }
                }
            }
        }

        if (candidates.isEmpty()) return candidates;

        long eyeKey = eyeBlock.asLong();
        long feetKey = feetBlock.asLong();

        List<BlockPos> openCandidates = new ArrayList<>();
        List<BlockPos> out = new ArrayList<>();
        Direction[] dirs = Direction.values();

        for (BlockPos deb : candidates) {
            if (Thread.currentThread().isInterrupted() || PanicController.isActive()) return List.of();
            VISITED.clear();
            int head = 0, tail = 0;
            for (Direction d : dirs) {
                n.set(deb).move(d);
                if (isNonOccluding(world, n)) {
                    long k = n.asLong();
                    if (VISITED.add(k)) BFS_QUEUE[tail++] = k;
                }
            }
            boolean reachedPlayer = false;
            while (head < tail && tail < PER_NODE_BFS_LIMIT) {
                if (Thread.currentThread().isInterrupted() || PanicController.isActive()) return List.of();
                long cur = BFS_QUEUE[head++];
                if (cur == eyeKey || cur == feetKey) {
                    reachedPlayer = true;
                    break;
                }
                int cx = BlockPos.unpackLongX(cur);
                int cy = BlockPos.unpackLongY(cur);
                int cz = BlockPos.unpackLongZ(cur);
                for (Direction d : dirs) {
                    int nx = cx + d.getOffsetX(), ny = cy + d.getOffsetY(), nz = cz + d.getOffsetZ();
                    long nk = BlockPos.asLong(nx, ny, nz);
                    if (VISITED.contains(nk)) continue;
                    n.set(nx, ny, nz);
                    if (isNonOccluding(world, n)) {
                        VISITED.add(nk);
                        BFS_QUEUE[tail++] = nk;
                        if (tail >= PER_NODE_BFS_LIMIT) break;
                    }
                }
            }
            if (reachedPlayer) {
                out.add(deb);
            } else if (tail >= PER_NODE_BFS_LIMIT) {
                openCandidates.add(deb);
            }
        }

        if (openCandidates.isEmpty()) return out;

        LongOpenHashSet goalAir = new LongOpenHashSet();
        for (BlockPos deb : openCandidates) {
            for (Direction d : dirs) {
                n.set(deb).move(d);
                if (isNonOccluding(world, n)) {
                    goalAir.add(n.asLong());
                }
            }
        }

        VISITED.clear();
        int head = 0, tail = 0;
        for (BlockPos start : new BlockPos[]{eyeBlock, feetBlock}) {
            long key = start.asLong();
            if (VISITED.add(key) && tail < MAX_BFS_NODES) BFS_QUEUE[tail++] = key;
            for (Direction d : dirs) {
                n.set(start).move(d);
                long nk = n.asLong();
                if (isNonOccluding(world, n) && VISITED.add(nk) && tail < MAX_BFS_NODES) {
                    BFS_QUEUE[tail++] = nk;
                }
            }
        }

        LongOpenHashSet reachedGoals = new LongOpenHashSet();
        double limitDistSq = (maxDistance + 2.0) * (maxDistance + 2.0);

        while (head < tail && reachedGoals.size() < goalAir.size()) {
            long cur = BFS_QUEUE[head++];
            if (goalAir.contains(cur)) {
                reachedGoals.add(cur);
            }
            int cx = BlockPos.unpackLongX(cur);
            int cy = BlockPos.unpackLongY(cur);
            int cz = BlockPos.unpackLongZ(cur);

            for (Direction d : dirs) {
                int nx = cx + d.getOffsetX();
                int ny = cy + d.getOffsetY();
                int nz = cz + d.getOffsetZ();
                double dx = nx + 0.5 - px, dy = ny + 0.5 - py, dz = nz + 0.5 - pz;
                if (dx * dx + dy * dy + dz * dz > limitDistSq) continue;
                long nk = BlockPos.asLong(nx, ny, nz);
                if (VISITED.contains(nk)) continue;
                n.set(nx, ny, nz);
                if (isNonOccluding(world, n)) {
                    VISITED.add(nk);
                    if (tail < MAX_BFS_NODES) {
                        BFS_QUEUE[tail++] = nk;
                    }
                }
            }
        }

        for (BlockPos deb : openCandidates) {
            for (Direction d : dirs) {
                n.set(deb).move(d);
                if (reachedGoals.contains(n.asLong())) {
                    out.add(deb);
                    break;
                }
            }
        }
        return out;
    }
}
