import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
public class PairLifecycleMinecraftE2E {
 static Path work,root;static long host,follower,service;static Process owner;
 public static void main(String[] args)throws Exception {
  if(args[0].equals("owner")){owner(args);return;}
  work=Path.of(args[2]).toAbsolutePath();
  Path run=Files.createDirectories(work.resolve("lifecycle-"+System.currentTimeMillis()));
  String java=Path.of(System.getProperty("java.home"),"bin","java.exe").toString();
  owner=new ProcessBuilder(java,"--add-modules","jdk.attach","-cp",System.getProperty("java.class.path"),"PairLifecycleMinecraftE2E","owner",args[0],Path.of(args[1]).toAbsolutePath().toString(),run.toString(),Path.of(args[3]).toAbsolutePath().toString(),work.resolve("server").toString())
    .redirectErrorStream(true).redirectOutput(run.resolve("owner.log").toFile()).start();
  try {
   await("owner launches pair",30,()->Files.exists(run.resolve("pair.properties")));
   Properties p=read(run.resolve("pair.properties"));root=Path.of(p.getProperty("root"));host=Long.parseLong(p.getProperty("host"));follower=Long.parseLong(p.getProperty("follower"));service=Long.parseLong(p.getProperty("service"));
   await("both windows in same world",180,()->world("host")&&world("follower"));
   check(state("host").getProperty("name").equals(state("follower").getProperty("name")),"same nickname");
   check(state("host").getProperty("fullMod").equals("true")&&state("follower").getProperty("fullMod").equals("false"),"Movic only in first window");
   check(state("follower").getProperty("bridge").equals("true")&&state("follower").getProperty("agent").equals("false"),"backup has bridge, no Movic agent available");
   check(state("host").getProperty("players").equals("1")&&state("follower").getProperty("players").equals("1"),"one upstream player");
   final String chat="LifecycleHost_"+System.currentTimeMillis();command("host","1|CHAT|"+chat);await("first window chat",15,()->logged(chat));
   Files.writeString(run.resolve("control"),"SWITCH1");
   await("manual takeover to clean window",15,()->role("follower","host")&&role("host","follower"));
   double before=Double.parseDouble(state("follower").getProperty("x"));command("follower","2|MOVE|3");
   await("Movic window mirrors clean active movement",15,()->Double.parseDouble(state("follower").getProperty("x","0"))>before+2.5&&Math.abs(Double.parseDouble(state("host").getProperty("x","1000"))-Double.parseDouble(state("follower").getProperty("x","0")))<.1);
   final String cleanChat="LifecycleClean_"+System.currentTimeMillis();command("follower","3|CHAT|"+cleanChat);await("clean active chat",15,()->logged(cleanChat));
   Files.writeString(run.resolve("control"),"SWITCH0");await("switch back to Movic",15,()->role("host","host")&&role("follower","follower"));
   owner.destroyForcibly();owner.waitFor(10,TimeUnit.SECONDS);
   await("injector closed: Movic stopped, clean backup takes over",15,()->!alive(host)&&alive(follower)&&alive(service)&&world("follower")&&role("follower","host"));
   final String after="LifecycleAfterClose_"+System.currentTimeMillis();command("follower","4|CHAT|"+after);await("chat works after injector close",15,()->logged(after));
   Thread.sleep(17000);check(world("follower")&&alive(follower)&&alive(service),"keepalive after injector exit");
   try(var lines=Files.lines(work.resolve("server/logs/latest.log"))){check(lines.filter(line->line.contains("logged in")&&line.contains("[/")).count()==1,"one upstream login, no reconnect");}
   command("follower","5|EXIT|");await("remaining window and detached relay exit",20,()->!alive(follower)&&!alive(service));
   System.out.println("PASS: two real clients, Movic only in first, backup without Movic agent, manual switch both directions, movement/chat, forced injector exit, uninterrupted backup session and keepalive");
  }finally{owner.destroyForcibly();for(long pid:new long[]{host,follower,service})if(pid>0)ProcessHandle.of(pid).ifPresent(ProcessHandle::destroy);}
 }
 static void owner(String[] args)throws Exception {
  Path run=Path.of(args[3]);var found=SafeModeLauncher.discover(Long.parseLong(args[1]),Path.of(args[2]));
  Path mods=Files.createDirectories(run.resolve("template/mods"));
  try(var files=Files.list(found.sourceGameDir().resolve("mods"))){Path api=files.filter(p->p.getFileName().toString().startsWith("fabric-api-")).findFirst().orElseThrow();Files.copy(api,mods.resolve(api.getFileName()));}
  Files.copy(Path.of(args[4]),mods.resolve("pair-probe.jar"));Path jar=run.resolve("MovicFor5.jar");Files.copy(Path.of(args[2]),jar);
  var spec=new SafeModeLauncher.LaunchSpec(found.javaExecutable(),found.classpath(),found.natives(),mods.getParent(),found.assetsDir(),found.assetIndex(),jar,found.mainClass());
  Properties server=read(Path.of(args[5]).resolve("server.properties"));
  var pair=SafeModeLauncher.launchSharedPair(spec,run.resolve("pair"),SafeModeLauncher.discoverName(Long.parseLong(args[1]),found.sourceGameDir()),"127.0.0.1:"+server.getProperty("server-port"));
  Properties result=new Properties();result.setProperty("host",Long.toString(pair.host().pid()));result.setProperty("follower",Long.toString(pair.follower().pid()));result.setProperty("service",Long.toString(SafeModeLauncher.lastRemote.process.pid()));result.setProperty("root",pair.root().toString());
  try(var out=Files.newOutputStream(run.resolve("pair.properties.tmp"))){result.store(out,null);}Files.move(run.resolve("pair.properties.tmp"),run.resolve("pair.properties"),StandardCopyOption.ATOMIC_MOVE);
  String previous="";
  while(true){Path command=run.resolve("control");if(Files.exists(command)){String next=Files.readString(command);if(!next.equals(previous)){previous=next;SafeModeLauncher.switchShared(next.equals("SWITCH1")?1:0);}}Thread.sleep(50);}
 }
 static Properties read(Path path){Properties p=new Properties();try(var in=Files.newInputStream(path)){p.load(in);}catch(Exception ignored){}return p;}
 static Properties state(String role){return read(root.resolve(role+"/pair-test-state"));}
 static boolean world(String role){return state(role).getProperty("world","false").equals("true");}
 static boolean role(String slot,String role){return state(slot).getProperty("role","").equals(role);}
 static boolean alive(long pid){return pid>0&&ProcessHandle.of(pid).filter(ProcessHandle::isAlive).isPresent();}
 static void command(String slot,String text)throws Exception{Files.writeString(root.resolve(slot+"/pair-test-command"),text);}
 static boolean logged(String text){try(var lines=Files.lines(work.resolve("server/logs/latest.log"))){return lines.anyMatch(l->l.contains(text));}catch(Exception ignored){return false;}}
 interface Test{boolean get()throws Exception;}
 static void await(String label,int seconds,Test test)throws Exception {
  long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds),next=0;
  while(System.nanoTime()<end){if(test.get()){System.out.println("OK: "+label);return;}if(System.nanoTime()>next){System.out.println("Waiting: "+label);next=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);}Thread.sleep(100);}
  throw new AssertionError("Timeout: "+label+"; root="+root);
 }
 static void check(boolean value,String text){if(!value)throw new AssertionError(text);}
}
