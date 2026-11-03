package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import java.util.Properties;

final class UtilityFeatures {
    private UtilityFeatures() {}
    static void register() {
        FeatureConfiguration.SAFE_WALK=entry(FeatureIds.SAFE_WALK,FeatureConfiguration.Category.MISC,()->{if(!FeatureConfiguration.SAFE_WALK.isEnabled())SafeWalkFeature.release();});
        FeatureConfiguration.NAME_TAGS=entry(FeatureIds.NAME_TAGS,FeatureConfiguration.Category.VISUALS,NameTagsFeature::clear);
        FeatureConfiguration.STORAGE_ESP=entry(FeatureIds.STORAGE_ESP,FeatureConfiguration.Category.VISUALS,StorageEspFeature::clear);
        FeatureConfiguration.AUTO_TOOL=entry(FeatureIds.AUTO_TOOL,FeatureConfiguration.Category.MISC,()->AutoToolFeature.cancel(MinecraftClient.getInstance()));
        FeatureConfiguration.MIDDLE_CLICK_FRIEND=entry(FeatureIds.MIDDLE_CLICK_FRIEND,FeatureConfiguration.Category.MISC,null);
        FriendsFeature.initialize();
    }
    private static FeatureConfiguration.FeatureEntry entry(String id,FeatureConfiguration.Category category,Runnable toggle) {
        var value=new FeatureConfiguration.FeatureEntry(id,category,false,-1,toggle); FeatureConfiguration.ENTRIES.add(value); return value;
    }
    static void tick(MinecraftClient client) { FriendsFeature.tick(client); SafeWalkFeature.tick(client); AutoToolFeature.tick(client); StorageEspFeature.tick(client); }
    static void stop(MinecraftClient client) { SafeWalkFeature.release(); AutoToolFeature.cancel(client); FriendsFeature.release(client); StorageEspFeature.clear(); NameTagsFeature.clear(); FriendsPanel.unfocus(); }
    static void write(Properties p) { NameTagsSettings.write(p); StorageEspOptions.write(p); FriendsFeature.BOOK.write(p); p.setProperty("autotool.showInventory",Boolean.toString(AutoToolFeature.showInventory)); }
    static void read(Properties p) { NameTagsSettings.read(p); StorageEspOptions.read(p); FriendsFeature.readProfile(p); AutoToolFeature.showInventory=Boolean.parseBoolean(p.getProperty("autotool.showInventory","true")); }
}
