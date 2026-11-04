import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
public class SafeModeFailoverE2E {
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
  pair=SafeModeLauncher.launchPair(spec,work.resolve("clients-"+System.currentTimeMillis()),"FEXLOLO","FEXLOLO2",SafeModeLauncher.freePort(),SafeModeLauncher.token());
  System.out.println("Pair launched: host="+pair.host().pid()+" follower="+pair.follower().pid()+" root="+pair.root());
  Files.writeString(work.resolve("last-pair-root"),pair.root().toString());
  try {
   await("both clients initialized",120,()->ready("host")&&ready("follower"));
   command("host","1|JOIN|"+address);
   await("host and follower join same server",90,()->world("host")&&world("follower"));
   check(state("host").getProperty("name").equals("FEXLOLO")&&state("follower").getProperty("name").equals("FEXLOLO2"),"distinct in-game sessions");
   pair.host().process().destroyForcibly();
   check(pair.host().process().waitFor(10,TimeUnit.SECONDS),"host ended");
   long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
   while(System.nanoTime()<deadline && !state("follower").getProperty("role","").equals("host")) {
    check(pair.follower().process().isAlive(),"follower survives original host");
    Thread.sleep(100);
   }
   check(pair.follower().process().isAlive() && state("follower").getProperty("role","").equals("host"),"follower promoted to host");
   check(world("follower"),"promoted host retains its server connection");
   String chat="PromotedHostProbe_"+System.currentTimeMillis();
   command("follower","2|CHAT|"+chat);
   long chatDeadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
   while(!chatLogged("FEXLOLO2",chat)&&System.nanoTime()<chatDeadline)Thread.sleep(100);
   check(chatLogged("FEXLOLO2",chat),"promoted host can send chat");
   command("follower","3|EXIT|");
   check(pair.follower().process().waitFor(20,TimeUnit.SECONDS),"surviving host exits normally");
   System.out.println("PASS: real host crash; follower stays alive and connected, becomes host, sends chat, exits normally");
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
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
