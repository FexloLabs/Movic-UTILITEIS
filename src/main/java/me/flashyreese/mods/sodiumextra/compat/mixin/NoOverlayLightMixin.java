package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature;
import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature.Type;
import net.minecraft.world.chunk.light.ChunkSkyLightProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.MinecraftClient;

@Mixin(ChunkSkyLightProvider.class)
abstract class NoOverlayLightMixin {
    @Inject(method = "checkForLightUpdate", at = @At("HEAD"), cancellable = true)
    private void movic$light(CallbackInfo ci) {
        if (MinecraftClient.getInstance().isOnThread() && NoOverlayFeature.hides(Type.LIGHT)) ci.cancel();
    }
}
