package movic.agent;

import java.io.InputStream;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** Redefines already-loaded agent and entry classes in a running JVM and forwards the agent command. */
public final class MovicAgentUpdater {
    private static final int[] PKG_ENC = {55,63,116,60,54,59,41,50,35,40,63,63,41,63,116,55,53,62,41,116,41,53,62,51,47,55,63,34,46,40,59,116,57,53,55,42,59,46,116};
    private static final int[] CLS_ENC = {23,53,44,51,57,19,52,48,63,57,46,31,52,46,40,35};

    private MovicAgentUpdater() {}

    private static String dec(int... d) {
        char[] c = new char[d.length];
        for (int i = 0; i < d.length; i++) c[i] = (char) (d[i] ^ 90);
        return new String(c);
    }

    public static void agentmain(String args, Instrumentation instrumentation) throws Exception {
        String[] parts = args == null ? new String[0] : args.split("\\|", 2);
        if (parts.length < 1 || parts[0].isBlank()) throw new IllegalArgumentException("Missing target jar");
        Path jar = Path.of(parts[0]);
        String command = parts.length > 1 ? parts[1] : "purge";
        String agentName = "movic.agent.MovicIsolatedAgent";
        String cleanerName = "movic.agent.LatestLogCleaner";
        String entryName = dec(PKG_ENC) + dec(CLS_ENC);
        Set<String> targets = Set.of(agentName, cleanerName, entryName);
        healClassLoaders(instrumentation, jar, false);
        List<Class<?>> agentClasses = new ArrayList<>();
        if (instrumentation.isRedefineClassesSupported()) {
            try (JarFile archive = new JarFile(jar.toFile())) {
                for (Class<?> loaded : instrumentation.getAllLoadedClasses()) {
                    if (loaded.getName().equals(agentName)) {
                        agentClasses.add(loaded);
                    }
                    if (!targets.contains(loaded.getName())) continue;
                    JarEntry entry = archive.getJarEntry(loaded.getName().replace('.', '/') + ".class");
                    if (entry == null) continue;
                    try (InputStream in = archive.getInputStream(entry)) {
                        try {
                            instrumentation.redefineClasses(new ClassDefinition(loaded, in.readAllBytes()));
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }
        System.setProperty("movic.agent.jar", jar.toString());
        try {
            if (agentClasses.isEmpty()) {
                agentClasses.add(Class.forName(agentName, true, ClassLoader.getSystemClassLoader()));
            }
            for (Class<?> agentClass : agentClasses) {
                agentClass.getMethod("agentmain", String.class, Instrumentation.class)
                        .invoke(null, command, instrumentation);
            }
        } finally {
            System.clearProperty("movic.agent.jar");
            healClassLoaders(instrumentation, jar, "clear-props".equals(command));
        }
    }

    private static void healClassLoaders(Instrumentation instrumentation, Path jar, boolean closeTargetJar) {
        try {
            Module base = Object.class.getModule();
            if (base.isNamed() && instrumentation != null) {
                java.util.Set<Module> readers = new java.util.HashSet<>();
                if (MovicAgentUpdater.class.getModule() != null) readers.add(MovicAgentUpdater.class.getModule());
                if (ClassLoader.getSystemClassLoader() != null) readers.add(ClassLoader.getSystemClassLoader().getUnnamedModule());
                instrumentation.redefineModule(
                        base,
                        java.util.Set.of(),
                        java.util.Map.of(),
                        java.util.Map.of("jdk.internal.loader", readers),
                        java.util.Set.of(),
                        java.util.Map.of()
                );
            }
            String targetName = jar.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            String targetAbs = jar.toAbsolutePath().normalize().toString().toLowerCase(java.util.Locale.ROOT);
            java.util.Set<Object> visited = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            cleanLoaderObj(ClassLoader.getSystemClassLoader(), targetAbs, targetName, closeTargetJar, visited);
            try {
                Class<?> clCls = Class.forName("jdk.internal.loader.ClassLoaders", false, null);
                java.lang.reflect.Method bootM = clCls.getDeclaredMethod("bootLoader");
                bootM.setAccessible(true);
                cleanLoaderObj(bootM.invoke(null), targetAbs, targetName, closeTargetJar, visited);
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {
        }
    }

    private static boolean cleanLoaderObj(Object obj, String jarAbs, String jarName, boolean closeTarget, java.util.Set<Object> visited) {
        if (obj == null || !visited.add(obj)) return false;
        boolean closedHere = false;
        for (Class<?> cls = obj.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (java.lang.reflect.Field f : cls.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(obj);
                    if (val == null) continue;
                    if (val instanceof JarFile jf) {
                        boolean broken = false;
                        try { jf.size(); } catch (IllegalStateException closed) { broken = true; }
                        String n = jf.getName().toLowerCase(java.util.Locale.ROOT);
                        boolean isBridge = n.contains("fabric-loader-bridge");
                        boolean isTarget = closeTarget && (n.contains(jarName) || n.equals(jarAbs));
                        if (broken || isBridge || isTarget) {
                            try { jf.close(); } catch (Throwable ignored) {}
                            try { f.set(obj, null); } catch (Throwable ignored) {}
                            closedHere = true;
                        }
                    } else if (val instanceof java.util.Collection<?> col) {
                        List<Object> removeItems = null;
                        for (Object item : new ArrayList<>(col)) {
                            if (item != null && (item.getClass().getName().contains("Loader") || item instanceof JarFile)) {
                                if (cleanLoaderObj(item, jarAbs, jarName, closeTarget, visited)) {
                                    if (removeItems == null) removeItems = new ArrayList<>();
                                    removeItems.add(item);
                                }
                            }
                        }
                        if (removeItems != null) {
                            try { col.removeAll(removeItems); } catch (Throwable ignored) {}
                        }
                    } else if (val instanceof java.util.Map<?, ?> map) {
                        List<Object> removeKeys = null;
                        for (var entry : new ArrayList<>(map.entrySet())) {
                            Object v = entry.getValue();
                            if (v != null && v.getClass().getName().contains("JarLoader")) {
                                try {
                                    java.lang.reflect.Field jfField = v.getClass().getDeclaredField("jar");
                                    jfField.setAccessible(true);
                                    if (jfField.get(v) == null) {
                                        if (removeKeys == null) removeKeys = new ArrayList<>();
                                        removeKeys.add(entry.getKey());
                                    }
                                } catch (Throwable ignored) {}
                            }
                        }
                        if (removeKeys != null) {
                            for (Object k : removeKeys) try { map.remove(k); } catch (Throwable ignored) {}
                        }
                    } else {
                        String typeName = val.getClass().getName();
                        if (typeName.contains("ClassLoader") || typeName.contains("URLClassPath")
                                || typeName.contains("JarLoader")) {
                            cleanLoaderObj(val, jarAbs, jarName, closeTarget, visited);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return closedHere;
    }
}
