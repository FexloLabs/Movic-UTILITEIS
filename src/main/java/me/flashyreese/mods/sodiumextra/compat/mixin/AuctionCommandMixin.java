package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.AuctionHelperFeature;
import me.flashyreese.mods.sodiumextra.compat.FeatureConfiguration;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class AuctionCommandMixin {
    @ModifyVariable(method = "sendChatCommand", at = @At("HEAD"), argsOnly = true)
    private String movic$expandAuctionMultiplication(String command) {
        return FeatureConfiguration.AUCTION_HELPER != null && FeatureConfiguration.AUCTION_HELPER.isEnabled()
                && AuctionHelperFeature.calculatorEnabled() ? AuctionHelperFeature.expandMultiplication(command) : command;
    }
}
