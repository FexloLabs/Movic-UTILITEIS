package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.PvpUtilityFeatures;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public abstract class InventoryTimingMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void movic$advanceInventoryActions(boolean tick, CallbackInfo ci) {
        PvpUtilityFeatures.updateInventoryActions((MinecraftClient) (Object) this);
    }
}
