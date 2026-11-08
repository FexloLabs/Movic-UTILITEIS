import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.tools.ToolProvider;
public class ExistingClientFoldersSmoke {
 public static void main(String[] args)throws Exception {
  Path work=Files.createTempDirectory("existing-clients-тест-");Path fixture=Files.createDirectory(work.resolve("fixture"));
  String source="""
   import java.nio.file.*;import java.util.*;
   public class ExistingClientChild {
    public static void main(String[] args)throws Exception {
     String dir="";for(int i=0;i<args.length-1;i++)if(args[i].equals("--gameDir"))dir=args[i+1];
     Properties p=new Properties();p.setProperty("dir",Path.of(dir).toRealPath().toString());
     p.setProperty("mods",System.getProperty("fabric.addMods",""));p.setProperty("config",System.getProperty("pair.config",""));
     p.setProperty("options",Files.readString(Path.of(dir,"options.txt")));p.setProperty("rp",Files.readString(Path.of(dir,"resourcepacks","chosen.txt")));
     try(var out=Files.newOutputStream(Path.of(dir,"ready.tmp"))){p.store(out,null);}Files.move(Path.of(dir,"ready.tmp"),Path.of(dir,"ready"),StandardCopyOption.ATOMIC_MOVE);
     Thread.sleep(120000);
    }
   }
   """;
  Path javaFile=fixture.resolve("ExistingClientChild.java");Files.writeString(javaFile,source);
  if(ToolProvider.getSystemJavaCompiler().run(null,null,null,"-d",fixture.toString(),javaFile.toString())!=0)throw new AssertionError("fixture compile");
  Path first=Files.createDirectory(work.resolve("первый клиент")),second=Files.createDirectory(work.resolve("второй клиент"));
  for(Path dir:List.of(first,second)){Files.createDirectory(dir.resolve("mods"));Files.createDirectory(dir.resolve("resourcepacks"));Files.writeString(dir.resolve("options.txt"),dir.equals(first)?"FIRST_OPTIONS":"SECOND_OPTIONS");Files.writeString(dir.resolve("resourcepacks/chosen.txt"),dir.equals(first)?"FIRST_RP":"SECOND_RP");Files.writeString(dir.resolve("mods/keep.txt"),"PRESERVE");}
  Set<Path> before=directories(first,second);
  Path java=Path.of(System.getProperty("java.home"),"bin","java.exe");
  var spec=new SafeModeLauncher.LaunchSpec(java,fixture.toString(),"",fixture,fixture,"29",Path.of(args[0]).toAbsolutePath(),"ExistingClientChild");
  var pair=SafeModeLauncher.launchExistingShared(spec,first,second,"FEXLOLO","127.0.0.1:9");
  try {
   waitFor(first.resolve("ready"));waitFor(second.resolve("ready"));Properties a=read(first.resolve("ready")),b=read(second.resolve("ready"));
   check(a.getProperty("dir").equals(first.toRealPath().toString())&&b.getProperty("dir").equals(second.toRealPath().toString()),"existing gameDirs used directly");
   check(a.getProperty("options").equals("FIRST_OPTIONS")&&b.getProperty("options").equals("SECOND_OPTIONS"),"separate existing options");
   check(a.getProperty("rp").equals("FIRST_RP")&&b.getProperty("rp").equals("SECOND_RP"),"separate existing resource packs");
   check(a.getProperty("mods").contains(spec.modJar().toString())&&!b.getProperty("mods").contains(spec.modJar().toString()),"full Movic only first");
   check(!a.getProperty("config").startsWith(first.toString())&&!b.getProperty("config").startsWith(second.toString()),"control files outside gameDirs");
   check(directories(first,second).equals(before),"no new game directories");
   check(!Files.exists(first.resolve("mods/Movic.jar"))&&!Files.exists(second.resolve("mods/pair-bridge.jar")),"no mods copied into client folders");
   check(Files.readString(first.resolve("mods/keep.txt")).equals("PRESERVE")&&Files.readString(second.resolve("mods/keep.txt")).equals("PRESERVE"),"existing mods untouched");
   boolean same=false;try{SafeModeLauncher.launchExistingShared(spec,first,first,"FEXLOLO","127.0.0.1:9");}catch(java.io.IOException expected){same=true;}check(same,"same folder rejected");
   boolean mods=false;try{SafeModeLauncher.clientDirectory(first.resolve("mods"));}catch(java.io.IOException expected){mods=true;}check(mods,"mods subfolder rejected");
   Scanner input=new Scanner("\""+first+"\"\n");check(ModInjector.askClientDirectory(input,"").equals(first.toRealPath()),"quoted Unicode path");
   System.out.println("PASS: two existing client folders, own mods/options/resource packs preserved, no new game directories or copied mods, TEMP control files, only first loads Movic, validation and quoted Unicode paths");
  }finally{pair.host().process().destroyForcibly();pair.follower().process().destroyForcibly();SafeModeLauncher.lastRemote.stop();}
 }
 static Properties read(Path p)throws Exception{Properties result=new Properties();try(var in=Files.newInputStream(p)){result.load(in);}return result;}
 static Set<Path> directories(Path... roots)throws Exception{Set<Path> set=new HashSet<>();for(Path root:roots)try(var paths=Files.walk(root)){paths.filter(Files::isDirectory).forEach(set::add);}return set;}
 static void waitFor(Path p)throws Exception{long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);while(!Files.exists(p)&&System.nanoTime()<end)Thread.sleep(25);check(Files.exists(p),"child ready "+p);}
 static void check(boolean value,String text){if(!value)throw new AssertionError(text);}
}
