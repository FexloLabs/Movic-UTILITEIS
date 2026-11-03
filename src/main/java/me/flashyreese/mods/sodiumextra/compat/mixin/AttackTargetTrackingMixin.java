package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.TargetEspFeature;
import me.flashyreese.mods.sodiumextra.compat.PanicController;
import me.flashyreese.mods.sodiumextra.compat.FriendsFeature;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
public class AttackTargetTrackingMixin {
    @Inject(method = "attackEntity", at = @At("HEAD"), cancellable = true)
    private void onAttackEntity(PlayerEntity player, Entity target, CallbackInfo ci) {
        if (PanicController.isActive()) return;
        if (FriendsFeature.isFriend(target)) { ci.cancel(); return; }
        TargetEspFeature.onAttack(target);
    }
}
