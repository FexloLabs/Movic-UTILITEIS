package me.flashyreese.mods.sodiumextra.compat;

/** Isolates the optional Sodium Dynamic Lights integration from mod startup. */
final class OptionalDynamicLightsBootstrap {
    private static final String DYNAMIC_LIGHTS_CLASS = "toni.sodiumdynamiclights.SodiumDynamicLights";

    private OptionalDynamicLightsBootstrap() {}

    static void initialize() {
        try {
            Class<?> dynamicLightsClass = Class.forName(DYNAMIC_LIGHTS_CLASS);
            Object instance = dynamicLightsClass.getMethod("get").invoke(null);
            if (instance == null) {
                instance = dynamicLightsClass.getConstructor().newInstance();
            }
            dynamicLightsClass.getMethod("onInitializeClient").invoke(instance);
        } catch (Throwable ignored) {
            // The integration is optional.
        }
    }
}
