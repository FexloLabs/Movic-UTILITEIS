package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.FeatureConfiguration;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class InvisibleEntityRendererMixin {
    @Shadow public abstract Identifier getTexture(LivingEntityRenderState state);

    @Inject(method = "getRenderLayer", at = @At("HEAD"), cancellable = true)
    private void movic$useEntityTranslucency(LivingEntityRenderState state, boolean visible,
                                            boolean translucent, boolean outline,
                                            CallbackInfoReturnable<RenderLayer> cir) {
        if (translucent && movic$isInvisibleSeeEnabled()) {
            cir.setReturnValue(RenderLayers.entityTranslucent(getTexture(state), outline));
        }
    }

    @Unique
    private static boolean movic$isInvisibleSeeEnabled() {
        return FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY != null
                && FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY.isEnabled();
    }

    @Inject(method = "updateRenderState(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
    private void movic$forceInvisibleToPlayerFalse(LivingEntity entity, LivingEntityRenderState state, float f, CallbackInfo ci) {
        if (movic$isInvisibleSeeEnabled()) {
            state.invisibleToPlayer = false;
        }
    }

    @ModifyConstant(method = "render(Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V", constant = @Constant(intValue = 654311423))
    private int movic$adjustInvisibilityAlpha(int original) {
        if (movic$isInvisibleSeeEnabled()) {
            int alpha = (int) (FeatureConfiguration.invisibleOpacity * 255.0f);
            alpha = Math.max(5, Math.min(255, alpha));
            return (alpha << 24) | 0x00FFFFFF;
        }
        return original;
    }
}
