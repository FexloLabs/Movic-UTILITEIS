package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec2f;

final class SafeWalkFeature {
    private static ClientPlayerEntity owner;
    private static WalkInput installed;
    private SafeWalkFeature() {}

    static void tick(MinecraftClient client) {
        if (!FeatureConfiguration.SAFE_WALK.isEnabled() || client.player == null) { release(); return; }
        if (owner != client.player || client.player.input != installed) {
            release(); owner = client.player; installed = new WalkInput(owner.input, client); owner.input = installed;
        }
    }

    static void release() {
        if (owner != null && owner.input == installed) owner.input = installed.delegate;
        owner = null; installed = null;
    }

    private static boolean atEdge(MinecraftClient client, Input input) {
        var player = client.player;
        if (player == null || client.world == null || client.currentScreen != null || !player.isOnGround()
                || player.getAbilities().flying || player.isSpectator() || player.hasVehicle() || player.isClimbing()
                || player.isTouchingWater() || player.isInLava() || input.playerInput.jump()) return false;
        Vec2f movement = input.getMovementInput();
        double yaw = Math.toRadians(player.getYaw());
        double dx = (movement.x * Math.cos(yaw) - movement.y * Math.sin(yaw)) * 0.2 + player.getVelocity().x * 0.5;
        double dz = (movement.y * Math.cos(yaw) + movement.x * Math.sin(yaw)) * 0.2 + player.getVelocity().z * 0.5;
        Box bounds = player.getBoundingBox().contract(0.025, 0, 0.025);
        return SafeWalkMath.atEdge(bounds.minX,bounds.maxX,bounds.minZ,bounds.maxZ,dx,dz,(x,z)->
                client.world.getBlockCollisions(player,new Box(x-.015,bounds.minY-.12,z-.015,x+.015,bounds.minY-.001,z+.015)).iterator().hasNext());
    }

    private static final class WalkInput extends Input {
        final Input delegate;
        final MinecraftClient client;
        WalkInput(Input delegate, MinecraftClient client) { this.delegate = delegate; this.client = client; }
        @Override public void tick() {
            delegate.tick();
            PlayerInput value = delegate.playerInput;
            playerInput = new PlayerInput(value.forward(), value.backward(), value.left(), value.right(), value.jump(),
                    value.sneak() || FeatureConfiguration.SAFE_WALK.isEnabled() && atEdge(client, delegate), value.sprint());
            movementVector = delegate.getMovementInput();
        }
    }
}
