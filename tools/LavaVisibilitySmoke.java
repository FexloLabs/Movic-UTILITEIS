package me.flashyreese.mods.sodiumextra.compat;
import net.minecraft.client.render.*;
import net.minecraft.client.render.fog.*;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.entity.Entity;
import java.lang.reflect.*;
import java.util.*;

public class LavaVisibilitySmoke {
    public static void main(String[] args) throws Exception {
        FeatureConfiguration.HIDE_LAVA=new FeatureConfiguration.FeatureEntry("lava-test",FeatureConfiguration.Category.VISUALS,true,-1,null);
        int[] calls={0};
        LavaFogModifier vanilla=new LavaFogModifier() {
            @Override public void applyStartEndModifier(FogData data,Camera camera,ClientWorld world,float distance,RenderTickCounter counter) {
                calls[0]++; data.environmentalStart=.25f; data.environmentalEnd=1;
            }
            @Override public boolean shouldApply(CameraSubmersionType type,Entity entity) { return type==CameraSubmersionType.LAVA; }
            @Override public int getFogColor(ClientWorld world,Camera camera,int distance,float delta) { return 0xFFAABBCC; }
        };
        FogModifier wrapper=LavaVisibilityFeature.wrapFog(vanilla);
        FogData data=new FogData();
        wrapper.applyStartEndModifier(data,null,null,192,null);
        check(calls[0]==0 && data.environmentalStart==192 && data.environmentalEnd==192 && data.skyEnd==192 && data.cloudEnd==192,"enabled clears all lava fog distances");
        check(wrapper.shouldApply(CameraSubmersionType.LAVA,null) && !wrapper.shouldApply(CameraSubmersionType.WATER,null),"only lava affected");
        check(wrapper.getFogColor(null,null,0,0)==0xFFAABBCC,"original color preserved");
        Field enabled=FeatureConfiguration.FeatureEntry.class.getDeclaredField("enabled"); enabled.setAccessible(true);
        enabled.setBoolean(FeatureConfiguration.HIDE_LAVA,false);
        wrapper.applyStartEndModifier(data,null,null,192,null);
        check(calls[0]==1 && data.environmentalStart==.25f && data.environmentalEnd==1,"disabled delegates to original fog");

        List<FogModifier> owners=new ArrayList<>(List.of(wrapper));
        set("fogModifiers",owners); set("originalFog",vanilla); set("replacementFog",wrapper);
        LavaVisibilityFeature.detach();
        check(owners.getFirst()==vanilla,"purge restores original modifier");
        FogModifier foreign=new LavaFogModifier();
        owners.set(0,foreign);
        set("fogModifiers",owners); set("originalFog",vanilla); set("replacementFog",wrapper);
        LavaVisibilityFeature.detach();
        check(owners.getFirst()==foreign,"purge preserves foreign replacement");
        System.out.println("NoLava fog and cleanup checks passed");
    }
    static void set(String name,Object value)throws Exception { Field f=LavaVisibilityFeature.class.getDeclaredField(name); f.setAccessible(true); f.set(null,value); }
    static void check(boolean value,String message) { if(!value)throw new AssertionError(message); }
}
