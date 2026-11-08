import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.*;
public class SafeModeTempCleanerSmoke {
 public static void main(String[] args)throws Exception {
  if(args.length>0&&args[0].equals("child")){Thread.sleep(120000);return;}
  Path root=Files.createTempDirectory("movic-temp-cleaner-test-").toRealPath();long now=System.currentTimeMillis();
  List<Path> old=new ArrayList<>();
  for(String name:List.of("movic-pair-bridge-111.jar","movic-pair-client-0-111.properties","movic-pair-client-1-112.properties.tmp","movic-pair-111.jar","movic-pair-111.jar.properties","movic-pair-111.jar.ready","movic-pair-111.jar.ready.tmp","movic-pair-111.jar.log"))old.add(old(root.resolve(name),now));
  Path bridge=old(root.resolve("movic-pair-bridge-222.jar"),now),config=old(root.resolve("movic-pair-client-1-222.properties"),now),worker=old(root.resolve("movic-pair-222.jar"),now);
  for(String suffix:List.of(".properties",".ready",".log"))old(worker.resolveSibling(worker.getFileName()+suffix),now);
  Path fresh=root.resolve("movic-pair-bridge-333.jar");Files.writeString(fresh,"new startup");
  Path unrelated=old(root.resolve("other-app.jar"),now),lookalike=old(root.resolve("movic-pair-bridge-not-ours.jar"),now);
  Path dir=Files.createDirectory(root.resolve("movic-pair-bridge-444.jar"));Files.writeString(dir.resolve("keep"),"keep");
  String javaExe=Path.of(System.getProperty("java.home"),"bin","java.exe").toString();
  Process process=new ProcessBuilder(javaExe,"-Dfabric.addMods="+bridge,"-Dpair.config="+config,"-cp",System.getProperty("java.class.path")+java.io.File.pathSeparator+worker,"SafeModeTempCleanerSmoke","child").start();
  try {
   Thread.sleep(200);Set<Path> active=ModInjector.activeSafeModeTemps(root);if(active==null)throw new AssertionError("Could not inspect active JVM");
   String result=ModInjector.cleanSafeModeTemps(root,active,now);
   for(Path file:old)if(!Files.exists(file)||!ModInjector.isEncryptedFile(file))throw new AssertionError("Orphan not encrypted in place: "+file);
   for(Path file:List.of(bridge,config,worker,worker.resolveSibling(worker.getFileName()+".properties"),fresh,unrelated,lookalike,dir.resolve("keep")))if(!Files.exists(file)||ModInjector.isEncryptedFile(file))throw new AssertionError("Live/unrelated data modified: "+file);
   if(!result.contains("зашифровано 8"))throw new AssertionError(result);
   System.out.println("PASS: orphan SafeMode files encrypted in place without deletion; real live JVM JAR/config/worker family, fresh startup files, unrelated files and directories preserved");
  }finally{process.destroyForcibly();}
 }
 static Path old(Path file,long now)throws Exception{Files.writeString(file,"fixture");Files.setLastModifiedTime(file,FileTime.fromMillis(now-120000));return file;}
}
