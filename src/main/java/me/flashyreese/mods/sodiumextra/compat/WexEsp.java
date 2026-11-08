package me.flashyreese.mods.sodiumextra.compat;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Vector2f;

public final class WexEsp {
    static final WexOptions OPTIONS = new WexOptions("wex.esp");
    private static final String[] GROUPS = {"Players", "Mobs", "Animals", "Villagers", "Friends", "Self"};
    private static final String[] INFO = {"Name", "Armor", "MainHand", "OffHand", "Potions", "Shadow"};
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static final WexOptions.Option[] BOX = new WexOptions.Option[GROUPS.length];
    private static final WexOptions.Option[] HEALTH = new WexOptions.Option[GROUPS.length];
    private static final WexOptions.Option[] BOX_COLOR = new WexOptions.Option[GROUPS.length];
    private static final WexOptions.Option[][] DETAILS = new WexOptions.Option[2][INFO.length];
    private static final WexOptions.Option PREDICT = OPTIONS.flag("Predict", false);
    private static final WexOptions.Option PEARL = OPTIONS.flag("Pearl", true);
    private static final WexOptions.Option ARROW = OPTIONS.flag("Arrow", false);
    private static final WexOptions.Option HOOK = OPTIONS.flag("Hook", false);
    private static final WexOptions.Option PREDICT_COLOR = OPTIONS.choice("Predict Color", "Purple", "White", "Rainbow");

    static {
        for (int i = 0; i < GROUPS.length; i++) {
            BOX[i] = OPTIONS.flag(GROUPS[i] + " Box", i == 0);
            HEALTH[i] = OPTIONS.flag(GROUPS[i] + " HP", i == 0);
            BOX_COLOR[i] = OPTIONS.choice(GROUPS[i] + " Color", "Purple", "White", "Rainbow");
        }
        for (int i = 0; i < INFO.length; i++) {
            DETAILS[0][i] = OPTIONS.flag("Players " + INFO[i], false);
            DETAILS[1][i] = OPTIONS.flag("Friends " + INFO[i], false);
        }
    }

    static FeatureConfiguration.FeatureEntry entry;
    private static List<Badge> badges = List.of();
    private static List<Segment> prediction = List.of();

    private record Badge(int x0, int y0, int x1, int y1, int group, float health, Text name,
                         List<ItemStack> items, List<Text> effects, boolean shadow) {}
    private record Segment(Vector2f from, Vector2f to) {}

    private WexEsp() {}

    static void register() {
        entry = new FeatureConfiguration.FeatureEntry(
                FeatureIds.WEX_ESP, FeatureConfiguration.Category.VISUALS, false, -1, null);
        FeatureConfiguration.ENTRIES.add(entry);
    }

