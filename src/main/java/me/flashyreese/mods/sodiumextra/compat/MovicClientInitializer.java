package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.api.ClientModInitializer;
public class MovicClientInitializer implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MovicInjectEntry.initialize(false);
    }
}
