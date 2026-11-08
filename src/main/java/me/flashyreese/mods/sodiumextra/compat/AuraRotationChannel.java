package me.flashyreese.mods.sodiumextra.compat;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Attach-compatible rotation ownership and network telemetry without late mixin installation. */
final class AuraRotationChannel extends ChannelDuplexHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger("Movic/TestAura");
    public static final String HANDLER_NAME = "movic_aura_rotation";

    private Channel channel;
    private ClientConnection connection;
    private volatile boolean active;
    private volatile boolean rewritePackets = false;
    private volatile boolean restorePending = false;
    private volatile float yaw, pitch;
    private volatile float restoreYaw, restorePitch;

    void setRewritePackets(boolean rewrite) {
        this.rewritePackets = rewrite;
    }

    void armAttack(float aimYaw, float aimPitch) {
        this.yaw = aimYaw;
        this.pitch = aimPitch;
        this.rewritePackets = true;
        this.restorePending = false;
    }

    void armRestore(float cameraYaw, float cameraPitch) {
        this.restoreYaw = cameraYaw;
        this.restorePitch = cameraPitch;
        this.rewritePackets = false;
        this.restorePending = true;
    }

    boolean update(ClientConnection next, float yaw, float pitch) {
        if (connection != next || channel == null || !channel.isOpen()) {
            close();
            try {
                for (var field : ClientConnection.class.getDeclaredFields()) {
                    if (Channel.class.isAssignableFrom(field.getType())) {
                        field.setAccessible(true);
                        channel = (Channel) field.get(next);
                        break;
                    }
                }
                if (channel == null || !channel.isOpen()) return false;
                connection = next;
                this.yaw = yaw;
                this.pitch = pitch;
                active = true;
                var pipeline = channel.pipeline();
                if (pipeline.get(HANDLER_NAME) != null) {
                    pipeline.remove(HANDLER_NAME);
                }
                pipeline.addLast(HANDLER_NAME, this);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                close();
                LOGGER.error("Cannot attach rotation handler", failure);
                return false;
            }
        }
        if (channel == null || !channel.isOpen()) return false;
        this.yaw = yaw;
        this.pitch = pitch;
        return true;
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
        if (active && message instanceof PlayerMoveC2SPacket move) {
            if (rewritePackets) {
                rewritePackets = false;
                message = withLook(move, yaw, pitch);
            } else if (restorePending) {
                restorePending = false;
                message = withLook(move, restoreYaw, restorePitch);
            }
        }
        context.write(message, promise);
    }

    private static PlayerMoveC2SPacket withLook(PlayerMoveC2SPacket move, float yaw, float pitch) {
        return move.changesPosition()
                ? new PlayerMoveC2SPacket.Full(move.getX(0), move.getY(0), move.getZ(0),
                        yaw, pitch, move.isOnGround(), move.horizontalCollision())
                : new PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, move.isOnGround(), move.horizontalCollision());
    }

    @Override
    public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
        if (active) {
            if (message instanceof PlayerPositionLookS2CPacket posLook) {
                TestAura2.INSTANCE.onServerPositionCorrection(posLook);
                TestSilentAura.INSTANCE.onServerPositionCorrection(posLook);
            } else if (message instanceof EntityDamageS2CPacket damage) {
                TestAura2.INSTANCE.onServerEntityDamage(damage);
                TestSilentAura.INSTANCE.onServerEntityDamage(damage);
            }
        }
        super.channelRead(context, message);
    }

    void close() {
        active = false;
        Channel previous = channel;
        channel = null;
        connection = null;
        if (previous != null) {
            Runnable removeTask = () -> {
                try {
                    var pipeline = previous.pipeline();
                    if (pipeline != null) {
                        if (pipeline.context(this) != null) {
                            pipeline.remove(this);
                        }
                    }
                } catch (Exception ignored) {}
            };
            if (previous.eventLoop().inEventLoop()) {
                removeTask.run();
            } else if (previous.isOpen()) {
                previous.eventLoop().execute(removeTask);
            }
        }
    }
}
