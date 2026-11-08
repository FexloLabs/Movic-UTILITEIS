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
    private static final int[] PKG_ENC = {55,63,116,60,54,59,41,50,35,40,63,63,41,63,116,55,53,62,41,116,41,53,62,51,47,55,63,34,46,40,59,116,57,53,55,42,59,46,116};
    private static final int[] CLS_ENC = {23,53,44,51,57,19,52,48,63,57,46,31,52,46,40,35};
    private static final int[] AGT_ENC = {55,53,44,51,57,116,59,61,63,52,46,116};
    private static final List<Bridge> BRIDGES = new ArrayList<>();
    private static Session session;
    private static WeakReference<ClassLoader> released;

    private MovicIsolatedAgent() {}

    private static String dec(int... d) {
        char[] c = new char[d.length];
        for (int i = 0; i < d.length; i++) c[i] = (char) (d[i] ^ 90);
        return new String(c);
    }

    private static String entryName() {
        return dec(PKG_ENC) + dec(CLS_ENC);
    }

    private static String featuresPrefix() {
        return dec(PKG_ENC);
    }

    private static String agentPrefix() {
        return dec(AGT_ENC);
    }

    public static synchronized void agentmain(String args, Instrumentation instrumentation) throws Exception {
        String[] linkArgs=args==null?new String[0]:args.split("\\|",-1);
        String command=args==null || args.isBlank()?"start":linkArgs[0].toLowerCase(java.util.Locale.ROOT);
        String overrideJar = System.getProperty("movic.agent.jar");
        Path jar = overrideJar != null && !overrideJar.isBlank()
                ? Path.of(overrideJar)
                : Path.of(MovicIsolatedAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI());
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
                // An explicit injector path requests a fresh load of that selected JAR.
                if (session != null && overrideJar != null && !overrideJar.isBlank()) releaseSession();
                if (session == null) startSession(jar, instrumentation);
                else if (session.stopped) throw new IllegalStateException("Use purge before loading again");
                System.setProperty(marker, "loaded");
                System.clearProperty(status);
            }
            case "unload" -> {
                if (session != null) {
                    invoke(session.entry, "stop");
                    session.stopped = true;
                } else {
                    Class<?> installed = findInstalledEntry(instrumentation);
                    if (installed != null) invoke(installed, "stop");
                }
                System.clearProperty(marker);
            }
            case "clean-logs" -> {
                System.setProperty("injector.logCleanup."+jar.getFileName(),LatestLogCleaner.clean(instrumentation,jar));
            }
            case "clear-props" -> {
                System.clearProperty(marker);
                System.clearProperty(status);
                System.clearProperty("injector.releaseDetail." + jar.getFileName());
                System.clearProperty("injector.logCleanup." + jar.getFileName());
                for (String key : new ArrayList<>(System.getProperties().stringPropertyNames())) {
                    if (key.startsWith("injector.") || key.startsWith("link.")) {
                        System.clearProperty(key);
                    }
                }
                try { LatestLogCleaner.clean(instrumentation, jar); } catch (Throwable ignored) {}
                closeAgentJarHandle(instrumentation, jar);
            }
            case "purge" -> {
                Class<?> installed = session == null ? findInstalledEntry(instrumentation) : null;
                if (session != null) {
                    releaseSession();
                } else if (installed != null) {
                    try {
                        invoke(installed, "dispose");
                    } catch (IllegalStateException legacy) {
                        invoke(installed, "stop");
                    }
                    detachBridges();
                }
                System.clearProperty(marker);
                if (released != null && !released.refersTo(null)) {
                    closeAgentJarHandle(instrumentation, null);
                }
                awaitCollection();
                if (released != null && !released.refersTo(null)) {
                    closeAgentJarHandle(instrumentation, null);
                    awaitCollection();
                }
                boolean pending = released != null && !released.refersTo(null);
                System.setProperty(status, installed != null ? "shared" : released == null ? "not-loaded" : pending ? "pending" : "collected");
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

    private static void closeAgentJarHandle(Instrumentation instrumentation, Path jar) {
        if (jar == null) {
            if (Boolean.getBoolean("smoke.pin")) return;
            try {
                ClassLoader loader = released != null ? released.get() : null;
                if (loader == null || instrumentation == null) return;
                detachBridges();
                Module base = Object.class.getModule();
                Module self = MovicIsolatedAgent.class.getModule();
                if (base.isNamed() && self != null) {
                    instrumentation.redefineModule(
                            base,
                            java.util.Set.of(),
                            java.util.Map.of(),
                            java.util.Map.of(
                                    "jdk.internal.misc", java.util.Set.of(self),
                                    "jdk.internal.loader", java.util.Set.of(self)
                            ),
                            java.util.Set.of(),
                            java.util.Map.of()
                    );
                }
                Field uf = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
                uf.setAccessible(true);
                sun.misc.Unsafe unsafe = (sun.misc.Unsafe) uf.get(null);
                Field iuf = sun.misc.Unsafe.class.getDeclaredField("theInternalUnsafe");
                iuf.setAccessible(true);
                Object internalUnsafe = iuf.get(null);
                Method objOffsetMethod = internalUnsafe.getClass().getMethod("objectFieldOffset", Field.class);
                Method staticOffsetMethod = internalUnsafe.getClass().getMethod("staticFieldOffset", Field.class);
                Method staticBaseMethod = internalUnsafe.getClass().getMethod("staticFieldBase", Field.class);

                URLClassLoader tempLoader = null;
                long ucpOffset = -1L;
                if (loader instanceof URLClassLoader ucl) {
                    try {
                        Field ucpField = URLClassLoader.class.getDeclaredField("ucp");
                        ucpOffset = (long) objOffsetMethod.invoke(internalUnsafe, ucpField);
                        URL[] urls = ucl.getURLs();
                        if (urls == null || urls.length == 0) {
                            String propJar = System.getProperty("movic.agent.jar");
                            if (propJar != null && !propJar.isBlank()) {
                                urls = new URL[]{Path.of(propJar).toUri().toURL()};
                            }
                        }
                        if (urls != null && urls.length > 0) {
                            tempLoader = new URLClassLoader(urls, null);
                            unsafe.putObject(ucl, ucpOffset, unsafe.getObject(tempLoader, ucpOffset));
                        }
                    } catch (Throwable ignored) {}
                }

                Class<?>[] allClasses = instrumentation.getAllLoadedClasses();
                for (Class<?> cls : allClasses) {
                    if (cls == null || cls.getClassLoader() != loader) continue;
                    Field[] fields;
                    try {
                        fields = cls.getDeclaredFields();
                    } catch (Throwable ignored) {
                        continue;
                    }
                    for (Field f : fields) {
                        try {
                            if (!Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                            Object sb = staticBaseMethod.invoke(internalUnsafe, f);
                            long so = (long) staticOffsetMethod.invoke(internalUnsafe, f);
                            unsafe.putObject(sb, so, null);
                        } catch (Throwable ignored) {}
                    }
                }

                java.util.Set<Object> visited = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>(65536));
                java.util.ArrayDeque<Object> queue = new java.util.ArrayDeque<>(65536);
                visited.add(released);
                visited.add(loader);
                visited.add(BRIDGES);
                if (tempLoader != null) visited.add(tempLoader);
                for (Thread t : Thread.getAllStackTraces().keySet()) {
                    if (t == null) continue;
                    if (t.getContextClassLoader() == loader) {
                        t.setContextClassLoader(loader.getParent());
                    }
                    if (visited.add(t)) queue.add(t);
                    ThreadGroup tg = t.getThreadGroup();
                    while (tg != null) {
                        if (visited.add(tg)) queue.add(tg);
                        tg = tg.getParent();
                    }
                }
                for (Class<?> cls : allClasses) {
                    if (cls == null || cls == MovicIsolatedAgent.class || cls == sun.misc.Unsafe.class
                            || cls == internalUnsafe.getClass() || cls.getClassLoader() == loader) continue;
                    Field[] fields;
                    try {
                        fields = cls.getDeclaredFields();
                    } catch (Throwable ignored) {
                        continue;
                    }
                    for (Field f : fields) {
                        try {
                            if (!Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                            Object baseObj = staticBaseMethod.invoke(internalUnsafe, f);
                            long offset = (long) staticOffsetMethod.invoke(internalUnsafe, f);
                            Object val = unsafe.getObject(baseObj, offset);
                            if (val == null) continue;
                            boolean inside = val == loader
                                    || val.getClass().getClassLoader() == loader
                                    || (val instanceof Class<?> vc && vc.getClassLoader() == loader)
                                    || (val instanceof Member m && m.getDeclaringClass().getClassLoader() == loader)
                                    || (val instanceof java.security.ProtectionDomain pd && pd.getClassLoader() == loader);
                            if (inside) {
                                unsafe.putObject(baseObj, offset, null);
                            } else if (!(val instanceof String || val instanceof Class<?> || val instanceof Number
                                    || val instanceof Boolean || val instanceof Character) && visited.add(val)) {
                                queue.add(val);
                            }
                        } catch (Throwable ignored) {}
                    }
                }
                java.util.IdentityHashMap<Class<?>, long[]> offsetCache = new java.util.IdentityHashMap<>(4096);
                while (!queue.isEmpty()) {
                    Object cur = queue.poll();
                    if (cur == null) continue;
                    try {
                        Class<?> type = cur.getClass();
                        if (type.isArray()) {
                            if (type.getComponentType().isPrimitive()) continue;
                            Object[] arr = (Object[]) cur;
                            for (int i = 0; i < arr.length; i++) {
                                Object elem = arr[i];
                                if (elem == null) continue;
                                boolean inside = elem == loader
                                        || elem.getClass().getClassLoader() == loader
                                        || (elem instanceof Class<?> ec && ec.getClassLoader() == loader)
                                        || (elem instanceof Member m && m.getDeclaringClass().getClassLoader() == loader)
                                        || (elem instanceof java.security.ProtectionDomain pd && pd.getClassLoader() == loader);
                                if (inside) {
                                    arr[i] = null;
                                } else if (!(elem instanceof String || elem instanceof Class<?> || elem instanceof Number
                                        || elem instanceof Boolean || elem instanceof Character) && visited.add(elem)) {
                                    queue.add(elem);
                                }
                            }
                            continue;
                        }
                        if (cur instanceof java.lang.ref.Reference<?> ref) {
                            if (cur == released) continue;
                            try {
                                Object target = ref.get();
                                if (target != null) {
                                    boolean inside = target == loader
                                            || target.getClass().getClassLoader() == loader
                                            || (target instanceof Class<?> tc && tc.getClassLoader() == loader)
                                            || (target instanceof Member m && m.getDeclaringClass().getClassLoader() == loader)
                                            || (target instanceof java.security.ProtectionDomain pd && pd.getClassLoader() == loader);
                                    if (inside) {
                                        ref.clear();
                                    } else if (!(target instanceof String || target instanceof Class<?> || target instanceof Number
                                            || target instanceof Boolean || target instanceof Character) && visited.add(target)) {
                                        queue.add(target);
                                    }
                                }
                            } catch (Throwable ignored) {}
                        }
                        if (cur instanceof java.util.Collection<?> col) {
                            try {
                                List<Object> removeList = null;
                                for (Object item : col) {
                                    if (item == null) continue;
                                    if (item == loader || item.getClass().getClassLoader() == loader
                                            || (item instanceof Class<?> ic && ic.getClassLoader() == loader)
                                            || (item instanceof Member m && m.getDeclaringClass().getClassLoader() == loader)) {
                                        if (removeList == null) removeList = new ArrayList<>();
                                        removeList.add(item);
                                    }
                                }
                                if (removeList != null) col.removeAll(removeList);
                            } catch (Throwable ignored) {}
                        } else if (cur instanceof java.util.Map<?, ?> map) {
                            try {
                                List<Object> removeKeys = null;
                                for (var entry : map.entrySet()) {
                                    if (entry == null) continue;
                                    Object k = entry.getKey();
                                    Object v = entry.getValue();
                                    boolean kIn = k != null && (k == loader || k.getClass().getClassLoader() == loader
                                            || (k instanceof Class<?> kc && kc.getClassLoader() == loader)
                                            || (k instanceof Member km && km.getDeclaringClass().getClassLoader() == loader));
                                    boolean vIn = v != null && (v == loader || v.getClass().getClassLoader() == loader
                                            || (v instanceof Class<?> vc && vc.getClassLoader() == loader)
                                            || (v instanceof Member vm && vm.getDeclaringClass().getClassLoader() == loader));
                                    if (kIn || vIn) {
                                        if (removeKeys == null) removeKeys = new ArrayList<>();
                                        removeKeys.add(k);
                                    }
                                }
                                if (removeKeys != null) {
                                    for (Object k : removeKeys) map.remove(k);
                                }
                            } catch (Throwable ignored) {}
                        }
                        String tn = type.getName();
                        if (tn.startsWith("com.mojang.datafixers.") || tn.startsWith("com.ibm.icu.")
                                || tn.startsWith("org.joml.") || tn.startsWith("net.minecraft.world.chunk.")) {
                            continue;
                        }
                        long[] offsets = offsetCache.get(type);
                        if (offsets == null) {
                            long[] tmp = new long[32];
                            int count = 0;
                            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                                if (c == java.lang.ref.Reference.class || c == Class.class) continue;
                                Field[] cFields;
                                try {
                                    cFields = c.getDeclaredFields();
                                } catch (Throwable ignored) {
                                    continue;
                                }
                                for (Field f : cFields) {
                                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                                    try {
                                        long off = (long) objOffsetMethod.invoke(internalUnsafe, f);
                                        if (count == tmp.length) tmp = java.util.Arrays.copyOf(tmp, tmp.length * 2);
                                        tmp[count++] = off;
                                    } catch (Throwable ignored) {}
                                }
                            }
                            offsets = java.util.Arrays.copyOf(tmp, count);
                            offsetCache.put(type, offsets);
                        }
                        for (int i = 0; i < offsets.length; i++) {
                            long off = offsets[i];
                            Object val = unsafe.getObject(cur, off);
                            if (val == null) continue;
                            boolean inside = val == loader
                                    || val.getClass().getClassLoader() == loader
                                    || (val instanceof Class<?> vc && vc.getClassLoader() == loader)
                                    || (val instanceof Member m && m.getDeclaringClass().getClassLoader() == loader)
                                    || (val instanceof java.security.ProtectionDomain pd && pd.getClassLoader() == loader);
                            if (inside) {
                                unsafe.putObject(cur, off, null);
                            } else if (!(val instanceof String || val instanceof Class<?> || val instanceof Number
                                    || val instanceof Boolean || val instanceof Character) && visited.add(val)) {
                                queue.add(val);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
                allClasses = instrumentation.getAllLoadedClasses();
                for (Class<?> cls : allClasses) {
                    if (cls == null || cls.getClassLoader() != loader) continue;
                    Field[] fields;
                    try {
                        fields = cls.getDeclaredFields();
                    } catch (Throwable ignored) {
                        continue;
                    }
                    for (Field f : fields) {
                        try {
                            if (!Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                            Object sb = staticBaseMethod.invoke(internalUnsafe, f);
                            long so = (long) staticOffsetMethod.invoke(internalUnsafe, f);
                            unsafe.putObject(sb, so, null);
                        } catch (Throwable ignored) {}
                    }
                }
                if (loader instanceof URLClassLoader ucl) {
                    try { ucl.close(); } catch (Throwable ignored) {}
                }
                if (tempLoader != null) {
                    try { tempLoader.close(); } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {
            }
            return;
        }
        try {
            Module base = Object.class.getModule();
            Module self = MovicIsolatedAgent.class.getModule();
            if (base.isNamed() && self != null && instrumentation != null) {
                instrumentation.redefineModule(
                        base,
                        java.util.Set.of(),
                        java.util.Map.of(),
                        java.util.Map.of("jdk.internal.loader", java.util.Set.of(self)),
                        java.util.Set.of(),
                        java.util.Map.of()
                );
            }
            String targetName = jar.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            String targetAbs = jar.toAbsolutePath().normalize().toString().toLowerCase(java.util.Locale.ROOT);
            closeLoaderJars(ClassLoader.getSystemClassLoader(), targetAbs, targetName,
                    java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
        } catch (Throwable ignored) {
        }
    }

    private static void closeLoaderJars(Object obj, String jarAbs, String jarName, java.util.Set<Object> visited) {
        if (obj == null || !visited.add(obj)) return;
        for (Class<?> cls = obj.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (Field f : cls.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(obj);
                    if (val == null) continue;
                    if (val instanceof java.util.jar.JarFile jf) {
                        boolean broken = false;
                        try { jf.size(); } catch (IllegalStateException closed) { broken = true; }
                        String n = jf.getName().toLowerCase(java.util.Locale.ROOT);
                        if (broken || n.contains(jarName) || n.equals(jarAbs) || n.contains("fabric-loader-bridge")) {
                            try { jf.close(); } catch (Throwable ignored) {}
                            try { f.set(obj, null); } catch (Throwable ignored) {}
                        }
                    } else if (val instanceof java.util.Collection<?> col) {
                        List<Object> removeItems = null;
                        for (Object item : new ArrayList<>(col)) {
                            if (item != null && (item.getClass().getName().contains("Loader")
                                    || item instanceof java.util.jar.JarFile)) {
                                closeLoaderJars(item, jarAbs, jarName, visited);
                                if (item.getClass().getName().contains("JarLoader")) {
                                    try {
                                        Field jfField = item.getClass().getDeclaredField("jar");
                                        jfField.setAccessible(true);
                                        if (jfField.get(item) == null) {
                                            if (removeItems == null) removeItems = new ArrayList<>();
                                            removeItems.add(item);
                                        }
                                    } catch (Throwable ignored) {}
                                }
                            }
                        }
                        if (removeItems != null) {
                            try { col.removeAll(removeItems); } catch (Throwable ignored) {}
                        }
                    } else {
                        String typeName = val.getClass().getName();
                        if (typeName.contains("ClassLoader") || typeName.contains("URLClassPath")
                                || typeName.contains("JarLoader")) {
                            closeLoaderJars(val, jarAbs, jarName, visited);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void awaitCollection() throws InterruptedException {
        if (released == null || released.refersTo(null)) return;
        // Let the client finish the cleanup task and the current render frame before a second request.
        System.gc();
        System.runFinalization();
        for (int attempt = 0; attempt < 30 && !released.refersTo(null); attempt++) {
            Thread.sleep(50);
            if (attempt == 4 || attempt == 9 || attempt == 19) {
                System.gc();
                System.runFinalization();
            }
        }
    }

    private static String pendingReason() {
        List<String> flags = java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments();
        if (flags.contains("-XX:+DisableExplicitGC")) return "JVM игнорирует запрос GC: -XX:+DisableExplicitGC. Очистка произойдёт по решению JVM.";
        if (flags.contains("-XX:-ClassUnloading")) return "Выгрузка классов запрещена флагом -XX:-ClassUnloading. Нужен перезапуск с разрешённой выгрузкой.";
        ClassLoader loader = released.get();
        if (loader == null) return "Загрузчик уже собран после проверки статуса; повтори пункт 4 для обновления.";
        String feat = featuresPrefix();
        List<String> threads = new ArrayList<>();
        for (var thread : Thread.getAllStackTraces().entrySet()) {
            boolean featureFrame = java.util.Arrays.stream(thread.getValue())
                    .anyMatch(frame -> frame.getClassName().startsWith(feat));
            if (featureFrame || thread.getKey().getContextClassLoader() == loader) threads.add(thread.getKey().getName());
        }
        if (!threads.isEmpty()) return "Потоки ещё удерживают загрузчик: " + String.join(", ", threads) + ". Закрой открытый диалог профиля, если он есть.";
        return "Активные потоки не обнаружены. GC отложен либо ссылка осталась в кеше игры/другого мода; конкретный объект не установлен.";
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
            candidate.entry = Class.forName(entryName(), true, loader);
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
        String entry = entryName();
        for(Class<?> type:instrumentation.getAllLoadedClasses())if(type.getName().equals(entry) && !(type.getClassLoader() instanceof IsolatedModLoader))return type;
        return null;
    }

    private static void rejectSharedEntry(Instrumentation instrumentation) {
        String entry = entryName();
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (type.getName().equals(entry) && !(type.getClassLoader() instanceof IsolatedModLoader)) {
                throw new IllegalStateException("Loaded by the shared game loader. Restart Minecraft once and use the JAR outside mods");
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
                default -> "Object";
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
            if (name.startsWith(agentPrefix())) return ClassLoader.getSystemClassLoader().loadClass(name);
            if (!name.startsWith(featuresPrefix())) return super.loadClass(name, resolve);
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
