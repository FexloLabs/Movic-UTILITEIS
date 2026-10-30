package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.fabricmc.fabric.api.client.render.fluid.v1.SimpleFluidRenderHandler;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockRenderView;

/** Owns lava rendering and the renderer refresh needed after this feature changes. */
final class LavaVisibilityFeature {
    private LavaVisibilityFeature() {}

    static void registerRenderer() {
        FluidRenderHandlerRegistry.INSTANCE.register(Fluids.LAVA, Fluids.FLOWING_LAVA,
                new SimpleFluidRenderHandler(Identifier.ofVanilla("block/lava_still"), Identifier.ofVanilla("block/lava_flow")) {
                    @Override
                    public void renderFluid(BlockPos pos, BlockRenderView world, VertexConsumer vertices,
                                            BlockState blockState, FluidState fluidState) {
                        if (!EncryptedStrings.isTampered() && FeatureConfiguration.HIDE_LAVA != null
                                && FeatureConfiguration.HIDE_LAVA.isEnabled()) {
                            return;
                        }
                        super.renderFluid(pos, world, vertices, blockState, fluidState);
                    }
                });
    }

    static void onToggled() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null) {
            client.execute(() -> {
                if (client.worldRenderer != null) {
                    client.worldRenderer.reload();
                }
            });
        }
    }
}
