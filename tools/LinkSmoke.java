package me.flashyreese.mods.sodiumextra.compat;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
public class LinkSmoke {
 public static void main(String[] args)throws Exception {
  int port;try(var reserve=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){port=reserve.getLocalPort();}
  var events=new LinkedBlockingQueue<String>();var state=new AtomicReference<String>();var lost=new CountDownLatch(1);
  Link follower=new Link(Link.Role.FOLLOWER,port,"secret",events::add,lost::countDown,x->{});
  Link host=new Link(Link.Role.HOST,port,"secret",x->{throw new AssertionError("follower sent host event");},()->{},state::set);
  Link replacement=null;
  try {
   follower.start();Thread.sleep(150);host.send("JOIN play.example:25567");host.start();
   check("JOIN play.example:25567".equals(events.poll(5,TimeUnit.SECONDS)),"retry + exact remote server replay");
   host.send("CHAT привет");check("CHAT привет".equals(events.poll(2,TimeUnit.SECONDS)),"UTF-8 chat");
   follower.send("CHAT never");check(events.poll(100,TimeUnit.MILLISECONDS)==null,"no follower forwarding");
   host.send("LEAVE");check("LEAVE".equals(events.poll(2,TimeUnit.SECONDS)),"leave");
   boolean rejected=false;try{host.send("CHAT invalid\nLEAVE");}catch(IllegalArgumentException expected){rejected=true;}check(rejected,"newline injection rejected");
   follower.close();follower.awaitStopped(1000);
   long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
   while(!"LISTENING".equals(state.get())&&System.nanoTime()<deadline)Thread.sleep(25);
   check("LISTENING".equals(state.get()),"host survives follower close");
   try(Link wrong=new Link(Link.Role.FOLLOWER,port,"wrong",events::add,()->{},x->{})) {
    wrong.start();check(events.poll(250,TimeUnit.MILLISECONDS)==null,"wrong handshake rejected");
   }
   replacement=new Link(Link.Role.FOLLOWER,port,"secret",events::add,lost::countDown,x->{});
   replacement.start();check("LEAVE".equals(events.poll(5,TimeUnit.SECONDS)),"replacement follower reconnects");
   host.close();host.awaitStopped(1000);check(lost.await(3,TimeUnit.SECONDS),"host EOF notifies follower");
  }finally {
   host.close();follower.close();if(replacement!=null){replacement.close();replacement.awaitStopped(1000);}
   host.awaitStopped(1000);follower.awaitStopped(1000);
  }
  try(Link reused=new Link(Link.Role.HOST,port,"secret",x->{},()->{},x->{})){reused.start();}
  System.out.println("PASS: retry, JOIN remote address, UTF-8 CHAT, LEAVE, role guard, handshake, follower failure, host EOF, port reuse");
 }
 static void check(boolean test,String message){if(!test)throw new AssertionError(message);}
}
