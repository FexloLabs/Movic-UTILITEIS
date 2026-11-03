package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.hit.EntityHitResult;
import org.lwjgl.glfw.GLFW;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class FriendsFeature {
    static final FriendBook BOOK = new FriendBook();
    private static Path file;
    private static boolean middleDown;
    private static boolean blockedAttack;

    private FriendsFeature() {}

    static void initialize() {
        file = FabricLoader.getInstance().getConfigDir().resolve("movic-friends.properties");
        if (Files.isRegularFile(file)) try (InputStream input = Files.newInputStream(file)) {
            Properties properties = new Properties(); properties.load(input); BOOK.read(properties);
        } catch (IOException problem) { System.err.println("[Movic] Cannot read friends: " + problem); }
    }

    public static boolean isFriend(Entity entity) {
        return entity instanceof PlayerEntity player && BOOK.contains(player.getName().getString(), player.getUuid());
    }

    static void add(String name) {
        UUID uuid = null;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.world != null) for (PlayerEntity player : client.world.getPlayers()) {
            if (player.getName().getString().equalsIgnoreCase(name)) uuid = player.getUuid();
        }
        BOOK.add(name, uuid); save(); CombatAutomationController.resetAssist();
    }

    static void remove(String name) { BOOK.remove(name); save(); }

    static void save() {
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Properties properties = new Properties(); BOOK.write(properties);
            Path temporary = Files.createTempFile(file.getParent(), "movic-friends-", ".tmp");
            try {
                try (OutputStream output = Files.newOutputStream(temporary)) { properties.store(output, "Movic friends"); }
                try { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException fallback) { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(temporary); }
        } catch (IOException problem) { System.err.println("[Movic] Cannot save friends: " + problem); }
    }

    static void readProfile(Properties properties) { if (properties.containsKey("friends.count")) { BOOK.read(properties); save(); } }

    static void tick(MinecraftClient client) {
        if (client.player == null || client.world == null || client.getWindow() == null) { release(client); return; }
        boolean pressed = GLFW.glfwGetMouseButton(client.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_MIDDLE) == GLFW.GLFW_PRESS;
        if (pressed && !middleDown && client.currentScreen == null && FeatureConfiguration.MIDDLE_CLICK_FRIEND.isEnabled()
                && client.crosshairTarget instanceof EntityHitResult hit && hit.getEntity() instanceof PlayerEntity player && player != client.player) {
            String name = player.getName().getString();
            boolean existed = isFriend(player);
            if (existed) { BOOK.removeIdentity(name, player.getUuid()); save(); }
            else { BOOK.add(name, player.getUuid()); save(); CombatAutomationController.resetAssist(); }
            client.player.sendMessage(Text.literal(name + (existed ? " удалён из друзей" : " добавлен в друзья")), true);
        }
        middleDown = pressed;
        boolean protect = client.currentScreen == null && client.crosshairTarget instanceof EntityHitResult hit && isFriend(hit.getEntity());
        if (protect) {
            client.options.attackKey.setPressed(false);
            while (client.options.attackKey.wasPressed()) { /* Discard clicks aimed at a friend. */ }
            blockedAttack = true;
        } else if (blockedAttack) restoreAttack(client);
    }

    static boolean physicallyPressed(MinecraftClient client, KeyBinding binding) {
        InputUtil.Key key = InputUtil.fromTranslationKey(binding.getBoundKeyTranslationKey());
        return key.getCategory() == InputUtil.Type.MOUSE
                ? GLFW.glfwGetMouseButton(client.getWindow().getHandle(), key.getCode()) == GLFW.GLFW_PRESS
                : key.getCategory() == InputUtil.Type.KEYSYM && InputUtil.isKeyPressed(client.getWindow(), key.getCode());
    }

    static void release(MinecraftClient client) {
        restoreAttack(client);
        middleDown = false;
    }

    private static void restoreAttack(MinecraftClient client) {
        if (blockedAttack && client != null && client.getWindow() != null) client.options.attackKey.setPressed(physicallyPressed(client, client.options.attackKey));
        blockedAttack = false;
    }
}
