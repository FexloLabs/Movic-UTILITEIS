import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.tools.ToolProvider;
public class SafeModeLaunchSmoke {
 public static void main(String[] args)throws Exception {
  Path work=Files.createTempDirectory("pair-launch-тест ").toAbsolutePath();
  Path fixture=Files.createDirectories(work.resolve("fixture"));
  String source="""
   import java.nio.file.*;
   public class PairChild {
    public static void main(String[] args)throws Exception {
     String name="",dir="";
     for(int i=0;i<args.length-1;i++){if(args[i].equals("--username"))name=args[i+1];if(args[i].equals("--gameDir"))dir=args[i+1];}
     Files.writeString(Path.of(dir,"ready.tmp"),name+Character.toString(10)+ProcessHandle.current().pid()+Character.toString(10)+System.getProperty("link.role"));
     Files.move(Path.of(dir,"ready.tmp"),Path.of(dir,"ready"),StandardCopyOption.ATOMIC_MOVE);
     Thread.sleep(120000);
    }
   }
   """;
  Path javaFile=fixture.resolve("PairChild.java");Files.writeString(javaFile,source);
  if(ToolProvider.getSystemJavaCompiler().run(null,null,null,"-encoding","UTF-8","-d",fixture.toString(),javaFile.toString())!=0)throw new AssertionError("fixture compilation");
  Path template=Files.createDirectory(work.resolve("template")),assets=Files.createDirectory(work.resolve("assets"));
  Path javaExe=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").startsWith("Windows")?"java.exe":"java");
  var spec=new SafeModeLauncher.LaunchSpec(javaExe,fixture.toString(),"",template,assets,"29",Path.of(args[0]).toAbsolutePath(),"PairChild");
  var pair=SafeModeLauncher.launchPair(spec,work.resolve("пара"),"FEXLOLO","FEXLOLO2",SafeModeLauncher.freePort(),SafeModeLauncher.token());
  try {
   waitFor(pair.root().resolve("host/ready"));waitFor(pair.root().resolve("follower/ready"));
   check(pair.host().pid()!=pair.follower().pid(),"distinct PIDs");
   check(Files.readString(pair.root().resolve("host/ready")).startsWith("FEXLOLO\n"),"host name");
   check(Files.readString(pair.root().resolve("follower/ready")).startsWith("FEXLOLO2\n"),"follower name");

   pair.follower().process().destroy();pair.follower().process().waitFor(5,TimeUnit.SECONDS);
   check(pair.host().process().isAlive(),"host survives follower death");
  }finally{pair.host().process().destroy();pair.follower().process().destroy();}
  var second=SafeModeLauncher.launchPair(spec,work.resolve("second"),"FEXLOLO","FEXLOLO2",SafeModeLauncher.freePort(),SafeModeLauncher.token());
  try {
   waitFor(second.root().resolve("host/ready"));waitFor(second.root().resolve("follower/ready"));
   second.host().process().destroy();
   second.host().process().waitFor(5,TimeUnit.SECONDS);
   long elected=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
   while(SafeModeLauncher.hostPid!=second.follower().pid() && System.nanoTime()<elected)Thread.sleep(20);
   check(second.follower().process().isAlive() && SafeModeLauncher.hostPid==second.follower().pid(),"surviving follower becomes current main PID");
  }finally{second.host().process().destroy();second.follower().process().destroy();}
  boolean rejected=false;
  try{SafeModeLauncher.launchPair(spec,work.resolve("same"),"FEXLOLO","fexlolo",12345,"token");}catch(IllegalArgumentException expected){rejected=true;}
  check(rejected,"duplicate names rejected");
  System.out.println("PASS: ProcessBuilder pair, separate Unicode gameDirs/names/PIDs, surviving main PID, both failure directions, duplicate-name guard");
 }
 static void waitFor(Path path)throws Exception {long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);while(!Files.exists(path)&&System.nanoTime()<end)Thread.sleep(20);check(Files.exists(path),"child ready: "+path);}
 static void check(boolean test,String message){if(!test)throw new AssertionError(message);}
}
