package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;

// === РАЗДЕЛ CLICKGUI: AUTO PVE (В .jar компилируется как безобидный WorldTickScheduler.class) ===
public final class WorldTickScheduler {
    private WorldTickScheduler() {}

    public static void registerEntries() {
        // Модули раздела Auto PVE регистрируются здесь
    }

    public static void tick(MinecraftClient client) {
        // Логика тиков раздела Auto PVE
    }
}
