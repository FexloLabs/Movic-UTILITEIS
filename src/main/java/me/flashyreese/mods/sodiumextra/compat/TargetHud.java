package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.hit.EntityHitResult;
import org.joml.Matrix3x2fStack;
import org.lwjgl.glfw.GLFW;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Compact target card based on the layout of the supplied TargetHudWidget. */
public final class TargetHud {
    private static final int WIDTH = 232;
    private static final int HEIGHT = 76;
    private static final int COMPACT_HEIGHT = 56;
    private static final long ATTACK_HOLD_NANOS = 5_000_000_000L;

    private static OverlayTextureRenderer canvas;
    private static LivingEntity lastAttacked;
    private static long lastAttackNanos;
    private static LivingEntity shownTarget;
    private static float fade;
    private static float animatedHealth;
    private static float animatedAbsorption;
    private static long lastFrameNanos;
    private static long lastUploadNanos;
    private static CardState lastCardState;
    private record CardState(int id, String name, int height, boolean highlight, int opacity,
                             int healthBar, int absorptionBar, float health, float maxHealth, float absorption) {}
    private static boolean dragging;
    private static boolean resizing;
    private static boolean wasMouseDown;
    private static float dragOffsetX;
    private static float dragOffsetY;
    private static float resizeMouseX;
    private static float resizeScale;

    private TargetHud() {}

    public static void onAttack(Entity entity) {
        if (entity instanceof LivingEntity living && !(living instanceof ArmorStandEntity)
                && living.isAlive() && living.getHealth() > 0f) {
            lastAttacked = living;
            lastAttackNanos = System.nanoTime();
        }
    }

