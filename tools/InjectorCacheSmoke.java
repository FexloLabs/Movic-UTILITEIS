import java.nio.file.*;
import java.util.*;
public class InjectorCacheSmoke {
 public static void main(String[] args)throws Exception {
  Path root=Files.createTempDirectory("movic-cache-test-").toAbsolutePath().normalize();
  Path old=root.resolve("a".repeat(64)),active=root.resolve("b".repeat(64)),current=root.resolve("c".repeat(64)),foreign=root.resolve("unrelated");
  for(Path folder:List.of(old,active,current,foreign)){Files.createDirectories(folder.resolve("runtime/bin"));Files.writeString(folder.resolve("runtime/bin/java.exe"),"fixture");}
  String result=ModInjector.cleanInjectorCaches(root,Set.of(active),current);
  if(Files.exists(old)||!Files.exists(active.resolve("runtime/bin/java.exe"))||!Files.exists(foreign.resolve("runtime/bin/java.exe"))||!Files.exists(current.resolve("cleanup-on-exit")))throw new AssertionError(result);
  if(!result.contains("удалено 1")||!result.contains("занято 2"))throw new AssertionError(result);
  System.out.println("PASS: inactive cache deleted; active/current/foreign data preserved; current cache deferred");
 }
}
