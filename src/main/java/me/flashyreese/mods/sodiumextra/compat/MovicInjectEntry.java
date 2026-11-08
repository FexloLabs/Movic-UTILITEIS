package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import movic.agent.MovicIsolatedAgent;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/** All game-facing attach work runs on the Minecraft client thread. */
public final class MovicInjectEntry {
    private static boolean initialized;
    private static boolean injected;
    private static boolean begun;
    private static final java.util.Set<Identifier> loadedTextures = new java.util.HashSet<>();
    private static final Identifier HUD = Identifier.of("sodium", "compat_hud");

    private MovicInjectEntry() {}

    public static boolean isInjected() { return injected; }

    public static void start() throws Exception {
        onClient(() -> initialize(true));
    }

    static void initialize(boolean attach) {
        if (PanicController.isActive()) {
            throw new IllegalStateException("Movic has been stopped; use purge (menu 4) before loading it again, or restart Minecraft");
        }
        if (initialized) return;
        if (EncryptedStrings.isTampered()) throw new IllegalStateException("Movic integrity check failed");
        if (attach) {
            String version = FabricLoader.getInstance().getModContainer("minecraft").orElseThrow()
                    .getMetadata().getVersion().getFriendlyString();
            if (!"1.21.11".equals(version)) {
                throw new IllegalStateException("Movic attach requires Minecraft 1.21.11; found " + version);
            }
        }
        injected = attach;
        begun = true;
        RuntimeClassPreloader.preload();
        FeatureConfiguration.init();
        if (attach) {
            loadTextures();
            HudElement hud = (context, counter) -> {
                if (PanicController.isActive()) return;
                AutoSwapFeature.render(context);
                EnabledFeaturesHud.render(context);
                WatermarkHud.render(context);
                TargetHud.render(context);
                PlayerDirectionIndicator.render(context, counter);
                NameTagsFeature.render(context);
                WexEsp.render(context);
            };
            MovicIsolatedAgent.registerOnce(HudElement.class, hud, null, proxy -> HudElementRegistry.addLast(HUD, (HudElement) proxy));
        } else {
            FeatureConfiguration.scrubAllLogs();
            OptionalDynamicLightsBootstrap.initialize();
            LavaVisibilityFeature.registerRenderer();
        }
        ClientEventRegistrar.register();
        initialized = true;
        SafeModeFeature.start(MinecraftClient.getInstance());
    }

    public static void startLink() throws Exception { onClient(()->SafeModeFeature.start(MinecraftClient.getInstance())); }
    public static void stopLink() throws Exception { onClient(()->SafeModeFeature.stop(false)); }
    public static void linkInfo() throws Exception { onClient(()->SafeModeFeature.info(MinecraftClient.getInstance())); }

    public static void stop() throws Exception {
        onClient(() -> {
            if (!begun) return;
            PanicController.activate(MinecraftClient.getInstance());
            AutoSwapFeature.cancel(MinecraftClient.getInstance());
            PvpUtilityFeatures.stopAttached(MinecraftClient.getInstance());
            if (MinecraftClient.getInstance().world != null && MinecraftClient.getInstance().worldRenderer != null) {
                MinecraftClient.getInstance().worldRenderer.reload();
            }
        });
    }

    public static void dispose() throws Exception {
        if (!begun) return;
        stop();
        onClient(() -> {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client != null && client.currentScreen instanceof FeatureMenuScreen) {
                client.setScreen(null);
            }
            UtilityFeatures.stop(client);
            OverlayTextureRenderer.disposeAll();
            for (Identifier id : loadedTextures) MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
            loadedTextures.clear();
        });
        SafeModeFeature.awaitStopped();
        AncientDebrisScanner.awaitStopped();
        FeatureConfiguration.awaitStopped();
        FeatureProfileStorage.awaitStopped();
    }

    private static void onClient(Runnable action) throws Exception {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getWindow() == null) throw new IllegalStateException("Minecraft client is not ready");
        if (client.isOnThread()) {
            action.run();
            return;
        }
        FutureTask<Void> task = new FutureTask<>(action, null);
        client.execute(task);
        try {
            task.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof Exception exception) throw exception;
            if (failure.getCause() instanceof Error error) throw error;
            throw failure;
        }
    }

    private static void loadTextures() {
        String[] textures = {"bloom.png", "target.png", "visuals/sword.png", "visuals/sword_glow.png"};
        for (String namespace : new String[]{"movic"}) {
            for (String texture : textures) {
                String resource = "/assets/movic/textures/" + texture;
                try (InputStream input = MovicInjectEntry.class.getResourceAsStream(resource)) {
                    if (input == null) throw new IllegalStateException("Missing texture " + resource);
                    Identifier id = Identifier.of(namespace, "textures/" + texture);
                    loadedTextures.add(id);
                    NativeImage image = NativeImage.read(input);
                    MinecraftClient.getInstance().getTextureManager().registerTexture(id,
                            new NativeImageBackedTexture(id::toString, image));
                } catch (java.io.IOException failure) {
                    throw new IllegalStateException("Cannot load " + resource, failure);
                }
            }
        }
    }
}