    public static float drawSettings(Graphics2D g, int mx, int my, float rx, float rw, float startY) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(205, 214, 230));
        g.drawString("Показывать при наведении", rx, startY);
        float toggleX = rx + rw - 32f;
        OverlayTextureRenderer.drawGlassToggle(g, toggleX, startY - 12f, 32f, 17f,
                FeatureConfiguration.targetHudOnLook ? 1f : 0f);
        g.setFont(OverlayTextureRenderer.FONT_SMALL);
        g.setColor(new Color(135, 151, 170));
        g.drawString("В чате: перемещение и размер за угол", rx, startY + 23f);
        return startY + 48f;
    }

    public static float getSettingsHeight(float startY) {
        return startY + 48f;
    }

    public static boolean mouseClicked(double mx, double my, float rx, float rw, float startY) {
        if (mx >= rx && mx <= rx + rw && my >= startY - 13f && my <= startY + 10f) {
            FeatureConfiguration.targetHudOnLook = !FeatureConfiguration.targetHudOnLook;
            FeatureConfiguration.save();
            return true;
        }
        return false;
    }

    public static void render(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || client.options.hudHidden
                || FeatureConfiguration.TARGET_HUD == null || !FeatureConfiguration.TARGET_HUD.isEnabled()) {
            dragging = false;
            resizing = false;
            wasMouseDown = false;
            shownTarget = null;
            fade = 0f;
            return;
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f
                : Math.max(0f, Math.min(0.05f, (now - lastFrameNanos) / 1_000_000_000f));
        lastFrameNanos = now;
        LivingEntity target = chooseTarget(client, now);
        if (target != null && target != shownTarget) {
            shownTarget = target;
            animatedHealth = healthFraction(target);
            animatedAbsorption = absorptionFraction(target);
        }
        fade = OverlayTextureRenderer.approach(fade, target == null ? 0f : 1f, dt * 9f);
        if (target == null && fade < 0.01f) {
            shownTarget = null;
            return;
        }
        if (shownTarget == null) return;
        animatedHealth = OverlayTextureRenderer.approach(animatedHealth, healthFraction(shownTarget), dt * 11f);
        animatedAbsorption = OverlayTextureRenderer.approach(animatedAbsorption, absorptionFraction(shownTarget), dt * 10f);

        List<ItemStack> equipment = equipment(shownTarget);
        int cardHeight = equipment.isEmpty() ? COMPACT_HEIGHT : HEIGHT;
        int screenW = context.getScaledWindowWidth();
        int screenH = context.getScaledWindowHeight();
        float scale = FeatureConfiguration.clampHudScale(FeatureConfiguration.targetHudScale);
        if (FeatureConfiguration.targetHudPosX < 0f) {
            FeatureConfiguration.targetHudPosX = (screenW - WIDTH * scale) / 2f;
            FeatureConfiguration.targetHudPosY = screenH / 2f + 50f;
        }
        float x = clamp(FeatureConfiguration.targetHudPosX, 2f, Math.max(2f, screenW - WIDTH * scale - 2f));
        float y = clamp(FeatureConfiguration.targetHudPosY, 2f, Math.max(2f, screenH - cardHeight * scale - 2f));

        boolean inChat = client.currentScreen instanceof ChatScreen;
        boolean hovered = false;
        if (inChat) {
            double mx = client.mouse.getX() * (double) screenW / client.getWindow().getWidth();
            double my = client.mouse.getY() * (double) screenH / client.getWindow().getHeight();
            boolean down = GLFW.glfwGetMouseButton(client.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT)
                    == GLFW.GLFW_PRESS;
            hovered = mx >= x && mx <= x + WIDTH * scale && my >= y && my <= y + cardHeight * scale;
            boolean handle = hovered && mx >= x + (WIDTH - 17f) * scale
                    && my >= y + (cardHeight - 17f) * scale;
            if (down && !wasMouseDown && hovered) {
                if (handle) {
                    resizing = true;
                    resizeMouseX = (float) mx;
                    resizeScale = scale;
                } else {
                    dragging = true;
                    dragOffsetX = (float) mx - x;
                    dragOffsetY = (float) my - y;
                }
            }
            if (down && resizing) {
                scale = FeatureConfiguration.clampHudScale(resizeScale + ((float) mx - resizeMouseX) / WIDTH);
                FeatureConfiguration.targetHudScale = scale;
                x = clamp(x, 2f, Math.max(2f, screenW - WIDTH * scale - 2f));
                y = clamp(y, 2f, Math.max(2f, screenH - cardHeight * scale - 2f));
                FeatureConfiguration.targetHudPosX = x;
                FeatureConfiguration.targetHudPosY = y;
            } else if (down && dragging) {
                x = clamp((float) mx - dragOffsetX, 2f, Math.max(2f, screenW - WIDTH * scale - 2f));
                y = clamp((float) my - dragOffsetY, 2f, Math.max(2f, screenH - cardHeight * scale - 2f));
                FeatureConfiguration.targetHudPosX = x;
                FeatureConfiguration.targetHudPosY = y;
            } else if (!down) {
                dragging = false;
                resizing = false;
            }
            wasMouseDown = down;
        } else {
            dragging = false;
            resizing = false;
            wasMouseDown = false;
        }

        if (canvas == null) {
            canvas = new OverlayTextureRenderer("target_hud", WIDTH, HEIGHT);
            lastCardState = null;
        }
        if (now - lastUploadNanos >= 50_000_000L) {
            lastUploadNanos = now;
            var state = new CardState(shownTarget.getId(), shownTarget.getName().getString(), cardHeight,
                    hovered || dragging || resizing, Math.round(fade * 255),
                    Math.round(animatedHealth * 1000), Math.round(animatedAbsorption * 1000),
                    shownTarget.getHealth(), shownTarget.getMaxHealth(), shownTarget.getAbsorptionAmount());
            if (!state.equals(lastCardState)) {
                Graphics2D g = canvas.begin();
                drawCard(g, shownTarget, cardHeight, state.highlight(), fade,
                        animatedHealth, animatedAbsorption, equipment.isEmpty());
                canvas.upload();
                lastCardState = state;
            }
        }
        context.drawTexturedQuad(canvas.getTextureId(), Math.round(x), Math.round(y),
                Math.round(x + WIDTH * scale), Math.round(y + cardHeight * scale),
                0f, 1f, 0f, cardHeight / (float) HEIGHT);

        Matrix3x2fStack matrices = context.getMatrices();
        matrices.pushMatrix();
        matrices.translate(x, y);
        matrices.scale(scale, scale);
        if (shownTarget instanceof AbstractClientPlayerEntity playerTarget) {
            PlayerSkinDrawer.draw(context, playerTarget.getSkin(), 10, 10, 36);
        }
        if (!equipment.isEmpty()) {
            for (int i = 0; i < Math.min(8, equipment.size()); i++) {
                context.drawItem(equipment.get(i), 58 + i * 19, 53);
            }
        }
        matrices.popMatrix();
    }

    private static LivingEntity chooseTarget(MinecraftClient client, long now) {
        if (lastAttacked != null && now - lastAttackNanos < ATTACK_HOLD_NANOS
                && valid(client, lastAttacked)) return lastAttacked;
        if (FeatureConfiguration.targetHudOnLook && client.crosshairTarget instanceof EntityHitResult hit
                && hit.getEntity() instanceof LivingEntity living && valid(client, living)) return living;
        return client.currentScreen instanceof ChatScreen ? client.player : null;
    }

    private static boolean valid(MinecraftClient client, LivingEntity target) {
        return target != client.player && target.getEntityWorld() == client.world && target.isAlive()
                && !target.isRemoved() && !(target instanceof ArmorStandEntity);
    }

    private static float healthFraction(LivingEntity target) {
        return clamp(target.getHealth() / Math.max(1f, target.getMaxHealth()), 0f, 1f);
    }

    private static float absorptionFraction(LivingEntity target) {
        return clamp(target.getAbsorptionAmount() / Math.max(20f, target.getMaxAbsorption()), 0f, 1f);
    }

    private static List<ItemStack> equipment(LivingEntity target) {
        List<ItemStack> items = new ArrayList<>(6);
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            ItemStack stack = target.getEquippedStack(slot);
            if (!stack.isEmpty()) items.add(stack);
        }
        return items;
    }

    private static void drawCard(Graphics2D g, LivingEntity target, int height, boolean highlight,
                                 float opacity, float health, float absorption, boolean compact) {
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, clamp(opacity, 0f, 1f)));
        OverlayTextureRenderer.drawGlass(g, 1f, 1f, WIDTH - 2f, height - 2f, 22f, highlight ? 1f : .6f, 0);
        g.setColor(highlight ? new Color(113, 187, 230, 210) : new Color(83, 101, 118, 155));
        g.setStroke(new BasicStroke(highlight ? 1.1f : 0.7f));
        if (highlight) OverlayTextureRenderer.drawGlassRim(g, 1f, 1f, WIDTH - 2f, height - 2f, 22f, 1f);

        g.setColor(new Color(30, 30, 30));
        g.fill(new RoundRectangle2D.Float(9f, 9f, 38f, 38f, 8f, 8f));
        if (!(target instanceof AbstractClientPlayerEntity)) {
            String initial = target.getName().getString();
            initial = initial.isEmpty() ? "?" : initial.substring(0, 1).toUpperCase(Locale.ROOT);
            g.setFont(OverlayTextureRenderer.FONT_TITLE.deriveFont(22f));
            g.setColor(new Color(213, 234, 246));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(initial, 28f - fm.stringWidth(initial) / 2f, 36f);
        }

        String name = target.getName().getString();
        g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
        FontMetrics metrics = g.getFontMetrics();
        while (name.length() > 1 && metrics.stringWidth(name) > WIDTH - 70) {
            name = name.substring(0, name.length() - 1);
        }
        g.setColor(new Color(247, 251, 255));
        g.drawString(name, 57f, 21f);

        String healthText = String.format(Locale.ROOT, "%.1f / %.1f HP", target.getHealth(), target.getMaxHealth());
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(162, 195, 217));
        g.drawString(healthText, 57f, 36f);
        if (target.getAbsorptionAmount() > 0f) {
            String absorptionText = "+" + String.format(Locale.ROOT, "%.0f", target.getAbsorptionAmount());
            g.setColor(new Color(238, 192, 95));
            g.drawString(absorptionText, WIDTH - 10f - g.getFontMetrics().stringWidth(absorptionText), 36f);
        }

        float barX = 57f;
        float barY = 43f;
        float barW = WIDTH - 68f;
        g.setColor(new Color(6, 6, 6, 220));
        g.fill(new RoundRectangle2D.Float(barX, barY, barW, 5f, 5f, 5f));
        g.setColor(new Color(215, 215, 215));
        g.fill(new RoundRectangle2D.Float(barX, barY, Math.max(1f, barW * health), 5f, 5f, 5f));
        if (absorption > 0.01f) {
            g.setColor(new Color(239, 190, 75));
            g.fill(new RoundRectangle2D.Float(barX, barY, barW * absorption, 2f, 2f, 2f));
        }
        if (!compact) {
            g.setColor(new Color(87, 104, 121, 80));
            g.drawLine(57, 53, WIDTH - 10, 53);
        }
        if (highlight) {
            g.setColor(new Color(162, 194, 213));
            g.drawLine(WIDTH - 13, height - 5, WIDTH - 5, height - 13);
            g.drawLine(WIDTH - 9, height - 5, WIDTH - 5, height - 9);
        }
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
