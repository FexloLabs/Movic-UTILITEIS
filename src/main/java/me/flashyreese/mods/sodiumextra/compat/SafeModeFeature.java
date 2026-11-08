package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerAddress;
import java.io.IOException;
import java.util.*;

/** Game-thread coordinator; the Link worker never calls Minecraft APIs directly. */
public final class SafeModeFeature {
    private static volatile Link link;
    private static volatile long generation;
    private static final List<Link> retired=new ArrayList<>();
    private static boolean registered;
    private static long hostLostAt,nextPromotionAt;
    private static String connectingTo;
    private static boolean sharedRequested,sharedEstablished,keysBlocked;
    private static double[] sharedState;
    private static final ArrayDeque<String> pendingChat=new ArrayDeque<>();
    private SafeModeFeature() {}
    static void register() {
        if(registered)return;
        registered=true;
        ClientEventRegistrar.listen(ClientPlayConnectionEvents.JOIN,ClientPlayConnectionEvents.Join.class,
                (handler,sender,client)->client.execute(()->onJoin(client)),null);
        ClientEventRegistrar.listen(ClientPlayConnectionEvents.DISCONNECT,ClientPlayConnectionEvents.Disconnect.class,
                (handler,client)->client.execute(SafeModeFeature::onDisconnect),null);
        ClientEventRegistrar.listen(ClientSendMessageEvents.CHAT,ClientSendMessageEvents.Chat.class,SafeModeFeature::onChat,null);
        ClientEventRegistrar.listen(ClientLifecycleEvents.CLIENT_STOPPING,ClientLifecycleEvents.ClientStopping.class,client->stop(true),null);
    }
    static void info(MinecraftClient client) {
        System.setProperty("link.name",client.getSession().getUsername());
        System.setProperty("link.world",Boolean.toString(client.world!=null));
        System.setProperty("link.gameDir",client.runDirectory.toPath().toAbsolutePath().normalize().toString());
    }
    static void start(MinecraftClient client) {
        info(client);
        String role=System.getProperty("link.role","").trim();
        if(role.isBlank())return;
        stop(false);
        sharedRequested=client.world!=null;
        try {
            if(PanicController.isActive())throw new IllegalStateException("Movic stopped; purge before restarting SafeMode");
            Link.Role parsed=Link.Role.valueOf(role.toUpperCase(Locale.ROOT));
            if(parsed==Link.Role.HOST) {
                System.setProperty("link.hostPid",Long.toString(ProcessHandle.current().pid()));
                System.setProperty("link.hostStarted",Long.toString(ProcessHandle.current().info().startInstant().orElseThrow().toEpochMilli()));
            }
            int port=Integer.parseInt(System.getProperty("link.port","0"));
            long session=generation;
            Link next=new Link(parsed,port,System.getProperty("link.token",""),
                    line->client.execute(()->{if(generation==session)receive(client,line);}),
                    ()->client.execute(()->{if(generation==session)lostHost(client);}),
                    state->{if(generation==session)System.setProperty("link.state",state);});
            link=next;
            next.start();
            System.clearProperty("link.error");
            if(parsed==Link.Role.HOST)onJoin(client);
        }catch(IOException | RuntimeException failure) {
            stop(false);
            System.setProperty("link.error",failure.toString());
            System.setProperty("link.state","ERROR");
            throw new IllegalStateException("SafeMode: "+failure.getMessage(),failure);
        }
    }
    private static boolean host() {
        Link current=link;
        return current!=null && current.role()==Link.Role.HOST && !PanicController.isActive();
    }
    private static void onJoin(MinecraftClient client) {
        info(client);
        if(shared())sharedEstablished=true;
        if(follower()) { connectingTo=null;flushChat(client);return; }
        if(!host() || client.world==null || client.isInSingleplayer())return;
        var server=client.getCurrentServerEntry();
        if(server==null || !ServerAddress.isValid(server.address))return;
        ServerAddress address=ServerAddress.parse(server.address);
        String hostname=address.getAddress();
        if(hostname.contains(":"))hostname="["+hostname+"]";
        link.send("JOIN "+hostname+":"+address.getPort());
    }
    private static void onDisconnect() {
        System.setProperty("link.world","false");
        if(host())link.send("LEAVE");
        else { connectingTo=null;pendingChat.clear(); }
    }
    private static void onChat(String text) {
        if(shared())return;
        if(host() && text!=null && !text.isBlank() && text.length()<=256 && text.indexOf((char)10)<0 && text.indexOf((char)13)<0)link.send("CHAT "+text);
    }
    private static boolean follower() {
        Link current=link;
        return current!=null && current.role()==Link.Role.FOLLOWER && !PanicController.isActive();
    }
    private static void receive(MinecraftClient client,String line) {
        if(!follower())return;
        if(shared()) {
            if(line.startsWith("STATE ")) {
                String[] fields=line.substring(6).split(" ");
                if(fields.length==9)try {
                    double[] state=new double[9];
                    for(int i=0;i<9;i++){state[i]=Double.parseDouble(fields[i]);if(!Double.isFinite(state[i]))return;}
                    sharedState=state;
                }catch(NumberFormatException ignored){}
                return;
            }
            if(line.startsWith("JOIN ")) {sharedEstablished=true;return;}
            if(line.equals("LEAVE") && sharedEstablished)leave(client);
            return;
        }
        if(line.equals("LEAVE")) { leave(client);return; }
        if(line.startsWith("JOIN ")) {
            if(client.world!=null || client.getNetworkHandler()!=null || connectingTo!=null)return;
            String address=line.substring(5);
            if(!ServerAddress.isValid(address))return;
            connectingTo=address;
            pendingChat.clear();
            net.minecraft.client.gui.screen.multiplayer.ConnectScreen.connect(
                    new net.minecraft.client.gui.screen.TitleScreen(),client,ServerAddress.parse(address),
                    serverInfo("SafeMode host",address),
                    false,null);
            System.setProperty("link.target",address);
        } else if(line.startsWith("CHAT ")) {
            String text=line.substring(5);
            if(client.world!=null && client.getNetworkHandler()!=null)client.getNetworkHandler().sendChatMessage(text);
            else if(connectingTo!=null && pendingChat.size()<64)pendingChat.addLast(text);
        }
    }
    private static void flushChat(MinecraftClient client) {
        if(client.world==null || client.getNetworkHandler()==null)return;
        while(!pendingChat.isEmpty())client.getNetworkHandler().sendChatMessage(pendingChat.removeFirst());
    }
    private static net.minecraft.client.network.ServerInfo serverInfo(String name,String address) {
        var server=new net.minecraft.client.network.ServerInfo(name,address,net.minecraft.client.network.ServerInfo.ServerType.OTHER);
        server.setResourcePackPolicy(net.minecraft.client.network.ServerInfo.ResourcePackPolicy.ENABLED);
        return server;
    }
    private static boolean shared() {return "shared".equals(System.getProperty("link.mode"));}
    static void tick(MinecraftClient client) {
        if(shared()) {
            if(!sharedRequested && client.world==null && client.getOverlay()==null
                    && !(client.currentScreen instanceof net.minecraft.client.gui.screen.multiplayer.ConnectScreen)) {
                int port=Integer.getInteger("link.relayPort",0);
                String remote=System.getProperty("link.server","");
                if(port>0 && port<65536 && ServerAddress.isValid(remote)) {
                    sharedRequested=true;
                    net.minecraft.client.gui.screen.multiplayer.ConnectScreen.connect(
                            new net.minecraft.client.gui.screen.TitleScreen(),client,new ServerAddress("127.0.0.1",port),
                            serverInfo("SafeMode: "+remote,remote),false,null);
                }
            }
            if(host() && client.player!=null && client.world!=null) {
                var p=client.player;var velocity=p.getVelocity();
                link.send("STATE "+p.getX()+" "+p.getY()+" "+p.getZ()+" "+p.getYaw()+" "+p.getPitch()+" "+velocity.x+" "+velocity.y+" "+velocity.z+" "+(p.isOnGround()?1:0));
            } else if(follower() && client.player!=null && client.world!=null) {
                var o=client.options;
                for(var key:java.util.List.of(o.forwardKey,o.backKey,o.leftKey,o.rightKey,o.jumpKey,o.sneakKey,o.sprintKey,o.attackKey,o.useKey))key.setPressed(false);
                keysBlocked=true;
                if(sharedState!=null) {
                    var v=sharedState;
                    client.player.setPosition(v[0],v[1],v[2]);client.player.setYaw((float)v[3]);client.player.setPitch((float)v[4]);
                    client.player.setVelocity(v[5],v[6],v[7]);client.player.setOnGround(v[8]!=0);
                }
            }
        }
        if(!follower())return;
        long now=System.nanoTime();
        if(now>=nextPromotionAt && hostGone(now)) {
            nextPromotionAt=now+java.util.concurrent.TimeUnit.SECONDS.toNanos(1);
            promote(client);
            return;
        }
        flushChat(client);
        if(connectingTo!=null && client.world==null && client.getNetworkHandler()==null
                && !(client.currentScreen instanceof net.minecraft.client.gui.screen.multiplayer.ConnectScreen)) {
            connectingTo=null;pendingChat.clear();
        }
    }
    private static void lostHost(MinecraftClient client) {
        if(follower())hostLostAt=System.nanoTime();
    }
    private static boolean hostGone(long now) {
        long pid=Long.getLong("link.hostPid",0L);
        long started=Long.getLong("link.hostStarted",0L);
        if(pid>0) {
            var owner=ProcessHandle.of(pid);
            return owner.isEmpty() || !owner.get().isAlive()
                    || started>0 && !owner.get().info().startInstant().map(time->time.toEpochMilli()==started).orElse(false);
        }
        // Manual -Dlink.role/port without a PID: a free listening port arbitrates promotion after an established link fails.
        return hostLostAt>0 && now-hostLostAt>=java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(500);
    }
    private static void promote(MinecraftClient client) {
        String previousPid=System.getProperty("link.hostPid","");
        String previousStarted=System.getProperty("link.hostStarted","");
        System.setProperty("link.role","host");
        try {
            start(client);
            System.setProperty("link.promoted","true");
        }catch(RuntimeException unavailable) {
            System.setProperty("link.role","follower");
            System.setProperty("link.hostPid",previousPid);System.setProperty("link.hostStarted",previousStarted);
            try { start(client); }catch(RuntimeException ignored){}
        }
    }

