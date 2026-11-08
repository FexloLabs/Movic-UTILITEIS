package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature;
import me.flashyreese.mods.sodiumextra.compat.NoOverlayFeature.Type;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

@Mixin(InGameHud.class)
abstract class NoOverlayHudMixin {
    @Inject(method = "renderBossBarHud", at = @At("HEAD"), cancellable = true)
    private void movic$bossBar(CallbackInfo ci) {
        if (NoOverlayFeature.hides(Type.BOSS_BAR)) ci.cancel();
    }

    @Inject(method = "renderScoreboardSidebar(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/client/render/RenderTickCounter;)V",
            at = @At("HEAD"), cancellable = true)
    private void movic$scoreboard(CallbackInfo ci) {
        if (NoOverlayFeature.hides(Type.SCOREBOARD)) ci.cancel();
    }

    @Inject(method = "renderOverlay", at = @At("HEAD"), cancellable = true)
    private void movic$pumpkin(DrawContext context, Identifier texture, float opacity, CallbackInfo ci) {
        if (NoOverlayFeature.hides(Type.PUMPKIN) && texture.getPath().contains("pumpkin")) ci.cancel();
    }
}
