package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.Event;
import movic.agent.MovicIsolatedAgent;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.ActionResult;

/** Registers Fabric callbacks and delegates each callback to its owning component. */
final class ClientEventRegistrar {
    private ClientEventRegistrar() {}

    static void register() {
        ClientFeatureTickHandler tickPipeline = new ClientFeatureTickHandler();
        SafeModeFeature.register();
        listen(WorldRenderEvents.END_EXTRACTION, WorldRenderEvents.EndExtraction.class, context -> {
            PlayerEspFeature.extract(context);
            NameTagsFeature.extract(context);
        }, null);
        listen(WorldRenderEvents.BEFORE_ENTITIES, WorldRenderEvents.BeforeEntities.class, PlayerEspFeature::beforeEntities, null);
        listen(ClientTickEvents.START_CLIENT_TICK, ClientTickEvents.StartTick.class, tickPipeline::tick, null);
        listen(ClientTickEvents.END_CLIENT_TICK, ClientTickEvents.EndTick.class, NoDelayFeature::endTick, null);
        listen(AttackEntityCallback.EVENT, AttackEntityCallback.class, (player, world, hand, entity, hitResult) -> {
            if (PanicController.isActive()) return ActionResult.PASS;
            if (player == MinecraftClient.getInstance().player && FriendsFeature.isFriend(entity)) return ActionResult.FAIL;
            if (player == MinecraftClient.getInstance().player) AutoToolFeature.markUsed(MinecraftClient.getInstance());
            TargetEspFeature.onAttack(entity);
            return ActionResult.PASS;
        }, ActionResult.PASS);
        listen(WorldRenderEvents.START_MAIN, WorldRenderEvents.StartMain.class, context -> {
            if (!PanicController.isActive()) CombatAutomationController.onRenderFrame(MinecraftClient.getInstance());
        }, null);
        listen(WorldRenderEvents.END_MAIN, WorldRenderEvents.EndMain.class, context -> {
            if (!PanicController.isActive()) VisualFeatureSettings.renderWorld(context);
        }, null);
        listen(WorldRenderEvents.END_MAIN, WorldRenderEvents.EndMain.class, context -> {
            if (!PanicController.isActive()) TargetEspFeature.render(context);
        }, null);
    }

    static <T> void listen(Event<T> event, Class<T> type, T listener, Object fallback) {
        if (MovicInjectEntry.isInjected()) MovicIsolatedAgent.register(event, type, listener, fallback);
        else event.register(listener);
    }
}
