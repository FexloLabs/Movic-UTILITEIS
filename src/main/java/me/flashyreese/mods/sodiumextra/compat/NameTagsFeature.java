package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.player.PlayerEntity;
import org.joml.Vector2f;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.*;
import java.util.List;

public final class NameTagsFeature {
    private record Tag(float x,float y,String name,float health,float max,float absorption,boolean friend,double distance) {}
    private static List<Tag> tags=List.of();
    private static List<String> cached=List.of();
    private static int[] widths=new int[0];
    private static OverlayTextureRenderer atlas;
    private static final int WIDTH=512, ROW=34;
    private NameTagsFeature() {}
    static void clear() { tags=List.of(); cached=List.of(); }

    static void extract(WorldExtractionContext context) {
        MinecraftClient client=MinecraftClient.getInstance();
        if(!FeatureConfiguration.NAME_TAGS.isEnabled() || client.player==null || context.world()==null) { clear(); return; }
        List<Tag> next=new ArrayList<>();
        var camera=context.worldState().cameraRenderState.pos;
        for(var state:context.worldState().entityRenderStates) {
            if(!(state instanceof PlayerEntityRenderState player) || player.id==client.player.getId()
                    || !(context.world().getEntityById(player.id) instanceof PlayerEntity entity) || !entity.isAlive() || entity.isSpectator()) continue;
            double distance=entity.squaredDistanceTo(client.player);
            if(distance>128*128)continue;
            Vector2f screen=OverlayProjection.project((float)(state.x-camera.x),(float)(state.y+state.height+.28-camera.y),(float)(state.z-camera.z),
                    context.viewMatrix(),context.cullProjectionMatrix(),client.getWindow().getScaledWidth(),client.getWindow().getScaledHeight());
            if(screen==null)continue;
            state.displayName=null;
            next.add(new Tag(screen.x,screen.y,entity.getName().getString(),Math.max(0,entity.getHealth()),Math.max(1,entity.getMaxHealth()),
                    Math.max(0,entity.getAbsorptionAmount()),FriendsFeature.isFriend(entity),distance));
        }
        next.sort(Comparator.comparingDouble(Tag::distance));
        tags=List.copyOf(next.subList(0,Math.min(128,next.size())));
    }

    public static void render(DrawContext context) {
        MinecraftClient client=MinecraftClient.getInstance();
        if(!FeatureConfiguration.NAME_TAGS.isEnabled() || client.world==null || client.options.hudHidden || tags.isEmpty())return;
        List<String> keys=tags.stream().map(tag->tag.name+":"+health(tag)+":"+tag.max+":"+tag.friend).toList();
        if(!keys.equals(cached)) {
            if(atlas==null)atlas=new OverlayTextureRenderer("nametags_atlas",WIDTH,Math.max(ROW,tags.size()*ROW));
            else atlas.ensureSize(WIDTH,Math.max(ROW,tags.size()*ROW));
            Graphics2D g=atlas.begin();
            widths=new int[tags.size()];
            for(int i=0;i<tags.size();i++) widths[i]=drawBadge(g,tags.get(i),i*ROW);
            atlas.upload(); cached=keys;
        }
        // Far tags first; nearest tags remain readable when players overlap.
        for(int i=tags.size()-1;i>=0;i--) {
            Tag tag=tags.get(i); float scale=NameTagsSettings.scale*(float)Math.max(.72,Math.min(1,1-Math.sqrt(tag.distance)/400));
            int width=Math.round(widths[i]*scale), height=Math.round(ROW*scale);
            int x=Math.round(tag.x-width*.5f), y=Math.round(tag.y-height);
            atlas.drawSubQuad(context,x,y,x+width,y+height,0,widths[i]/(float)WIDTH,i/(float)tags.size(),(i+1)/(float)tags.size());
        }
    }

    private static String health(Tag tag) {
        return String.format(Locale.ROOT,"%.1f HP",tag.health)+(tag.absorption>0?String.format(Locale.ROOT," +%.0f",tag.absorption):"");
    }

    static int drawBadge(Graphics2D g,String name,float health,float max,float absorption,boolean friend,int y) {
        return drawBadge(g,new Tag(0,0,name,health,max,absorption,friend,0),y);
    }

    private static int drawBadge(Graphics2D g,Tag tag,int y) {
        Font nameFont=OverlayTextureRenderer.FONT_SMALL_BOLD.deriveFont(13f), healthFont=OverlayTextureRenderer.FONT_SMALL.deriveFont(12f);
        g.setFont(nameFont); int nameWidth=g.getFontMetrics().stringWidth(tag.name);
        g.setFont(healthFont); String hp=health(tag); int hpWidth=g.getFontMetrics().stringWidth(hp);
        int width=Math.min(WIDTH,28+nameWidth+hpWidth+(tag.friend?12:0));
        g.setColor(new Color(0,0,0,75)); g.fill(new RoundRectangle2D.Float(0,y+3,width,29,10,10));
        g.setColor(new Color(10,12,17,238)); g.fill(new RoundRectangle2D.Float(1,y+1,width-2,28,9,9));
        g.setColor(new Color(255,255,255,24)); g.setStroke(new BasicStroke(1)); g.draw(new RoundRectangle2D.Float(1.5f,y+1.5f,width-3,27,9,9));
        int nameX=10;
        if(tag.friend){g.setColor(new Color(103,221,186)); g.fillOval(9,y+11,5,5); nameX+=10;}
        g.setFont(nameFont); g.setColor(new Color(239,242,247)); g.drawString(tag.name,nameX,y+18);
        float fraction=Math.max(0,Math.min(1,tag.health/tag.max));
        Color hpColor=new Color(PlayerEspOptions.gradient(0xFF697F,0x6FE1AE,fraction),true);
        g.setFont(healthFont); g.setColor(hpColor); g.drawString(hp,width-hpWidth-10,y+18);
        g.setColor(new Color(255,255,255,12)); g.fillRoundRect(10,y+24,width-20,2,2,2);
        g.setColor(hpColor); g.fillRoundRect(10,y+24,Math.round((width-20)*fraction),2,2,2);
        return width;
    }
}
