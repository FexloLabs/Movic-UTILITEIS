package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.Event;
import movic.agent.MovicIsolatedAgent;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.util.ActionResult;

/** Registers Fabric callbacks and delegates each callback to its owning component. */
final class ClientEventRegistrar {
    private ClientEventRegistrar() {}

    static void register() {
        ClientFeatureTickHandler tickPipeline = new ClientFeatureTickHandler();
        SafeModeFeature.register();
        listen(WorldRenderEvents.END_EXTRACTION, WorldRenderEvents.EndExtraction.class, context -> {
            NameTagsFeature.extract(context);
            WexEsp.extract(context);
        }, null);
        listen(WorldRenderEvents.BEFORE_ENTITIES, WorldRenderEvents.BeforeEntities.class, context -> {
            MinecraftClient client = MinecraftClient.getInstance();
            ClientPlayerEntity player = client.player;
            if (player == null) return;
            float delta = client.getRenderTickCounter().getTickProgress(false);
            PlayerPose pose = playerPose(player, delta);
            if (pose == null) return;

            for (var state : context.worldState().entityRenderStates) {
                if (state instanceof PlayerEntityRenderState playerState && playerState.id == player.getId()) {
                    playerState.bodyYaw = pose.yaw();
                    playerState.relativeHeadYaw = 0.0f;
                    playerState.pitch = pose.pitch();
                }
            }
        }, null);
        listen(WorldRenderEvents.BEFORE_ENTITIES, WorldRenderEvents.BeforeEntities.class, InvisibleSeeAttached::render, null);
        listen(WorldRenderEvents.AFTER_ENTITIES, WorldRenderEvents.AfterEntities.class, context -> InvisibleSeeAttached.restore(), null);
        listen(ClientTickEvents.START_CLIENT_TICK, ClientTickEvents.StartTick.class, tickPipeline::tick, null);
        listen(ClientTickEvents.END_CLIENT_TICK, ClientTickEvents.EndTick.class, NoDelayFeature::endTick, null);
        listen(ClientTickEvents.END_CLIENT_TICK, ClientTickEvents.EndTick.class, TestAura.INSTANCE::tick, null);
        listen(ClientTickEvents.START_CLIENT_TICK, ClientTickEvents.StartTick.class, SpinBotFeature::tick, null);
        listen(ClientTickEvents.START_CLIENT_TICK, ClientTickEvents.StartTick.class, TestAura2.INSTANCE::onStartTick, null);
        listen(ClientTickEvents.END_CLIENT_TICK, ClientTickEvents.EndTick.class, TestAura2.INSTANCE::onEndTick, null);
        listen(ClientTickEvents.START_CLIENT_TICK, ClientTickEvents.StartTick.class, TestSilentAura.INSTANCE::onStartTick, null);
        listen(ClientTickEvents.START_WORLD_TICK, ClientTickEvents.StartWorldTick.class, world -> {
            MinecraftClient client = MinecraftClient.getInstance();
            AutoSwapFeature.freeze(client);
            TestAura2.INSTANCE.finishMouseClick(client);
            TestSilentAura.INSTANCE.finishMouseClick(client);
            TestSilentAura.INSTANCE.onStartWorldTick(world);
        }, null);
        listen(ClientTickEvents.END_WORLD_TICK, ClientTickEvents.EndWorldTick.class, TestSilentAura.INSTANCE::onEndWorldTick, null);
        listen(ClientTickEvents.END_CLIENT_TICK, ClientTickEvents.EndTick.class, client -> {
            TestSilentAura.INSTANCE.onEndTick(client);
            ClientPlayerEntity player = client.player;
            if (player == null) return;
            PlayerPose previous = playerPose(player, 0.0f);
            PlayerPose current = playerPose(player, 1.0f);
            if (previous == null || current == null) return;

            // Keep vanilla extraction and feature layers on the same body and head yaw.
            player.lastBodyYaw = player.lastHeadYaw = previous.yaw();
            player.bodyYaw = player.headYaw = current.yaw();
        }, null);
        if (MovicInjectEntry.isInjected()) {
            listen(ClientTickEvents.START_CLIENT_TICK, ClientTickEvents.StartTick.class, PvpUtilityFeatures::tickAttached, null);
            listen(ClientTickEvents.END_CLIENT_TICK, ClientTickEvents.EndTick.class, PvpUtilityFeatures::releaseAttachedSprint, null);
        }
        listen(AttackEntityCallback.EVENT, AttackEntityCallback.class, (player, world, hand, entity, hitResult) -> {
            if (PanicController.isActive()) return ActionResult.PASS;
            if (player == MinecraftClient.getInstance().player && FriendsFeature.isFriend(entity)
                    && !TestAura.INSTANCE.allowsFriendAttack(entity)
                    && !TestAura2.INSTANCE.allowsFriendAttack(entity)
                    && !TestSilentAura.INSTANCE.allowsFriendAttack(entity)) return ActionResult.FAIL;
            if (player == MinecraftClient.getInstance().player) AutoToolFeature.markUsed(MinecraftClient.getInstance());
            if (player == MinecraftClient.getInstance().player) {
                TestAura2.INSTANCE.observeMouseAttack(entity);
                TestSilentAura.INSTANCE.observeMouseAttack(entity);
            }
            TargetEspFeature.onAttack(entity);
            return ActionResult.PASS;
        }, ActionResult.PASS);
        listen(WorldRenderEvents.START_MAIN, WorldRenderEvents.StartMain.class, context -> {
            var client = MinecraftClient.getInstance();
            AutoSwapFeature.advance(client);
            if (MovicInjectEntry.isInjected() && client.isOnThread()) {
                PvpUtilityFeatures.updateInventoryActions(client);
            }
            if (!PanicController.isActive()) CombatAutomationController.onRenderFrame(client);
        }, null);
        listen(WorldRenderEvents.END_MAIN, WorldRenderEvents.EndMain.class, context -> {
            if (!PanicController.isActive()) VisualFeatureSettings.renderWorld(context);
        }, null);
        listen(WorldRenderEvents.END_MAIN, WorldRenderEvents.EndMain.class, context -> {
            if (PanicController.isActive()) return;
            TargetEspFeature.render(context);
            ChinaHatFeature.render(context);
            WexMotionEffects.render(context);
        }, null);
    }

    private static PlayerPose playerPose(ClientPlayerEntity player, float delta) {
        if (SpinBotFeature.controlsPlayerPose()) {
            return new PlayerPose(SpinBotFeature.renderYaw(player, delta), player.getLerpedPitch(delta));
        }
        PlayerPose silent = TestSilentAura.INSTANCE.renderPose(player, delta);
        return silent != null ? silent : TestAura2.INSTANCE.renderPose(player, delta);
    }

    record PlayerPose(float yaw, float pitch) {}

    static <T> void listen(Event<T> event, Class<T> type, T listener, Object fallback) {
        if (MovicInjectEntry.isInjected()) MovicIsolatedAgent.register(event, type, listener, fallback);
        else event.register(listener);
    }
}
