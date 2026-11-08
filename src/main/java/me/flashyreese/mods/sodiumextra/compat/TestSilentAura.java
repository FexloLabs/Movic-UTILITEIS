package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


public final class TestSilentAura {
    private static final Logger LOGGER = LoggerFactory.getLogger("Movic/TestSilentAura");
    public static final TestSilentAura INSTANCE = new TestSilentAura();
    static FeatureConfiguration.FeatureEntry entry;

    static void register() {
        entry = new FeatureConfiguration.FeatureEntry(
                FeatureIds.TEST_SILENT_AURA, FeatureConfiguration.Category.TEST, false, -1, () -> { if (!entry.isEnabled()) INSTANCE.stop(); });
        FeatureConfiguration.ENTRIES.add(entry);
    }

    private TestSilentAura() {}

    private final AuraInfinityMotion infinityMotion = new AuraInfinityMotion();
    private final TestAura2Rotation rotation = new TestAura2Rotation();
    private final AuraAimPoint aimPointSampler = new AuraAimPoint();
    private int hitCount;
    private boolean preTarget;
    private int pointHitCount = -1;
    private int pointGridX = -1, pointGridY = -1, pointGridZ = -1;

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

    private static final double ATTACK_RANGE = 2.85;

    private ClientPlayerEntity owner;
    private LivingEntity target;
    private final AuraMouseClick mouseClick = new AuraMouseClick();

    private Vec3d previousCenter;
    private Vec3d estimatedMovement = Vec3d.ZERO;

    private volatile long correctionPauseUntil;
    private boolean steering;
    private LookAngles previousAppliedLook;
    private LookAngles appliedLook;
    private VisualRotation visualRotation;
    private float aimYaw, aimPitch;
    private AuraRotationChannel rotationChannel = new AuraRotationChannel();

    void stop() {
        mouseClick.cancel();
        releaseLook();
        hitCount = 0;
        preTarget = false;
        rotation.resetState();
        changeTarget(null);
    }

    private boolean controlsPose() {
        return entry != null && entry.isEnabled() && steering;
    }
    boolean controlsCombat() {
        return entry != null && entry.isEnabled() && target != null && steering;
    }

    boolean allowsFriendAttack(Entity entity) {
        return mouseClick.targets(entity) && TestSilentAuraSettings.selected(TestSilentAuraSettings.Target.FRIENDS);
    }

