import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
public class PairServiceSmoke {
 public static void main(String[] args)throws Exception {
  if(args.length>0&&args[0].equals("child")){Thread.sleep(120000);return;}
  if(args.length>0&&args[0].equals("owner")) {
   Path root=Path.of(args[1]);Path java=Path.of(System.getProperty("java.home"),"bin","java.exe");
   var remote=PairRemote.start(java,root,"127.0.0.1:9","PairTest");
   Process first=new ProcessBuilder(java.toString(),"-cp",System.getProperty("java.class.path"),"PairServiceSmoke","child").start();
   Process second=new ProcessBuilder(java.toString(),"-cp",System.getProperty("java.class.path"),"PairServiceSmoke","child").start();
   try {
    remote.register(0,first.pid());remote.register(1,second.pid());
    if(!remote.command("STATUS").equals("ACTIVE 0"))throw new AssertionError("initial active");
    if(!remote.command("SWITCH 1").equals("NOT_READY"))throw new AssertionError("switch allowed before PLAY");
    Properties state=new Properties();state.setProperty("host",Long.toString(first.pid()));state.setProperty("follower",Long.toString(second.pid()));state.setProperty("service",Long.toString(remote.process.pid()));
    try(var out=Files.newOutputStream(root.resolve("children.properties"))){state.store(out,null);}Thread.sleep(120000);
   }catch(Throwable failure){first.destroy();second.destroy();remote.stop();throw failure;}
   return;
  }
  Path root=Files.createTempDirectory("pair-lifecycle-");String java=Path.of(System.getProperty("java.home"),"bin","java.exe").toString();
  Process owner=new ProcessBuilder(java,"-cp",System.getProperty("java.class.path"),"PairServiceSmoke","owner",root.toString()).redirectErrorStream(true).redirectOutput(root.resolve("owner.log").toFile()).start();
  long host=0,follower=0,service=0;
  try {
   Path children=root.resolve("children.properties");long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
   while(!Files.exists(children)&&System.nanoTime()<deadline&&owner.isAlive())Thread.sleep(50);
   if(!Files.exists(children))throw new AssertionError("owner startup: "+Files.readString(root.resolve("owner.log")));
   Properties state=new Properties();try(var in=Files.newInputStream(children)){state.load(in);}
   host=Long.parseLong(state.getProperty("host"));follower=Long.parseLong(state.getProperty("follower"));service=Long.parseLong(state.getProperty("service"));
   owner.destroyForcibly();owner.waitFor(5,TimeUnit.SECONDS);
   deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);while(alive(host)&&System.nanoTime()<deadline)Thread.sleep(50);
   if(alive(host)||!alive(follower)||!alive(service))throw new AssertionError("owner close must stop only Movic child and retain backup/service");
   ProcessHandle.of(follower).orElseThrow().destroy();
   deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);while(alive(service)&&System.nanoTime()<deadline)Thread.sleep(50);
   if(alive(service))throw new AssertionError("service must exit after last child");
   System.out.println("PASS: detached worker, no switch before PLAY, forced injector exit stops only Movic child, backup survives, worker exits after last game");
  }finally{owner.destroyForcibly();for(long pid:new long[]{host,follower,service})if(pid>0)ProcessHandle.of(pid).ifPresent(ProcessHandle::destroy);}
 }
 static boolean alive(long pid){return ProcessHandle.of(pid).filter(ProcessHandle::isAlive).isPresent();}
}
