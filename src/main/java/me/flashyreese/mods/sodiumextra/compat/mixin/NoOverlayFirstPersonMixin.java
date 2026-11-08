package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature;
import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature.Type;
import net.minecraft.client.gui.hud.InGameOverlayRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(InGameOverlayRenderer.class)
abstract class NoOverlayFirstPersonMixin {
    @Shadow private ItemStack floatingItem;

    @Inject(method = "renderFloatingItem", at = @At("HEAD"), cancellable = true)
    private void movic$totem(CallbackInfo ci) {
        if (NoOverlayFeature.hides(Type.TOTEM) && floatingItem != null && floatingItem.isOf(Items.TOTEM_OF_UNDYING)) ci.cancel();
    }

    @Inject(method = "renderFireOverlay", at = @At("HEAD"), cancellable = true)
    private static void movic$fire(CallbackInfo ci) {
        if (NoOverlayFeature.hides(Type.FIRE)) ci.cancel();
    }
}
