package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.render.fog.*;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.fluid.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockRenderView;
import java.lang.reflect.*;
import java.util.*;

/** Reversible hooks also work when attached after mixin startup. */
final class LavaVisibilityFeature {
    private static final Map<Fluid,FluidRenderHandler> originals=new IdentityHashMap<>();
    private static final Map<Fluid,FluidRenderHandler> replacements=new IdentityHashMap<>();
    private static List<FogModifier> fogModifiers;
    private static FogModifier originalFog,replacementFog;
    private static boolean installed,failed;
    private LavaVisibilityFeature() {}
    static boolean enabled() {
        return !PanicController.isActive() && !EncryptedStrings.isTampered()
                && FeatureConfiguration.HIDE_LAVA!=null && FeatureConfiguration.HIDE_LAVA.isEnabled();
    }
    static void registerRenderer() { tick(); }
    static void tick() {
        if(!enabled()) { failed=false; if(installed) { detach(); reload(); } return; }
        if(installed || failed) return;
        try {
            for(Field field:FogRenderer.class.getDeclaredFields()) {
                if(!Modifier.isStatic(field.getModifiers()) || !List.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                if(!(field.get(null) instanceof List<?> list)) continue;
                for(int i=0;i<list.size();i++) if(list.get(i) instanceof LavaFogModifier lava) {
                    @SuppressWarnings("unchecked") List<FogModifier> modifiers=(List<FogModifier>)list;
                    FogModifier wrapper=wrapFog(lava);
                    modifiers.set(i,wrapper);
                    fogModifiers=modifiers; originalFog=lava; replacementFog=wrapper;
                    break;
                }
                if(replacementFog!=null) break;
            }
            if(replacementFog==null) throw new IllegalStateException("Lava fog modifier unavailable");
            for(Fluid fluid:new Fluid[]{Fluids.LAVA,Fluids.FLOWING_LAVA}) {
                FluidRenderHandler delegate=FluidRenderHandlerRegistry.INSTANCE.get(fluid);
                if(delegate==null) throw new IllegalStateException("Lava renderer unavailable");
                FluidRenderHandler wrapper=new FluidRenderHandler() {
                    @Override public Sprite[] getFluidSprites(BlockRenderView world,BlockPos pos,FluidState state) { return delegate.getFluidSprites(world,pos,state); }
                    @Override public int getFluidColor(BlockRenderView world,BlockPos pos,FluidState state) { return delegate.getFluidColor(world,pos,state); }
                    @Override public void reloadTextures(SpriteAtlasTexture atlas) { delegate.reloadTextures(atlas); }
                    @Override public void renderFluid(BlockPos pos,BlockRenderView world,VertexConsumer vertices,BlockState block,FluidState state) {
                        if(!enabled()) delegate.renderFluid(pos,world,vertices,block,state);
                    }
                };
                originals.put(fluid,delegate); replacements.put(fluid,wrapper);
                FluidRenderHandlerRegistry.INSTANCE.register(fluid,wrapper);
            }
            installed=true; reload();
        } catch(ReflectiveOperationException | RuntimeException failure) {
            detach(); failed=true;
            System.err.println("Movic NoLava: "+failure);
        }
    }
    static FogModifier wrapFog(LavaFogModifier lava) {
        return new FogModifier() {
                        @Override public boolean shouldApply(net.minecraft.block.enums.CameraSubmersionType type,net.minecraft.entity.Entity entity) {
                            return lava.shouldApply(type,entity);
                        }
                        @Override public int getFogColor(ClientWorld world,Camera camera,int distance,float delta) {
                            return lava.getFogColor(world,camera,distance,delta);
                        }
                        @Override public void applyStartEndModifier(FogData data,Camera camera,ClientWorld world,float distance,RenderTickCounter counter) {
                            if(!enabled()) { lava.applyStartEndModifier(data,camera,world,distance,counter); return; }
                            data.environmentalStart=distance; data.environmentalEnd=distance;
                            data.skyEnd=distance; data.cloudEnd=distance;
                        }
                    };
    }

    static void detach() {
        for(var entry:replacements.entrySet()) if(FluidRenderHandlerRegistry.INSTANCE.get(entry.getKey())==entry.getValue())
            FluidRenderHandlerRegistry.INSTANCE.register(entry.getKey(),originals.get(entry.getKey()));
        replacements.clear(); originals.clear();
        if(fogModifiers!=null) for(int i=0;i<fogModifiers.size();i++) if(fogModifiers.get(i)==replacementFog) fogModifiers.set(i,originalFog);
        fogModifiers=null; originalFog=null; replacementFog=null; installed=false;
    }
    static void onToggled() { MinecraftClient.getInstance().execute(LavaVisibilityFeature::tick); }
    private static void reload() {
        MinecraftClient client=MinecraftClient.getInstance();
        if(client.worldRenderer!=null && client.world!=null) client.worldRenderer.reload();
    }
}
