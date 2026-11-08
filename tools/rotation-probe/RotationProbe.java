package me.flashyreese.mods.sodiumextra.compat;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;

public final class RotationProbe {
    public static void main(String[] args) throws Exception {
        AuraRotationChannel handler = new AuraRotationChannel();
        EmbeddedChannel channel = new EmbeddedChannel(handler);
        set(handler, "active", true);
        set(handler, "yaw", 47f);
        set(handler, "pitch", -12f);
        channel.writeOutbound(new PlayerMoveC2SPacket.Full(1, 2, 3, 150, 60, true, true));
        PlayerMoveC2SPacket result = channel.readOutbound();
        check(result.getYaw(0) == 47 && result.getPitch(0) == -12, "camera angles replaced");
        check(result.getX(0) == 1 && result.getY(0) == 2 && result.getZ(0) == 3, "position preserved");
        check(result.isOnGround() && result.horizontalCollision(), "movement flags preserved");
        channel.writeOutbound(new PlayerMoveC2SPacket.LookAndOnGround(0, 0, false, false));
        result = channel.readOutbound();
        check(!result.changesPosition() && result.getYaw(0) == 47, "rotation-only remains position-free");
        Object unrelated = new Object();
        channel.writeOutbound(unrelated);
        check(channel.readOutbound() == unrelated, "unrelated messages untouched");
        handler.close();
        var original = new PlayerMoveC2SPacket.LookAndOnGround(150, 60, true, false);
        channel.writeOutbound(original);
        check(channel.readOutbound() == original, "disabled handler passes through");
        channel.finishAndReleaseAll();
        System.out.println("Rotation probe: 6 checks passed");
    }
    private static void set(Object instance, String name, Object value) throws Exception {
        var field = instance.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(instance, value);
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
