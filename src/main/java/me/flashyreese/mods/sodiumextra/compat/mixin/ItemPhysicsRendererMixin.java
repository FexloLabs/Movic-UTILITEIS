package me.flashyreese.mods.sodiumextra.compat.mixin;

import java.util.Map;
import java.util.WeakHashMap;
import me.flashyreese.mods.sodiumextra.compat.ItemPhysicsFeature;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.ItemEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntityRenderer.class)
public abstract class ItemPhysicsRendererMixin {
    @Shadow @Final private Random random;
    @Unique private final Map<ItemEntity, double[]> movic$tumbling = new WeakHashMap<>();
    @Unique private final Map<ItemEntityRenderState, float[]> movic$rotations = new WeakHashMap<>();

    @Inject(method = "updateRenderState(Lnet/minecraft/entity/ItemEntity;Lnet/minecraft/client/render/entity/state/ItemEntityRenderState;F)V",
            at = @At("TAIL"))
    private void movic$updatePhysics(ItemEntity entity, ItemEntityRenderState state, float delta, CallbackInfo ci) {
        if (!ItemPhysicsFeature.isEnabled()) {
            movic$rotations.remove(state);
            return;
        }
        long now = System.nanoTime();
        var data = movic$tumbling.computeIfAbsent(entity, ignored -> new double[] {0, now});
        double rotation = MinecraftClient.getInstance().isWindowFocused() ? (now - data[1]) / 3_000_000.0 * 0.5 : 0;
        data[1] = now;
        if (data[0] > 360) data[0] = 0;
        if (!entity.isOnGround()) {
            boolean water = entity.isTouchingWater() || entity.isSubmergedIn(FluidTags.WATER);
            data[0] += water ? rotation / 4 : rotation * 2;
        }
        movic$rotations.put(state, new float[] {entity.getYaw(), (float) data[0]});
    }

    @Inject(method = "render(Lnet/minecraft/client/render/entity/state/ItemEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V",
            at = @At("HEAD"), cancellable = true)
    private void movic$renderPhysics(ItemEntityRenderState state, MatrixStack matrices,
                                     OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo ci) {
        if (!ItemPhysicsFeature.isEnabled() || state.itemRenderState.isEmpty()) return;
        var rotation = movic$rotations.get(state);
        if (rotation == null) return;
        ci.cancel();
        matrices.push();
        try {
            matrices.translate(0, 0.125f, 0);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(rotation[0]));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(rotation[1] + 90));
            matrices.scale(1.2f, 1.2f, 1.2f);
            ItemEntityRenderer.render(matrices, queue, state.light, state, random);
        } finally {
            matrices.pop();
        }
    }
}
