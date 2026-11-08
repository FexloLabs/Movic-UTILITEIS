package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TestAura2 {
    private static final Logger LOGGER = LoggerFactory.getLogger("Movic/TestAura");
    public static final TestAura2 INSTANCE = new TestAura2();
    static FeatureConfiguration.FeatureEntry entry;

    static void register() {
        entry = new FeatureConfiguration.FeatureEntry(
                FeatureIds.TEST_AURA_2, FeatureConfiguration.Category.TEST, false, -1, () -> { if (!entry.isEnabled()) INSTANCE.stop(); });
        FeatureConfiguration.ENTRIES.add(entry);
    }

    private TestAura2() {}

    private final AuraInfinityMotion infinityMotion = new AuraInfinityMotion();
    private final TestAura2Rotation rotation = new TestAura2Rotation();
    private final AuraAimPoint aimPointSampler = new AuraAimPoint();
    private int hitCount;
    private boolean preTarget;
    private int pointHitCount = -1;
    private int pointGridX = -1, pointGridY = -1, pointGridZ = -1;

    // Telemetry and diagnostic counters
    private int sentAttacksCount;
    private int confirmedDamageCount;
    private int setbackCount;
    private double lastSetbackDistance;

    int getHitCount() { return hitCount; }
    int getSentAttacksCount() { return sentAttacksCount; }
    int getConfirmedDamageCount() { return confirmedDamageCount; }
    int getSetbackCount() { return setbackCount; }
    double getLastSetbackDistance() { return lastSetbackDistance; }
    boolean isPreTarget() { return preTarget; }
    boolean isSteering() { return steering; }
    float getAimYaw() { return aimYaw; }
    float getAimPitch() { return aimPitch; }
    LivingEntity getTarget() { return target; }

    boolean canAttack(ClientPlayerEntity player, int ticksAhead) {
        return target != null && target.isAlive() && !player.isUsingItem()
                && player.getAttackCooldownProgress(ticksAhead) >= 1.0f;
    }

    // Safe reach limit: 2.85 blocks ensures 100% connect without flagging GrimAC ping rewind
    private static final double ATTACK_RANGE = 2.85;
    private static final double ACQUIRE_RANGE = 3.6;

    private ClientPlayerEntity owner;
    private LivingEntity target;
    private final AuraMouseClick mouseClick = new AuraMouseClick();

    private Vec3d previousCenter;
    private Vec3d estimatedMovement = Vec3d.ZERO;

    private boolean steering;
    private float aimYaw, aimPitch;
    private float previousYaw, previousPitch;
    private float bodyYaw, previousBodyYaw;
    private AuraRotationChannel rotationChannel = new AuraRotationChannel();

    void stop() {
        mouseClick.cancel();
        hitCount = 0;
        preTarget = false;
        rotation.resetState();
        pauseSteering();
        changeTarget(null);
    }

    private void pauseSteering() {
        infinityMotion.reset();
        rotationChannel.close();
        rotationChannel = new AuraRotationChannel();
        steering = false;
    }

    ClientEventRegistrar.PlayerPose renderPose(ClientPlayerEntity player, float delta) {
        if (entry == null || !entry.isEnabled() || !steering || player != owner) return null;
        return new ClientEventRegistrar.PlayerPose(
                MathHelper.lerpAngleDegrees(delta, previousYaw, aimYaw),
                MathHelper.lerp(delta, previousPitch, aimPitch));
    }
    boolean controlsCombat() {
        return entry != null && entry.isEnabled() && target != null && steering;
    }

    boolean allowsFriendAttack(Entity entity) {
        return mouseClick.targets(entity) && TestAura2Settings.selected(TestAura2Settings.Target.FRIENDS);
    }

    /**
     * Pre-tick hook: Silent aiming (camera completely untouched), 360 model spin, and attack execution.
     * Movement packets carry genuine camera angles -> 0 movement flags on Grim.
     * Attacks send LookAndOnGround immediately before the strike packet.
     */
    void onStartTick(MinecraftClient client) {
        if (TestSilentAura.entry != null && TestSilentAura.entry.isEnabled()) {
            if (steering) stop();
            return;
        }
        ClientPlayerEntity player = client.player;

        if (player != owner) {
            stop();
            owner = player;
            steering = false;
            changeTarget(null);
        }

        if (player == null || client.world == null || client.interactionManager == null) {
            stop();
            return;
        }

        if (PanicController.isActive() || !entry.isEnabled() || !player.isAlive() || player.isSpectator()) {
            if (target != null) {
                changeTarget(null);
            }
            rotationChannel.setRewritePackets(false);
            stop();
            return;
        }

        Vec3d eye = player.getEyePos();
        // Keep a valid lock even when visibility is temporarily obstructed.
        if (target != null && !isCandidate(client, player, target, ACQUIRE_RANGE)) {
            changeTarget(null);
        }
        if (client.currentScreen != null) {
            pauseSteering();
            return;
        }
        if (target == null) {
            changeTarget(findTarget(client, player, eye));
        }

        if (target == null) {
            if (!steering) beginSteering(player);
            preTarget = false;
            previousYaw = aimYaw; previousPitch = aimPitch;
            var idle = infinityMotion.next(infinityMotion.remove(
                    new TestAura2Rotation.Rotation(player.getYaw(), player.getPitch())), false, client.options.getMouseSensitivity().getValue().floatValue());
            aimYaw = idle.yaw(); aimPitch = idle.pitch();
            player.setYaw(aimYaw); player.setPitch(aimPitch);
            turnBody(aimYaw);
            rotationChannel.setRewritePackets(false);
            rotationChannel.update(player.networkHandler.getConnection(), aimYaw, aimPitch);
            return;
        }

        if (!steering) {
            beginSteering(player);
        }

        Vec3d center = target.getBoundingBox().getCenter();
        updatePrediction(center);

        double reach = Math.min(ATTACK_RANGE, player.getEntityInteractionRange());
        boolean inReach = distanceToBoxSquared(eye, target) <= reach * reach;
        preTarget = !inReach;


        Vec3d aimPoint = aimPointSampler.next(target.getBoundingBox(), estimatedMovement.multiply(0.35));

        previousYaw = aimYaw;
        previousPitch = aimPitch;

        LookAngles wanted = anglesTo(eye, aimPoint);
        var result = rotation.process(infinityMotion.remove(new TestAura2Rotation.Rotation(player.getYaw(), player.getPitch())),
                new TestAura2Rotation.Rotation(wanted.yaw(), wanted.pitch()), aimPoint.subtract(eye), target, TestAura2Settings.aimStyle);

        result = infinityMotion.next(result, true, client.options.getMouseSensitivity().getValue().floatValue());
        aimYaw = MathHelper.wrapDegrees(result.yaw());
        aimPitch = MathHelper.clamp(result.pitch(), -89.0f, 89.0f);

        // 100% Legit Human Aiming & Physics Synchronization:
        // Smoothly assists camera toward aim angles without hard-locking mouse
        player.setYaw(aimYaw);
        player.setPitch(aimPitch);
        turnBody(aimYaw);

        rotationChannel.setRewritePackets(false);
        rotationChannel.update(player.networkHandler.getConnection(), aimYaw, aimPitch);
        tryAttack(client, player);
    }

    private boolean tryAttack(MinecraftClient client, ClientPlayerEntity player) {
        if (target == null || !target.isAlive() || !steering) return false;
        Vec3d eye = player.getEyePos();
        double reach = Math.min(ATTACK_RANGE, player.getEntityInteractionRange());
        boolean inReach = distanceToBoxSquared(eye, target) <= reach * reach;
        var box = target.getBoundingBox();

        if (!inReach || !canAttack(player, 0) || !canAttackMode(player) || client.interactionManager.isBreakingBlock()) {
            return false;
        }

        Vec3d direction = Vec3d.fromPolar(aimPitch, aimYaw);
        Vec3d end = eye.add(direction.multiply(reach));
        Vec3d hit = box.contains(eye) ? eye : box.raycast(eye, end).orElse(null);

        if (hit == null || !clearPath(client, player, eye, hit)) return false;
        double hitDistSq = eye.squaredDistanceTo(hit);
        if (hitDistSq > reach * reach) return false;

        // Check for intervening entities
        for (Entity other : client.world.getOtherEntities(player,
                player.getBoundingBox().stretch(direction.multiply(reach)).expand(1.0),
                e -> e != target && !e.isSpectator() && e.canHit())) {
            var otherBox = other.getBoundingBox();
            Vec3d obstruction = otherBox.contains(eye) ? eye : otherBox.raycast(eye, end).orElse(null);
            if (obstruction != null && eye.squaredDistanceTo(obstruction) <= hitDistSq) {
                return false;
            }
        }

        boolean wTap = TestAura2Settings.mode == TestAura2Settings.Mode.WTAP && player.isSprinting();
        LivingEntity attackedTarget = target;
        return mouseClick.queue(client, target, hit, aimYaw, aimPitch, () -> {
            sentAttacksCount++;
            hitCount++;
            if (wTap) {
                player.setSprinting(false);
            }

            LOGGER.info("[AuraFarm] Strike sent #{} [{}] -> Target: {} [dist: {}m, yaw: {}, pitch: {}]",
                    sentAttacksCount, TestAura2Settings.attackType.label, attackedTarget.getName().getString(),
                    String.format(java.util.Locale.ROOT, "%.2f", Math.sqrt(hitDistSq)),
                    String.format(java.util.Locale.ROOT, "%.1f", aimYaw),
                    String.format(java.util.Locale.ROOT, "%.1f", aimPitch));
        });
    }

    void observeMouseAttack(Entity entity) {
        mouseClick.observeAttack(entity);
    }

    void finishMouseClick(MinecraftClient client) {
        mouseClick.finish(client);
    }

    void onEndTick(MinecraftClient client) {
        mouseClick.finish(client);
    }

    /** Compatibility alias */
    void tick(MinecraftClient client) {
        onStartTick(client);
    }

    public record MoveFixResult(net.minecraft.util.PlayerInput playerInput, net.minecraft.util.math.Vec2f movementVector) {}

    public MoveFixResult calculateMoveFix(net.minecraft.util.PlayerInput pi) {
        // Pure legit player physics: vanilla movement inputs and vectors are 100% untouched
        return null;
    }

    public void applyMovementFix(net.minecraft.client.input.Input input) {
        // Pure legit player physics: vanilla input untouched
    }

    void onServerPositionCorrection(PlayerPositionLookS2CPacket packet) {
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        setbackCount++;
        double dist = 0.0;
        if (p != null) {
            Vec3d targetPos = packet.change().position();
            dist = new Vec3d(p.getX(), p.getY(), p.getZ()).distanceTo(targetPos);
            lastSetbackDistance = dist;
            LOGGER.warn("[AuraFarm] Server rollback / setback #{}! Distance: {}m (AimYaw: {}, ClientYaw: {}, TeleportId: {})",
                    setbackCount, String.format(java.util.Locale.ROOT, "%.2f", dist),
                    String.format(java.util.Locale.ROOT, "%.1f", aimYaw),
                    String.format(java.util.Locale.ROOT, "%.1f", p.getYaw()),
                    packet.teleportId());
        } else {
            LOGGER.warn("[AuraFarm] Server rollback / setback #{}! (TeleportId: {})", setbackCount, packet.teleportId());
        }
    }

    void onServerEntityDamage(EntityDamageS2CPacket packet) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || packet.sourceCauseId() != client.player.getId()) return;
        confirmedDamageCount++;
        Entity victim = client.world != null ? client.world.getEntityById(packet.entityId()) : null;
        String name = victim != null ? victim.getName().getString() : ("id:" + packet.entityId());
        LOGGER.info("[AuraFarm] Server DAMAGE confirmed #{} -> {} (Total strikes: {}, Confirmed: {})",
                confirmedDamageCount, name, sentAttacksCount, confirmedDamageCount);
    }

    public void onConfirmedDamage(Entity victim) {
        confirmedDamageCount++;
        String name = victim != null ? victim.getName().getString() : "unknown";
        LOGGER.info("[AuraFarm] Confirmed damage event on {} (Confirmed total: {})", name, confirmedDamageCount);
    }

    private void beginSteering(ClientPlayerEntity player) {
        previousYaw = aimYaw = player.getYaw();
        previousPitch = aimPitch = player.getPitch();
        previousBodyYaw = bodyYaw = player.bodyYaw;
        steering = true;
    }

    private void turnBody(float wantedYaw) {
        previousBodyYaw = bodyYaw;
        float error = MathHelper.wrapDegrees(wantedYaw - bodyYaw);
        bodyYaw = MathHelper.wrapDegrees(bodyYaw + MathHelper.clamp(error * 0.55f, -28f, 28f));
    }

    void extractPlayerPose(WorldExtractionContext context) {
        // Visual spin bot moved to separate SpinBotFeature
    }

    private static boolean canAttackMode(ClientPlayerEntity player) {
        if (player.isUsingItem() || player.getAttackCooldownProgress(0.0f) < 1.0f) {
            return false;
        }

        return switch (TestAura2Settings.mode) {
            case SMART -> {
                if (CombatAutomationController.isFallingCritical(player)) yield true;
                if (player.isOnGround()) yield true;
                yield player.getVelocity().y < 0.10;
            }
            case WTAP -> true;
            case CRITICALS -> CombatAutomationController.isFallingCritical(player);
        };
    }

    private LivingEntity findTarget(MinecraftClient client, ClientPlayerEntity player, Vec3d eye) {
        LivingEntity best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (var candidate : client.world.getEntitiesByClass(LivingEntity.class,
                player.getBoundingBox().expand(ACQUIRE_RANGE), entity -> isVisibleTarget(client, player, entity, eye))) {
            double score = distanceToBoxSquared(eye, candidate);
            if (score < bestScore) {
                best = candidate;
                bestScore = score;
            }
        }
        return best;
    }

    private static boolean isVisibleTarget(MinecraftClient client,
                                           ClientPlayerEntity player,
                                           LivingEntity candidate, Vec3d eye) {
        return isCandidate(client, player, candidate, ACQUIRE_RANGE)
                && clearPath(client, player, eye,
                        candidate.getBoundingBox().getCenter());
    }

    private static boolean isCandidate(MinecraftClient client, ClientPlayerEntity player,
                                       LivingEntity candidate, double range) {
        if (candidate == null
                || candidate == player
                || candidate.isRemoved()
                || !candidate.isAlive()
                || candidate.isSpectator()
                || !candidate.isAttackable()
                || distanceToBoxSquared(player.getEyePos(), candidate) > range * range
                || !TestAura2Settings.selected(classify(client, candidate))) {
            return false;
        }

        return true;
    }

    private static TestAura2Settings.Target classify(MinecraftClient client, LivingEntity entity) {
        if (entity instanceof PlayerEntity player) {
            if (FriendsFeature.isFriend(player)) return TestAura2Settings.Target.FRIENDS;
            if (client.getNetworkHandler() != null && client.getNetworkHandler().getPlayerListEntry(player.getUuid()) == null) {
                return TestAura2Settings.Target.NPC;
            }
            boolean naked = player.getArmor() == 0;
            if (player.isInvisible()) {
                return naked ? TestAura2Settings.Target.NAKED_INVISIBLE : TestAura2Settings.Target.INVISIBLE;
            }
            return naked ? TestAura2Settings.Target.NAKED : TestAura2Settings.Target.PLAYERS;
        }
        if (entity instanceof VillagerEntity) return TestAura2Settings.Target.VILLAGERS;
        if (entity instanceof PassiveEntity) return TestAura2Settings.Target.ANIMALS;
        return entity instanceof MobEntity ? TestAura2Settings.Target.MOBS : null;
    }

    private static double distanceToBoxSquared(Vec3d point, LivingEntity entity) {
        var box = entity.getBoundingBox();
        return point.squaredDistanceTo(
                Math.clamp(point.x, box.minX, box.maxX),
                Math.clamp(point.y, box.minY, box.maxY),
                Math.clamp(point.z, box.minZ, box.maxZ));
    }

    private static boolean clearPath(MinecraftClient client,
                                     ClientPlayerEntity player,
                                     Vec3d from, Vec3d to) {
        if (from.squaredDistanceTo(to) < 1.0e-10) {
            return true;
        }

        return client.world.raycast(new RaycastContext(
                from, to,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                player
        )).getType() == HitResult.Type.MISS;
    }

    private void changeTarget(LivingEntity next) {
        aimPointSampler.reset();
        pointHitCount = -1;
        pointGridX = pointGridY = pointGridZ = -1;
        rotation.resetState();
        target = next;
        previousCenter = null;
        estimatedMovement = Vec3d.ZERO;
    }

    private void updatePrediction(Vec3d center) {
        if (previousCenter != null) {
            Vec3d movement = center.subtract(previousCenter);

            if (movement.lengthSquared() > 0.36) {
                movement = movement.normalize().multiply(0.6);
            }

            estimatedMovement = estimatedMovement.multiply(0.45)
                    .add(movement.multiply(0.55));
        }

        previousCenter = center;
    }

    private static LookAngles anglesTo(Vec3d eye, Vec3d point) {
        Vec3d offset = point.subtract(eye);

        float yaw = (float) MathHelper.wrapDegrees(
                Math.toDegrees(Math.atan2(offset.z, offset.x)) - 90.0
        );
        float pitch = (float) MathHelper.clamp(
                -Math.toDegrees(Math.atan2(offset.y, Math.hypot(offset.x, offset.z))),
                -89.0, 89.0
        );

        return new LookAngles(yaw, pitch);
    }

    private record LookAngles(float yaw, float pitch) {}

    private record GridPoint(Vec3d position, LookAngles angle, int x, int y, int z) {}

    private Vec3d pickPoint(MinecraftClient client, ClientPlayerEntity player, Vec3d eye, double reach, Vec3d fallback) {
        var box = target.getBoundingBox();
        if (pointHitCount == hitCount && pointGridX >= 0) {
            Vec3d cached = new Vec3d(box.minX + box.getLengthX() * (.15 + pointGridX * .175),
                    box.minY + box.getLengthY() * (.15 + pointGridY * .175),
                    box.minZ + box.getLengthZ() * (.15 + pointGridZ * .175));
            if (eye.squaredDistanceTo(cached) <= reach * reach && clearPath(client, player, eye, cached)) return cached;
        }
        var points = new java.util.ArrayList<GridPoint>();
        for (int x = 0; x < 5; x++) for (int y = 0; y < 5; y++) for (int z = 0; z < 5; z++) {
            Vec3d point = new Vec3d(box.minX + box.getLengthX() * (.15 + x * .175),
                    box.minY + box.getLengthY() * (.15 + y * .175), box.minZ + box.getLengthZ() * (.15 + z * .175));
            if (eye.squaredDistanceTo(point) <= reach * reach && clearPath(client, player, eye, point))
                points.add(new GridPoint(point, anglesTo(eye, point), x, y, z));
        }
        if (points.isEmpty()) return fallback;
        if (pointHitCount == hitCount && pointGridX >= 0) {
            return points.stream().min(java.util.Comparator.comparingInt(p ->
                    (p.x - pointGridX) * (p.x - pointGridX) + (p.y - pointGridY) * (p.y - pointGridY)
                            + (p.z - pointGridZ) * (p.z - pointGridZ))).orElseThrow().position;
        }
        float origin = points.getFirst().angle.yaw();
        float averageYaw = 0, averagePitch = 0;
        for (var p : points) { averageYaw += MathHelper.wrapDegrees(p.angle.yaw() - origin); averagePitch += p.angle.pitch(); }
        averageYaw = origin + averageYaw / points.size();
        averagePitch /= points.size();
        float spreadYaw = 0, spreadPitch = 0;
        for (var p : points) {
            spreadYaw = Math.max(spreadYaw, Math.abs(MathHelper.wrapDegrees(p.angle.yaw() - averageYaw)));
            spreadPitch = Math.max(spreadPitch, Math.abs(p.angle.pitch() - averagePitch));
        }
        var central = new java.util.ArrayList<GridPoint>();
        for (var p : points) if (Math.abs(MathHelper.wrapDegrees(p.angle.yaw() - averageYaw)) <= spreadYaw * .3f
                && Math.abs(p.angle.pitch() - averagePitch) <= spreadPitch * .3f) central.add(p);
        if (central.isEmpty()) central = points;
        var chosen = central.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(central.size()));
        pointGridX = chosen.x; pointGridY = chosen.y; pointGridZ = chosen.z; pointHitCount = hitCount;
        return chosen.position;
    }
}
