package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.DynamicEntityPass;
import me.flashyreese.mods.sodiumextra.compat.FramePacingMonitor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public class GuiDepthBufferMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void sodium$onHudFramePost(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        FramePacingMonitor.render(context);
        DynamicEntityPass.tick(MinecraftClient.getInstance());
    }
}