    static void extract(WorldExtractionContext context) {
        var client = MinecraftClient.getInstance();
        if (!entry.isEnabled() || client.player == null || client.world == null) {
            badges = List.of();
            prediction = List.of();
            return;
        }
        var boxes = new ArrayList<Badge>();
        var paths = new ArrayList<Segment>();
        float delta = client.getRenderTickCounter().getTickProgress(false);
        for (var entity : client.world.getEntities()) {
            if (entity.squaredDistanceTo(client.player) > 128 * 128) continue;
            if (PREDICT.enabled() && !entity.isOnGround() && isSelectedProjectile(entity)) {
                predict(context, client, entity, delta, paths);
            }
            if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()) continue;
            int group = group(client, living);
            if (group < 0 || group == 5 && client.options.getPerspective().isFirstPerson()) continue;
            var details = group == 0 ? DETAILS[0] : group == 4 ? DETAILS[1] : null;
            if (!BOX[group].enabled() && !HEALTH[group].enabled() && !hasDetails(details)) continue;
            var badge = badge(context, client, living, group, details, delta);
            if (badge != null) boxes.add(badge);
        }
        badges = boxes;
        prediction = paths;
    }

    private static int group(MinecraftClient client, LivingEntity entity) {
        if (entity == client.player) return 5;
        if (entity instanceof PlayerEntity) return FriendsFeature.isFriend(entity) ? 4 : 0;
        if (entity instanceof VillagerEntity) return 3;
        if (entity instanceof AnimalEntity) return 2;
        return entity instanceof MobEntity ? 1 : -1;
    }

    private static boolean hasDetails(WexOptions.Option[] details) {
        if (details == null) return false;
        for (var detail : details) if (detail.enabled()) return true;
        return false;
    }

    private static Badge badge(WorldExtractionContext context, MinecraftClient client, LivingEntity entity,
                               int group, WexOptions.Option[] details, float delta) {
        var position = entity.getLerpedPos(delta);
        var box = entity.getBoundingBox().offset(position.x - entity.getX(), position.y - entity.getY(), position.z - entity.getZ());
        float left = Float.POSITIVE_INFINITY, top = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < 8; i++) {
            var corner = new Vec3d((i & 1) == 0 ? box.minX : box.maxX,
                    (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ);
            var p = project(context, client, corner);
            if (p == null) return null;
            left = Math.min(left, p.x);
            top = Math.min(top, p.y);
            right = Math.max(right, p.x);
            bottom = Math.max(bottom, p.y);
        }
        var items = new ArrayList<ItemStack>();
        var effects = new ArrayList<Text>();
        Text name = null;
        boolean shadow = false;
        if (details != null) {
            if (details[0].enabled()) name = entity.getDisplayName();
            if (details[1].enabled()) {
                for (var slot : ARMOR) add(items, entity.getEquippedStack(slot));
            }
            if (details[2].enabled()) add(items, entity.getMainHandStack());
            if (details[3].enabled()) add(items, entity.getOffHandStack());
            if (details[4].enabled()) {
                for (var effect : entity.getStatusEffects()) {
                    effects.add(effect.getEffectType().value().getName().copy()
                            .append(" " + Math.max(0, effect.getDuration() / 20) + "s"));
                }
            }
            shadow = details[5].enabled();
        }
        return new Badge(Math.round(left), Math.round(top), Math.round(right), Math.round(bottom), group,
                Math.clamp(entity.getHealth() / Math.max(1, entity.getMaxHealth()), 0, 1), name, items, effects, shadow);
    }

    private static void add(List<ItemStack> items, ItemStack stack) {
        if (!stack.isEmpty()) items.add(stack.copy());
    }

    private static boolean isSelectedProjectile(Entity entity) {
        if (entity instanceof FishingBobberEntity hook) return HOOK.enabled() && hook.getHookedEntity() == null;
        if (entity instanceof EnderPearlEntity) return PEARL.enabled();
        return entity instanceof PersistentProjectileEntity && ARROW.enabled();
    }

    private static void predict(WorldExtractionContext context, MinecraftClient client, Entity entity,
                                float delta, List<Segment> paths) {
        var pos = entity.getLerpedPos(delta);
        var velocity = entity.getVelocity();
        if (velocity.lengthSquared() < 0.0001) return;
        double gravity = entity instanceof PersistentProjectileEntity ? 0.05 : 0.03;
        double drag = entity.isTouchingWater() ? 0.8 : 0.99;
        for (int i = 0; i < 80; i++) {
            var next = pos.add(velocity);
            var hit = client.world.raycast(new RaycastContext(pos, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, entity));
            boolean stopped = hit.getType() != HitResult.Type.MISS;
            if (stopped) next = hit.getPos();
            var a = project(context, client, pos);
            var b = project(context, client, next);
            if (a != null && b != null) paths.add(new Segment(a, b));
            if (stopped) break;
            pos = next;
            velocity = velocity.multiply(drag).add(0, -gravity, 0);
        }
    }

    private static Vector2f project(WorldExtractionContext context, MinecraftClient client, Vec3d worldPos) {
        var p = worldPos.subtract(context.worldState().cameraRenderState.pos);
        return OverlayProjection.project((float) p.x, (float) p.y, (float) p.z, context.viewMatrix(),
                context.cullProjectionMatrix(), client.getWindow().getScaledWidth(), client.getWindow().getScaledHeight());
    }

    public static void render(DrawContext context) {
        var client = MinecraftClient.getInstance();
        if (!entry.isEnabled() || client.world == null || client.options.hudHidden) return;
        int pathColor = color(PREDICT_COLOR);
        for (var segment : prediction) drawSegment(context, segment, pathColor);
        for (var b : badges) {
            if (BOX[b.group].enabled()) {
                int color = color(BOX_COLOR[b.group]);
                context.fill(b.x0, b.y0, b.x1, b.y0 + 1, color);
                context.fill(b.x0, b.y1, b.x1, b.y1 + 1, color);
                context.fill(b.x0, b.y0, b.x0 + 1, b.y1, color);
                context.fill(b.x1, b.y0, b.x1 + 1, b.y1, color);
            }
            if (HEALTH[b.group].enabled()) {
                context.fill(b.x0 - 4, b.y0, b.x0 - 1, b.y1, 0xC0000000);
                int top = b.y1 - Math.round((b.y1 - b.y0) * b.health);
                context.fill(b.x0 - 3, top, b.x0 - 1, b.y1, 0xFF75E18A);
            }
            if (b.name != null) context.drawText(client.textRenderer, b.name,
                    (b.x0 + b.x1 - client.textRenderer.getWidth(b.name)) / 2, b.y0 - 10, 0xFFFFFFFF, b.shadow);
            int itemX = (b.x0 + b.x1 - b.items.size() * 16) / 2;
            for (var item : b.items) {
                context.drawItem(item, itemX, b.y1 + 2);
                itemX += 16;
            }
            int textY = b.y0;
            for (var effect : b.effects) {
                context.drawText(client.textRenderer, effect, b.x1 + 3, textY, 0xFFFFFFFF, b.shadow);
                textY += 10;
            }
        }
    }

    private static int color(WexOptions.Option option) {
        return switch ((int) option.value) {
            case 1 -> 0xFFFFFFFF;
            case 2 -> java.awt.Color.HSBtoRGB((System.currentTimeMillis() % 3000) / 3000f, 0.7f, 1);
            default -> 0xFFC376FF;
        };
    }

    private static void drawSegment(DrawContext context, Segment segment, int color) {
        float dx = segment.to.x - segment.from.x;
        float dy = segment.to.y - segment.from.y;
        int length = Math.round((float) Math.hypot(dx, dy));
        if (length < 1) return;
        var matrices = context.getMatrices();
        matrices.pushMatrix();
        matrices.translate(segment.from.x, segment.from.y);
        matrices.rotate((float) Math.atan2(dy, dx));
        context.fill(0, 0, length, 1, color);
        matrices.popMatrix();
    }
}
