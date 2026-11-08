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
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

final class TestAura {
    static final TestAura INSTANCE = new TestAura();
    static FeatureConfiguration.FeatureEntry entry;

    static void register() {
        entry = new FeatureConfiguration.FeatureEntry(
                FeatureIds.TEST_AURA, FeatureConfiguration.Category.TEST, false, -1, null);
        FeatureConfiguration.ENTRIES.add(entry);
    }

    private TestAura() {}

    private static final double ATTACK_RANGE = 2.85;
    private static final double ACQUIRE_RANGE = 3.5;

    private ClientPlayerEntity owner;
    private LivingEntity target;
    private LivingEntity activeAttack;

    private Vec3d previousCenter;
    private Vec3d estimatedMovement = Vec3d.ZERO;

    private boolean steering;
    private float aimYaw, aimPitch;
    private float previousYaw, previousPitch;
    private float bodyYaw, previousBodyYaw;
    private float yawVelocity, pitchVelocity;
    private AuraRotationChannel rotationChannel = new AuraRotationChannel();

    void stop() {
        rotationChannel.close();
        rotationChannel = new AuraRotationChannel();
        steering = false;
        changeTarget(null);
    }

    boolean controlsCombat() {
        return entry != null && entry.isEnabled() && target != null && steering;
    }

    boolean allowsFriendAttack(Entity entity) {
        return entity == activeAttack && TestAuraSettings.selected(TestAuraSettings.Target.FRIENDS);
    }

