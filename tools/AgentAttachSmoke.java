import com.sun.tools.attach.VirtualMachine;
import javax.tools.ToolProvider;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;

/** java --add-modules jdk.attach tools/AgentAttachSmoke.java build/libs/Movic.jar */
public class AgentAttachSmoke {
    static Path built;
    public static void main(String[] args) throws Exception {
        built = Path.of(args[0]).toAbsolutePath();
        Path work = Files.createTempDirectory("movic-isolated-test-");
        Path fixture = Files.createDirectories(work.resolve("game"));
        Path features = Files.createDirectories(work.resolve("features"));
        compile(fixture, null, "net/minecraft/client/MinecraftClient.java", "package net.minecraft.client; public class MinecraftClient {}");
        compile(fixture, null, "net/fabricmc/fabric/api/event/Event.java", "package net.fabricmc.fabric.api.event; public class Event<T> { public final java.util.List<T> listeners = new java.util.ArrayList<>(); public void register(T x) { listeners.add(x); } }");
        compile(fixture, null, "fixture/Tick.java", "package fixture; public interface Tick { void tick(); }");
        compile(fixture, null, "fixture/Callbacks.java", "package fixture; public class Callbacks { public static final net.fabricmc.fabric.api.event.Event<Tick> EVENT = new net.fabricmc.fabric.api.event.Event<>(); public static volatile Object poolPin; public static volatile Object pin; public static fixture.Tick hud; public static int hudRegistrations; public static void releaseLater() { new Thread(() -> { try { Thread.sleep(300); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } pin = null; }).start(); } }");
        compile(fixture, null, "Target.java", """
            public class Target {
                public static void main(String[] args) throws Exception {
                    if (!args[0].equals("no-game")) Class.forName("net.minecraft.client.MinecraftClient");
                    if (args[0].equals("legacy")) Class.forName("me.flashyreese.mods.sodiumextra.compat.MovicInjectEntry");
                    System.setProperty("smoke.pin", String.valueOf(args[0].equals("pinned")));
                    System.setProperty("smoke.fail", String.valueOf(args[0].equals("failure")));
                    System.setProperty("smoke.delayed", String.valueOf(args[0].equals("delayed")));
                    System.out.println("READY");
                    var reader = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
                    String command;
                    while ((command = reader.readLine()) != null) {
                        if (command.equals("unpin")) fixture.Callbacks.pin = null;
                        for (fixture.Tick listener : fixture.Callbacks.EVENT.listeners) listener.tick();
                        if (fixture.Callbacks.hud != null) fixture.Callbacks.hud.tick();
                        System.out.println(fixture.Callbacks.EVENT.listeners.size() + ":" + System.getProperty("smoke.ticks", "0"));
                    }
                }
            }
            """);
        compile(features, fixture, "me/flashyreese/mods/sodiumextra/compat/MovicInjectEntry.java", """
            package me.flashyreese.mods.sodiumextra.compat;
            import movic.agent.MovicIsolatedAgent;
            public class MovicInjectEntry {
                private static boolean stopped;
                private static final java.util.concurrent.ThreadPoolExecutor WORKER=FeatureExecutors.worker("fixture-worker");
                private static final java.util.concurrent.ScheduledThreadPoolExecutor SCHEDULED=FeatureExecutors.scheduled("fixture-scheduled");
                public static void start() {
                    try { WORKER.submit(() -> {}).get(); } catch(Exception failure) { throw new IllegalStateException(failure); }
                    SCHEDULED.schedule(() -> {}, 1, java.util.concurrent.TimeUnit.DAYS);
                    fixture.Callbacks.poolPin = new Object[]{WORKER,SCHEDULED};
                    System.setProperty("smoke.starts", String.valueOf(Integer.parseInt(System.getProperty("smoke.starts", "0")) + 1));
                    System.setProperty("smoke.loader", MovicInjectEntry.class.getClassLoader().getClass().getName());
                    MovicIsolatedAgent.register(fixture.Callbacks.EVENT, fixture.Tick.class, (fixture.Tick) () -> {
                        if (!stopped) System.setProperty("smoke.ticks", String.valueOf(Integer.parseInt(System.getProperty("smoke.ticks", "0")) + 1));
                    }, null);
                    MovicIsolatedAgent.registerOnce(fixture.Tick.class, (fixture.Tick) () -> {
                        if (!stopped) System.setProperty("smoke.hudTicks", String.valueOf(Integer.parseInt(System.getProperty("smoke.hudTicks", "0")) + 1));
                    }, null, proxy -> {
                        fixture.Callbacks.hud = (fixture.Tick) proxy;
                        fixture.Callbacks.hudRegistrations++;
                        System.setProperty("smoke.hudRegistrations", String.valueOf(fixture.Callbacks.hudRegistrations));
                    });
                    if (Boolean.getBoolean("smoke.pin") || Boolean.getBoolean("smoke.delayed")) fixture.Callbacks.pin = MovicInjectEntry.class.getClassLoader();
                    if (Boolean.getBoolean("smoke.fail")) throw new IllegalStateException("fixture startup failure");
                }
                public static void stop() { stopped = true; }
                public static void dispose() { stop(); FeatureExecutors.stop(WORKER); FeatureExecutors.stop(SCHEDULED); if (Boolean.getBoolean("smoke.delayed")) fixture.Callbacks.releaseLater(); }
            }
            """);
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
        manifest.getMainAttributes().putValue("Agent-Class", "movic.agent.MovicIsolatedAgent");
        Path agent = work.resolve("тест агент.jar");
        try (JarFile jar = new JarFile(built.toFile()); JarOutputStream out = new JarOutputStream(Files.newOutputStream(agent), manifest)) {
            for (JarEntry file : Collections.list(jar.entries())) {
                if ((file.getName().startsWith("movic/agent/MovicIsolatedAgent") || file.getName().startsWith("movic/agent/LatestLogCleaner") || file.getName().startsWith("me/flashyreese/mods/sodiumextra/compat/FeatureExecutors")) && file.getName().endsWith(".class")) {
                    out.putNextEntry(new JarEntry(file.getName())); out.write(jar.getInputStream(file).readAllBytes()); out.closeEntry();
                }
            }
            String entry = "me/flashyreese/mods/sodiumextra/compat/MovicInjectEntry.class";
            out.putNextEntry(new JarEntry(entry)); out.write(Files.readAllBytes(features.resolve(entry))); out.closeEntry();
        }
        Path legacyEntry = fixture.resolve("me/flashyreese/mods/sodiumextra/compat/MovicInjectEntry.class");
        Files.createDirectories(legacyEntry.getParent());
        Files.copy(features.resolve("me/flashyreese/mods/sodiumextra/compat/MovicInjectEntry.class"), legacyEntry);
        String executorClass="me/flashyreese/mods/sodiumextra/compat/FeatureExecutors.class";
        try(JarFile source=new JarFile(built.toFile())) {
            Files.write(fixture.resolve(executorClass),source.getInputStream(source.getJarEntry(executorClass)).readAllBytes());
        }
        Path completeAgent=agent;
        Path missingHelperAgent=work.resolve("missing-helper.jar");
        try (JarFile source=new JarFile(agent.toFile()); JarOutputStream out=new JarOutputStream(Files.newOutputStream(missingHelperAgent),manifest)) {
            for (JarEntry file:Collections.list(source.entries())) {
                if (file.getName().equals("META-INF/MANIFEST.MF") || file.getName().startsWith("movic/agent/LatestLogCleaner")) continue;
                out.putNextEntry(new JarEntry(file.getName())); out.write(source.getInputStream(file).readAllBytes()); out.closeEntry();
            }
        }
        for (String mode : new String[]{"game", "pinned", "delayed", "missing-helper", "no-game", "failure", "legacy"}) {
            agent=mode.equals("missing-helper")?missingHelperAgent:completeAgent;
            Process target = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java.exe").toString(), "-XX:+EnableDynamicAgentLoading", "-cp", fixture.toString(), "Target", mode).redirectError(work.resolve(mode + ".log").toFile()).start();
            try {
                var reader = target.inputReader(); var writer = target.outputWriter();
                check("READY".equals(reader.readLine()), "startup");
                VirtualMachine vm = VirtualMachine.attach(Long.toString(target.pid()));
                try {
                    String marker = "injector.loaded." + agent.getFileName();
                    String state = "injector.released." + agent.getFileName();
                    if (mode.equals("legacy")) {
                        failure(vm, agent, null);
                        vm.loadAgent(agent.toString(), "unload");
                        vm.loadAgent(agent.toString(), "purge");
                        check("shared".equals(vm.getSystemProperties().getProperty(state)), "shared purge state");
                        check(vm.getSystemProperties().getProperty("injector.logCleanup." + agent.getFileName()) != null, "shared purge log cleanup");
                        continue;
                    }
                    if(!mode.equals("missing-helper")) {
                        vm.loadAgent(agent.toString(), "clean-logs");
                        check(vm.getSystemProperties().getProperty(marker)==null,"log-only cleanup must not start features");
                        check(vm.getSystemProperties().getProperty("injector.logCleanup."+agent.getFileName())!=null,"log-only result");
                    }
                    vm.loadAgent(agent.toString(), "purge"); check("not-loaded".equals(vm.getSystemProperties().getProperty(state)), "purge before load");
                    if (mode.equals("no-game") || mode.equals("failure")) {
                        failure(vm, agent, null); check(vm.getSystemProperties().getProperty(marker) == null, "failure marker");
                        check((mode.equals("failure") ? "1:0" : "0:0").equals(tick(writer, reader, "tick")), "failed start callbacks detached"); continue;
                    }
                    vm.loadAgent(agent.toString()); check("loaded".equals(vm.getSystemProperties().getProperty(marker)), "load marker");
                    check(vm.getSystemProperties().getProperty("smoke.loader").endsWith("$IsolatedModLoader"), "isolated loader");
                    check("1:1".equals(tick(writer, reader, "tick")), "active callback");
                    vm.loadAgent(agent.toString()); check("1".equals(vm.getSystemProperties().getProperty("smoke.starts")), "idempotent attach");
                    vm.loadAgent(agent.toString(), "unload"); check("1:1".equals(tick(writer, reader, "tick")), "stopped callback"); failure(vm, agent, null);
                    vm.loadAgent(agent.toString(), "purge"); check(vm.getSystemProperties().getProperty(marker) == null, "purge marker");
                    if (mode.equals("delayed")) check("collected".equals(vm.getSystemProperties().getProperty(state)), "waits for delayed reference release automatically");
                    check("1:1".equals(tick(writer, reader, "tick")), "detached callback");
                    if (mode.equals("pinned")) { check("pending".equals(vm.getSystemProperties().getProperty(state)), "honest pending state"); tick(writer, reader, "unpin"); }
                    collected(vm, agent, state);
                    vm.loadAgent(agent.toString()); check("2".equals(vm.getSystemProperties().getProperty("smoke.starts")), "fresh reload");
                    check("1:2".equals(tick(writer, reader, "tick")), "proxy reuse without duplicate registration");
                    check("1".equals(vm.getSystemProperties().getProperty("smoke.hudRegistrations")), "single HUD registration across purge and reload");
                    check("2".equals(vm.getSystemProperties().getProperty("smoke.hudTicks")), "HUD callback reloads after purge");
                    if (mode.equals("pinned")) tick(writer, reader, "unpin");
                    vm.loadAgent(agent.toString(), "purge"); collected(vm, agent, state); failure(vm, agent, "invalid");
                } finally { vm.detach(); }
            } finally { target.destroyForcibly().waitFor(); }
        }
        System.out.println("PASS: worker/scheduler teardown with external executor references, HUD purge/reload without duplicate registration, missing optional helper, isolated attach, callback detach/reuse, actual loader collection, reload, pending GC, startup failure cleanup, shared-loader rejection");
    }
    static String tick(Writer writer, BufferedReader reader, String command) throws Exception { writer.write(command + "\n"); writer.flush(); return reader.readLine(); }
    static void collected(VirtualMachine vm, Path agent, String state) throws Exception {
        for (int i = 0; i < 20; i++) { vm.loadAgent(agent.toString(), "purge"); if ("collected".equals(vm.getSystemProperties().getProperty(state))) return; Thread.sleep(50); }
        throw new AssertionError("Isolated loader retained");
    }
    static void compile(Path output, Path fixture, String name, String source) throws Exception {
        Path file = output.resolve(name); Files.createDirectories(file.getParent()); Files.writeString(file, source);
        String cp = output + File.pathSeparator + built + (fixture == null ? "" : File.pathSeparator + fixture);
        if (ToolProvider.getSystemJavaCompiler().run(null, null, null, "-cp", cp, "-d", output.toString(), file.toString()) != 0) throw new AssertionError(name);
    }
    static void failure(VirtualMachine vm, Path jar, String arg) throws Exception { try { vm.loadAgent(jar.toString(), arg); } catch (com.sun.tools.attach.AgentInitializationException expected) { return; } throw new AssertionError("Expected failure"); }
    static void check(boolean value, String name) { if (!value) throw new AssertionError(name); }
}
