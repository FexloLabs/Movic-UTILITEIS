import com.sun.tools.attach.VirtualMachine;
import java.nio.file.Path;
/** Applies the scoped repair to a user-selected Minecraft PID. */
public class ApplyExecutorRepair {
    public static void main(String[] args)throws Exception {
        VirtualMachine vm=VirtualMachine.attach(args[0]);
        try {
            vm.loadAgent(Path.of(args[1]).toAbsolutePath().toString());
            var properties=vm.getSystemProperties();
            System.out.println("Terminated executors repaired: "+properties.getProperty("movic.executorRepair.count"));
            System.out.println("Mod loader: "+properties.getProperty("injector.released.Movic.jar"));
            System.out.println(properties.getProperty("injector.logCleanup.Movic.jar"));
            System.out.println(properties.getProperty("movic.executorRepair.log"));
        } finally { vm.detach(); }
    }
}
