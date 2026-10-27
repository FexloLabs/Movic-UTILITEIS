package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.RenderConfiguration;
import me.flashyreese.mods.sodiumextra.compat.SodiumCompatInitializer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.fog.FogData;
import net.minecraft.client.render.fog.LavaFogModifier;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LavaFogModifier.class)
public class FogEnvironmentMixin {
    @Inject(method = "applyStartEndModifier", at = @At("TAIL"))
    private void sodium$adjustFluidFogDistance(FogData data, Camera camera, ClientWorld world, float viewDistance,
                                               RenderTickCounter tickCounter, CallbackInfo ci) {
        if (SodiumCompatInitializer.panicMode
                || (RenderConfiguration.NO_LAVA != null && !RenderConfiguration.NO_LAVA.isEnabled())) {
            return;
        }
        data.environmentalStart = viewDistance;
        data.environmentalEnd = viewDistance;
        data.skyEnd = viewDistance;
        data.cloudEnd = viewDistance;
    }
}
