package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.WatermarkHud;
import me.flashyreese.mods.sodiumextra.compat.PanicController;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public class ConfirmedPlayerDamageMixin {
    @Inject(method = "onEntityDamage", at = @At("TAIL"))
    private void movic$onEntityDamage(EntityDamageS2CPacket packet, CallbackInfo ci) {
        if (PanicController.isActive()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null || packet.sourceCauseId() != client.player.getId()) return;
        Entity victim = client.world.getEntityById(packet.entityId());
        WatermarkHud.onConfirmedPlayerDamage(client, victim);
        me.flashyreese.mods.sodiumextra.compat.TestAura2.INSTANCE.onConfirmedDamage(victim);
    }
}
