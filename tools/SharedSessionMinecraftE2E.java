import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
public class SharedSessionMinecraftE2E {
 static Path work;
 static SafeModeLauncher.Pair pair;
 public static void main(String[] args)throws Exception {
  work=Path.of(args[2]).toAbsolutePath();
  var discovered=SafeModeLauncher.discover(Long.parseLong(args[0]),Path.of(args[1]));
  Path template=Files.createDirectories(work.resolve("template/mods"));
  try(var files=Files.list(discovered.sourceGameDir().resolve("mods"))) {
   Path api=files.filter(p->p.getFileName().toString().startsWith("fabric-api-")).findFirst().orElseThrow();
   Files.copy(api,template.resolve(api.getFileName()),StandardCopyOption.REPLACE_EXISTING);
  }
  Files.copy(Path.of(args[3]),template.resolve("pair-probe.jar"),StandardCopyOption.REPLACE_EXISTING);
  Path agentCopy=work.resolve("pair-agent.jar");Files.copy(Path.of(args[1]),agentCopy,StandardCopyOption.REPLACE_EXISTING);
  var spec=new SafeModeLauncher.LaunchSpec(discovered.javaExecutable(),discovered.classpath(),discovered.natives(),
          template.getParent(),discovered.assetsDir(),discovered.assetIndex(),agentCopy,discovered.mainClass());
  Properties server=new Properties();try(var input=Files.newInputStream(work.resolve("server/server.properties"))){server.load(input);}
  String address="127.0.0.1:"+server.getProperty("server-port");
  String nickname=SafeModeLauncher.discoverName(Long.parseLong(args[0]),discovered.sourceGameDir());
  long loginBaseline=loginCount(nickname);
  pair=SafeModeLauncher.launchSharedPair(spec,work.resolve("shared-"+System.currentTimeMillis()),nickname,address);
  System.out.println("Pair launched: host="+pair.host().pid()+" follower="+pair.follower().pid()+" root="+pair.root());
  Files.writeString(work.resolve("last-pair-root"),pair.root().toString());
  try {
   await("both clients initialized",120,()->ready("host")&&ready("follower"));
   await("both same-name windows simultaneously in world",90,()->world("host")&&world("follower"));
   check(state("host").getProperty("name").equals(nickname)&&state("follower").getProperty("name").equals(nickname),"both sessions use original main nickname");
   check(state("host").getProperty("players").equals("1")&&state("follower").getProperty("players").equals("1"),"server sees one player");
   String chat="SharedHostProbe_"+System.currentTimeMillis();
   command("host","2|CHAT|"+chat);
   await("active window chat",20,()->chatLogged(nickname,chat));
   double originalX=Double.parseDouble(state("host").getProperty("x"));
   command("host","3|MOVE|3");
   await("backup follows actual active movement",15,()->Double.parseDouble(state("host").getProperty("x","0"))>originalX+2.5
           && Math.abs(Double.parseDouble(state("host").getProperty("x","0"))-Double.parseDouble(state("follower").getProperty("x","1000")))<.1);
   command("host","3b|LEAVE|");
   await("shared LEAVE returns both windows to menu",20,()->!world("host")&&!world("follower"));
   SafeModeLauncher.attachSharedPair(pair.host().pid(),pair.follower().pid(),agentCopy,address);
   await("same-name existing-PID shared relink",40,()->world("host")&&world("follower"));
   pair.host().process().destroyForcibly();
   check(pair.host().process().waitFor(10,TimeUnit.SECONDS),"host ended");
   long promoted=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
   while(System.nanoTime()<promoted&&!state("follower").getProperty("role","").equals("host")){check(pair.follower().process().isAlive(),"backup survives");Thread.sleep(100);}
   check(world("follower")&&state("follower").getProperty("role","").equals("host"),"backup takes over the same upstream session");
   String second="SharedTakeoverProbe_"+System.currentTimeMillis();
   command("follower","4|CHAT|"+second);
   long sent=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
   while(!chatLogged(nickname,second)&&System.nanoTime()<sent)Thread.sleep(100);
   check(chatLogged(nickname,second),"chat works after takeover");
   Thread.sleep(17000);
   check(pair.follower().process().isAlive()&&world("follower"),"upstream keepalive survives takeover");
   long logins;
   try(var lines=Files.lines(work.resolve("server/logs/latest.log"))){logins=lines.filter(line->line.contains(nickname+"[/")&&line.contains("logged in")).count();}
   check(logins-loginBaseline==2,"one upstream login per session; observed "+(logins-loginBaseline));
   command("follower","5|EXIT|");
   check(pair.follower().process().waitFor(20,TimeUnit.SECONDS),"last window exits");
   System.out.println("PASS: two real same-name clients simultaneously online, one upstream per session, shared world/position/chat, PID relink, crash takeover and keepalive");
  }finally {
   if(pair.host().process().isAlive())pair.host().process().destroy();
   if(pair.follower().process().isAlive())pair.follower().process().destroy();
  }
 }
 static Properties state(String role) {
  Properties p=new Properties();try(var in=Files.newInputStream(pair.root().resolve(role+"/pair-test-state"))){p.load(in);}catch(Exception ignored){}return p;
 }
 static boolean ready(String role){return !state(role).getProperty("name","").isBlank();}
 static boolean world(String role){return state(role).getProperty("world","false").equals("true");}
 static void command(String role,String value)throws Exception{Files.writeString(pair.root().resolve(role+"/pair-test-command"),value);}
 static boolean chatLogged(String name,String text) {
  try(var lines=Files.lines(work.resolve("server/logs/latest.log"))){return lines.anyMatch(line->line.contains("<"+name+">")&&line.contains(text));}
  catch(Exception ignored){return false;}
 }
 interface Test {boolean get()throws Exception;}
 static void await(String label,int seconds,Test test)throws Exception {
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);long next=0;
  while(System.nanoTime()<deadline) {
   if(!pair.host().process().isAlive() || !pair.follower().process().isAlive())throw new AssertionError(label+": client exited; logs in "+pair.root());
   if(test.get()){System.out.println("OK: "+label);return;}
   if(System.nanoTime()>next){System.out.println("Waiting: "+label+" [host="+state("host").getProperty("link","starting")+", follower="+state("follower").getProperty("link","starting")+"]");next=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);}
   Thread.sleep(100);
  }
  throw new AssertionError("Timeout: "+label+"; host="+state("host")+" follower="+state("follower"));
 }
 static long loginCount(String name) {
  try(var lines=Files.lines(work.resolve("server/logs/latest.log"))){return lines.filter(line->line.contains(name+"[/")&&line.contains("logged in")).count();}
  catch(Exception ignored){return 0;}
 }
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
