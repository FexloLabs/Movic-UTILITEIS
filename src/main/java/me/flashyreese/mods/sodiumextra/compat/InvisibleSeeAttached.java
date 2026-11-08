package me.flashyreese.mods.sodiumextra.compat;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.IdentityHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.command.RenderCommandQueue;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;

/** Late-attach equivalent of the invisibility mixin: adds only the hidden base model. */
final class InvisibleSeeAttached {
    private static final IdentityHashMap<LivingEntityRenderState, Boolean> originals = new IdentityHashMap<>();
    private InvisibleSeeAttached() {}

    @SuppressWarnings({"rawtypes", "unchecked"})
    static void render(WorldRenderContext context) {
        restore();
        if (!MovicInjectEntry.isInjected() || PanicController.isActive()
                || FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY == null
                || !FeatureConfiguration.INVISIBLE_ENTITY_VISIBILITY.isEnabled()) return;
        var dispatcher = MinecraftClient.getInstance().getEntityRenderDispatcher();
        var camera = context.worldState().cameraRenderState;
        for (var state : context.worldState().entityRenderStates) {
            if (!(state instanceof LivingEntityRenderState living) || !living.invisible) continue;
            if (!(dispatcher.getRenderer(living) instanceof LivingEntityRenderer renderer)) continue;
            var layer = RenderLayers.entityTranslucent(renderer.getTexture(living), false);
            int alpha = opacityAlpha(FeatureConfiguration.invisibleOpacity);
            var model = renderer.getModel();
            java.lang.reflect.InvocationHandler handler = new java.lang.reflect.InvocationHandler() {
                public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) throws Throwable {
                    if (method.getReturnType() == RenderCommandQueue.class) return proxy;
                    // Ignore labels, armor, shadows and held items: vanilla renders those once.
                    if (args == null || args.length < 8 || args[0] != model || args[1] != living) return null;
                    Object[] adjusted = args.clone();
                    adjusted[3] = layer;
                    adjusted[6] = (alpha << 24) | (((Integer) args[6]) & 0x00FFFFFF);
                    try { return method.invoke(context.commandQueue(), adjusted); }
                    catch (InvocationTargetException failure) { throw failure.getCause(); }
                }
            };
            var queue = (OrderedRenderCommandQueue) Proxy.newProxyInstance(
                    OrderedRenderCommandQueue.class.getClassLoader(), new Class<?>[]{OrderedRenderCommandQueue.class}, handler);
            originals.put(living, living.invisibleToPlayer);
            living.invisibleToPlayer = false;
            try {
                dispatcher.render(living, camera, living.x - camera.pos.x, living.y - camera.pos.y,
                        living.z - camera.pos.z, context.matrices(), queue);
            } finally {
                // Avoid a second translucent base model in the following vanilla pass.
                living.invisibleToPlayer = true;
            }
        }
    }

    static int opacityAlpha(float opacity) {
        if (!Float.isFinite(opacity)) opacity = 0.35f;
        return Math.max(5, Math.min(255, (int) (opacity * 255)));
    }

    static void restore() {
        originals.forEach((state, value) -> state.invisibleToPlayer = value);
        originals.clear();
    }
}
