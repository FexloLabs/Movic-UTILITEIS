package movic.test;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.*;
import net.minecraft.text.Text;
import java.nio.file.*;
import java.util.*;
public class PairProbe implements ClientModInitializer {
 private String last="";
 private int ticks;
 @Override public void onInitializeClient() {
  ClientTickEvents.END_CLIENT_TICK.register(mc->{
   try {
    Path dir=mc.runDirectory.toPath();
    Path control=dir.resolve("pair-test-command");
    if(Files.isRegularFile(control)) {
     String command=Files.readString(control).trim();
     if(!command.equals(last)) {
      last=command;String[] parts=command.split("[|]",3);
      switch(parts[1]) {
       case "JOIN" -> ConnectScreen.connect(new TitleScreen(),mc,ServerAddress.parse(parts[2]),new ServerInfo("Pair test",parts[2],ServerInfo.ServerType.OTHER),false,null);
       case "CHAT" -> { if(mc.getNetworkHandler()!=null)mc.getNetworkHandler().sendChatMessage(parts[2]); }
       case "DROP" -> { if(mc.getNetworkHandler()!=null)mc.getNetworkHandler().getConnection().disconnect(Text.literal("Reconnect probe")); }
       case "RECONNECT" -> { if(mc.currentScreen!=null)net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(mc.currentScreen).stream().filter(b->b.getMessage().getString().equals("Переподключиться")).map(b->(net.minecraft.client.gui.widget.ButtonWidget)b).findFirst().orElseThrow().onPress(null); }
       case "LEAVE" -> { if(mc.getNetworkHandler()!=null)mc.getNetworkHandler().getConnection().disconnect(Text.literal("Pair test"));mc.disconnect(new TitleScreen(),false); }
       case "MOVE" -> { if(mc.player!=null)mc.player.setPosition(mc.player.getX()+Double.parseDouble(parts[2]),mc.player.getY(),mc.player.getZ()); }
       case "EXIT" -> mc.scheduleStop();
      }
      Files.writeString(dir.resolve("pair-test-ack"),command);
     }
    }
    if(++ticks%5==0) {
     Properties state=new Properties();
     state.setProperty("name",mc.getSession().getUsername());
     state.setProperty("fullMod",Boolean.toString(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("movic")));
     state.setProperty("bridge",System.getProperty("pair.bridge.ready","false"));
     state.setProperty("agent",Boolean.toString(mc.getClass().getClassLoader().getResource("movic/agent/MovicIsolatedAgent.class")!=null));
     state.setProperty("reconnectButton",Boolean.toString(mc.currentScreen!=null&&net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(mc.currentScreen).stream().anyMatch(b->b.getMessage().getString().equals("Переподключиться"))));
     state.setProperty("screen",mc.currentScreen==null?"none":mc.currentScreen.getClass().getName());
     state.setProperty("mode",System.getProperty("link.mode",""));
     state.setProperty("world",Boolean.toString(mc.world!=null));
     if(mc.player!=null)state.setProperty("x",Double.toString(mc.player.getX()));
     if(mc.getNetworkHandler()!=null)state.setProperty("players",Integer.toString(mc.getNetworkHandler().getPlayerList().size()));
     state.setProperty("serverPackPolicy",mc.getCurrentServerEntry()==null?"":mc.getCurrentServerEntry().getResourcePackPolicy().name());
     state.setProperty("server",mc.getCurrentServerEntry()==null?"":mc.getCurrentServerEntry().address);
     state.setProperty("link",System.getProperty("link.state",""));
     state.setProperty("role",System.getProperty("link.role",""));
     state.setProperty("error",System.getProperty("link.error",""));
     try(var writer=Files.newBufferedWriter(dir.resolve("pair-test-state.tmp"))){state.store(writer,null);}
     Files.move(dir.resolve("pair-test-state.tmp"),dir.resolve("pair-test-state"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
   }catch(Exception failure){System.err.println("[PairProbe] "+failure);}
  });
 }
}
