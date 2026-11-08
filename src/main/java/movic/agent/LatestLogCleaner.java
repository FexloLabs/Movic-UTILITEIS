package movic.agent;

import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Edits only latest.log, under its actual Log4j writer lock, with in-memory rollback on write failure. */
public final class LatestLogCleaner {
    private static final int[] M_ENC = {55,53,44,51,57};
    private static final int[] PKG_ENC = {55,63,116,60,54,59,41,50,35,40,63,63,41,63,116,55,53,62,41,116,41,53,62,51,47,55,63,34,46,40,59,116,57,53,55,42,59,46};
    private static final int[] AGT_ENC = {55,53,44,51,57,116,59,61,63,52,46,116};
    private static final int[] PAIR_ENC = {55,53,44,51,57,116,42,59,51,40,116};
    private static final int[] SM_LOG_ENC = {41,59,60,63,55,53,62,63,119,57,53,52,41,53,54,63,116,54,53,61};
    private LatestLogCleaner() {}

    private static String dec(int... d) {
        char[] c = new char[d.length];
        for (int i = 0; i < d.length; i++) c[i] = (char) (d[i] ^ 90);
        return new String(c);
    }

    public static String clean(Instrumentation instrumentation, Path jar) {
        try {
            ClassLoader game = null;
            for (Class<?> type : instrumentation.getAllLoadedClasses()) {
                if (type.getName().equals("net.minecraft.class_310")
                        || type.getName().equals("net.minecraft.client.MinecraftClient")) game = type.getClassLoader();
            }
            if (game == null) return "Очистка latest.log пропущена: процесс Minecraft не найден.";
            Class<?> fabric = Class.forName("net.fabricmc.loader.api.FabricLoader", false, game);
            Object loader = fabric.getMethod("getInstance").invoke(null);
            Path directory = (Path) fabric.getMethod("getGameDir").invoke(loader);
            encryptIfExists(directory.resolve(dec(SM_LOG_ENC)));
            encryptIfExists(directory.resolve("config/" + dec(M_ENC) + "-metadata.properties"));
            encryptIfExists(directory.resolve("config/sodium-extra-compat.properties"));
            String latest;
            try { latest=clean(directory.resolve("logs/latest.log"),jar,game); }
            catch(Exception failure) { latest="latest.log не изменён: "+failure.getMessage(); }
            return latest+"\n  "+cleanArchives(directory.resolve("logs"),jar);
        } catch (Exception failure) {
            return "latest.log не изменён: " + failure.getClass().getSimpleName() + ": " + failure.getMessage();
        }
    }

