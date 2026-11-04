package movic.agent;

import java.lang.instrument.Instrumentation;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Permanent, game-independent bridge; feature classes live only in a disposable loader. */
public final class MovicIsolatedAgent {
    private static final String ENTRY = "me.flashyreese.mods.sodiumextra.compat.MovicInjectEntry";
    private static final String FEATURES = "me.flashyreese.mods.sodiumextra.compat.";
    private static final List<Bridge> BRIDGES = new ArrayList<>();
    private static Session session;
    private static WeakReference<ClassLoader> released;

    private MovicIsolatedAgent() {}

    public static synchronized void agentmain(String args, Instrumentation instrumentation) throws Exception {
        String[] linkArgs=args==null?new String[0]:args.split("\\|",-1);
        String command=args==null || args.isBlank()?"start":linkArgs[0].toLowerCase(java.util.Locale.ROOT);
        Path jar = Path.of(MovicIsolatedAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String marker = "injector.loaded." + jar.getFileName();
        String status = "injector.released." + jar.getFileName();
        switch (command) {
            case "link", "link-shared", "link-stop", "link-info" -> {
                if(command.equals("link-shared")) {
                    if(linkArgs.length!=7)throw new IllegalArgumentException("Invalid shared link configuration");
                    System.setProperty("link.mode","shared");System.setProperty("link.relayPort",linkArgs[5]);System.setProperty("link.server",linkArgs[6]);
                    String owner=linkArgs[4];linkArgs=new String[]{"link",linkArgs[1],linkArgs[2],linkArgs[3],"",owner};command="link";
                }else if(command.equals("link"))System.setProperty("link.mode","independent");
                if(command.equals("link")) {
                    if((linkArgs.length!=5 && linkArgs.length!=6) || !(linkArgs[1].equals("host")||linkArgs[1].equals("follower")))
                        throw new IllegalArgumentException("Expected link|host/follower|port|token|ownedPid@startTime");
                    int port=Integer.parseInt(linkArgs[2]);
                    if(port<1 || port>65535 || !linkArgs[3].matches("[a-f0-9]{16,128}"))throw new IllegalArgumentException("Invalid link configuration");
                    System.setProperty("link.role",linkArgs[1]);System.setProperty("link.port",linkArgs[2]);
                    System.setProperty("link.token",linkArgs[3]);System.setProperty("link.children",linkArgs[4]);
                    if(linkArgs.length==6) {
                        if(!linkArgs[5].matches("[0-9]+@[0-9]+"))throw new IllegalArgumentException("Invalid host identity");
                        String[] owner=linkArgs[5].split("@");
                        System.setProperty("link.hostPid",owner[0]);System.setProperty("link.hostStarted",owner[1]);
                    }
                }
                Class<?> entry=session==null?findInstalledEntry(instrumentation):session.entry;
                if(entry==null) { startSession(jar,instrumentation);entry=session.entry;System.setProperty(marker,"loaded"); }
                invoke(entry,command.equals("link")?"startLink":command.equals("link-stop")?"stopLink":"linkInfo");
            }
            case "start" -> {
                if (session == null) startSession(jar, instrumentation);
                else if (session.stopped) throw new IllegalStateException("Use purge before loading Movic again");
                System.setProperty(marker, "loaded");
                System.clearProperty(status);
            }
            case "unload" -> {
                if (session != null) {
                    invoke(session.entry, "stop");
                    session.stopped = true;
                } else rejectSharedEntry(instrumentation);
                System.clearProperty(marker);
            }
            case "purge" -> {
                if (session != null) releaseSession();
                else rejectSharedEntry(instrumentation);
                System.clearProperty(marker);
                awaitCollection();
                boolean pending = released != null && !released.refersTo(null);
                System.setProperty(status, released == null ? "not-loaded" : pending ? "pending" : "collected");
                String detail = "injector.releaseDetail." + jar.getFileName();
                if (pending) System.setProperty(detail, pendingReason());
                else System.clearProperty(detail);
                try {
                    System.setProperty("injector.logCleanup." + jar.getFileName(), LatestLogCleaner.clean(instrumentation, jar));
                } catch (LinkageError | RuntimeException auxiliaryFailure) {
                    // Release already succeeded; an optional post-release step must not report a failed agent.
                    System.setProperty("injector.logCleanup." + jar.getFileName(),
                            "Мод освобождён. Вспомогательная операция не выполнена: " + auxiliaryFailure);
                }
            }
            default -> throw new IllegalArgumentException("Expected start, unload or purge");
        }
    }

    private static void awaitCollection() throws InterruptedException {
        if (released == null || released.refersTo(null)) return;
        // Let the client finish the cleanup task and the current render frame before a second request.
        System.gc();
        for (int attempt = 0; attempt < 30 && !released.refersTo(null); attempt++) {
            Thread.sleep(50);
            if (attempt == 9) System.gc();
        }
    }

    private static String pendingReason() {
        List<String> flags = java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments();
        if (flags.contains("-XX:+DisableExplicitGC")) return "JVM игнорирует запрос GC: -XX:+DisableExplicitGC. Очистка произойдёт по решению JVM.";
        if (flags.contains("-XX:-ClassUnloading")) return "Выгрузка классов запрещена флагом -XX:-ClassUnloading. Нужен перезапуск с разрешённой выгрузкой.";
        ClassLoader loader = released.get();
        if (loader == null) return "Загрузчик уже собран после проверки статуса; повтори пункт 4 для обновления.";
        List<String> threads = new ArrayList<>();
        for (var thread : Thread.getAllStackTraces().entrySet()) {
            boolean featureFrame = java.util.Arrays.stream(thread.getValue())
                    .anyMatch(frame -> frame.getClassName().startsWith(FEATURES));
            if (featureFrame || thread.getKey().getContextClassLoader() == loader) threads.add(thread.getKey().getName());
        }
        if (!threads.isEmpty()) return "Потоки ещё ссылаются на Movic: " + String.join(", ", threads) + ". Закрой открытый диалог профиля, если он есть.";
        return "Активные потоки Movic не обнаружены. GC отложен либо ссылка осталась в кеше игры/другого мода; конкретный объект не установлен.";
    }

    private static void startSession(Path jar, Instrumentation instrumentation) throws Exception {
        rejectSharedEntry(instrumentation);
        ClassLoader game = null;
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (type.getName().equals("net.minecraft.class_310")
                    || type.getName().equals("net.minecraft.client.MinecraftClient")) game = type.getClassLoader();
        }
        if (game == null) throw new IllegalStateException("Start Minecraft 1.21.11 with Fabric and Fabric API first");
        IsolatedModLoader loader = new IsolatedModLoader(jar.toUri().toURL(), game);
        Session candidate = new Session(loader);
        session = candidate;
        try {
            candidate.entry = Class.forName(ENTRY, true, loader);
            invoke(candidate.entry, "start");
        } catch (Throwable failure) {
            try { if (candidate.entry != null) invoke(candidate.entry, "dispose"); }
            catch (Throwable cleanup) {
                // Keep the session reachable so purge can retry failed resource cleanup.
                failure.addSuppressed(cleanup);
                candidate.stopped = true;
                throwFailure(failure);
            }
            detachBridges();
            loader.close();
            session = null;
            throwFailure(failure);
        }
    }

