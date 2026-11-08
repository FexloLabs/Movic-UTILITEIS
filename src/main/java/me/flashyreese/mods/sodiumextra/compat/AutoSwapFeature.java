package me.flashyreese.mods.sodiumextra.compat;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import org.lwjgl.glfw.GLFW;

public final class AutoSwapFeature {
    enum Kind {
        TALISMAN("Талисман"), SPHERE("Сфера"), TOTEM("Тотем бессмертия");
        final String label;
        Kind(String label) { this.label = label; }
        boolean matches(ItemStack stack) {
            if (stack.isEmpty()) return false;
            return matches(stack.isOf(Items.TOTEM_OF_UNDYING), stack.hasGlint(), stack.getName().getString());
        }
        boolean matches(boolean totem, boolean glint, String displayName) {
            if (this == SPHERE) {
                String name = displayName.toLowerCase(Locale.ROOT).replaceAll("§.", "");
                return !totem && (name.contains("сфер") || name.contains("sphere") || name.contains("orb"));
            }
            return totem && glint == (this == TALISMAN);
        }
    }
    static FeatureConfiguration.FeatureEntry entry;
    static Kind from = Kind.TALISMAN, to = Kind.TOTEM;
    static int swapKey = -1;
    private static boolean keyDown, swapped;
    private static ClientPlayerEntity owner;
    private static Object world;
    private static SwapScreen opened;
    private static ItemStack expected, offhand;
    private static int source;
    private static long swapAt, closeAt, messageUntil;
    private static String message = "";

    /** Keeps input blocked during the transaction without drawing inventory, blur or widgets. */
    private static final class SwapScreen extends Screen {
        SwapScreen() { super(Text.literal("AutoSwap")); }
        @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {}
        @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}
        @Override protected void applyBlur(DrawContext context) {}
        @Override public boolean shouldPause() { return false; }
    }

    static void register() {
        entry = new FeatureConfiguration.FeatureEntry(FeatureIds.AUTO_SWAP, FeatureConfiguration.Category.COMBAT, false, -1,
                () -> { if (!entry.isEnabled()) cancel(MinecraftClient.getInstance()); });
        FeatureConfiguration.ENTRIES.add(entry);
    }
    static boolean busy() { return opened != null; }
    static void tick(MinecraftClient client) {
        advance(client);
        boolean pressed = swapKey >= GLFW.GLFW_KEY_SPACE && swapKey <= GLFW.GLFW_KEY_LAST && client.getWindow() != null
                && GLFW.glfwGetKey(client.getWindow().getHandle(), swapKey) == GLFW.GLFW_PRESS;
        boolean trigger = pressed && !keyDown;
        keyDown = pressed;
        if (!trigger || busy() || entry == null || !entry.isEnabled() || PanicController.isActive()
                || client.player == null || client.world == null || client.interactionManager == null
                || !client.isWindowFocused() || client.currentScreen != null || client.player.isSpectator()
                || client.player.isCreative() || client.player.isUsingItem() || !client.player.isAlive()
                || client.player.currentScreenHandler != client.player.playerScreenHandler
                || !client.player.playerScreenHandler.getCursorStack().isEmpty()) return;
        Kind wanted = to.matches(client.player.getOffHandStack()) ? from : to;
        int found = -1;
        for (int slot = 0; slot < 36; slot++) if (wanted.matches(client.player.getInventory().getStack(slot))) { found = slot; break; }
        if (found < 0) { notifyText("Не найден: " + wanted.label); return; }
        owner = client.player; world = client.world; source = found;
        expected = owner.getInventory().getStack(source).copy(); offhand = owner.getOffHandStack().copy();
        swapped = false;
        opened = new SwapScreen();
        client.setScreen(opened);
        long now = System.nanoTime();
        swapAt = now + ThreadLocalRandom.current().nextLong(70, 131) * 1_000_000L;
        closeAt = now + 200_000_000L;
        freeze(client);
    }
    static void advance(MinecraftClient client) {
        if (!busy()) return;
        if (PanicController.isActive() || entry == null || !entry.isEnabled() || client.player != owner
                || client.world != world || !owner.isAlive() || client.currentScreen != opened
                || owner.currentScreenHandler != owner.playerScreenHandler || client.interactionManager == null
                || !owner.playerScreenHandler.getCursorStack().isEmpty()) { cancel(client); return; }
        freeze(client);
        long now = System.nanoTime();
        if (!swapped && now >= swapAt) {
            // A long frame must not turn a stale transaction into a late click.
            if (now - (closeAt - 200_000_000L) > 130_000_000L
                    || !ItemStack.areEqual(expected, owner.getInventory().getStack(source))
                    || !ItemStack.areEqual(offhand, owner.getOffHandStack())) {
                cancel(client); notifyText("Свап отменён — повтори"); return;
            }
            client.interactionManager.clickSlot(owner.playerScreenHandler.syncId, source < 9 ? source + 36 : source,
                    40, SlotActionType.SWAP, owner);
            swapped = true;
            if (ItemStack.areEqual(owner.getOffHandStack(), expected)) notifyText("Свап на " + expected.getName().getString());
        }
        if (now >= closeAt) cancel(client);
    }
    private static KeyBinding[] movement(MinecraftClient client) {
        var o = client.options;
        return new KeyBinding[]{o.forwardKey, o.backKey, o.leftKey, o.rightKey, o.jumpKey, o.sneakKey, o.sprintKey};
    }
    static void freeze(MinecraftClient client) {
        if (!busy() || client.player != owner) return;
        for (var key : movement(client)) key.setPressed(false);
        owner.setSprinting(false);
        var velocity = owner.getVelocity();
        owner.setVelocity(0, owner.isOnGround() ? Math.min(0, velocity.y) : velocity.y, 0);
    }
    static void cancel(MinecraftClient client) {
        boolean active = busy();
        if (active && client.player == owner && client.currentScreen == opened
                && owner.currentScreenHandler == owner.playerScreenHandler
                && owner.playerScreenHandler.getCursorStack().isEmpty()) owner.closeHandledScreen();
        opened = null; owner = null; world = null; expected = offhand = null;
        if (active && client.currentScreen == null && client.isWindowFocused())
            for (var key : movement(client)) key.setPressed(FriendsFeature.physicallyPressed(client, key));
    }
    private static void notifyText(String text) { message = text; messageUntil = System.nanoTime() + 1_500_000_000L; }
    public static void render(DrawContext context) {
        var client = MinecraftClient.getInstance();
        if (PanicController.isActive() || client.player == null || System.nanoTime() >= messageUntil) return;
        context.drawCenteredTextWithShadow(client.textRenderer, message, context.getScaledWindowWidth() / 2,
                context.getScaledWindowHeight() - 65, 0xFFFFFFFF);
    }
}
