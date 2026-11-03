package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.command.RenderDispatcher;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.entity.player.PlayerEntity;
import org.joml.Matrix4f;

import java.lang.reflect.Field;
import java.util.*;

/** Adds per-player gradient colors to vanilla's textured silhouette outline pass. */
final class PlayerEspFeature {
    private static final Map<Integer, Bounds> BOUNDS = new HashMap<>();
    private static final List<MarkedState> MARKED = new ArrayList<>();
    private static final Matrix4f INVERSE_FRAME = new Matrix4f();
    private static Field dispatcherField;
    private static ScopedReferencePatch providerPatch;
    private static OutlineProvider installed;
    private static BufferBuilderStorage owner;
    private static String failure;

    private PlayerEspFeature() {}

    static void register() {
        FeatureConfiguration.PLAYER_ESP = new FeatureConfiguration.FeatureEntry(
                FeatureIds.PLAYER_ESP, FeatureConfiguration.Category.VISUALS, false, -1, PlayerEspFeature::onToggled);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.PLAYER_ESP);
    }

    static String description() {
        return failure == null ? "Двухцветная обводка силуэтов игроков с настройкой дистанции." : "ESP недоступен: " + failure;
    }

    static void onToggled() {
        if (!enabled()) detach();
        else install();
    }

    private static boolean enabled() {
        return FeatureConfiguration.PLAYER_ESP != null && FeatureConfiguration.PLAYER_ESP.isEnabled();
    }

    private static boolean install() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getBufferBuilders() == null) return false;
        BufferBuilderStorage storage = client.getBufferBuilders();
        try {
            if (installed != null && owner == storage && providerPatch != null && providerPatch.active()) return true;
            if (installed != null) detach();
            if (dispatcherField == null) dispatcherField = fieldOfType(WorldRenderer.class, RenderDispatcher.class);
            Object dispatcher=dispatcherField.get(client.worldRenderer);
            OutlineVertexConsumerProvider original = storage.getOutlineVertexConsumers();
            if (original.getClass() != OutlineVertexConsumerProvider.class) {
                throw new IllegalStateException("рендер обводки уже заменён другим модом");
            }
            OutlineProvider replacement = new OutlineProvider(original);
            providerPatch=ScopedReferencePatch.install(OutlineVertexConsumerProvider.class,original,replacement,storage,dispatcher);
            installed = replacement;
            owner = storage;
            failure = null;
            return true;
        } catch (ReflectiveOperationException | RuntimeException problem) {
            failure = problem.getMessage();
            FeatureConfiguration.PLAYER_ESP.setEnabled(false);
            System.err.println("[Movic] Player ESP: " + problem);
            return false;
        }
    }

    static void extract(WorldExtractionContext context) {
        restoreStates();
        BOUNDS.clear();
        MinecraftClient client = MinecraftClient.getInstance();
        if (!enabled() || client.player == null || context.world() == null) {
            detach();
            return;
        }
        if (!install()) return;
        double maxDistance = PlayerEspOptions.distance;
        for (EntityRenderState state : context.worldState().entityRenderStates) {
            if (!(state instanceof PlayerEntityRenderState player) || player.id == client.player.getId()) continue;
            if (!(context.world().getEntityById(player.id) instanceof PlayerEntity entity)
                    || !entity.isAlive() || entity.isSpectator()
                    || entity.squaredDistanceTo(client.player) > maxDistance * maxDistance) continue;
            // Alpha FE is reserved here: ordinary vanilla team outline colors use alpha FF.
            int token = 0xFE000000 | player.id & 0xFFFFFF;
            BOUNDS.put(token, new Bounds((float) (state.y - context.worldState().cameraRenderState.pos.y), state.height,
                    PlayerEspOptions.bottomColor, PlayerEspOptions.topColor));
            MARKED.add(new MarkedState(state, state.outlineColor, token));
            state.outlineColor = token;
            context.worldState().hasOutline = true;
        }
    }

    static void beforeEntities(WorldRenderContext context) {
        if (BOUNDS.isEmpty() || installed == null) return;
        // Vertices are in the same frame matrix as this event. Undo camera rotation, retaining entity height.
        INVERSE_FRAME.set(context.matrices().peek().getPositionMatrix()).invert();
    }

    static void detach() {
        restoreStates();
        BOUNDS.clear();
        if (installed == null) return;
        try {
            if (providerPatch != null) providerPatch.restore();
        } catch (ReflectiveOperationException problem) {
            throw new IllegalStateException("Cannot restore the original outline provider", problem);
        } finally {
            installed = null;
            providerPatch = null;
            owner = null;
        }
    }

    private static void restoreStates() {
        for (MarkedState marked : MARKED) if (marked.state.outlineColor == marked.token) marked.state.outlineColor = marked.original;
        MARKED.clear();
    }

    private static Field fieldOfType(Class<?> owner, Class<?> type) throws NoSuchFieldException {
        Field found = null;
        for (Field field : owner.getDeclaredFields()) if (field.getType() == type) {
            if (found != null) throw new NoSuchFieldException("Ambiguous " + type.getSimpleName());
            found = field;
        }
        if (found == null) throw new NoSuchFieldException(type.getSimpleName());
        found.setAccessible(true);
        return found;
    }

    private record Bounds(float bottom, float height, int low, int high) {}
    private record MarkedState(EntityRenderState state, int original, int token) {}

    private static final class OutlineProvider extends OutlineVertexConsumerProvider {
        final OutlineVertexConsumerProvider original;
        final Field vertexDelegate;
        int color;

        OutlineProvider(OutlineVertexConsumerProvider original) throws ReflectiveOperationException {
            this.original = original;
            // This subclass delegates every operation. Release the unused allocator created by super().
            Object unused = fieldOfType(OutlineVertexConsumerProvider.class, VertexConsumerProvider.Immediate.class).get(this);
            ((BufferAllocator) fieldOfType(VertexConsumerProvider.Immediate.class, BufferAllocator.class).get(unused)).close();
            Class<?> vertexClass = Arrays.stream(OutlineVertexConsumerProvider.class.getDeclaredClasses())
                    .filter(VertexConsumer.class::isAssignableFrom).findFirst().orElseThrow();
            vertexDelegate = fieldOfType(vertexClass, VertexConsumer.class);
        }

        @Override public void setColor(int color) { this.color = color; original.setColor(color); }
        @Override public void draw() { original.draw(); }
        @Override public VertexConsumer getBuffer(RenderLayer layer) {
            VertexConsumer fixed = original.getBuffer(layer);
            Bounds bounds = BOUNDS.get(color);
            if (bounds == null || !enabled()) return fixed;
            try {
                VertexConsumer raw = (VertexConsumer) vertexDelegate.get(fixed);
                return new GradientOutlineVertices(raw, INVERSE_FRAME, bounds.bottom, bounds.height, bounds.low, bounds.high);
            } catch (IllegalAccessException problem) {
                throw new IllegalStateException("Cannot access the outline vertex buffer", problem);
            }
        }
    }
}
