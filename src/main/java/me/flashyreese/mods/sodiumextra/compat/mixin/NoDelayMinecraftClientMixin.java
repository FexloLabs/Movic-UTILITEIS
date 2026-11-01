package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.NoDelayFeature;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(MinecraftClient.class)
public abstract class NoDelayMinecraftClientMixin {
    @ModifyConstant(method = "doItemUse", constant = @Constant(intValue = 4, ordinal = 0))
    private int movic$setItemUseCooldown(int vanillaTicks) {
        return NoDelayFeature.itemUseCooldownTicks(vanillaTicks);
    }
}