    private static Class<?> findInstalledEntry(Instrumentation instrumentation) {
        for(Class<?> type:instrumentation.getAllLoadedClasses())if(type.getName().equals(ENTRY) && !(type.getClassLoader() instanceof IsolatedModLoader))return type;
        return null;
    }

    private static void rejectSharedEntry(Instrumentation instrumentation) {
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (type.getName().equals(ENTRY) && !(type.getClassLoader() instanceof IsolatedModLoader)) {
                throw new IllegalStateException("Movic was loaded by the shared game loader. Restart Minecraft once and use the new JAR outside mods");
            }
        }
    }

    private static void releaseSession() throws Exception {
        Session old = session;
        invoke(old.entry, "dispose");
        detachBridges();
        old.loader.close();
        released = new WeakReference<>(old.loader);
        session = null;
    }

    private static void invoke(Class<?> entry, String method) throws Exception {
        try { entry.getMethod(method).invoke(null); }
        catch (InvocationTargetException failure) { throwFailure(failure.getCause()); }
    }

    private static void throwFailure(Throwable failure) throws Exception {
        if (failure instanceof Exception exception) throw exception;
        if (failure instanceof Error error) throw error;
        throw new IllegalStateException(failure);
    }

    /** Fabric retains this proxy, whose handler can drop the feature listener completely. */
    public static Object wrap(Object event, Class<?> callback, Object listener, Object fallback) {
        synchronized (BRIDGES) {
            for (Bridge bridge : BRIDGES) {
                if (bridge.event == event && bridge.callback == callback && bridge.attach(listener)) return bridge.proxy;
            }
            Bridge bridge = new Bridge(event, callback, listener, fallback);
            BRIDGES.add(bridge);
            return bridge.proxy;
        }
    }

    /** Keeps a single permanent registry entry, replacing only its detachable callback on reload. */
    public static void registerOnce(Class<?> callback, Object listener, Object fallback,
                                    java.util.function.Consumer<Object> registration) {
        synchronized (BRIDGES) {
            Object proxy = wrap(null, callback, listener, fallback);
            for (Bridge bridge : BRIDGES) if (bridge.proxy == proxy) {
                if (!bridge.registered) {
                    try {
                        registration.accept(proxy);
                        bridge.registered = true;
                    } catch (RuntimeException | Error failure) {
                        bridge.detach();
                        throw failure;
                    }
                }
                return;
            }
            throw new IllegalStateException("Callback bridge unavailable");
        }
    }

    public static void register(Object event, Class<?> callback, Object listener, Object fallback) {
        synchronized (BRIDGES) {
            for (Bridge bridge : BRIDGES) {
                if (bridge.event == event && bridge.callback == callback && bridge.attach(listener)) return;
            }
            Bridge bridge = new Bridge(event, callback, listener, fallback);
            try {
                Class<?> api = Class.forName("net.fabricmc.fabric.api.event.Event", false, callback.getClassLoader());
                api.getMethod("register", Object.class).invoke(event, bridge.proxy);
                BRIDGES.add(bridge);
            } catch (ReflectiveOperationException failure) {
                bridge.detach();
                throw new IllegalStateException("Cannot register Fabric callback", failure);
            }
        }
    }

    private static void detachBridges() {
        synchronized (BRIDGES) { for (Bridge bridge : BRIDGES) bridge.detach(); }
    }

    private static final class Bridge implements InvocationHandler {
        final Object event;
        final Class<?> callback;
        final Object proxy;
        final Object fallback;
        private Object target;
        private boolean registered;
        Bridge(Object event, Class<?> callback, Object target, Object fallback) {
            this.event = event;
            this.callback = callback;
            this.target = target;
            this.fallback = fallback;
            proxy = Proxy.newProxyInstance(callback.getClassLoader(), new Class<?>[]{callback}, this);
        }
        synchronized boolean attach(Object listener) {
            if (target != null) return false;
            target = listener;
            return true;
        }
        synchronized void detach() { target = null; }
        public synchronized Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getDeclaringClass() == Object.class) return switch (method.getName()) {
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> "Movic callback bridge";
            };
            if (target == null) return fallback;
            try { return method.invoke(target, args); }
            catch (InvocationTargetException failure) { throw failure.getCause(); }
        }
    }

    private static final class Session {
        final IsolatedModLoader loader;
        Class<?> entry;
        boolean stopped;
        Session(IsolatedModLoader loader) { this.loader = loader; }
    }

    private static final class IsolatedModLoader extends URLClassLoader {
        IsolatedModLoader(URL jar, ClassLoader game) { super(new URL[]{jar}, game); }
        @Override protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("movic.agent.")) return ClassLoader.getSystemClassLoader().loadClass(name);
            if (!name.startsWith(FEATURES)) return super.loadClass(name, resolve);
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) loaded = findClass(name);
            if (resolve) resolveClass(loaded);
            return loaded;
        }
        @Override public URL getResource(String name) {
            URL own = findResource(name);
            return own != null ? own : super.getResource(name);
        }
    }
}
