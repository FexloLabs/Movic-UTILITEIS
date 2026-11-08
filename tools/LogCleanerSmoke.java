import movic.agent.LatestLogCleaner;
import java.net.*;
import java.nio.file.*;
import java.util.*;

/** Runs only against temporary logs, using the supplied real Log4j API/core jars. */
public class LogCleanerSmoke {
    public static void main(String[] args) throws Exception {
        Path work = Files.createTempDirectory("movic-log-test-");
        Path jar = work.resolve("Movic.jar");
        try (URLClassLoader loader = new URLClassLoader(new URL[]{Path.of(args[0]).toUri().toURL(), Path.of(args[1]).toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            Thread.currentThread().setContextClassLoader(loader);
            Class<?> manager = Class.forName("org.apache.logging.log4j.LogManager", true, loader);
            Object context = manager.getMethod("getContext", boolean.class).invoke(null, false);
            Class<?> loggerType = Class.forName("org.apache.logging.log4j.Logger", true, loader);
            Object logger = manager.getMethod("getLogger", String.class).invoke(null, "log-clean-test");
            var info = loggerType.getMethod("info", String.class);
            for (String appender : new String[]{"RollingRandomAccessFile", "File"}) {
                Path logs = Files.createDirectories(work.resolve(appender));
                Path log = logs.resolve("latest.log");
                Path xml = work.resolve(appender + ".xml");
                String path = log.toString().replace("&", "&amp;").replace("\"", "&quot;");
                String attributes = appender.equals("File") ? "" : " filePattern=\"" + path + ".%i.gz\"";
                String policies = appender.equals("File") ? "" : "<Policies><SizeBasedTriggeringPolicy size=\"100 MB\"/></Policies>";
                Files.writeString(xml, "<Configuration status=\"ERROR\"><Appenders><" + appender + " name=\"FILE\" fileName=\"" + path + "\"" + attributes + "><PatternLayout pattern=\"%m%n\" charset=\"UTF-8\"/>" + policies + "</" + appender + "></Appenders><Loggers><Root level=\"INFO\"><AppenderRef ref=\"FILE\"/></Root></Loggers></Configuration>");
                context.getClass().getMethod("setConfigLocation", URI.class).invoke(context, xml.toUri());
                String own = "WARNING: A Java agent has been loaded dynamically (" + jar + ")";
                String other = "WARNING: A Java agent has been loaded dynamically (C:\\mods\\unrelated-agent.jar)";
                for (String line : new String[]{"Сохранить начало", own,
                        "WARNING: If a serviceability tool is in use, please run with -XX:+EnableDynamicAgentLoading",
                        "WARNING: If a serviceability tool is not in use, please run with -Djdk.instrument.traceUsage",
                        "WARNING: Dynamic loading of agents will be disallowed by default in a future release",
                        "at movic.agent.MovicIsolatedAgent.agentmain(MovicIsolatedAgent.java:1)",
                        "at me.flashyreese.mods.sodiumextra.compat.MovicInjectEntry.start(MovicInjectEntry.java:1)",
                        other, "WARNING: Dynamic loading of agents will be disallowed by default in a future release",
                        "Unrelated Sodium and Fabric log", "Сохранить конец"}) info.invoke(logger, line);
                String result = LatestLogCleaner.clean(log, jar, loader);
                if (!result.startsWith("latest.log очищен")) throw new AssertionError(result);
                String cleaned = Files.readString(log);
                if (cleaned.contains("Movic.jar") || cleaned.contains("movic.agent") || cleaned.contains("sodiumextra.compat")) throw new AssertionError("Own records remain");
                if (!cleaned.contains(other) || !cleaned.contains("WARNING: Dynamic loading") || !cleaned.contains("Сохранить начало") || !cleaned.contains("Сохранить конец")) throw new AssertionError("Unrelated records removed");
                try (var files = Files.list(logs)) {
                    if (files.anyMatch(p -> !p.equals(log))) throw new AssertionError("Cleanup created an extra file");
                }
                Thread writer = new Thread(() -> {
                    try { for (int index = 0; index < 100; index++) info.invoke(logger, "concurrent-" + index); }
                    catch (Exception failure) { throw new RuntimeException(failure); }
                });
                info.invoke(logger, own);
                writer.start();
                LatestLogCleaner.clean(log, jar, loader);
                writer.join();
                info.invoke(logger, "after-cleanup");
                String after = Files.readString(log);
                for (int index = 0; index < 100; index++) if (!after.contains("concurrent-" + index + System.lineSeparator())) throw new AssertionError("Concurrent line lost " + index);
                if (!after.contains("after-cleanup") || after.indexOf('\0') >= 0) throw new AssertionError("Logger broken after rewrite");
            }
            context.getClass().getMethod("stop").invoke(context);
        }
        Path archives=Files.createDirectory(work.resolve("archives"));
        Path ownArchive=archives.resolve("2026-11-03-1.log.gz");
        byte[] gz=gzip("keep\r\nWARNING: A Java agent has been loaded dynamically (C:/mods/Movic-no-backup.jar)\r\nWARNING: Dynamic loading of agents will be disallowed by default in a future release\r\n[Movic] test\r\nkeep2\r\n");
        Files.write(ownArchive,gz);
        Path unrelated=archives.resolve("2026-11-03-2.log.gz");
        byte[] otherGzip=gzip("Unrelated log\n");
        Files.write(unrelated,otherGzip);
        Path broken=archives.resolve("2026-11-03-3.log.gz");
        byte[] invalid={1,2,3}; Files.write(broken,invalid);
        String archiveResult=LatestLogCleaner.cleanArchives(archives,jar);
        if(!archiveResult.contains("очищено 1") || !archiveResult.endsWith("1."))throw new AssertionError(archiveResult);
        try(var input=new java.util.zip.GZIPInputStream(Files.newInputStream(ownArchive))) {
            if(!new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).equals("keep\r\nkeep2\r\n"))throw new AssertionError("Archive changed unrelated lines");
        }
        if(!Arrays.equals(otherGzip,Files.readAllBytes(unrelated)) || !Arrays.equals(invalid,Files.readAllBytes(broken)))throw new AssertionError("Unrelated/corrupt archive modified");
        try(var files=Files.list(archives)) { if(files.count()!=3)throw new AssertionError("Archive cleanup created backup/temp files"); }
        String crlf = "keep\r\n[Movic] private\r\nkeep2\r\n";
        if (!"keep\r\nkeep2\r\n".equals(LatestLogCleaner.filter(crlf, jar))) throw new AssertionError("CRLF changed");
        String bridgeLines="Fabric Loader 0.20.1\n- movic_pair_bridge 1\n- fabric-api 0.141.6\nat movic.pair.PairBridge.tick(PairBridge.java:1)\nLoading C:/Temp/movic-pair-bridge-123.jar\nLoading C:/mods/MovicFor5.jar\nKeep another mod\n";
        String expected="Fabric Loader 0.20.1\n- fabric-api 0.141.6\nKeep another mod\n";
        if(!LatestLogCleaner.filter(bridgeLines,jar).equals(expected))throw new AssertionError("Bridge records or unrelated Fabric records filtered incorrectly");
        System.out.println("PASS: real Log4j RAF/File writers, no backup files, unrelated agents preserved, concurrent logging, gzip archives/corrupt input, CRLF");
    }
    static byte[] gzip(String text)throws Exception {
        var output=new java.io.ByteArrayOutputStream();
        try(var gzip=new java.util.zip.GZIPOutputStream(output)){gzip.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        return output.toByteArray();
    }
}