    void tick(MinecraftClient client) {
        if (TestAura2.entry != null && TestAura2.entry.isEnabled()) {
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

        if (player == null || client.world == null
                || client.interactionManager == null) {
            return;
        }



        // При открытом экране прекращаем сопровождение.
        if (PanicController.isActive() || !entry.isEnabled() || client.currentScreen != null || !player.isAlive() || player.isSpectator()) {
            if (target != null) {
                changeTarget(null);
            }
            stop();
            return;
        }

        Vec3d eye = player.getEyePos();

        if (!isVisibleTarget(client, player, target, eye)) {
            LivingEntity next = findTarget(client, player, eye);
            if (next != target) {
                changeTarget(next);
            }
        }

        if (target == null) {
            restoreLook(player);
            return;
        }

        if (!steering) beginSteering(player);

        Vec3d center = target.getBoundingBox().getCenter();
        updatePrediction(center);

        double reach = Math.min(ATTACK_RANGE, player.getEntityInteractionRange());
        boolean inReach = distanceToBoxSquared(eye, target) <= reach * reach;
        // Track continuously and keep the aim point inside the central part of the box.
        var box = target.getBoundingBox();
        double height = Math.clamp(eye.y, box.minY + box.getLengthY() * 0.25,
                box.maxY - box.getLengthY() * 0.25);
        Vec3d lead = estimatedMovement.multiply(0.5);
        Vec3d aimPoint = new Vec3d(
                Math.clamp(center.x + lead.x, box.minX + box.getLengthX() * 0.25, box.maxX - box.getLengthX() * 0.25),
                height,
                Math.clamp(center.z + lead.z, box.minZ + box.getLengthZ() * 0.25, box.maxZ - box.getLengthZ() * 0.25));
        smoothLook(anglesTo(eye, aimPoint));
        turnBody(aimYaw);
        if (!sendRotation(player)) return;
        if (!inReach || !canAttack(player) || client.interactionManager.isBreakingBlock()
                || !hasClearHit(client, player, eye, reach)) {
            return;
        }

        boolean wTap = TestAuraSettings.mode == TestAuraSettings.Mode.WTAP && player.isSprinting();
        activeAttack = target;
        try {
            client.interactionManager.attackEntity(player, target);
        } finally {
            activeAttack = null;
        }
        player.swingHand(Hand.MAIN_HAND);
        if (wTap) player.setSprinting(false);
    }

    private void beginSteering(ClientPlayerEntity player) {
        previousYaw = aimYaw = player.getYaw();
        previousPitch = aimPitch = player.getPitch();
        previousBodyYaw = bodyYaw = player.bodyYaw;
        yawVelocity = 0;
        pitchVelocity = 0;
        steering = true;
    }

    private void smoothLook(LookAngles wanted) {
        previousYaw = aimYaw;
        previousPitch = aimPitch;
        float yawError = MathHelper.wrapDegrees(wanted.yaw() - aimYaw);
        float pitchError = wanted.pitch() - aimPitch;
        float distance = (float) Math.hypot(yawError, pitchError);
        if (distance < 0.01f) {
            yawVelocity = 0;
            pitchVelocity = 0;
            return;
        }

        float response = 0.60f + 0.20f * (1f - (float) Math.exp(-distance / 24f));
        float desiredYaw = MathHelper.clamp(yawError * response, -32f, 32f);
        float desiredPitch = MathHelper.clamp(pitchError * response, -24f, 24f);
        yawVelocity += MathHelper.clamp(desiredYaw - yawVelocity, -12f, 12f);
        pitchVelocity += MathHelper.clamp(desiredPitch - pitchVelocity, -9f, 9f);
        if (yawVelocity * yawError < 0) yawVelocity = 0;
        if (pitchVelocity * pitchError < 0) pitchVelocity = 0;
        yawVelocity = Math.copySign(Math.min(Math.abs(yawVelocity), Math.abs(yawError)), yawVelocity);
        pitchVelocity = Math.copySign(Math.min(Math.abs(pitchVelocity), Math.abs(pitchError)), pitchVelocity);

        aimYaw = MathHelper.wrapDegrees(aimYaw + yawVelocity);
        aimPitch = MathHelper.clamp(aimPitch + pitchVelocity, -90f, 90f);
    }

    private void turnBody(float wantedYaw) {
        previousBodyYaw = bodyYaw;
        float error = MathHelper.wrapDegrees(wantedYaw - bodyYaw);
        bodyYaw = MathHelper.wrapDegrees(bodyYaw + MathHelper.clamp(error * 0.55f, -28f, 28f));
    }

    private boolean sendRotation(ClientPlayerEntity player) {
        if (!rotationChannel.update(player.networkHandler.getConnection(), aimYaw, aimPitch)) return false;
        // Vanilla may have sent camera angles earlier this tick, even when the
        // camera is stationary. Reassert the raycast angles before an attack.
        player.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
                aimYaw, aimPitch, player.isOnGround(), player.horizontalCollision));
        return true;
    }

    void extractPlayerPose(WorldExtractionContext context) {
        var client = MinecraftClient.getInstance();
        if (!steering || owner == null || client.player != owner || client.world == null
                || context.world() != client.world) return;
        float delta = client.getRenderTickCounter().getTickProgress(false);
        float yaw = MathHelper.lerpAngleDegrees(delta, previousYaw, aimYaw);
        float pitch = MathHelper.lerp(delta, previousPitch, aimPitch);
        for (var state : context.worldState().entityRenderStates) {
            if (state instanceof PlayerEntityRenderState player && player.id == owner.getId()) {
                player.bodyYaw = MathHelper.lerpAngleDegrees(delta, previousBodyYaw, bodyYaw);
                player.relativeHeadYaw = MathHelper.wrapDegrees(yaw - player.bodyYaw);
                player.pitch = pitch;
                break;
            }
        }
    }

    private static boolean canAttack(ClientPlayerEntity player) {
        if (player.isUsingItem()
                || player.getAttackCooldownProgress(0.0f) < 1.0f) {
            return false;
        }

        return switch (TestAuraSettings.mode) {
            case SMART -> CombatAutomationController.canSmartAttack(player);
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
        return candidate != null
                && candidate != player
                && !candidate.isRemoved()
                && candidate.isAlive()
                && !candidate.isSpectator()
                && candidate.isAttackable()
                && Math.abs(MathHelper.wrapDegrees(anglesTo(player.getEyePos(),
                        candidate.getBoundingBox().getCenter()).yaw() - player.getYaw())) <= 60f
                && distanceToBoxSquared(player.getEyePos(), candidate) <= range * range
                && TestAuraSettings.selected(classify(client, candidate));
    }

    private static TestAuraSettings.Target classify(MinecraftClient client, LivingEntity entity) {
        if (entity instanceof PlayerEntity player) {
            if (FriendsFeature.isFriend(player)) return TestAuraSettings.Target.FRIENDS;
            if (client.getNetworkHandler() != null && client.getNetworkHandler().getPlayerListEntry(player.getUuid()) == null) {
                return TestAuraSettings.Target.NPC;
            }
            boolean naked = player.getArmor() == 0;
            if (player.isInvisible()) {
                return naked ? TestAuraSettings.Target.NAKED_INVISIBLE : TestAuraSettings.Target.INVISIBLE;
            }
            return naked ? TestAuraSettings.Target.NAKED : TestAuraSettings.Target.PLAYERS;
        }
        if (entity instanceof VillagerEntity) return TestAuraSettings.Target.VILLAGERS;
        if (entity instanceof PassiveEntity) return TestAuraSettings.Target.ANIMALS;
        return entity instanceof MobEntity ? TestAuraSettings.Target.MOBS : null;
    }

    private static double distanceToBoxSquared(Vec3d point, LivingEntity entity) {
        var box = entity.getBoundingBox();
        return point.squaredDistanceTo(
                Math.clamp(point.x, box.minX, box.maxX),
                Math.clamp(point.y, box.minY, box.maxY),
                Math.clamp(point.z, box.minZ, box.maxZ));
    }

    private boolean hasClearHit(MinecraftClient client,
                                ClientPlayerEntity player,
                                Vec3d eye, double reach) {
        var box = target.getBoundingBox();
        Vec3d direction = Vec3d.fromPolar(aimPitch, aimYaw);
        Vec3d end = eye.add(
                direction.multiply(reach)
        );
        Vec3d hit = box.contains(eye)
                ? eye
                : box.raycast(eye, end).orElse(null);

        if (hit == null || !clearPath(client, player, eye, hit)) return false;
        double hitDistance = eye.squaredDistanceTo(hit);
        for (Entity other : client.world.getOtherEntities(player,
                player.getBoundingBox().stretch(direction.multiply(reach)).expand(1.0),
                entity -> entity != target && !entity.isSpectator() && entity.canHit())) {
            var otherBox = other.getBoundingBox();
            Vec3d obstruction = otherBox.contains(eye) ? eye : otherBox.raycast(eye, end).orElse(null);
            if (obstruction != null && eye.squaredDistanceTo(obstruction) <= hitDistance) return false;
        }
        return true;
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
        target = next;
        previousCenter = null;
        yawVelocity = 0;
        pitchVelocity = 0;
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

    private void restoreLook(ClientPlayerEntity player) {
        if (!steering) return;
        var camera = new LookAngles(player.getYaw(), player.getPitch());
        float yawError = MathHelper.wrapDegrees(camera.yaw() - aimYaw);
        float pitchError = camera.pitch() - aimPitch;
        turnBody(player.bodyYaw);
        if (Math.hypot(yawError, pitchError) <= 0.2) {
            aimYaw = camera.yaw();
            aimPitch = camera.pitch();
            sendRotation(player);
            steering = Math.abs(MathHelper.wrapDegrees(player.bodyYaw - bodyYaw)) > 0.2f;
            if (!steering) stop();
            previousYaw = aimYaw;
            previousPitch = aimPitch;
            return;
        }
        smoothLook(camera);
        sendRotation(player);
    }

    private static LookAngles anglesTo(Vec3d eye, Vec3d point) {
        Vec3d offset = point.subtract(eye);

        float yaw = (float) (
                Math.toDegrees(Math.atan2(offset.z, offset.x)) - 90.0
        );
        float pitch = (float) -Math.toDegrees(
                Math.atan2(offset.y, Math.hypot(offset.x, offset.z))
        );

        return new LookAngles(yaw, pitch);
    }

    private record LookAngles(float yaw, float pitch) {}
}