    private static void leave(MinecraftClient client) {
        connectingTo=null;pendingChat.clear();
        if(client.currentScreen instanceof net.minecraft.client.gui.screen.multiplayer.ConnectScreen connecting) {
            // This screen owns its pending socket. Clearing the world alone does not cancel its connector thread.
            try {
                synchronized(connecting) {
                    for(java.lang.reflect.Field field:connecting.getClass().getDeclaredFields()) {
                        if(field.getType()==boolean.class && java.lang.reflect.Modifier.isVolatile(field.getModifiers())) {
                            field.setAccessible(true);field.setBoolean(connecting,true);
                        } else if(field.getType()==net.minecraft.network.ClientConnection.class) {
                            field.setAccessible(true);
                            var connection=(net.minecraft.network.ClientConnection)field.get(connecting);
                            if(connection!=null)connection.disconnect(net.minecraft.text.Text.literal("SafeMode: host left"));
                        } else if(io.netty.channel.ChannelFuture.class.isAssignableFrom(field.getType())) {
                            field.setAccessible(true);
                            var future=(io.netty.channel.ChannelFuture)field.get(connecting);
                            if(future!=null)future.cancel(true);
                        }
                    }
                }
            }catch(ReflectiveOperationException failure) { System.setProperty("link.error","Cannot cancel pending connection: "+failure); }
        }
        if(client.getNetworkHandler()!=null)client.getNetworkHandler().getConnection().disconnect(net.minecraft.text.Text.literal("SafeMode: host left"));
        client.disconnect(new net.minecraft.client.gui.screen.TitleScreen(),false);
        System.clearProperty("link.target");
    }
    static void stop(boolean stoppingClient) {
        generation++;
        Link current=link;link=null;

        if(current!=null) { current.close();retired.add(current); }
        if(keysBlocked) {
            var client=MinecraftClient.getInstance();var o=client.options;
            for(var key:java.util.List.of(o.forwardKey,o.backKey,o.leftKey,o.rightKey,o.jumpKey,o.sneakKey,o.sprintKey,o.attackKey,o.useKey))
                key.setPressed(FriendsFeature.physicallyPressed(client,key));
        }
        keysBlocked=false;sharedState=null;sharedEstablished=false;
        connectingTo=null;pendingChat.clear();hostLostAt=0;
        System.setProperty("link.state","OFF");
    }
    static void awaitStopped()throws InterruptedException {
        for(Link old:retired)old.awaitStopped(1500);
        retired.clear();
    }
}
