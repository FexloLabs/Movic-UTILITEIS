package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.PlayerDirectionIndicator;
import me.flashyreese.mods.sodiumextra.compat.EnabledFeaturesHud;
import me.flashyreese.mods.sodiumextra.compat.WatermarkHud;
import me.flashyreese.mods.sodiumextra.compat.TargetHud;
import me.flashyreese.mods.sodiumextra.compat.WardenEspFeature;
import me.flashyreese.mods.sodiumextra.compat.PanicController;
import me.flashyreese.mods.sodiumextra.compat.NameTagsFeature;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public class InGameHudMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void sodium$onHudFramePost(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        if (PanicController.isActive()) return;
        EnabledFeaturesHud.render(context);
        WatermarkHud.render(context);
        TargetHud.render(context);
        PlayerDirectionIndicator.render(context, tickCounter);
        WardenEspFeature.render(context, net.minecraft.client.MinecraftClient.getInstance());
        NameTagsFeature.render(context);
    }
}
