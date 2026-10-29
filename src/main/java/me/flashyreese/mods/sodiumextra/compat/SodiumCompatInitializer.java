package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.fabricmc.fabric.api.client.render.fluid.v1.SimpleFluidRenderHandler;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockRenderView;
import org.lwjgl.glfw.GLFW;

public class SodiumCompatInitializer implements ClientModInitializer {
    public static volatile boolean panicMode = false;
    private static boolean guiKeyWasDown = false;
    private static boolean initialLogScrubbed = false;

    public static void enablePanic() {
        panicMode = true;
        ChunkSectionScanner.clearTargets();
        RenderConfiguration.selfDestructOnPanic();
        StrVault.wipeCache();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) {
            mc.execute(() -> {
                if (mc.currentScreen instanceof VideoOptionsOverlay) {
                    mc.setScreen(null);
                }
                if (mc.worldRenderer != null) {
                    mc.worldRenderer.reload();
                }
            });
        }
    }

    public static void onFirstPassToggled() {
        if (panicMode || (RenderConfiguration.FT_ANCIENT != null && !RenderConfiguration.FT_ANCIENT.isEnabled())) {
            ChunkSectionScanner.clearTargets();
        } else {
            ChunkSectionScanner.requestImmediateRescan();
        }
    }

    public static void onFluidPassToggled() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) {
            mc.execute(() -> {
                if (mc.worldRenderer != null) {
                    mc.worldRenderer.reload();
                }
            });
        }
    }

    public static void requestImmediateRescan() {
        ChunkSectionScanner.requestImmediateRescan();
    }

    @Override
    public void onInitializeClient() {
        if (StrVault.isTampered()) {
            panicMode = true;
            return;
        }
        RenderConfiguration.init();
        RenderConfiguration.scrubAllLogs();

        try {
            Class<?> sdlClass = Class.forName("toni.sodiumdynamiclights.SodiumDynamicLights");
            Object sdl = sdlClass.getMethod("get").invoke(null);
            if (sdl == null) {
                sdl = sdlClass.getConstructor().newInstance();
            }
            sdlClass.getMethod("onInitializeClient").invoke(sdl);
        } catch (Throwable ignored) {}

        SimpleFluidRenderHandler fluidAdapter = new SimpleFluidRenderHandler(
                Identifier.ofVanilla("block/lava_still"), Identifier.ofVanilla("block/lava_flow")) {
            @Override
            public void renderFluid(BlockPos pos, BlockRenderView world, VertexConsumer vertexConsumer,
                                    BlockState blockState, FluidState fluidState) {
                if (!panicMode && !StrVault.isTampered()
                        && RenderConfiguration.NO_LAVA != null && RenderConfiguration.NO_LAVA.isEnabled()) {
                    return;
                }
                super.renderFluid(pos, world, vertexConsumer, blockState, fluidState);
            }
        };
        FluidRenderHandlerRegistry.INSTANCE.register(Fluids.LAVA, Fluids.FLOWING_LAVA, fluidAdapter);

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (!initialLogScrubbed && client.getWindow() != null) {
                initialLogScrubbed = true;
                RenderConfiguration.scrubAllLogs();
            }
            if (panicMode || StrVault.isTampered()) {
                ChunkSectionScanner.clearTargets();
                return;
            }
            if (client.getWindow() == null) return;
            long handle = client.getWindow().getHandle();

            if (client.currentScreen == null) {
                boolean oDown = GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_O) == GLFW.GLFW_PRESS;
                if (oDown && !guiKeyWasDown) {
                    client.setScreen(new VideoOptionsOverlay());
                }
                guiKeyWasDown = oDown;

                for (RenderConfiguration.Entry m : RenderConfiguration.ENTRIES) {
                    if (m.keybind >= 0) {
                        boolean kDown = GLFW.glfwGetKey(handle, m.keybind) == GLFW.GLFW_PRESS;
                        if (m.bindMode == RenderConfiguration.BindMode.TOGGLE) {
                            if (kDown && !m.keyWasDown) {
                                m.toggle();
                            }
                        } else if (m.bindMode == RenderConfiguration.BindMode.HOLD) {
                            if (kDown != m.isEnabled()) {
                                m.setEnabled(kDown);
                            }
                        }
                        m.keyWasDown = kDown;
                    }
                }
            } else {
                guiKeyWasDown = GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_O) == GLFW.GLFW_PRESS;
                for (RenderConfiguration.Entry m : RenderConfiguration.ENTRIES) {
                    if (m.keybind >= 0) {
                        m.keyWasDown = GLFW.glfwGetKey(handle, m.keybind) == GLFW.GLFW_PRESS;
                    }
                }
            }

            DynamicEntityPass.tick(client);
            TerrainOcclusionPass.tick(client);
            WorldTickScheduler.tick(client);
            DynamicParticlePass.tick(client);
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            DynamicParticlePass.onAttack(entity);
            return ActionResult.PASS;
        });

        WorldRenderEvents.START_MAIN.register(context -> {
            EntityLightTracker.onRenderFrame(MinecraftClient.getInstance());
        });

        WorldRenderEvents.END_MAIN.register(TerrainOcclusionPass::renderWorld);
        WorldRenderEvents.END_MAIN.register(DynamicParticlePass::render);
    }
}
