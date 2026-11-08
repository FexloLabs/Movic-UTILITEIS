package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature;
import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature.Type;
import net.minecraft.client.render.WeatherRendering;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WeatherRendering.class)
abstract class NoOverlayWeatherMixin {
    @Inject(method = "renderPrecipitation", at = @At("HEAD"), cancellable = true)
    private void movic$hide0(CallbackInfo ci) {
        if (NoOverlayFeature.hides(Type.WEATHER)) ci.cancel();
    }

    @Inject(method = "addParticlesAndSound", at = @At("HEAD"), cancellable = true)
    private void movic$hide1(CallbackInfo ci) {
        if (NoOverlayFeature.hides(Type.WEATHER)) ci.cancel();
    }
}
