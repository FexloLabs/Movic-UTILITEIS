package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.ActionResult;

/** Registers Fabric callbacks and delegates each callback to its owning component. */
final class ClientEventRegistrar {
    private ClientEventRegistrar() {}

    static void register() {
        ClientFeatureTickHandler tickPipeline = new ClientFeatureTickHandler();
        ClientTickEvents.START_CLIENT_TICK.register(tickPipeline::tick);
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (PanicController.isActive()) return ActionResult.PASS;
            TargetEspFeature.onAttack(entity);
            return ActionResult.PASS;
        });
        WorldRenderEvents.START_MAIN.register(context -> {
            if (!PanicController.isActive()) CombatAutomationController.onRenderFrame(MinecraftClient.getInstance());
        });
        WorldRenderEvents.END_MAIN.register(context -> {
            if (!PanicController.isActive()) VisualFeatureSettings.renderWorld(context);
        });
        WorldRenderEvents.END_MAIN.register(context -> {
            if (!PanicController.isActive()) TargetEspFeature.render(context);
        });
    }
}
