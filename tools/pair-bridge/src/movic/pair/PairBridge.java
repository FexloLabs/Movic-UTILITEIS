package movic.pair;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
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
    private Connection connection;
    private long configStamp=-1;
    private int ticks;
    private boolean requested,blocked;
    @Override public void onInitializeClient() {
        System.setProperty("pair.bridge.ready","true");
        System.setProperty("pair.fullMod",Boolean.toString(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("movic")));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->{
            Connection c=connection;if(c!=null&&c.active==c.slot)c.send("LEAVE");
            System.setProperty("link.world","false");
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client->{if(connection!=null)connection.close();});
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
        if(c.leave){c.leave=false;if(mc.getNetworkHandler()!=null)mc.getNetworkHandler().getConnection().disconnect(net.minecraft.text.Text.literal("SafeMode: main left"));mc.disconnect(new TitleScreen(),false);}
        if(c.connected && c.active>=0 && !requested && mc.world==null && mc.getOverlay()==null && !(mc.currentScreen instanceof ConnectScreen)) {
            requested=true;
            ConnectScreen.connect(new TitleScreen(),mc,new ServerAddress("127.0.0.1",c.relay),new ServerInfo("SafeMode: "+c.server,c.server,ServerInfo.ServerType.OTHER),false,null);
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
    private void load(MinecraftClient mc) {
        Path cfg=mc.runDirectory.toPath().resolve("pair-connection.properties");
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
        volatile boolean closed,connected,leave;volatile int active=-1;volatile double[] pose;
        volatile Socket socket;
        Connection(Properties p) {
            slot=Integer.parseInt(p.getProperty("slot"));port=Integer.parseInt(p.getProperty("control"));relay=Integer.parseInt(p.getProperty("relay"));
            token=p.getProperty("token");server=p.getProperty("server");
            if(slot<0||slot>1||port<1||port>65535||relay<1||relay>65535||token==null||!token.matches("[a-f0-9]{48}")||!ServerAddress.isValid(server))throw new IllegalArgumentException("Invalid pair configuration");
        }
        void start(){daemon("Pair-Bridge",this::run);}
        void run() {
            while(!closed) {
                try(Socket peer=new Socket()) {
                    socket=peer;peer.connect(new InetSocketAddress("127.0.0.1",port),1000);peer.setTcpNoDelay(true);peer.setSoTimeout(5000);
                    var output=new BufferedWriter(new OutputStreamWriter(peer.getOutputStream(),StandardCharsets.UTF_8));
                    output.write("AUTH "+token+"\nCLIENT "+slot+" "+ProcessHandle.current().pid()+" "+ProcessHandle.current().info().startInstant().orElseThrow().toEpochMilli()+"\n");output.flush();
                    outgoing.clear();
                    daemon("Pair-Bridge-Write",()->{
                        try{while(!closed&&!peer.isClosed()){String line=outgoing.poll(1,TimeUnit.SECONDS);if(line!=null){output.write(line);output.write('\n');output.flush();}}}
                        catch(Exception ignored){}finally{try{peer.close();}catch(IOException ignored){}}
                    });
                    var input=new BufferedReader(new InputStreamReader(peer.getInputStream(),StandardCharsets.UTF_8));
                    while(!closed) {
                        String event=line(input);
                        if(event.startsWith("ACTIVE ")) {int role=Integer.parseInt(event.substring(7));if(role<0||role>1)throw new IOException("Invalid active slot");if(active!=role)pose=null;active=role;connected=true;}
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
