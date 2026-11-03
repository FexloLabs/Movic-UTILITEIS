package me.flashyreese.mods.sodiumextra.compat;

import org.joml.Matrix4f;
import java.util.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Behavioral checks and AWT previews using the actual compiled feature classes. */
public class UtilityFeaturesSmoke {
    public static void main(String[] args) throws Exception {
        FriendBook book=new FriendBook(); UUID uuid=UUID.randomUUID();
        check(book.add("Alice",uuid),"friend insertion"); check(!book.add("aLiCe",null),"case-insensitive duplicate");
        check(book.contains("ALICE",UUID.randomUUID()),"name protection across servers"); check(book.contains("Renamed",uuid),"UUID rename protection");
        Properties profile=new Properties(); book.write(profile); FriendBook loaded=new FriendBook(); loaded.read(profile);
        check(loaded.contains("Renamed",uuid),"friend profile UUID round trip"); loaded.read(new Properties()); check(loaded.list().size()==1,"old profiles preserve friends");
        profile.setProperty("friends.0.uuid","bad-uuid"); loaded.read(profile); check(loaded.contains("Alice",uuid),"malformed friend import is atomic");
        boolean rejected=false; try{book.add("bad name!",null);}catch(IllegalArgumentException expected){rejected=true;} check(rejected,"invalid names rejected");
        loaded.removeIdentity("Renamed",uuid); check(loaded.list().isEmpty(),"renamed friend removal");

        SafeWalkMath.Support platform=(x,z)->x>=-1&&x<=1&&z>=-1&&z<=1;
        check(!SafeWalkMath.atEdge(-.3,.3,-.3,.3,.2,0,platform),"flat platform walking");
        check(SafeWalkMath.atEdge(.5,1.1,-.3,.3,0,0,platform),"stationary ledge");
        check(SafeWalkMath.atEdge(.3,.9,-.3,.3,.2,0,platform),"predict forward edge");
        check(SafeWalkMath.atEdge(.3,.9,.3,.9,.2,.2,platform),"diagonal corner");
        check(!SafeWalkMath.atEdge(-.3,.3,-.3,.3,0,0,(x,z)->true),"continuous support");

        Object world=new Object(); InventorySwapPlan swap=new InventorySwapPlan(12,4,world,"stone",1000);
        check(!swap.ready(200_000_999L)&&swap.ready(200_001_000L),"minimum 200ms inventory window");
        check(swap.valid(world,"stone",4,true,true,true),"unchanged swap context");
        check(!swap.valid(new Object(),"stone",4,true,true,true),"world change cancels");
        check(!swap.valid(world,"dirt",4,true,true,true),"block change cancels");
        check(!swap.valid(world,"stone",5,true,true,true),"hotbar change cancels");
        check(!swap.valid(world,"stone",4,false,true,true)&&!swap.valid(world,"stone",4,true,false,true)&&!swap.valid(world,"stone",4,true,true,false),"screen, cursor, released attack cancel");
        check(swap.handlerSlot()==12&&new InventorySwapPlan(0,4,world,"stone",0).handlerSlot()==36&&new InventorySwapPlan(8,4,world,"stone",0).handlerSlot()==44,"vanilla inventory slot mapping");

        var view=new Matrix4f(); var projection=new Matrix4f().perspective((float)Math.PI/2,4f/3,.1f,100);
        var center=OverlayProjection.project(0,0,-5,view,projection,800,600);
        check(center!=null&&Math.abs(center.x-400)<.001&&Math.abs(center.y-300)<.001,"tag projection center");
        check(OverlayProjection.project(0,0,5,view,projection,800,600)==null,"behind-camera tags rejected");
        check(OverlayProjection.project(100,0,-5,view,projection,800,600)==null,"off-screen tags rejected");

        StorageEspOptions.distance=112; StorageEspOptions.chests=false; StorageEspOptions.chestColor=0x123456;
        Properties storage=new Properties(); StorageEspOptions.write(storage); StorageEspOptions.read(storage);
        check(StorageEspOptions.distance==112&&!StorageEspOptions.chests&&StorageEspOptions.chestColor==0x123456,"storage settings profile");
        storage.setProperty("storage.distance","99999"); storage.setProperty("storage.shulkerColor","bad"); StorageEspOptions.read(storage);
        check(StorageEspOptions.distance==256&&StorageEspOptions.shulkerColor==0xAD86FF,"storage malformed/clamped settings");
        StorageEspOptions.read(new Properties());
        NameTagsSettings.scale=1.75f;Properties tagSettings=new Properties();NameTagsSettings.write(tagSettings);NameTagsSettings.scale=1;NameTagsSettings.read(tagSettings);
        check(NameTagsSettings.scale==1.75f,"NameTags size profile round trip");
        tagSettings.setProperty("nametags.scale","NaN");NameTagsSettings.read(tagSettings);check(NameTagsSettings.scale==1,"invalid NameTags scale fallback");
        tagSettings.setProperty("nametags.scale","20");NameTagsSettings.read(tagSettings);check(NameTagsSettings.scale==2,"NameTags maximum size");
        NameTagsSettings.click(28,65,0,28,374,57);check(NameTagsSettings.scale==.5f,"NameTags size slider minimum");NameTagsSettings.drag(402,28,374);check(NameTagsSettings.scale==2,"NameTags size slider maximum");NameTagsSettings.release();NameTagsSettings.read(new Properties());
        Path output=Path.of(args[0]).toAbsolutePath(); Files.createDirectories(output);
        BufferedImage arrows=image(360,160);Graphics2D arrowsGraphics=graphics(arrows);arrowsGraphics.setColor(Color.WHITE);arrowsGraphics.setFont(new Font("Segoe UI",Font.BOLD,18));arrowsGraphics.drawString("Arrows",24,29);arrowsGraphics.translate(24,50);arrowsGraphics.scale(4,4);PlayerDirectionIndicator.paintAtlas(arrowsGraphics);arrowsGraphics.dispose();ImageIO.write(arrows,"PNG",output.resolve("gray-arrows.png").toFile());
        BufferedImage cards=image(480,182); Graphics2D g=graphics(cards);
        g.setColor(Color.WHITE);g.setFont(new Font("Segoe UI",Font.BOLD,18));g.drawString("NameTags",24,29);g.translate(24,45);
        NameTagsFeature.drawBadge(g,"Aurora",20,20,0,false,0);
        NameTagsFeature.drawBadge(g,"NightWalker",8.5f,20,4,false,42);
        NameTagsFeature.drawBadge(g,"MyFriend",3.5f,20,0,true,84);g.dispose(); ImageIO.write(cards,"PNG",output.resolve("nametags.png").toFile());
        FriendsFeature.BOOK.add("Aurora",uuid); FriendsFeature.BOOK.add("MyFriend",null); FriendsFeature.BOOK.add("NightWalker",null);
        BufferedImage friends=image(680,430);g=graphics(friends);FriendsPanel.draw(g,0,0,64,616,"");g.dispose();ImageIO.write(friends,"PNG",output.resolve("friends.png").toFile());
        BufferedImage settings=image(430,345);g=graphics(settings);g.setColor(Color.WHITE);g.setFont(new Font("Segoe UI",Font.BOLD,18));g.drawString("StorageESP",28,28);StorageEspSettings.draw(g,28,374,57);g.dispose();ImageIO.write(settings,"PNG",output.resolve("storage-settings.png").toFile());
        StorageEspSettings.click(28,65,0,28,374,57);check(StorageEspOptions.distance==4,"storage slider minimum");StorageEspSettings.drag(402,28,374);check(StorageEspOptions.distance==256,"storage slider maximum");StorageEspSettings.release();

        check(MiningToolRank.of(true,true,6).compareTo(MiningToolRank.of(true,false,1))>0,"correct mining tool preferred");
        check(MiningToolRank.of(true,true,8).compareTo(MiningToolRank.of(true,false,10000))>0,"harvest suitability outranks any unsuitable speed");
        check(MiningToolRank.of(false,false,1).compareTo(MiningToolRank.of(false,true,1))==0,"equal tools do not cause repeated swapping");
        check(MiningToolRank.of(false,false,Float.NaN).speed()==1,"malformed tool speed fallback");
        System.out.println("PASS: friend identity/profiles, edge prediction, delayed swap guards, projections, storage controls, tool ranking. Previews: "+output);
    }
    private static BufferedImage image(int width,int height){BufferedImage value=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);Graphics2D g=value.createGraphics();g.setColor(new Color(14,19,27));g.fillRect(0,0,width,height);g.dispose();return value;}
    private static Graphics2D graphics(BufferedImage image){Graphics2D g=image.createGraphics();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);return g;}
    private static void check(boolean pass,String message){if(!pass)throw new AssertionError(message);}
}
