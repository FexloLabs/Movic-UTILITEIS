package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature;
import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature.Type;
import net.minecraft.client.render.fog.WaterFogModifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.fog.FogData;
import net.minecraft.client.world.ClientWorld;

@Mixin(WaterFogModifier.class)
abstract class NoOverlayWaterFogMixin {
    @Inject(method = "applyStartEndModifier", at = @At("HEAD"), cancellable = true)
    private void movic$fog(FogData data, Camera camera, ClientWorld world, float viewDistance,
                          RenderTickCounter tickCounter, CallbackInfo ci) {
        if (!NoOverlayFeature.hides(Type.FOG)) return;
        data.environmentalStart = Float.MAX_VALUE;
        data.environmentalEnd = Float.MAX_VALUE;
        ci.cancel();
    }
}
