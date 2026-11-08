package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature;
import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature.Type;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class NoOverlayGameRendererMixin {
    @Inject(method = "tiltViewWhenHurt", at = @At("HEAD"), cancellable = true)
    private void movic$hide0(CallbackInfo ci) {
        if (NoOverlayFeature.hides(Type.HURT)) ci.cancel();
    }
}
