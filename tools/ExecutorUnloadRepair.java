import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** One-time repair for already terminated executors from older Movic versions. */
public final class ExecutorUnloadRepair {
    public static void agentmain(String args, Instrumentation instrumentation) throws Exception {
        int repaired=repair(instrumentation);
        System.setProperty("movic.executorRepair.count",Integer.toString(repaired));
        // Refresh the existing release status, then use the existing scoped log cleaner.
        movic.agent.MovicIsolatedAgent.agentmain("purge",instrumentation);
        java.nio.file.Path ownJar=java.nio.file.Path.of(ExecutorUnloadRepair.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        System.setProperty("movic.executorRepair.log",movic.agent.LatestLogCleaner.clean(instrumentation,ownJar));
    }
    private static int repair(Instrumentation instrumentation) throws Exception {
        // The old single-thread wrapper hides its terminated backing pool in java.base.
        instrumentation.redefineModule(ExecutorService.class.getModule(),Set.of(),Map.of(),
                Map.of("java.util.concurrent",Set.of(ExecutorUnloadRepair.class.getModule())),Set.of(),Map.of());
        int count=0;
        for(Class<?> type:instrumentation.getAllLoadedClasses()) {
            if(!type.getName().equals("me.flashyreese.mods.sodiumextra.compat.AncientDebrisScanner")
                    && !type.getName().equals("me.flashyreese.mods.sodiumextra.compat.FeatureConfiguration")) continue;
            ClassLoader loader=type.getClassLoader();
            if(loader==null || !loader.getClass().getName().equals("movic.agent.MovicIsolatedAgent$IsolatedModLoader")) continue;
            for(Field field:type.getDeclaredFields()) {
                if(!Modifier.isStatic(field.getModifiers()) || !ExecutorService.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                ExecutorService service=(ExecutorService)field.get(null);
                if(service==null || !service.isTerminated()) continue; // Never touch a running feature.
                for(int depth=0;depth<4;depth++) {
                    if(service instanceof ThreadPoolExecutor pool) {
                        pool.setThreadFactory(Executors.defaultThreadFactory());
                        pool.purge(); count++; break;
                    }
                    ExecutorService delegate=null;
                    for(Class<?> parent=service.getClass();parent!=null;parent=parent.getSuperclass())
                        for(Field inner:parent.getDeclaredFields())
                            if(!Modifier.isStatic(inner.getModifiers()) && ExecutorService.class.isAssignableFrom(inner.getType())) {
                                inner.setAccessible(true); delegate=(ExecutorService)inner.get(service); break;
                            }
                    if(delegate==null || delegate==service) break;
                    service=delegate;
                }
            }
        }
        return count;
    }
}
