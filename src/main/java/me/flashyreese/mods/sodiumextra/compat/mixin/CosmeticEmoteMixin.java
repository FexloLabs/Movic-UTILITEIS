package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.CosmeticsFeature;
import me.flashyreese.mods.sodiumextra.compat.FeatureConfiguration;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityModel.class)
public abstract class CosmeticEmoteMixin {
    @Inject(method = "setAngles(Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;)V", at = @At("TAIL"))
    private void movic$animateEmote(PlayerEntityRenderState state, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || state.id != client.player.getId() ||
                FeatureConfiguration.COSMETICS_EMOTES == null ||
                !FeatureConfiguration.COSMETICS_EMOTES.isEnabled()) return;
        String emote = CosmeticsFeature.activeEmote();
        if (emote == null) return;
        PlayerEntityModel model = (PlayerEntityModel) (Object) this;
        float t = CosmeticsFeature.emoteTime();
        float beat = (float) Math.sin(t * 8f);
        switch (emote) {
            case "Clap" -> {
                model.leftArm.yaw = -0.8f + beat * 0.25f;
                model.rightArm.yaw = 0.8f - beat * 0.25f;
                model.leftArm.pitch = model.rightArm.pitch = -1.2f;
            }
            case "Dab" -> {
                model.leftArm.pitch = -1.4f;
                model.leftArm.roll = -0.9f;
                model.rightArm.pitch = -0.8f;
                model.rightArm.roll = 1.5f;
                model.head.roll = 0.5f;
            }
            case "Facepalm" -> {
                model.rightArm.pitch = -1.9f;
                model.rightArm.yaw = -0.4f;
                model.head.pitch = 0.25f;
            }
            case "Die" -> {
                model.body.pitch = 1.2f;
                model.head.pitch = 0.5f;
                model.leftArm.pitch = model.rightArm.pitch = 1f;
            }
            case "Twerk" -> {
                model.body.pitch = 0.7f;
                model.body.roll = beat * 0.25f;
                model.leftLeg.pitch = -0.3f + beat * 0.15f;
                model.rightLeg.pitch = -0.3f - beat * 0.15f;
            }
            case "Kazotsky Kick" -> {
                model.body.pitch = -0.25f;
                model.leftLeg.pitch = beat > 0 ? -1.1f : 0.1f;
                model.rightLeg.pitch = beat < 0 ? -1.1f : 0.1f;
            }
            case "Backflip" -> {
                model.body.pitch = t * 5f;
                model.leftArm.pitch = model.rightArm.pitch = -1.4f;
            }
            default -> {
                model.body.roll = beat * 0.15f;
                model.leftArm.pitch = beat * 0.9f;
                model.rightArm.pitch = -beat * 0.9f;
                model.leftLeg.pitch = -beat * 0.65f;
                model.rightLeg.pitch = beat * 0.65f;
            }
        }
    }
}
