import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.jar.*;
import com.sun.tools.attach.VirtualMachineDescriptor;
import com.sun.tools.attach.spi.AttachProvider;
public class LaunchDiscoverySmoke {
 public static void main(String[] args)throws Exception {
  Path root=Files.createTempDirectory("launch-discovery-тест ");Path game=Files.createDirectories(root.resolve("versions/zxc2")),assets=Files.createDirectories(root.resolve("assets/indexes"));
  Files.writeString(assets.resolve("29.json"),"{}");
  Path fabric=root.resolve("renamed-loader.jar"),minecraft=game.resolve("zxc2.jar");
  jar(fabric,Map.of("net/fabricmc/loader/impl/launch/knot/KnotClient.class",new byte[0]));
  jar(minecraft,Map.of("net/minecraft/client/main/Main.class",new byte[0],"version.json","{\"id\":\"1.21.11\",\"name\":\"1.21.11\"}".getBytes(StandardCharsets.UTF_8)));
  Properties p=new Properties();p.setProperty("user.dir",game.toString());p.setProperty("java.home",System.getProperty("java.home"));p.setProperty("java.class.path",fabric+java.io.File.pathSeparator+minecraft);
  p.setProperty("sun.java.command","net.fabricmc.loader.impl.launch.knot.KnotClient --version zxc2 --gameDir \""+game+"\" --assetsDir \""+assets.getParent()+"\" --assetIndex 29 --accessToken TEST_NOT_TO_COPY");
  var found=SafeModeLauncher.discover(p,Path.of("MovicFor5.jar"));
  check(found.sourceGameDir().equals(game)&&found.assetsDir().equals(assets.getParent())&&found.assetIndex().equals("29"),"renamed TLauncher game, quoted Unicode paths and asset arguments");
  check(!found.toString().contains("TEST_NOT_TO_COPY"),"authentication data not propagated");
  check(SafeModeLauncher.gameArgument("Main --assetIndex=29 --version=zxc2","assetIndex").equals("29"),"equals arguments");
  Path wrong=game.resolve("1.21.11.jar");jar(wrong,Map.of("net/minecraft/client/main/Main.class",new byte[0],"version.json","{\"id\":\"1.21.10\"}".getBytes(StandardCharsets.UTF_8)));
  p.setProperty("java.class.path",fabric+java.io.File.pathSeparator+wrong);boolean rejected=false;
  try{SafeModeLauncher.discover(p,Path.of("MovicFor5.jar"));}catch(java.io.IOException expected){rejected=expected.getMessage().contains("1.21.10");}check(rejected,"real wrong version rejected despite filename");
  p.setProperty("java.class.path",fabric+java.io.File.pathSeparator+minecraft);
  Path prism=Files.createDirectories(root.resolve("prism/instances/profile/minecraft"));Files.createDirectories(root.resolve("prism/assets/indexes"));Files.writeString(root.resolve("prism/assets/indexes/29.json"),"{}");
  Path metadata=Files.createDirectories(root.resolve("prism/meta/net.minecraft"));Files.writeString(metadata.resolve("1.21.11.json"),"{\"assetIndex\":{\"id\":\"29\"}}");
  p.setProperty("user.dir",prism.toString());p.setProperty("sun.java.command","org.prismlauncher.EntryPoint");
  found=SafeModeLauncher.discover(p,Path.of("MovicFor5.jar"));check(found.assetsDir().equals(root.resolve("prism/assets"))&&found.assetIndex().equals("29"),"Prism metadata fallback");
  AttachProvider provider=AttachProvider.providers().getFirst();
  check(!ModInjector.isMinecraft(new VirtualMachineDescriptor(provider,"1","org.tlauncher.tlauncher.rmo.TLauncher -starterConfig=C:/users/.minecraft/settings")),"TLauncher UI not a game");
  check(ModInjector.isMinecraft(new VirtualMachineDescriptor(provider,"2","net.fabricmc.loader.impl.launch.knot.KnotClient --version zxc2")),"actual Fabric client detected");
  System.out.println("PASS: renamed Minecraft/loader JARs, actual version validation, TLauncher arguments, quoted Unicode paths, Prism fallback, launcher filtering, no authentication propagation");
  if(args.length>0) {
   var live=SafeModeLauncher.discover(Long.parseLong(args[0]),Path.of(args[1]));
   System.out.println("PASS: live Fabric discovery, gameDir="+live.sourceGameDir()+", assetIndex="+live.assetIndex()+", assets="+live.assetsDir());
  }
 }
 static void jar(Path path,Map<String,byte[]> entries)throws Exception{try(var jar=new JarOutputStream(Files.newOutputStream(path))){for(var entry:entries.entrySet()){jar.putNextEntry(new JarEntry(entry.getKey()));jar.write(entry.getValue());jar.closeEntry();}}}
 static void check(boolean pass,String message){if(!pass)throw new AssertionError(message);}
}