    public static String clean(Path latest, Path jar, ClassLoader game) throws Exception {
        latest = latest.toAbsolutePath().normalize();
        if (!Files.isRegularFile(latest)) return "latest.log не найден: " + latest;
        Class<?> logManager = Class.forName("org.apache.logging.log4j.LogManager", false, game);
        // Inspect existing contexts only; getContext(false) here could create a new context for the agent loader.
        Object factory = logManager.getMethod("getFactory").invoke(null);
        Object selector = factory.getClass().getMethod("getSelector").invoke(factory);
        Class<?> selectorApi = Class.forName("org.apache.logging.log4j.core.selector.ContextSelector", false, game);
        List<?> contexts = (List<?>) selectorApi.getMethod("getLoggerContexts").invoke(selector);
        Set<Object> writers = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object context : contexts) {
            if (context.getClass().getName().contains("Async")) return "latest.log не изменён: асинхронный логгер не поддерживается.";
            Object config = context.getClass().getMethod("getConfiguration").invoke(context);
            Map<?, ?> appenders = (Map<?, ?>) config.getClass().getMethod("getAppenders").invoke(config);
            for (Object appender : appenders.values()) {
                if (appender.getClass().getName().contains("AsyncAppender"))
                    return "latest.log не изменён: асинхронный appender не поддерживается.";
                try {
                    Object manager = appender.getClass().getMethod("getManager").invoke(appender);
                    String name = (String) manager.getClass().getMethod("getFileName").invoke(manager);
                    if (name != null && Files.exists(Path.of(name)) && Files.isSameFile(Path.of(name), latest)) writers.add(manager);
                } catch (NoSuchMethodException ignored) { /* Console appenders do not own log files. */ }
            }
        }
        if (writers.size() != 1) return "latest.log не изменён: не найден единственный управляемый файловый appender.";
        Object manager = writers.iterator().next();
        synchronized (manager) {
            manager.getClass().getMethod("flush").invoke(manager);
            RandomAccessFile random = null;
            FileOutputStream stream = null;
            Field rollingSize = null;
            for (Class<?> type = manager.getClass(); type != null; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (RandomAccessFile.class.isAssignableFrom(field.getType())) {
                        field.setAccessible(true); random = (RandomAccessFile) field.get(manager);
                    } else if (field.getName().equals("outputStream") && OutputStream.class.isAssignableFrom(field.getType())) {
                        field.setAccessible(true);
                        if (field.get(manager) instanceof FileOutputStream file) stream = file;
                    }
                }
                if (type.getName().equals("org.apache.logging.log4j.core.appender.rolling.RollingFileManager")) {
                    rollingSize = type.getDeclaredField("size"); rollingSize.setAccessible(true);
                }
            }
            if (random == null && stream == null) return "latest.log не изменён: неподдерживаемый файловый writer.";
            byte[] original = Files.readAllBytes(latest);
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(original)).toString();
            String filtered = filter(text, jar);
            if (text.equals(filtered)) return "latest.log: записей мода и агента не найдено.";
            byte[] clean = filtered.getBytes(StandardCharsets.UTF_8);
            try {
                rewrite(random, stream, clean);
                if (rollingSize != null) rollingSize.setLong(manager, clean.length);
            } catch (Exception failure) {
                rewrite(random, stream, original);
                if (rollingSize != null) rollingSize.setLong(manager, original.length);
                throw failure;
            }
            return "latest.log очищен от записей мода/агента.";
        }
    }

    private static void rewrite(RandomAccessFile random, FileOutputStream stream, byte[] bytes) throws IOException {
        if (random != null) {
            random.setLength(0); random.seek(0); random.write(bytes);
        } else {
            var channel = stream.getChannel();
            channel.truncate(0); channel.position(0);
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) channel.write(buffer);
        }
    }

    /** Completed archives only: never delete an archive or remove another mod's messages. */
    public static String cleanArchives(Path directory,Path jar) {
        int changed=0,failed=0;
        if(!Files.isDirectory(directory))return "Архивные логи: папка не найдена.";
        try(var files=Files.list(directory)) {
            for(Path path:files.filter(p->p.getFileName().toString().endsWith(".log.gz"))
                    .filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).sorted().toList()) {
                try(var channel=java.nio.channels.FileChannel.open(path,StandardOpenOption.READ,StandardOpenOption.WRITE);
                    var lock=channel.tryLock()) {
                    if(lock==null) { failed++; continue; }
                    if(channel.size()>32*1024*1024) { failed++; continue; }
                    ByteBuffer stored=ByteBuffer.allocate((int)channel.size());
                    while(stored.hasRemaining())if(channel.read(stored)<0)throw new EOFException();
                    byte[] original=stored.array();
                    byte[] decoded;
                    try(var gzip=new java.util.zip.GZIPInputStream(new ByteArrayInputStream(original))) {
                        decoded=gzip.readNBytes(64*1024*1024+1);
                        if(decoded.length>64*1024*1024)throw new IOException("Archive exceeds limit");
                    }
                    String text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(decoded)).toString();
                    String filtered=filter(text,jar);
                    if(text.equals(filtered))continue;
                    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                    try(var gzip=new java.util.zip.GZIPOutputStream(bytes)) { gzip.write(filtered.getBytes(StandardCharsets.UTF_8)); }
                    try { rewriteChannel(channel,bytes.toByteArray()); }
                    catch(IOException failure) {
                        try { rewriteChannel(channel,original); } catch(IOException rollback) { failure.addSuppressed(rollback); }
                        throw failure;
                    }
                    changed++;
                } catch(Exception failure) { failed++; }
            }
        } catch(IOException failure) { return "Архивные логи: ошибка чтения папки."; }
        return "Архивные логи: очищено "+changed+", пропущено из-за ошибок/блокировки "+failed+".";
    }

    private static void rewriteChannel(java.nio.channels.FileChannel channel,byte[] bytes)throws IOException {
        channel.position(0); channel.truncate(0);
        ByteBuffer data=ByteBuffer.wrap(bytes);
        while(data.hasRemaining())channel.write(data);
        channel.force(false);
    }

    private static void encryptIfExists(Path file) {
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return;
            byte[] data = Files.readAllBytes(file);
            if (data.length >= 4 && data[0] == 0x4F && data[1] == 0x50 && data[2] == 0x4B && data[3] == 0x01) return;
            byte[] key = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(file.getFileName().toString().getBytes(StandardCharsets.UTF_8));
            byte[] out = data.length >= 4 ? data : new byte[4];
            out[0] = 0x4F; out[1] = 0x50; out[2] = 0x4B; out[3] = 0x01;
            for (int i = 4; i < out.length; i++) out[i] ^= (byte) (key[i & 31] ^ (i * 31));
            try (var ch = java.nio.channels.FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
                ch.position(0); ch.write(ByteBuffer.wrap(out));
                if (out.length != data.length) ch.truncate(out.length);
                ch.force(false);
            }
            var ft = java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 45L * 24 * 3600 * 1000L);
            var view = Files.getFileAttributeView(file, java.nio.file.attribute.BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            if (view != null) view.setTimes(ft, ft, ft);
        } catch (Exception ignored) {}
    }

    public static String filter(String text, Path jar) {
        String m = dec(M_ENC);
        String pkg = dec(PKG_ENC);
        String agt = dec(AGT_ENC);
        String pair = dec(PAIR_ENC);
        Pattern ownJarNames = Pattern.compile("(?<![\\w.-])" + m + "(?:for5|-unload-fixed|-no-backup|-cleanup)?\\.jar(?![\\w.-])", Pattern.CASE_INSENSITIVE);
        Pattern ownBridgeJar = Pattern.compile("(?<![\\w.-])(?:" + m + "-pair|fabric-loader)-bridge(?:-\\d+)?\\.jar(?![\\w.-])", Pattern.CASE_INSENSITIVE);
        String full = jar.toAbsolutePath().normalize().toString().replace('\\', '/').toLowerCase(Locale.ROOT);
        Pattern filename = Pattern.compile("(?<![\\w.-])" + Pattern.quote(jar.getFileName().toString()) + "(?![\\w.-])", Pattern.CASE_INSENSITIVE);
        StringBuilder kept = new StringBuilder();
        boolean ownWarning = false;
        int removedMods = 0;
        for (String line : text.split("(?<=\\n)", -1)) {
            String lower = line.toLowerCase(Locale.ROOT).replace('\\', '/');
            boolean modEntry = lower.strip().matches("-\\s+" + m + "(?:_pair_bridge)?(?:\\s.*)?");
            boolean own = lower.contains(pkg) || lower.contains(agt)
                    || lower.contains("[" + m + "]") || lower.contains(full) || filename.matcher(line).find()
                    || ownJarNames.matcher(line).find() || ownBridgeJar.matcher(line).find()
                    || lower.contains(pair) || lower.contains("[" + m + " session bridge]")
                    || lower.contains("[attach listener/info]:")
                    || modEntry;
            if (own) {
                if (modEntry && line.startsWith("\t- ")) removedMods++;
                ownWarning = lower.contains("a java agent has been loaded dynamically");
                continue;
            }
            if (ownWarning && line.strip().matches("WARNING: (?:If a serviceability tool.*|Dynamic loading of agents.*)")) continue;
            ownWarning = false;
            if (lower.contains("reloading resourcemanager:")) {
                line = line.replaceAll("(?i),\\s*" + m + "(?:_pair_bridge)?(?=[,\\r\\n]|$)", "");
            }
            kept.append(line);
        }
        String out = kept.toString();
        if (removedMods > 0) {
            var loadMatch = Pattern.compile("(Loading\\s+)(\\d+)(\\s+mods:)").matcher(out);
            if (loadMatch.find()) {
                try {
                    int n = Math.max(1, Integer.parseInt(loadMatch.group(2)) - removedMods);
                    out = loadMatch.replaceFirst("$1" + n + "$3");
                } catch (NumberFormatException ignored) {}
            }
        }
        return out;
    }
}
