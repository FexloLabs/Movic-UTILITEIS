package me.flashyreese.mods.sodiumextra.compat;

import java.util.concurrent.*;

/** Explicitly owned executors, without the JDK single-thread wrapper's global Cleaner registration. */
final class FeatureExecutors {
    private FeatureExecutors() {}
    static ThreadPoolExecutor worker(String name) {
        return new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>(),factory(name));
    }
    static ScheduledThreadPoolExecutor scheduled(String name) {
        ScheduledThreadPoolExecutor executor=new ScheduledThreadPoolExecutor(1,factory(name));
        executor.setRemoveOnCancelPolicy(true);
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        executor.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
        return executor;
    }
    private static ThreadFactory factory(String name) {
        return task -> {
            Thread thread=new Thread(task,name);
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            // Do not inherit a disposable feature loader from a caller.
            ClassLoader owner=FeatureExecutors.class.getClassLoader();
            thread.setContextClassLoader(owner.getClass().getName().equals("movic.agent.MovicIsolatedAgent$IsolatedModLoader")
                    ? owner.getParent() : owner);
            return thread;
        };
    }
    static void stop(ThreadPoolExecutor executor) {
        executor.shutdownNow();
        // Drop our lambda even if another component still holds the terminated executor.
        executor.setThreadFactory(Executors.defaultThreadFactory());
    }
}
