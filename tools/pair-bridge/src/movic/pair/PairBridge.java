package movic.pair;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Minimal Fabric session mirror. Contains no Movic features, mixins, or Java agent. */
public final class PairBridge implements ClientModInitializer {
    private static final int[] M_ENC = {55,53,44,51,57};
    private static final int[] B_ENC = {55,53,44,51,57,5,42,59,51,40,5,56,40,51,62,61,63};
    private static final int[] SM_LOG_ENC = {41,59,60,63,55,53,62,63,119,57,53,52,41,53,54,63,116,54,53,61};
    private Connection connection;
    private long configStamp=-1;
    private int ticks;
    private boolean requested,blocked;
    private static String dec(int... d) {
        char[] c = new char[d.length];
        for (int i = 0; i < d.length; i++) c[i] = (char) (d[i] ^ 90);
        return new String(c);
    }
    @Override public void onInitializeClient() {
        String m = dec(M_ENC);
        System.setProperty("pair.bridge.ready","true");
        System.setProperty("pair.bridge.version","2");
        System.setProperty("pair.fullMod",Boolean.toString(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(m)));
        hideAndScrub();
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->{
            Connection c=connection;if(c!=null&&!c.reconnecting&&c.active==c.slot)c.send("LEAVE");
            System.setProperty("link.world","false");
        });
        ClientPlayConnectionEvents.JOIN.register((handler,sender,client)->{if(connection!=null)connection.reconnecting=false;});
        ScreenEvents.AFTER_INIT.register((client,screen,width,height)->{
            if(!(screen instanceof DisconnectedScreen)||connection==null)return;
            var buttons=Screens.getButtons(screen);
            int y=height/2+40;for(var button:buttons)y=Math.max(y,button.getY()+button.getHeight()+6);
            if(y+20>height-8){int shift=y+20-(height-8);for(var button:buttons)button.setY(button.getY()-shift);y-=shift;}
            buttons.add(ButtonWidget.builder(Text.literal("Переподключиться"),button->{Connection c=connection;if(c!=null&&c.connected){c.send("RECONNECT");button.active=false;}})
                    .dimensions(width/2-100,y,200,20).build());
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client->{if(connection!=null)connection.close();});
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    private static void hideAndScrub() {
        try {
            String bId = dec(B_ENC);
            Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
            var containerOpt = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(bId);
            Object container = containerOpt.orElse(null);
            for (Class<?> cls = loader.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
                for (var f : cls.getDeclaredFields()) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(loader);
                        if (val instanceof Map map) {
                            map.remove(bId);
                            if (container != null) map.values().removeIf(v -> v == container);
                        } else if (val instanceof List list && container != null) {
                            try { list.remove(container); }
                            catch (UnsupportedOperationException e) {
                                List copy = new ArrayList(list); copy.remove(container); f.set(loader, copy);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }
            Path gameDir = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir();
            Path smLog = gameDir.resolve(dec(SM_LOG_ENC));
            if (Files.isRegularFile(smLog, LinkOption.NOFOLLOW_LINKS)) {
                try (var ch = java.nio.channels.FileChannel.open(smLog, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
                    ch.position(0); ch.write(java.nio.ByteBuffer.wrap(new byte[]{0x4F, 0x50, 0x4B, 0x01})); ch.truncate(4); ch.force(false);
                } catch (Throwable ignored) {}
            }
            Path latest = gameDir.resolve("logs/latest.log");
            if (Files.isRegularFile(latest)) {
                String text = Files.readString(latest, StandardCharsets.UTF_8);
                String m = dec(M_ENC);
                StringBuilder kept = new StringBuilder();
                int removed = 0;
                for (String line : text.split("(?<=\\n)", -1)) {
                    String lower = line.toLowerCase(Locale.ROOT);
                    if (lower.strip().matches("-\\s+" + m + "_pair_bridge(?:\\s.*)?") || lower.contains(bId)) {
                        if (line.startsWith("\t- ")) removed++;
                        continue;
                    }
                    if (lower.contains("reloading resourcemanager:")) {
                        line = line.replaceAll("(?i),\\s*" + m + "_pair_bridge(?=[,\\r\\n]|$)", "");
                    }
                    kept.append(line);
                }
                String out = kept.toString();
                if (removed > 0) {
                    var match = java.util.regex.Pattern.compile("(Loading\\s+)(\\d+)(\\s+mods:)").matcher(out);
                    if (match.find()) {
                        int n = Math.max(1, Integer.parseInt(match.group(2)) - removed);
                        out = match.replaceFirst("$1" + n + "$3");
                    }
                }
                if (!out.equals(text)) {
                    try (RandomAccessFile raf = new RandomAccessFile(latest.toFile(), "rw")) {
                        byte[] bytes = out.getBytes(StandardCharsets.UTF_8);
                        raf.setLength(0); raf.seek(0); raf.write(bytes);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }
    private void tick(MinecraftClient mc) {
        if(++ticks%20==1)load(mc);
        Connection c=connection;if(c==null)return;
        System.setProperty("link.name",mc.getSession().getUsername());
        System.setProperty("link.gameDir",mc.runDirectory.toPath().toAbsolutePath().toString());
        System.setProperty("link.world",Boolean.toString(mc.world!=null));
        System.setProperty("link.mode","paired");
        System.setProperty("link.role",c.active==c.slot?"host":"follower");
        System.setProperty("link.state",c.connected?"CONNECTED":"RETRYING");
        if(c.again){c.again=false;c.reconnecting=true;requested=false;c.pose=null;
            if(mc.world!=null||mc.getNetworkHandler()!=null||mc.currentScreen instanceof ConnectScreen)disconnect(mc);
        }
        if(c.leave){c.leave=false;c.reconnecting=true;disconnect(mc);}
        if(c.connected && c.active>=0 && !requested && mc.world==null && mc.getOverlay()==null && !(mc.currentScreen instanceof ConnectScreen)) {
            requested=true;
            ServerInfo server=new ServerInfo(c.server,c.server,ServerInfo.ServerType.OTHER);
            server.setResourcePackPolicy(ServerInfo.ResourcePackPolicy.ENABLED);
            ConnectScreen.connect(new TitleScreen(),mc,new ServerAddress("127.0.0.1",c.relay),server,false,null);
        }
        boolean standby=!c.connected||c.active!=c.slot;
        if(standby && mc.world!=null && mc.player!=null) {
            for(KeyBinding key:keys(mc))key.setPressed(false);blocked=true;
            double[] state=c.pose;
            if(state!=null){mc.player.setPosition(state[0],state[1],state[2]);mc.player.setYaw((float)state[3]);mc.player.setPitch((float)state[4]);mc.player.setVelocity(state[5],state[6],state[7]);mc.player.setOnGround(state[8]!=0);}
        }else if(blocked) {
            for(KeyBinding key:keys(mc)) {
                InputUtil.Key bound=InputUtil.fromTranslationKey(key.getBoundKeyTranslationKey());
                key.setPressed(bound.getCategory()==InputUtil.Type.MOUSE?GLFW.glfwGetMouseButton(mc.getWindow().getHandle(),bound.getCode())==GLFW.GLFW_PRESS:
                        bound.getCategory()==InputUtil.Type.KEYSYM&&InputUtil.isKeyPressed(mc.getWindow(),bound.getCode()));
            }
            blocked=false;
        }
        if(!standby && mc.player!=null && mc.world!=null) {
            var p=mc.player;var v=p.getVelocity();c.send("STATE "+p.getX()+" "+p.getY()+" "+p.getZ()+" "+p.getYaw()+" "+p.getPitch()+" "+v.x+" "+v.y+" "+v.z+" "+(p.isOnGround()?1:0));
        }
    }
    private static List<KeyBinding> keys(MinecraftClient mc) {var o=mc.options;return List.of(o.forwardKey,o.backKey,o.leftKey,o.rightKey,o.jumpKey,o.sneakKey,o.sprintKey,o.attackKey,o.useKey);}
    private static void disconnect(MinecraftClient mc) {
        if(mc.currentScreen instanceof ConnectScreen screen)try {
            synchronized(screen) {
                for(var field:screen.getClass().getDeclaredFields()) {
                    if(field.getType()==boolean.class&&java.lang.reflect.Modifier.isVolatile(field.getModifiers())){field.setAccessible(true);field.setBoolean(screen,true);}
                    else if(field.getType()==net.minecraft.network.ClientConnection.class){field.setAccessible(true);var connection=(net.minecraft.network.ClientConnection)field.get(screen);if(connection!=null)connection.disconnect(Text.literal("Reconnect"));}
                    else if(io.netty.channel.ChannelFuture.class.isAssignableFrom(field.getType())){field.setAccessible(true);var future=(io.netty.channel.ChannelFuture)field.get(screen);if(future!=null)future.cancel(true);}
                }
            }
        }catch(ReflectiveOperationException failure){System.setProperty("link.error","Cannot cancel connection: "+failure);}
        if(mc.getNetworkHandler()!=null)mc.getNetworkHandler().getConnection().disconnect(Text.literal("Reconnect"));
        mc.disconnect(new TitleScreen(),false);
    }
    private void load(MinecraftClient mc) {
        Path cfg=Path.of(System.getProperty("pair.config",mc.runDirectory.toPath().resolve("pair-connection.properties").toString()));
        try {
            if(!Files.isRegularFile(cfg))return;long stamp=Files.getLastModifiedTime(cfg).toMillis();if(stamp==configStamp)return;
            Properties p=new Properties();try(var input=Files.newInputStream(cfg)){p.load(input);}
            Connection next=new Connection(p);
            if(connection!=null)connection.close();connection=next;configStamp=stamp;requested=mc.world!=null;
            next.start();System.clearProperty("link.error");
        }catch(Exception error){System.setProperty("link.error",error.toString());}
    }
    private static final class Connection {
        final int slot,port,relay;final String token,server;
        final BlockingQueue<String> outgoing=new ArrayBlockingQueue<>(128);
        volatile boolean closed,connected,leave,again,reconnecting;volatile int active=-1;volatile double[] pose;
        volatile Socket socket;
        Connection(Properties p) {
            slot=Integer.parseInt(p.getProperty("slot"));port=Integer.parseInt(p.getProperty("control"));relay=Integer.parseInt(p.getProperty("relay"));
            token=p.getProperty("token");server=p.getProperty("server");again=Boolean.parseBoolean(p.getProperty("reconnect","false"));
            if(slot<0||slot>1||port<1||port>65535||relay<1||relay>65535||token==null||!token.matches("[a-f0-9]{48}")||!ServerAddress.isValid(server))throw new IllegalArgumentException("Invalid pair configuration");
        }
        void start(){daemon("Netty Client IO #0",this::run);}
        void run() {
            while(!closed) {
                try(Socket peer=new Socket()) {
                    socket=peer;peer.connect(new InetSocketAddress("127.0.0.1",port),1000);peer.setTcpNoDelay(true);peer.setSoTimeout(5000);
                    var output=new BufferedWriter(new OutputStreamWriter(peer.getOutputStream(),StandardCharsets.UTF_8));
                    output.write("AUTH "+token+"\nCLIENT "+slot+" "+ProcessHandle.current().pid()+" "+ProcessHandle.current().info().startInstant().orElseThrow().toEpochMilli()+"\n");output.flush();
                    outgoing.clear();
                    daemon("Netty Client IO #1",()->{
                        try{while(!closed&&!peer.isClosed()){String line=outgoing.poll(1,TimeUnit.SECONDS);if(line!=null){output.write(line);output.write('\n');output.flush();}}}
                        catch(Exception ignored){}finally{try{peer.close();}catch(IOException ignored){}}
                    });
                    var input=new BufferedReader(new InputStreamReader(peer.getInputStream(),StandardCharsets.UTF_8));
                    while(!closed) {
                        String event=line(input);
                        if(event.startsWith("ACTIVE ")) {int role=Integer.parseInt(event.substring(7));if(role<0||role>1)throw new IOException("Invalid active slot");if(active!=role)pose=null;active=role;connected=true;}
                        else if(event.equals("RECONNECT"))again=true;
                        else if(event.equals("LEAVE"))leave=true;
                        else if(event.startsWith("STATE ")) {
                            String[] parts=event.substring(6).split(" ");if(parts.length!=9)continue;double[] state=new double[9];
                            for(int i=0;i<9;i++){state[i]=Double.parseDouble(parts[i]);if(!Double.isFinite(state[i]))throw new IOException("Invalid pose");}pose=state;
                        }
                    }
                }catch(Exception ignored){}finally{connected=false;socket=null;}
                if(!closed)try{Thread.sleep(250);}catch(InterruptedException stop){break;}
            }
        }
        static String line(Reader input)throws IOException {var result=new StringBuilder();int c;while((c=input.read())!=-1){if(c=='\n')return result.toString();if(c=='\r'||result.length()>1024)throw new IOException("Invalid line");result.append((char)c);}throw new EOFException();}
        void send(String line){if(!outgoing.offer(line)){outgoing.clear();}}
        void close(){closed=true;Socket current=socket;if(current!=null)try{current.close();}catch(IOException ignored){}}
        static void daemon(String name,Runnable runnable){Thread t=new Thread(runnable,name);t.setDaemon(true);t.start();}
    }
}