    void onStartTick(MinecraftClient client) {
        // Silent aura owns combat if both modules are enabled; AuraFarm yields to it.
        ClientPlayerEntity player = client.player;

        if (player != owner) {
            stop();
            owner = player;
        }

        if (player == null || client.world == null || client.interactionManager == null) {
            stop();
            return;
        }

        if (PanicController.isActive() || !entry.isEnabled() || !player.isAlive() || player.isSpectator() || player.hasVehicle()
                || !player.networkHandler.isLoaded() || client.getCameraEntity() != player) {
            stop();
            return;
        }

        if (System.nanoTime() < correctionPauseUntil) {
            mouseClick.cancel();
            releaseLook();
            rotation.resetState();
            previousCenter = null;
            estimatedMovement = Vec3d.ZERO;
            return;
        }

        Vec3d eye = player.getEyePos();
        // Keep a valid lock even when visibility is temporarily obstructed.
        if (target != null && !isCandidate(client, player, target, TestSilentAuraSettings.detectionRange)) {
            changeTarget(null);
        }
        if (client.currentScreen != null) {
            releaseLook();
            return;
        }
        if (target == null) {
            changeTarget(findTarget(client, player, eye));
        }

        if (target == null) {
            preTarget = false;
            var idle = infinityMotion.next(new TestAura2Rotation.Rotation(player.getYaw(), player.getPitch()), false, client.options.getMouseSensitivity().getValue().floatValue());
            aimYaw = idle.yaw(); aimPitch = idle.pitch();
            if (!rotationChannel.update(player.networkHandler.getConnection(), aimYaw, aimPitch)) {
                releaseLook(); return;
            }
            steering = true;
            return;
        }

        Vec3d center = target.getBoundingBox().getCenter();
        updatePrediction(center);

        double reach = Math.min(ATTACK_RANGE, player.getEntityInteractionRange());
        boolean inReach = distanceToBoxSquared(eye, target) <= reach * reach;
        preTarget = !inReach;

        // Use the preceding movement tick's look, before vanilla sends this tick's input and movement.
        if (appliedLook != null && tryAttack(client, player, appliedLook)) {
            // Keep the movement look aligned with the queued attack until vanilla consumes it.
            aimYaw = appliedLook.yaw();
            aimPitch = appliedLook.pitch();
            return;
        }

        Vec3d aimPoint = aimPointSampler.next(target.getBoundingBox(), estimatedMovement.multiply(0.35));

        var baseline = steering
                ? infinityMotion.remove(new TestAura2Rotation.Rotation(aimYaw, aimPitch))
                : new TestAura2Rotation.Rotation(player.getYaw(), player.getPitch());
        float previousYaw = baseline.yaw();
        float previousPitch = baseline.pitch();
        boolean overlapping = player.getBoundingBox().intersects(target.getBoundingBox());
        LookAngles wanted = overlapping ? new LookAngles(previousYaw, 78f) : anglesTo(eye, aimPoint);
        // Avoid unstable yaw when the target crosses the eye at point-blank range.
        double dx = aimPoint.x - eye.x, dz = aimPoint.z - eye.z;
        if (!overlapping && dx * dx + dz * dz < 0.04) wanted = new LookAngles(previousYaw, wanted.pitch());
        var result = rotation.process(new TestAura2Rotation.Rotation(previousYaw, previousPitch),
                new TestAura2Rotation.Rotation(wanted.yaw(), wanted.pitch()), aimPoint.subtract(eye), target, TestSilentAuraSettings.aimStyle);

        result = limitTurn(new TestAura2Rotation.Rotation(previousYaw, previousPitch), result);
        var baseLook = result;
        result = infinityMotion.next(baseLook, true, client.options.getMouseSensitivity().getValue().floatValue());
        // Keep the moving offset from turning an otherwise valid hit into a miss.
        if (inReach && !overlapping) {
            result = TestAura2Rotation.preserveHit(baseLook, result, eye, target.getBoundingBox(), reach);
            infinityMotion.accept(baseLook, result);
        }
        aimYaw = MathHelper.wrapDegrees(result.yaw());
        aimPitch = MathHelper.clamp(result.pitch(), -89.0f, 89.0f);

        if (!rotationChannel.update(player.networkHandler.getConnection(), aimYaw, aimPitch)) {
            releaseLook();
            return;
        }
        steering = true;
    }

    void onStartWorldTick(ClientWorld world) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (System.nanoTime() < correctionPauseUntil) {
            mouseClick.cancel();
            releaseLook();
            rotation.resetState();
            return;
        }
        if (world != client.world || owner != client.player || !controlsPose()
                || owner.hasVehicle() || client.getCameraEntity() != owner) return;

