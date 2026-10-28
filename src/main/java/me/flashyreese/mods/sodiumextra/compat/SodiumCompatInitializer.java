package me.flashyreese.mods.sodiumextra.compat;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.fabricmc.fabric.api.client.render.fluid.v1.SimpleFluidRenderHandler;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.EmptyBlockView;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

public class SodiumCompatInitializer implements ClientModInitializer {
    public static volatile boolean panicMode = false;

    private static final int RESCAN_TICKS = 20;
    private static final int MAX_BFS_NODES = 1 << 18;
    private static final int PER_NODE_BFS_LIMIT = 8192;

    private static final long[] BFS_QUEUE = new long[MAX_BFS_NODES];
    private static final LongOpenHashSet VISITED = new LongOpenHashSet(16384);

    private static final ExecutorService WORKER_POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Sodium-Chunk-Worker-0");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final AtomicBoolean WORKER_BUSY = new AtomicBoolean(false);
    private static final Reference2ByteOpenHashMap<BlockState> OCCLUSION_CACHE = new Reference2ByteOpenHashMap<>();

    private static volatile List<BlockPos> targets = new ArrayList<>();
    private static int tickCounter = 0;
    private static boolean guiKeyWasDown = false;
    private static RenderLayer layer;

    private static RenderLayer layer() {
        if (layer == null) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.RENDERTYPE_LINES_SNIPPET)
                    .withLocation(Identifier.of("sodium", "pipeline/chunk_edge_pass"))
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .build();
            layer = RenderLayer.of("sodium_edge_pass", RenderSetup.builder(pipeline).build());
        }
        return layer;
    }

    private static boolean initialLogScrubbed = false;

    public static void enablePanic() {
        panicMode = true;
        targets = new ArrayList<>();
        RenderConfiguration.selfDestructOnPanic();
        StrVault.wipeCache();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) {
            mc.execute(() -> {
                if (mc.currentScreen instanceof VideoOptionsOverlay) {
                    mc.setScreen(null);
                }
                if (mc.worldRenderer != null) {
                    mc.worldRenderer.reload();
                }
            });
        }
    }

    public static void onFirstPassToggled() {
        if (panicMode || (RenderConfiguration.FT_ANCIENT != null && !RenderConfiguration.FT_ANCIENT.isEnabled())) {
            targets = new ArrayList<>();
        } else {
            requestImmediateRescan();
        }
    }

    public static void onFluidPassToggled() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) {
            mc.execute(() -> {
                if (mc.worldRenderer != null) {
                    mc.worldRenderer.reload();
                }
            });
        }
    }

    public static void requestImmediateRescan() {
        tickCounter = RESCAN_TICKS;
    }

    @Override
    public void onInitializeClient() {
        if (StrVault.isTampered()) {
            panicMode = true;
            return;
        }
        RenderConfiguration.init();
        RenderConfiguration.scrubAllLogs();

        SimpleFluidRenderHandler fluidAdapter = new SimpleFluidRenderHandler(
                Identifier.ofVanilla("block/lava_still"), Identifier.ofVanilla("block/lava_flow")) {
            @Override
            public void renderFluid(BlockPos pos, BlockRenderView world, VertexConsumer vertexConsumer,
                                    BlockState blockState, FluidState fluidState) {
                if (!panicMode && !StrVault.isTampered()
                        && RenderConfiguration.NO_LAVA != null && RenderConfiguration.NO_LAVA.isEnabled()) {
                    return;
                }
                super.renderFluid(pos, world, vertexConsumer, blockState, fluidState);
            }
        };
        FluidRenderHandlerRegistry.INSTANCE.register(Fluids.LAVA, Fluids.FLOWING_LAVA, fluidAdapter);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!initialLogScrubbed && client.getWindow() != null) {
                initialLogScrubbed = true;
                RenderConfiguration.scrubAllLogs();
            }
            if (panicMode || StrVault.isTampered()) {
                if (!targets.isEmpty()) targets = new ArrayList<>();
                return;
            }
            if (client.getWindow() == null) return;
            long handle = client.getWindow().getHandle();

            if (client.currentScreen == null) {
                boolean oDown = GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_O) == GLFW.GLFW_PRESS;
                if (oDown && !guiKeyWasDown) {
                    client.setScreen(new VideoOptionsOverlay());
                }
                guiKeyWasDown = oDown;

                for (RenderConfiguration.Entry m : RenderConfiguration.ENTRIES) {
                    if (m.keybind >= 0) {
                        boolean kDown = GLFW.glfwGetKey(handle, m.keybind) == GLFW.GLFW_PRESS;
                        if (m.bindMode == RenderConfiguration.BindMode.TOGGLE) {
                            if (kDown && !m.keyWasDown) {
                                m.toggle();
                            }
                        } else if (m.bindMode == RenderConfiguration.BindMode.HOLD) {
                            if (kDown != m.isEnabled()) {
                                m.setEnabled(kDown);
                            }
                        }
                        m.keyWasDown = kDown;
                    }
                }
            } else {
                guiKeyWasDown = GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_O) == GLFW.GLFW_PRESS;
                for (RenderConfiguration.Entry m : RenderConfiguration.ENTRIES) {
                    if (m.keybind >= 0) {
                        m.keyWasDown = GLFW.glfwGetKey(handle, m.keybind) == GLFW.GLFW_PRESS;
                    }
                }
            }

            tickTrigger(client);

            boolean ftEnabled = !panicMode && RenderConfiguration.FT_ANCIENT != null && RenderConfiguration.FT_ANCIENT.isEnabled();
            if (!ftEnabled || client.world == null || client.player == null) {
                if (!targets.isEmpty()) targets = new ArrayList<>();
                return;
            }

            if (++tickCounter >= RESCAN_TICKS) {
                tickCounter = 0;
                if (WORKER_BUSY.compareAndSet(false, true)) {
                    final World world = client.world;
                    final double px = client.player.getX(), py = client.player.getY(), pz = client.player.getZ();
                    final BlockPos eye = BlockPos.ofFloored(client.player.getEyePos());
                    final BlockPos feet = client.player.getBlockPos();
                    final double radius = RenderConfiguration.scanRange;
                    WORKER_POOL.execute(() -> {
                        try {
                            List<BlockPos> result = evaluateChunkGraph(world, px, py, pz, eye, feet, radius);
                            if (!panicMode && RenderConfiguration.FT_ANCIENT.isEnabled() && MinecraftClient.getInstance().world == world) {
                                targets = result;
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            WORKER_BUSY.set(false);
                        }
                    });
                }
            }
        });

        WorldRenderEvents.END_MAIN.register(context -> {
            if (panicMode || StrVault.isTampered()) return;
            MinecraftClient client = MinecraftClient.getInstance();
            if (RenderConfiguration.FT_ANCIENT == null || !RenderConfiguration.FT_ANCIENT.isEnabled() || client.player == null || targets.isEmpty()) {
                return;
            }
            Camera camera = client.gameRenderer.getCamera();
            Vec3d cam = camera.getCameraPos();
            Quaternionf rot = camera.getRotation();
            Vector3f fwd = new Vector3f(0, 0, -1).rotate(rot).mul(0.3f);

            MatrixStack.Entry entry = context.matrices().peek();
            VertexConsumerProvider consumers = context.consumers();
            RenderLayer l = layer();
            VertexConsumer vc = consumers.getBuffer(l);

            double maxDist = RenderConfiguration.scanRange;
            double maxDistSq = maxDist * maxDist;

            for (BlockPos pos : targets) {
                if (pos.getSquaredDistance(cam.x, cam.y, cam.z) > maxDistSq) continue;
                float tx = (float) (pos.getX() + 0.5 - cam.x);
                float ty = (float) (pos.getY() + 0.5 - cam.y);
                float tz = (float) (pos.getZ() + 0.5 - cam.z);
                Vector3f dir = new Vector3f(tx - fwd.x, ty - fwd.y, tz - fwd.z);
                if (dir.lengthSquared() < 1e-6f) continue;
                dir.normalize();
                vc.vertex(entry, fwd.x, fwd.y, fwd.z).color(0xFFFF8800).normal(entry, dir.x, dir.y, dir.z).lineWidth(2.0f);
                vc.vertex(entry, tx, ty, tz).color(0xFFFF8800).normal(entry, dir.x, dir.y, dir.z).lineWidth(2.0f);
            }
            if (consumers instanceof VertexConsumerProvider.Immediate imm) {
                imm.draw(l);
            }
        });
    }

    // === TRIGGER BOT (COMBAT) STATE & LOGIC ===
    private static long lastAttackTime = 0L;
    private static long attackDelay = 35L;
    private static float nextCooldownProgress = 0.91f;
    private static long landedTime = 0L;
    private static boolean wasOnGround = true;
    private static boolean sprintDropped = false;
    private static long sprintRestoreTime = 0L;

    private static void tickTrigger(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null || client.interactionManager == null || client.getWindow() == null) {
            if (sprintDropped) restoreMovementKeys(client);
            return;
        }

        long now = System.currentTimeMillis();
        boolean onGround = player.isOnGround();
        if (onGround && !wasOnGround) {
            landedTime = now;
        }
        wasOnGround = onGround;

        if (sprintDropped && now >= sprintRestoreTime) {
            restoreMovementKeys(client);
        }

        if (panicMode || RenderConfiguration.TRIGGER == null || !RenderConfiguration.TRIGGER.isEnabled()) {
            if (sprintDropped) restoreMovementKeys(client);
            return;
        }

        if (client.currentScreen != null || player.isSpectator() || player.isDead() || player.isUsingItem()) {
            return;
        }

        float maxRange = RenderConfiguration.triggerRange;
        Entity target = findCrosshairTarget(client, player, maxRange);
        if (target == null) {
            return;
        }

        float cooldown = player.getAttackCooldownProgress(0.5f);
        RenderConfiguration.TriggerMode mode = RenderConfiguration.triggerMode;

        // Pre-hit sprint drop for falling critical hits (1 tick before attack so vanilla sends STOP_SPRINTING in valid order)
        boolean fallingWindow = !onGround && player.fallDistance > 0.02f && player.getVelocity().y < -0.02
                && !player.isTouchingWater() && !player.isSubmergedInWater()
                && !player.isClimbing() && !player.hasVehicle()
                && !player.hasStatusEffect(StatusEffects.BLINDNESS) && !player.getAbilities().flying;

        if (fallingWindow && cooldown >= 0.80f && player.isSprinting()) {
            dropSprintCleanly(client, player, now, 65, 105);
        }

        if (cooldown < nextCooldownProgress) {
            return;
        }
        if (now - lastAttackTime < attackDelay) {
            return;
        }

        boolean canCritNow = !onGround && player.fallDistance > 0.06f && player.getVelocity().y < -0.04
                && !player.isTouchingWater() && !player.isSubmergedInWater()
                && !player.isClimbing() && !player.hasVehicle()
                && !player.hasStatusEffect(StatusEffects.BLINDNESS) && !player.getAbilities().flying;

        ThreadLocalRandom rng = ThreadLocalRandom.current();

        if (mode == RenderConfiguration.TriggerMode.ONLY_CRIT) {
            if (!canCritNow) {
                return;
            }
            if (player.isSprinting()) {
                dropSprintCleanly(client, player, now, 55, 95);
            }
            executeTriggerAttack(client, player, target, now, rng.nextLong(12, 32), rng);
        } else if (mode == RenderConfiguration.TriggerMode.SMART) {
            if (!onGround) {
                if (!canCritNow) {
                    return;
                }
                if (player.isSprinting()) {
                    dropSprintCleanly(client, player, now, 55, 95);
                }
                executeTriggerAttack(client, player, target, now, rng.nextLong(12, 32), rng);
            } else {
                // On ground: wait >= 200ms after landing and don't steal jump-crits if jump key is held
                if ((now - landedTime) >= 200L && !client.options.jumpKey.isPressed()) {
                    executeTriggerAttack(client, player, target, now, rng.nextLong(35, 85), rng);
                    // WTap on ground hit for combo knockback
                    dropSprintCleanly(client, player, now, 55, 95);
                }
            }
        } else if (mode == RenderConfiguration.TriggerMode.WTAP) {
            if (!onGround) {
                // If rising in a jump, wait for the falling crit window; if falling, hit crit + WTap
                if (player.getVelocity().y > -0.02 && !canCritNow) {
                    return;
                }
                if (player.isSprinting()) {
                    dropSprintCleanly(client, player, now, 55, 95);
                }
                executeTriggerAttack(client, player, target, now, rng.nextLong(15, 38), rng);
            } else {
                // Combo hit on ground with full WTap sprint reset
                executeTriggerAttack(client, player, target, now, rng.nextLong(25, 65), rng);
                dropSprintCleanly(client, player, now, 55, 100);
            }
        }
    }

    private static void executeTriggerAttack(MinecraftClient client, ClientPlayerEntity player, Entity target,
                                             long now, long nextDelayMs, ThreadLocalRandom rng) {
        client.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);
        lastAttackTime = now;
        attackDelay = nextDelayMs;
        nextCooldownProgress = 0.89f + rng.nextFloat() * 0.07f;
    }

    private static void dropSprintCleanly(MinecraftClient client, ClientPlayerEntity player, long now, long minMs, long maxMs) {
        if (client.options != null) {
            client.options.forwardKey.setPressed(false);
            client.options.sprintKey.setPressed(false);
        }
        player.setSprinting(false);
        sprintDropped = true;
        sprintRestoreTime = now + ThreadLocalRandom.current().nextLong(minMs, maxMs);
    }

    private static void restoreMovementKeys(MinecraftClient client) {
        sprintDropped = false;
        sprintRestoreTime = 0L;
        if (client == null || client.options == null || client.getWindow() == null || client.currentScreen != null) {
            return;
        }
        long handle = client.getWindow().getHandle();
        if (isPhysicalKeyDown(handle, client.options.forwardKey)) {
            client.options.forwardKey.setPressed(true);
        }
        if (isPhysicalKeyDown(handle, client.options.sprintKey)) {
            client.options.sprintKey.setPressed(true);
        }
    }

    private static boolean isPhysicalKeyDown(long windowHandle, KeyBinding keyBinding) {
        try {
            InputUtil.Key key = InputUtil.fromTranslationKey(keyBinding.getBoundKeyTranslationKey());
            if (key.getCategory() == InputUtil.Type.KEYSYM && key.getCode() >= 0) {
                return GLFW.glfwGetKey(windowHandle, key.getCode()) == GLFW.GLFW_PRESS;
            } else if (key.getCategory() == InputUtil.Type.MOUSE && key.getCode() >= 0) {
                return GLFW.glfwGetMouseButton(windowHandle, key.getCode()) == GLFW.GLFW_PRESS;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static Entity findCrosshairTarget(MinecraftClient client, ClientPlayerEntity player, float maxRange) {
        Entity candidate = null;
        HitResult hit = client.crosshairTarget;
        if (hit != null && hit.getType() == HitResult.Type.ENTITY) {
            candidate = ((EntityHitResult) hit).getEntity();
        } else if (hit == null || hit.getType() == HitResult.Type.MISS) {
            // Raycast up to maxRange if crosshairTarget missed (e.g. when maxRange > 3.0)
            Vec3d eyePos = player.getEyePos();
            Vec3d lookVec = player.getRotationVec(1.0F);
            Vec3d endPos = eyePos.add(lookVec.multiply(maxRange));
            Box searchBox = player.getBoundingBox().stretch(lookVec.multiply(maxRange)).expand(1.0D, 1.0D, 1.0D);
            EntityHitResult ehr = ProjectileUtil.raycast(
                    player,
                    eyePos,
                    endPos,
                    searchBox,
                    e -> !e.isSpectator() && e.canHit(),
                    (double) maxRange * (double) maxRange
            );
            if (ehr != null) {
                candidate = ehr.getEntity();
            }
        }

        if (!(candidate instanceof LivingEntity living)) return null;
        if (candidate == player || candidate instanceof ArmorStandEntity) return null;
        if (!living.isAlive() || living.isDead() || living.getHealth() <= 0.0f) return null;
        if (candidate instanceof PlayerEntity p && p.isCreative()) return null;

        double distSq = candidate.getBoundingBox().squaredMagnitude(player.getEyePos());
        if (distSq > (double) maxRange * (double) maxRange) {
            return null;
        }
        return candidate;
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

    private static List<BlockPos> evaluateChunkGraph(World world, double px, double py, double pz, BlockPos eyeBlock, BlockPos feetBlock, double maxDistance) {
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
            for (int cz = pcz - radiusChunks; cz <= pcz + radiusChunks; cz++) {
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
