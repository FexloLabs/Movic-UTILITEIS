package me.flashyreese.mods.sodiumextra.compat;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** A bounded, authenticated, host-to-follower line protocol over IPv4 loopback only. */
public final class Link implements AutoCloseable {
    public enum Role { HOST, FOLLOWER }
    private final Role role;
    private final int port;
    private final String token;
    private final Consumer<String> receive;
    private final Runnable disconnected;
    private final Consumer<String> state;
    private final BlockingQueue<String> outgoing=new ArrayBlockingQueue<>(256);
    private volatile boolean closed;
    private volatile Socket peer;
    private volatile ServerSocket listener;
    private volatile String snapshot="LEAVE";
    private Thread worker;

    public Link(Role role,int port,String token,Consumer<String> receive,Runnable disconnected,Consumer<String> state) {
        if(port<1 || port>65535)throw new IllegalArgumentException("Link port must be 1–65535");
        if(token==null || token.length()>128 || token.indexOf('\n')>=0 || token.indexOf('\r')>=0)throw new IllegalArgumentException("Invalid link token");
        this.role=role;this.port=port;this.token=token;this.receive=receive;this.disconnected=disconnected;this.state=state;
    }
    public synchronized void start()throws IOException {
        if(worker!=null || closed)throw new IllegalStateException("Link already started or closed");
        if(role==Role.HOST) {
            ServerSocket server=new ServerSocket();
            server.setReuseAddress(true);
            try { server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),port),1); }
            catch(IOException failure) { server.close(); throw failure; }
            listener=server;
        }
        worker=new Thread(role==Role.HOST?this::hostLoop:this::followerLoop,"Movic-Link-"+role.name().toLowerCase(java.util.Locale.ROOT));
        worker.setDaemon(true);
        worker.setContextClassLoader(Link.class.getClassLoader().getParent());
        worker.start();
    }
    public void send(String line) {
        if(role!=Role.HOST || closed)return;
        if(!validEvent(line))throw new IllegalArgumentException("Invalid Link event");
        if(line.startsWith("JOIN ") || line.equals("LEAVE"))snapshot=line;
        if(!outgoing.offer(line)) {
            // Drop the congested connection; its replacement receives the latest JOIN/LEAVE snapshot.
            outgoing.clear();
            closePeer();
        }
    }
    public static boolean validEvent(String line) {
        if(line==null || line.indexOf('\r')>=0 || line.indexOf('\n')>=0)return false;
        return line.startsWith("STATE ") && line.length()<=512 || line.equals("LEAVE") || line.startsWith("JOIN ") && line.length()>5 && line.length()<=1029
                || line.startsWith("CHAT ") && line.length()>5 && line.length()<=261;
    }
    private void hostLoop() {
        state.accept("LISTENING");
        while(!closed) {
            try(Socket socket=listener.accept()) {
                peer=socket;
                if(closed)break;
                socket.setTcpNoDelay(true);socket.setSoTimeout(1500);
                BufferedReader input=reader(socket);
                if(!MessageDigest.isEqual(readLine(input,256).getBytes(StandardCharsets.UTF_8),("AUTH "+token).getBytes(StandardCharsets.UTF_8)))continue;
                BufferedWriter output=writer(socket);
                outgoing.clear();
                write(output,snapshot);
                state.accept("CONNECTED");
                while(!closed && !socket.isClosed()) {
                    String event=outgoing.poll(1,TimeUnit.SECONDS);
                    write(output,event==null?"PING":event);
                }
            }catch(InterruptedException interrupted) {
                Thread.currentThread().interrupt();break;
            }catch(IOException ignored) {
                if(!closed)state.accept("LISTENING");
            }finally { peer=null;if(!closed)state.accept("LISTENING"); }
        }
        state.accept("CLOSED");
    }
    private void followerLoop() {
        int delay=100;
        while(!closed) {
            boolean connected=false;
            try(Socket socket=new Socket()) {
                peer=socket;
                state.accept("CONNECTING");
                socket.connect(new InetSocketAddress("127.0.0.1",port),750);
                socket.setTcpNoDelay(true);socket.setSoTimeout(5000);
                BufferedWriter output=writer(socket);
                write(output,"AUTH "+token);
                BufferedReader input=reader(socket);
                while(!closed) {
                    String line=readLine(input,2048);
                    if(!connected) { connected=true;delay=100;state.accept("CONNECTED"); }
                    if(line.equals("PING"))continue;
                    if(!validEvent(line))throw new IOException("Invalid Link frame");
                    receive.accept(line);
                }
            }catch(IOException ignored) {
                if(!closed)state.accept("RETRYING");
            }finally {
                peer=null;
                if(connected && !closed)disconnected.run();
            }
            if(!closed)try { Thread.sleep(delay);delay=Math.min(1000,delay*2); }
            catch(InterruptedException interrupted) { Thread.currentThread().interrupt();break; }
        }
        state.accept("CLOSED");
    }
    private static String readLine(Reader reader,int limit)throws IOException {
        StringBuilder line=new StringBuilder();
        int next;
        while((next=reader.read())!=-1) {
            if(next=='\n')return line.toString();
            if(next=='\r' || line.length()>=limit)throw new IOException("Invalid or oversized Link line");
            line.append((char)next);
        }
        throw new EOFException();
    }
    private static BufferedReader reader(Socket socket)throws IOException {
        return new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8));
    }
    private static BufferedWriter writer(Socket socket)throws IOException {
        return new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(),StandardCharsets.UTF_8));
    }
    private static void write(BufferedWriter writer,String value)throws IOException {
        writer.write(value);writer.write('\n');writer.flush();
    }
    private void closePeer() {
        Socket socket=peer;
        if(socket!=null)try { socket.close(); }catch(IOException ignored){}
    }
    @Override public void close() {
        closed=true;
        ServerSocket server=listener;
        if(server!=null)try{server.close();}catch(IOException ignored){}
        closePeer();
        outgoing.clear();
        Thread thread=worker;
        if(thread!=null)thread.interrupt();
    }
    public void awaitStopped(long millis)throws InterruptedException {
        Thread thread=worker;
        if(thread!=null && thread!=Thread.currentThread())thread.join(millis);
    }
    public Role role(){return role;}
}
