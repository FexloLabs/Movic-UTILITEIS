package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.FeatureConfiguration;
import me.flashyreese.mods.sodiumextra.compat.MovicClientInitializer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class InvisibleEntityVisibilityMixin {
    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
    private void movic$makeInvisiblesVisible(PlayerEntity player, CallbackInfoReturnable<Boolean> cir) {
        if (FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY != null && FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY.isEnabled()) {
            cir.setReturnValue(false);
        }
    }
}