        // The same angles drive vanilla physics and vanilla movement packets.
        visualRotation = new VisualRotation(owner.getYaw(), owner.getPitch(),
                owner.bodyYaw, owner.headYaw, owner.renderYaw, owner.renderPitch, owner.age);
        owner.setYaw(aimYaw);
        owner.setPitch(aimPitch);
    }

    void onEndWorldTick(ClientWorld world) {
        if (visualRotation != null) {
            if (owner.age != visualRotation.age()) {
                previousAppliedLook = appliedLook != null
                        ? appliedLook
                        : new LookAngles(visualRotation.yaw(), visualRotation.pitch());
                appliedLook = new LookAngles(owner.getYaw(), owner.getPitch());
            }
            restoreVisualRotation();
        }
    }

    ClientEventRegistrar.PlayerPose renderPose(ClientPlayerEntity player, float delta) {
        LookAngles look = appliedLook;
        if (look == null || !controlsPose() || player != owner) return null;

        return new ClientEventRegistrar.PlayerPose(
                MathHelper.lerpAngleDegrees(delta, previousAppliedLook.yaw(), look.yaw()),
                MathHelper.lerp(delta, previousAppliedLook.pitch(), look.pitch()));
    }

    private void restoreVisualRotation() {
        VisualRotation saved = visualRotation;
        if (saved == null) return;
        visualRotation = null;

        owner.setYaw(saved.yaw());
        owner.setPitch(saved.pitch());
        owner.lastYaw = saved.yaw();
        owner.lastPitch = saved.pitch();
        owner.lastBodyYaw = saved.bodyYaw();
        owner.bodyYaw = saved.yaw();
        owner.lastHeadYaw = saved.headYaw();
        owner.headYaw = saved.yaw();
        owner.lastRenderYaw = saved.renderYaw();
        owner.renderYaw = MathHelper.lerp(0.5f, saved.renderYaw(), saved.yaw());
        owner.lastRenderPitch = saved.renderPitch();
        owner.renderPitch = MathHelper.lerp(0.5f, saved.renderPitch(), saved.pitch());
    }

    private record VisualRotation(float yaw, float pitch, float bodyYaw, float headYaw,
                                  float renderYaw, float renderPitch, int age) {}

    private void releaseLook() {
        infinityMotion.reset();
        if (!steering) return;

        restoreVisualRotation();
        steering = false;
        previousAppliedLook = null;
        appliedLook = null;
        rotationChannel.close();
        rotationChannel = new AuraRotationChannel();
    }

    private boolean tryAttack(MinecraftClient client, ClientPlayerEntity player, LookAngles look) {
        Vec3d eye = player.getEyePos();
        double reach = Math.min(ATTACK_RANGE, player.getEntityInteractionRange());
        boolean inReach = distanceToBoxSquared(eye, target) <= reach * reach;
        var box = target.getBoundingBox();

        if (!inReach || !canAttack(player, 0) || !canAttackMode(player) || client.interactionManager.isBreakingBlock()) {
            return false;
        }

        Vec3d direction = Vec3d.fromPolar(look.pitch(), look.yaw());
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

        boolean wTap = TestSilentAuraSettings.mode == TestSilentAuraSettings.Mode.WTAP && player.isSprinting();
        LivingEntity attackedTarget = target;
        boolean queued = mouseClick.queue(client, target, hit, look.yaw(), look.pitch(), () -> {
            sentAttacksCount++;
            hitCount++;
            if (wTap) {
                player.setSprinting(false);
            }

            LOGGER.info("[TestSilentAura] Strike sent #{} [{}] -> Target: {} [dist: {}m, yaw: {}, pitch: {}]",
                    sentAttacksCount, TestSilentAuraSettings.attackType.label, attackedTarget.getName().getString(),
                    String.format(java.util.Locale.ROOT, "%.2f", Math.sqrt(hitDistSq)),
                    String.format(java.util.Locale.ROOT, "%.1f", look.yaw()),
                    String.format(java.util.Locale.ROOT, "%.1f", look.pitch()));
        });
        return queued;
    }

    void observeMouseAttack(Entity entity) {
        mouseClick.observeAttack(entity);
    }

    void finishMouseClick(MinecraftClient client) {
        mouseClick.finish(client);
    }

    void onEndTick(MinecraftClient client) {
        mouseClick.finish(client);
        restoreVisualRotation();
    }

    void tick(MinecraftClient client) {
        onStartTick(client);
    }

    void onServerPositionCorrection(PlayerPositionLookS2CPacket packet) {
        // Called on Netty: only publish the deadline; release state on the client thread.
        if (entry == null || !entry.isEnabled()) return;
        correctionPauseUntil = System.nanoTime() + 750_000_000L;
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        setbackCount++;
        double dist = 0.0;
        if (p != null) {
            Vec3d targetPos = packet.change().position();
            dist = new Vec3d(p.getX(), p.getY(), p.getZ()).distanceTo(targetPos);
            lastSetbackDistance = dist;
            LOGGER.warn("[TestSilentAura] Server rollback / setback #{}! Distance: {}m (AimYaw: {}, ClientYaw: {}, TeleportId: {})",
                    setbackCount, String.format(java.util.Locale.ROOT, "%.2f", dist),
                    String.format(java.util.Locale.ROOT, "%.1f", aimYaw),
                    String.format(java.util.Locale.ROOT, "%.1f", p.getYaw()),
                    packet.teleportId());
        }
    }

    void onServerEntityDamage(EntityDamageS2CPacket packet) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || packet.sourceCauseId() != client.player.getId()) return;
        confirmedDamageCount++;
        Entity victim = client.world != null ? client.world.getEntityById(packet.entityId()) : null;
        String name = victim != null ? victim.getName().getString() : ("id:" + packet.entityId());
        LOGGER.info("[TestSilentAura] Server DAMAGE confirmed #{} -> {} (Total strikes: {}, Confirmed: {})",
                confirmedDamageCount, name, sentAttacksCount, confirmedDamageCount);
    }

    public void onConfirmedDamage(Entity victim) {
        confirmedDamageCount++;
        String name = victim != null ? victim.getName().getString() : "unknown";
        LOGGER.info("[TestSilentAura] Confirmed damage event on {} (Confirmed total: {})", name, confirmedDamageCount);
    }

    private static boolean canAttackMode(ClientPlayerEntity player) {
        if (player.isUsingItem() || player.getAttackCooldownProgress(0.0f) < 1.0f) {
            return false;
        }

        return switch (TestSilentAuraSettings.mode) {
            case SMART -> {
                if (CombatAutomationController.isFallingCritical(player)) yield true;
                if (player.isOnGround()) yield !MinecraftClient.getInstance().options.jumpKey.isPressed();
                yield player.isTouchingWater() || player.isClimbing() || player.hasVehicle()
                        || player.getAbilities().flying || player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.BLINDNESS);
            }
            case WTAP -> true;
            case CRITICALS -> CombatAutomationController.isFallingCritical(player) && !player.isSprinting();
        };
    }

    private LivingEntity findTarget(MinecraftClient client, ClientPlayerEntity player, Vec3d eye) {
        LivingEntity best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (var candidate : client.world.getEntitiesByClass(LivingEntity.class,
                player.getBoundingBox().expand(TestSilentAuraSettings.detectionRange), entity -> isVisibleTarget(client, player, entity, eye))) {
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
        return isCandidate(client, player, candidate, TestSilentAuraSettings.detectionRange)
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
                || !TestSilentAuraSettings.selected(classify(client, candidate))) {
            return false;
        }

        return true;
    }

    private static TestSilentAuraSettings.Target classify(MinecraftClient client, LivingEntity entity) {
        if (entity instanceof PlayerEntity player) {
            if (FriendsFeature.isFriend(player)) return TestSilentAuraSettings.Target.FRIENDS;
            if (client.getNetworkHandler() != null && client.getNetworkHandler().getPlayerListEntry(player.getUuid()) == null) {
                return TestSilentAuraSettings.Target.NPC;
            }
            boolean naked = player.getArmor() == 0;
            if (player.isInvisible()) {
                return naked ? TestSilentAuraSettings.Target.NAKED_INVISIBLE : TestSilentAuraSettings.Target.INVISIBLE;
            }
            return naked ? TestSilentAuraSettings.Target.NAKED : TestSilentAuraSettings.Target.PLAYERS;
        }
        if (entity instanceof VillagerEntity) return TestSilentAuraSettings.Target.VILLAGERS;
        if (entity instanceof PassiveEntity) return TestSilentAuraSettings.Target.ANIMALS;
        return entity instanceof MobEntity ? TestSilentAuraSettings.Target.MOBS : null;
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

    static TestAura2Rotation.Rotation limitTurn(TestAura2Rotation.Rotation from, TestAura2Rotation.Rotation to) {
        float yaw = MathHelper.clamp(MathHelper.wrapDegrees(to.yaw() - from.yaw()), -24f, 24f);
        float pitch = MathHelper.clamp(to.pitch() - from.pitch(), -18f, 18f);
        return new TestAura2Rotation.Rotation(MathHelper.wrapDegrees(from.yaw() + yaw),
                MathHelper.clamp(from.pitch() + pitch, -89f, 89f));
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
