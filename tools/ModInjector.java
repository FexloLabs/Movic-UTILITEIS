import com.sun.tools.attach.VirtualMachine;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.zip.*;
import com.sun.tools.attach.VirtualMachineDescriptor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Scanner;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Инжект и выгрузка модов в запущенный Minecraft через JVM Attach API.
 * Нужен JDK 17+ (лучше 21).
 *
 * Запуск:
 *     java ModInjector.java                      спросит действие и путь
 *     java ModInjector.java "C:\mods\mod.jar"    инжект
 *     java ModInjector.java unload "C:\mods\mod.jar"
 *
 * Два типа jar:
 *  1) Jar сам является java-агентом (в манифесте Agent-Class).
 *       инжект:   loadAgent(modJar, null)
 *       выгрузка: loadAgent(modJar, "unload")   (agentmain обязан обработать "unload")
 *  2) Обычный Fabric-мод (есть fabric.mod.json). Нужен injector-agent.jar
 *     в текущей папке или путь к нему в переменной окружения INJECTOR_AGENT.
 *       инжект:   loadAgent(agentJar, "<путь к моду>")
 *       выгрузка: loadAgent(agentJar, "unload:<путь к моду>")
 *     Агент ставит в игре системное свойство injector.loaded.<имя jar>,
 *     по нему инжектор показывает, где мод уже загружен.
 *
 * unload вызывает stop(). purge поддерживается изолированным Movic:
 * он освобождает отдельный загрузчик, а удаление классов выполняет GC JVM.
 */
public class ModInjector {

    static final String PROP_PREFIX = "injector.loaded.";
    static final String UNIVERSAL_AGENT = "injector-agent.jar";

    enum Action { INJECT, UNLOAD, PURGE }

    enum Kind { AGENT, FABRIC }

    record ModInfo(Kind kind, String summary, boolean hasInjectEntry, List<String> warnings) { }

    record Row(VirtualMachineDescriptor vm, boolean mc, String marker) { }

    public static void main(String[] args) {
        Scanner in = new Scanner(System.in);
        try {
            if (args.length == 0) menu(in);
            else if(args[0].equalsIgnoreCase("safemode")) safeMode(in);
            else if(args[0].equalsIgnoreCase("clean")) cleanupSafeModeTemps();
            else run(in, args);
        } catch (IllegalStateException e) {
            System.out.println("\n" + e.getMessage());
        } catch (Exception e) {
            System.out.println("\nОшибка: " + e);
        }
    }

    static void menu(Scanner in) {
        Path selected = null;
        while (true) {
            clearScreen();
            System.out.println("\n+======================================================+");
            System.out.println("|                  MOVIC INJECTOR                      |");
            System.out.println("+======================================================+");
            System.out.println("  Мод: " + (selected == null ? "не выбран" : selected));
            System.out.println("\n  1  Загрузить мод");
            System.out.println("  2  Отключить мод");
            System.out.println("  3  Обновить список Java-процессов");
            System.out.println("  4  Освободить классы мода / Clean TEMP");
            System.out.println("  5  SafeMode — два связанных клиента");
            System.out.println("  0  Выход");
            System.out.print("\n  Выбор > ");
            if (!in.hasNextLine()) return;
            String choice = in.nextLine().trim();
            if (choice.equals("0") || choice.equalsIgnoreCase("q")) {
                if (System.console() != null) markCurrentInjectorCacheForCleanup();
                return;
            }
            try {
                switch (choice) {
                    case "1", "2", "4" -> {
                        if(choice.equals("4"))cleanupSafeModeTemps();
                        Path requested = askJar(in, null);
                        if (requested != null) {
                            selected = requested;
                            String action = choice.equals("1") ? "inject" : choice.equals("2") ? "unload" : "purge";
                            run(in, new String[]{action, requested.toString()});
                        }
                    }
                    case "5" -> safeMode(in);
                    case "3" -> {
                        String key = PROP_PREFIX + (selected == null ? "Movic.jar" : selected.getFileName());
                        List<Row> rows = listProcesses(key);
                        rows.sort(Comparator.comparing((Row r) -> !r.mc()));
                        if (rows.isEmpty()) printNoProcesses();
                        else printRows(rows);
                    }
                    default -> {
                        System.out.println("\n  Выбери 1, 2, 3, 4, 5 или 0.");
                    }
                }
            } catch (Exception e) {
                System.out.println("\n  Ошибка: " + e.getMessage());
            }
            System.out.print("\n  Enter — вернуться в меню...");
            if (!in.hasNextLine()) return;
            in.nextLine();
        }
    }

    static void clearScreen() {
        // Keep redirected output readable for CLI pipelines; clear only a real console.
        if (System.console() == null) return;
        try {
            if (System.getProperty("os.name").startsWith("Windows")) {
                String windows = System.getenv("SystemRoot");
                String command = windows == null ? "cmd.exe" : Path.of(windows, "System32", "cmd.exe").toString();
                new ProcessBuilder(command, "/d", "/c", "cls").inheritIO().start().waitFor();
            } else {
                System.out.print("\033[H\033[2J\033[3J");
                System.out.flush();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
            // A terminal without clear support can still run the injector.
        }
    }

    static void printNoProcesses() {
        System.out.println("\n  Доступных через Attach API Java-процессов не найдено.");
        System.out.println("  Запусти игру. Если она уже запущена, проверь её JVM-аргументы:");
        System.out.println("  -XX:+DisableAttachMechanism запрещает подключение инжектора.");
    }

    static void run(Scanner in, String[] args) throws Exception {
        Action action = null;
        String raw = null;
        for (String a : args) {
            if (a.equalsIgnoreCase("inject")) action = Action.INJECT;
            else if (a.equalsIgnoreCase("unload")) action = Action.UNLOAD;
            else if (a.equalsIgnoreCase("purge")) action = Action.PURGE;
            else raw = a;
        }
        if (action == null) action = raw != null ? Action.INJECT : askAction(in);
        final Action act = action;

        Path jar = askJar(in, raw);
        if (jar == null) return;
        ModInfo info = inspect(jar);
        System.out.println("\nМод: " + info.summary());
        for (String w : info.warnings()) System.out.println("  ! " + w);

        boolean isolated;
        try (JarFile file = new JarFile(jar.toFile())) {
            isolated = file.getManifest() != null && "true".equalsIgnoreCase(
                    file.getManifest().getMainAttributes().getValue("Movic-Isolated-Unload"));
        }
        if (act == Action.PURGE && (info.kind() != Kind.AGENT || !isolated)) {
            System.out.println("\nЭтот JAR не поддерживает изолированную выгрузку. Нужен новый Movic.jar.");
            return;
        }

        if (act == Action.UNLOAD && info.kind() == Kind.FABRIC && !info.hasInjectEntry()) {
            System.out.println("\nБез Inject-Entry у мода нет stop(): выгрузить его можно только перезапуском игры.");
            return;
        }

        Path agentJar;
        String agentArg;
        if (info.kind() == Kind.AGENT) {
            agentJar = jar;
            agentArg = act == Action.PURGE ? "purge" : act == Action.UNLOAD ? "unload" : null;
        } else {
            agentJar = findUniversalAgent();
            if (agentJar == null) {
                System.out.println("\nНе нашёл " + UNIVERSAL_AGENT + " в текущей папке. Положи его рядом "
                        + "или задай путь в переменной окружения INJECTOR_AGENT.");
                return;
            }
            agentArg = (act == Action.UNLOAD ? "unload:" : "") + jar;
        }

        String key = PROP_PREFIX + jar.getFileName();
        List<Row> rows = listProcesses(key);
        if (rows.isEmpty()) {
            printNoProcesses();
            return;
        }
        rows.sort(act != Action.INJECT
                ? Comparator.comparing((Row r) -> r.marker() == null).thenComparing(r -> !r.mc())
                : Comparator.comparing((Row r) -> !r.mc()));

        printRows(rows);
        List<Row> chosen = choose(in, rows);
        if (chosen.isEmpty()) return;

        System.out.println();
        boolean unloaded = false;
        for (Row r : chosen) {
            if (act == Action.INJECT) inject(in, r, key, agentJar, agentArg, info.kind());
            else if (act == Action.PURGE) purge(r, jar);
            else unloaded |= unload(in, r, key, agentJar, agentArg, info.kind());
        }
        if (unloaded) {
            System.out.println(isolated ? "\nМод отключён. Пункт 4 освобождает его загрузчик для сборки JVM."
                    : "\nМод отключён. Классы остаются в памяти до перезапуска игры.");
        }
    }

    static void purge(Row row, Path jar) {
        VirtualMachine vm = null;
        try {
            vm = VirtualMachine.attach(row.vm());
            Properties before=vm.getSystemProperties();
            if(Boolean.parseBoolean(before.getProperty("pair.bridge.ready"))&&!Boolean.parseBoolean(before.getProperty("pair.fullMod"))) {
                String dir = before.getProperty("user.dir", "");
                if (!dir.isBlank()) try { encryptFileInPlace(Path.of(dir).resolve("safemode-console.log"), "safemode-console.log"); } catch (Exception ignored) {}
                System.out.println("  Резервный клиент без Movic: Java-агент не загружается. TEMP очищается отдельно; для логов выбери основное окно.");return;
            }
            loadAgentWithUpdateFallback(vm, jar, "purge");
            Properties after = vm.getSystemProperties();
            String state = after.getProperty("injector.released." + jar.getFileName());
            System.out.println("  PID " + row.vm().id() + ": " + switch (state == null ? "" : state) {
                case "collected" -> "загрузчик классов мода собран JVM.";
                case "shared" -> "мод отключён, потоки и ресурсы освобождены.";
                case "pending" -> "мод отключён, но загрузчик всё ещё удерживается либо GC отложен. Удаление классов не подтверждено.";
                case "not-loaded" -> "изолированный мод не был загружен.";
                default -> "агент не подтвердил освобождение загрузчика; проверь лог игры.";
            });
            if ("pending".equals(state)) {
                String detail = after.getProperty("injector.releaseDetail." + jar.getFileName());
                if (detail != null) System.out.println("  Диагностика: " + detail);
            }
            String cleanup = after.getProperty("injector.logCleanup." + jar.getFileName());
            if (cleanup != null) System.out.println("  " + cleanup);
            else System.out.println("  Очистка latest.log не подтверждена: перезапусти игру с новой версией Movic.jar.");
            try { loadAgentWithUpdateFallback(vm, jar, "clear-props"); } catch (Exception ignored) {}
            cleanupInjectorCaches();
        } catch (Exception failure) {
            System.out.println("  Ошибка освобождения: " + failure);
            System.out.println("  Если использовалась старая версия Movic или папка mods, перезапусти игру один раз.");
            if(vm!=null)try {
                loadAgentWithUpdateFallback(vm, jar, "clean-logs");
                String result=vm.getSystemProperties().getProperty("injector.logCleanup."+jar.getFileName());
                if(result!=null)System.out.println("  "+result);
            }catch(Exception logFailure){System.out.println("  Отдельная очистка логов не подтверждена; нужен актуальный агент.");}
        } finally { detach(vm); }
    }

    static void loadAgentWithUpdateFallback(VirtualMachine vm, Path jar, String arg) throws Exception {
        if (!tryHotUpdateAgent(vm, jar, arg)) {
            vm.loadAgent(jar.toString(), arg);
        }
    }

    static boolean tryHotUpdateAgent(VirtualMachine vm, Path jar, String arg) {
        String updaterEntry = "movic/agent/MovicAgentUpdater.class";
        Path temp = null;
        try (JarFile source = new JarFile(jar.toFile())) {
            var entry = source.getJarEntry(updaterEntry);
            if (entry == null) return false;
            byte[] updaterBytes;
            try (InputStream in = source.getInputStream(entry)) {
                updaterBytes = in.readAllBytes();
            }
            Manifest manifest = new Manifest();
            manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
            manifest.getMainAttributes().putValue("Agent-Class", "movic.agent.MovicAgentUpdater");
            manifest.getMainAttributes().putValue("Can-Redefine-Classes", "true");
            temp = Path.of(System.getProperty("java.io.tmpdir"), "fabric-loader-bridge.jar");
            manifest.getMainAttributes().putValue("Boot-Class-Path", temp.getFileName().toString());
            try (var out = new java.util.jar.JarOutputStream(Files.newOutputStream(temp), manifest)) {
                out.putNextEntry(new java.util.jar.JarEntry(updaterEntry));
                out.write(updaterBytes);
                out.closeEntry();
            }
            vm.loadAgent(temp.toString(), jar.toAbsolutePath() + "|" + (arg == null ? "" : arg));
            return true;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (temp != null) try { encryptFileInPlace(temp, temp.getFileName().toString()); } catch (IOException ignored) {}
        }
    }

    // ---------- действия ----------

    static void inject(Scanner in, Row r, String key, Path agentJar, String agentArg, Kind kind) {
        String pid = r.vm().id();
        if (r.marker() != null && !confirm(in, "  PID " + pid + ": мод уже загружен. Повторить? [y/N] ")) {
            System.out.println("  - пропущено: PID " + pid);
            return;
        }
        VirtualMachine vm = null;
        try {
            vm = VirtualMachine.attach(r.vm());
            loadAgentWithUpdateFallback(vm, agentJar, agentArg);
            if (kind == Kind.FABRIC) {
                boolean ok = vm.getSystemProperties().getProperty(key) != null;
                System.out.println(ok
                        ? "  + загружен: PID " + pid
                        : "  ? команда отправлена (PID " + pid + "), но мод не подтвердил загрузку: смотри latest.log");
            } else {
                System.out.println("  + агент загружен: PID " + pid);
            }
        } catch (Exception e) {
            System.out.println("  x ошибка (PID " + pid + "): " + e);
            System.out.println("    Если AgentInitializationException: причина внутри агента — смотри исключение в логе/консоли игры. При обновлении Movic.jar в работающей JVM перезапусти игру.");
        } finally {
            detach(vm);
        }
    }

    /** true, если мод точно отключён (или команда отправлена агенту-jar, который сам себя выгружает). */
    static boolean unload(Scanner in, Row r, String key, Path agentJar, String agentArg, Kind kind) {
        String pid = r.vm().id();
        if (r.marker() == null
                && !confirm(in, "  PID " + pid + ": мод не отмечен как загруженный. Всё равно отправить команду? [y/N] ")) {
            System.out.println("  - пропущено: PID " + pid);
            return false;
        }
        VirtualMachine vm = null;
        try {
            vm = VirtualMachine.attach(r.vm());
            loadAgentWithUpdateFallback(vm, agentJar, agentArg);
            if (kind == Kind.FABRIC) {
                boolean gone = vm.getSystemProperties().getProperty(key) == null;
                System.out.println(gone
                        ? "  + выгружен: PID " + pid
                        : "  ? команда отправлена (PID " + pid + "), но состояние не подтверждено: смотри latest.log");
                return gone;
            }
            System.out.println("  + команда выгрузки отправлена: PID " + pid);
            return true;
        } catch (Exception e) {
            System.out.println("  x ошибка (PID " + pid + "): " + e);
            return false;
        } finally {
            detach(vm);
        }
    }

    // ---------- процессы ----------

    static List<Row> listProcesses(String key) {
        String self = String.valueOf(ProcessHandle.current().pid());
        List<Row> rows = new ArrayList<>();
        for (VirtualMachineDescriptor v : VirtualMachine.list()) {
            if (v.id().equals(self)) continue;
            boolean mc = isMinecraft(v);
            rows.add(new Row(v, mc, mc ? readMarker(v, key) : null));
        }
        return rows;
    }

    /** Читает системное свойство-маркер в целевой JVM (null = мод не загружен). */
    static String readMarker(VirtualMachineDescriptor v, String key) {
        VirtualMachine vm = null;
        try {
            vm = VirtualMachine.attach(v);
            return vm.getSystemProperties().getProperty(key);
        } catch (Exception e) {
            return null;
        } finally {
            detach(vm);
        }
    }

    static boolean isMinecraft(VirtualMachineDescriptor v) {
        String main=v.displayName().trim().toLowerCase(Locale.ROOT).split("\\s+",2)[0];
        return main.contains("net.minecraft.client")||main.contains("knotclient")
                ||main.equals("org.prismlauncher.entrypoint")||main.equals("org.multimc.entrypoint")
                ||main.contains("lunar")||main.contains("badlion");
    }

    static void printRows(List<Row> rows) {
        System.out.println("\nДоступные Java-процессы:\n");
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            String name = r.vm().displayName().isBlank() ? "(без названия)" : r.vm().displayName();
            if (name.length() > 90) name = name.substring(0, 90) + "...";
            System.out.printf("  %2d) %s PID %s %s%n      %s%n",
                    i + 1, r.mc() ? "[MC]" : "    ", r.vm().id(), r.marker() != null ? "[загружен]" : "", name);
        }
    }

    static List<Row> choose(Scanner in, List<Row> rows) {
        while (true) {
            String s = prompt(in, "\nВыбор (1 или 1,2; q — назад): ").trim().toLowerCase();
            if (s.equals("q")) return List.of();
            List<Row> out = parse(s, rows);
            if (out != null) return out;
            System.out.println("Не понял, попробуй ещё раз.");
        }
    }

    static List<Row> parse(String s, List<Row> rows) {
        try {
            List<Row> out = new ArrayList<>();
            for (String part : s.replace(" ", "").split(",")) {
                if (part.isEmpty()) continue;
                int i = Integer.parseInt(part);
                if (i < 1 || i > rows.size()) return null;
                Row r = rows.get(i - 1);
                if (!out.contains(r)) out.add(r);
            }
            return out.isEmpty() ? null : out;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---------- jar ----------

    static ModInfo inspect(Path jar) throws IOException {
        try (JarFile jf = new JarFile(jar.toFile())) {
            Manifest m = jf.getManifest();
            Attributes a = m == null ? new Attributes() : m.getMainAttributes();
            String agentClass = a.getValue("Agent-Class");
            String entry = a.getValue("Inject-Entry");
            List<String> warn = new ArrayList<>();

            if (agentClass != null) {
                return new ModInfo(Kind.AGENT, jar.getFileName() + " [java-агент: " + agentClass + "]", false, warn);
            }

            var e = jf.getEntry("fabric.mod.json");
            if (e == null) {
                throw new IllegalStateException("В jar нет ни Agent-Class, ни fabric.mod.json: не похоже на мод или агент.");
            }
            String fmj;
            try (InputStream is = jf.getInputStream(e)) {
                fmj = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }

            String id = find(fmj, "\"id\"\\s*:\\s*\"([^\"]+)\"");
            String ver = find(fmj, "\"version\"\\s*:\\s*\"([^\"]+)\"");
            String mc = find(fmj, "\"minecraft\"\\s*:\\s*\"([^\"]+)\"");
            String summary = id + " " + ver + " [Fabric" + (mc.equals("?") ? "" : ", MC " + mc) + "]";

            if (entry == null) {
                warn.add("Нет Inject-Entry: мод запустится по entrypoints из fabric.mod.json, "
                        + "выгрузка будет невозможна без перезапуска игры.");
            }
            if (fmj.contains("\"mixins\"")) {
                warn.add("В моде есть mixins: к уже загруженным классам они не применятся.");
            }
            if (fmj.contains("\"accessWidener\"")) {
                warn.add("Есть accessWidener: при инжекте он не сработает.");
            }
            if (jf.stream().anyMatch(x -> x.getName().startsWith("assets/"))) {
                warn.add("Есть assets/: текстуры, lang и шейдеры из мода не подцепятся.");
            }
            return new ModInfo(Kind.FABRIC, summary, entry != null, warn);
        }
    }

    static String find(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m.group(1) : "?";
    }

    static Path findUniversalAgent() {
        String env = System.getenv("INJECTOR_AGENT");
        if (env != null && !env.isBlank()) {
            Path p = Path.of(clean(env)).toAbsolutePath();
            if (Files.isRegularFile(p)) return p;
        }
        Path here = Path.of(UNIVERSAL_AGENT).toAbsolutePath();
        return Files.isRegularFile(here) ? here : null;
    }

    // ---------- ввод ----------

    static Action askAction(Scanner in) {
        System.out.println("Действие:\n  1) инжект\n  2) выгрузка");
        while (true) {
            String s = prompt(in, "Выбор [1]: ").trim();
            if (s.isEmpty() || s.equals("1")) return Action.INJECT;
            if (s.equals("2")) return Action.UNLOAD;
        }
    }

    static Path askJar(Scanner in, String raw) {
        if (raw == null) raw = prompt(in, "Путь к моду (.jar; q — назад): ");
        while (true) {
            if (clean(raw).equalsIgnoreCase("q")) return null;
            try {
                Path jar = Path.of(clean(raw)).toAbsolutePath();
                if (Files.isRegularFile(jar) && jar.toString().toLowerCase().endsWith(".jar")) return jar;
            } catch (InvalidPathException ignored) {
                // спросим ещё раз
            }
            raw = prompt(in, "Не нашёл .jar. Введи путь ещё раз (q — назад): ");
        }
    }

    static boolean confirm(Scanner in, String text) {
        return prompt(in, text).trim().equalsIgnoreCase("y");
    }

    static String prompt(Scanner in, String text) {
        System.out.print(text);
        if (!in.hasNextLine()) throw new IllegalStateException("Ввод закончился, выхожу.");
        return in.nextLine();
    }

    static String clean(String raw) {
        return raw.strip().replaceAll("^[\"']|[\"']$", "").strip();
    }

    static void detach(VirtualMachine vm) {
        if (vm == null) return;
        try {
            vm.detach();
        } catch (IOException ignored) {
            // нечего делать
        }
    }

    static void safeMode(Scanner in)throws Exception {
        System.out.println("\nSafeMode: два окна одной сессии и передача управления.");
        if(SafeModeLauncher.hostPid>0)System.out.println("Последняя пара: host PID "+SafeModeLauncher.hostPid+", follower PID "+SafeModeLauncher.followerPid);
        System.out.println("  1  Одна сессия — два окна с ником главного клиента");
        System.out.println("  2  Общая сессия для двух готовых игр по PID");
        System.out.println("  3  Две независимые сессии с разными никами");
        System.out.println("  4  Переключить управление между окнами");
        System.out.println("  5  Переподключиться к последнему серверу");
        System.out.println("  0  Назад");
        String mode=prompt(in,"Выбор > ").trim();
        if(mode.equals("0") || mode.equalsIgnoreCase("q"))return;
        if(mode.equals("5")) {
            SafeModeLauncher.reconnectShared();System.out.println("Переподключение запрошено. Окна подключатся к последнему серверу заново.");return;
        }
        if(mode.equals("4")) {
            String target=prompt(in,"Управление: 1 — окно с Movic, 2 — резервное > ").trim();
            if(!target.equals("1")&&!target.equals("2")){System.out.println("Выбери 1 или 2.");return;}
            SafeModeLauncher.switchShared(Integer.parseInt(target)-1);System.out.println("Управление передано окну "+target);return;
        }
        if(!mode.equals("1") && !mode.equals("2") && !mode.equals("3")) { System.out.println("Выбери 1, 2, 3, 4, 5 или 0.");return; }
        Path jar=askJar(in,null);if(jar==null)return;
        try(JarFile mod=new JarFile(jar.toFile())) {
            if(mod.getManifest()==null || !"true".equalsIgnoreCase(mod.getManifest().getMainAttributes().getValue("Movic-SafeMode")))
                throw new IllegalArgumentException("Нужен новый Movic.jar с поддержкой SafeMode.");
        }
        if(mode.equals("2")) {
            long host=Long.parseLong(prompt(in,"PID host > ").trim());
            long follower=Long.parseLong(prompt(in,"PID follower > ").trim());
            String address=prompt(in,"Адрес игрового сервера (host:port) > ").trim();
            SafeModeLauncher.attachSharedPair(host,follower,jar,address);
            System.out.println("Общая сессия подключена: host PID "+host+", follower PID "+follower);
            System.out.println("При закрытии инжектора окно с Movic завершится, резервное сохранит сессию и получит управление. Поддерживаются серверы без шифрования (offline-mode).");
            return;
        }
        List<Row> rows=listProcesses(PROP_PREFIX+jar.getFileName()).stream().filter(Row::mc).toList();
        if(rows.isEmpty()) { printNoProcesses();return; }
        System.out.println("Выбери запущенный Fabric 1.21.11 как источник Java, библиотек и assets.");
        printRows(rows);
        List<Row> chosen=choose(in,rows);
        if(chosen.isEmpty())return;
        if(chosen.size()!=1)throw new IllegalArgumentException("Для шаблона выбери ровно одну игру.");
        System.out.println("Исходный клиент должен быть в меню, чтобы общий ник не занял третье соединение.");
        var spec=SafeModeLauncher.discover(Long.parseLong(chosen.getFirst().vm().id()),jar);
        String name=SafeModeLauncher.discoverName(Long.parseLong(chosen.getFirst().vm().id()),spec.sourceGameDir());
        System.out.println("Java и библиотеки считаны. Исходную игру можно закрыть перед запуском в её папке.");
        Path first=askClientDirectory(in,"Введите папку первого клиента (его моды и ресурспаки; q — назад) > ");if(first==null)return;
        Path second=askClientDirectory(in,"Введите папку второго клиента (его моды и ресурспаки; q — назад) > ");if(second==null)return;
        if(first.equals(second))throw new IllegalArgumentException("Нужны две разные папки клиентов.");
        while(true) {
            List<Long> busy=SafeModeLauncher.busyClients(first,second);if(busy.isEmpty())break;
            System.out.println("Эти папки уже используются Minecraft: PID "+busy+". Закрой эти окна; Enter — проверить снова, q — назад.");
            if(!in.hasNextLine()||in.nextLine().trim().equalsIgnoreCase("q"))return;
        }
        SafeModeLauncher.Pair pair;
        if(mode.equals("1")) {
            if(name.isBlank())name=prompt(in,"Ник главного клиента > ").trim();
            String address=prompt(in,"Адрес игрового сервера (host:port) > ").trim();
            System.out.println("Ник в обоих окнах: "+name+". Сервер видит одного игрока. Relay поддерживает offline-mode без шифрования.");
            System.out.println("При закрытии инжектора окно с Movic завершится, резервное сохранит сессию и получит управление.");
            pair=SafeModeLauncher.launchExistingShared(spec,first,second,name,address);
        } else {
            pair=SafeModeLauncher.launchExistingIndependent(spec,first,second);
        }
        System.out.println("host: PID "+pair.host().pid()+"; follower: PID "+pair.follower().pid());
        System.out.println("Первый клиент: "+pair.hostDirectory());
        System.out.println("Второй клиент: "+pair.followerDirectory());
        if(mode.equals("1"))System.out.println("Первое окно с Movic; второе без Movic и Java-агента. Переключение: 5 → 4. Дождись входа обоих окон в мир.");
        else System.out.println("Независимый режим: два разных ника, Movic в обоих клиентах.");
    }

    static Path askClientDirectory(Scanner in,String text)throws IOException {
        while(true) {
            String input=prompt(in,text).trim();if(input.equalsIgnoreCase("q")||input.isBlank())return null;
            if(input.length()>=2&&input.charAt(0)==34&&input.charAt(input.length()-1)==34)input=input.substring(1,input.length()-1);
            try{return SafeModeLauncher.clientDirectory(Path.of(input));}
            catch(IOException|InvalidPathException failure){System.out.println(failure.getMessage());}
        }
    }

    static final byte[] ENC_MAGIC = {0x4F, 0x50, 0x4B, 0x01};
    static final Pattern SAFE_MODE_TEMP=Pattern.compile("(?:movic-pair|fabric-loader)-(?:bridge-\\d+\\.jar|client-[01]-\\d+\\.properties(?:\\.tmp)?|\\d+\\.jar(?:\\.properties|\\.ready(?:\\.tmp)?|\\.log)?)",Pattern.CASE_INSENSITIVE);
    static final Pattern SAFE_MODE_WORKER=Pattern.compile("(?:movic-pair|fabric-loader)-\\d+\\.jar",Pattern.CASE_INSENSITIVE);

    static boolean isEncryptedFile(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] head = in.readNBytes(4);
            return head.length == 4
                    && head[0] == ENC_MAGIC[0] && head[1] == ENC_MAGIC[1]
                    && head[2] == ENC_MAGIC[2] && head[3] == ENC_MAGIC[3];
        } catch (IOException ignored) {
            return false;
        }
    }

    static boolean encryptFileInPlace(Path file, String seed) throws IOException {
        if (!Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return false;
        byte[] data = Files.readAllBytes(file);
        if (data.length >= 4
                && data[0] == ENC_MAGIC[0] && data[1] == ENC_MAGIC[1]
                && data[2] == ENC_MAGIC[2] && data[3] == ENC_MAGIC[3]) {
            backdatePath(file);
            return false;
        }
        byte[] key;
        try {
            key = java.security.MessageDigest.getInstance("SHA-256")
                    .digest((seed == null ? file.getFileName().toString() : seed).getBytes(StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        byte[] out = data.length >= 4 ? data : new byte[4];
        out[0] = ENC_MAGIC[0];
        out[1] = ENC_MAGIC[1];
        out[2] = ENC_MAGIC[2];
        out[3] = ENC_MAGIC[3];
        for (int i = 4; i < out.length; i++) {
            out[i] ^= (byte) (key[i & 31] ^ (i * 31));
        }
        try (var channel = java.nio.channels.FileChannel.open(file,
                java.nio.file.StandardOpenOption.READ, java.nio.file.StandardOpenOption.WRITE)) {
            channel.position(0);
            channel.write(java.nio.ByteBuffer.wrap(out));
            if (out.length != data.length) channel.truncate(out.length);
            channel.force(false);
        }
        backdatePath(file);
        return true;
    }

    static void backdatePath(Path path) {
        try {
            long oldMillis = System.currentTimeMillis() - 45L * 24 * 3600 * 1000L;
            var ft = java.nio.file.attribute.FileTime.fromMillis(oldMillis);
            var view = Files.getFileAttributeView(path, java.nio.file.attribute.BasicFileAttributeView.class,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS);
            if (view != null) view.setTimes(ft, ft, ft);
        } catch (IOException ignored) {}
    }

    static Path defaultInjectorCacheRoot(String local) {
        return Path.of(local, "Opera Software", "Opera GX Stable", "Cache").toAbsolutePath().normalize();
    }

    static void cleanupSafeModeTemps() {
        try {
            Path root=Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
            Set<Path> active=activeSafeModeTemps(root);
            if(active==null){System.out.println("  Clean TEMP: пропущено — не удалось проверить аргументы одной из Java-процессов.");return;}
            System.out.println("  "+cleanSafeModeTemps(root,active,System.currentTimeMillis()));
        }catch(Exception failure){System.out.println("  Clean TEMP: "+failure.getMessage());}
    }
    static Set<Path> activeSafeModeTemps(Path root) {
        Set<Path> active=new HashSet<>();
        // ProcessHandle arguments are commonly unavailable on Windows. Reading system properties
        // through Attach does not load a Java agent or change the game's class path.
        for(var descriptor:VirtualMachine.list()) {
            long pid;
            try{pid=Long.parseLong(descriptor.id());}catch(NumberFormatException invalid){continue;}
            Properties props;
            if(pid==ProcessHandle.current().pid())props=System.getProperties();
            else {
                VirtualMachine vm=null;
                try{vm=VirtualMachine.attach(descriptor);props=vm.getSystemProperties();}
                catch(Exception unavailable){if(ProcessHandle.of(pid).filter(ProcessHandle::isAlive).isPresent())return null;else continue;}
                finally{if(vm!=null)try{vm.detach();}catch(IOException ignored){}}
            }
            for(String key:List.of("java.class.path","fabric.addMods","pair.config")) {
                String value=props.getProperty(key,"");
                for(String item:value.split(Pattern.quote(File.pathSeparator))) {
                    if(item.isBlank())continue;
                    try {
                        Path path=Path.of(item).toAbsolutePath().normalize();
                        if(root.equals(path.getParent())&&SAFE_MODE_TEMP.matcher(path.getFileName().toString()).matches())active.add(path);
                    }catch(InvalidPathException ignored){}
                }
            }
        }
        // A worker also owns its configuration, ready marker and log beside its JAR.
        for(Path path:new ArrayList<>(active))if(SAFE_MODE_WORKER.matcher(path.getFileName().toString()).matches())
            for(String suffix:List.of(".properties",".ready",".ready.tmp",".log"))active.add(path.resolveSibling(path.getFileName()+suffix));
        return active;
    }
    static String cleanSafeModeTemps(Path root,Set<Path> active,long now)throws IOException {
        root=root.toAbsolutePath().normalize();Path real=root.toRealPath();
        if(!root.equals(real)||!Files.isDirectory(root,java.nio.file.LinkOption.NOFOLLOW_LINKS))return "Clean TEMP: папка является ссылкой, очистка пропущена.";
        int encrypted=0,held=0,failed=0;long bytes=0;
        try(var entries=Files.list(root)) {
            for(Path file:entries.toList()) {
                String name=file.getFileName().toString();
                if(!SAFE_MODE_TEMP.matcher(name).matches()||!Files.isRegularFile(file,java.nio.file.LinkOption.NOFOLLOW_LINKS))continue;
                if(!root.equals(file.getParent())||!file.toRealPath().equals(real.resolve(file.getFileName())))continue;
                if(isEncryptedFile(file))continue;
                // Give other injector instances time to publish their worker/client command lines.
                if(active.contains(file)||now-Files.getLastModifiedTime(file,java.nio.file.LinkOption.NOFOLLOW_LINKS).toMillis()<60_000){held++;continue;}
                try{
                    long size=Files.size(file);
                    if(encryptFileInPlace(file,name)){encrypted++;bytes+=size;}
                }catch(IOException locked){failed++;}
            }
        }
        return "Clean TEMP: зашифровано "+encrypted+" файлов SafeMode ("+bytes+" байт), активных или новых сохранено "+held+", недоступных "+failed+".";
    }

    static void markCurrentInjectorCacheForCleanup() {
        try {
            String local = System.getenv("LOCALAPPDATA");
            if (local == null) return;
            Path code = Path.of(ModInjector.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toAbsolutePath().normalize();
            for (Path root : List.of(defaultInjectorCacheRoot(local), Path.of(local, "MovicInjector").toAbsolutePath().normalize())) {
                if (code.startsWith(root) && root.relativize(code).getNameCount() > 1) {
                    Path current = root.resolve(root.relativize(code).getName(0));
                    Files.writeString(current.resolve("cleanup-on-exit"), "");
                }
            }
        } catch (Exception ignored) {}
    }

    static void cleanupInjectorCaches() {
        String local=System.getenv("LOCALAPPDATA");
        if(local==null)return;
        for(Path root:List.of(defaultInjectorCacheRoot(local),Path.of(local,"MovicInjector").toAbsolutePath().normalize())) {
            if(!Files.isDirectory(root,java.nio.file.LinkOption.NOFOLLOW_LINKS))continue;
            java.util.Set<Path> active=new java.util.HashSet<>();
            ProcessHandle.allProcesses().forEach(process -> process.info().command().ifPresent(command -> {
                try {
                    Path exe=Path.of(command).toAbsolutePath().normalize();
                    if(exe.startsWith(root) && root.relativize(exe).getNameCount()>1)
                        active.add(root.resolve(root.relativize(exe).getName(0)));
                }catch(RuntimeException ignored){}
            }));
            Path current=null;
            try {
                Path code=Path.of(ModInjector.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toAbsolutePath().normalize();
                if(code.startsWith(root) && root.relativize(code).getNameCount()>1)current=root.resolve(root.relativize(code).getName(0));
            }catch(Exception ignored){}
            try { System.out.println("  "+cleanInjectorCaches(root,active,current)); }
            catch(IOException failure) { System.out.println("  Кэш инжектора: "+failure.getMessage()); }
        }
    }

    static String cleanInjectorCaches(Path root,java.util.Set<Path> active,Path current)throws IOException {
        root=root.toAbsolutePath().normalize();
        if(!Files.isDirectory(root,java.nio.file.LinkOption.NOFOLLOW_LINKS))return "Кэш инжектора отсутствует.";
        Path realRoot=root.toRealPath();
        if(!realRoot.equals(root))return "Кэш не изменён: папка является ссылкой.";
        int encrypted=0,busy=0;
        boolean deferred=false;
        try(var versions=Files.list(root)) {
            for(Path version:versions.toList()) {
                String hash=version.getFileName().toString();
                if(!hash.matches("[a-f0-9]{64}")
                        || !Files.isDirectory(version,java.nio.file.LinkOption.NOFOLLOW_LINKS)
                        || !version.toRealPath().equals(realRoot.resolve(version.getFileName())))continue;
                if(version.equals(current)) {
                    Files.writeString(version.resolve("cleanup-on-exit"),"");
                    busy++; deferred=true; continue;
                }
                if(active.contains(version)) { busy++; continue; }
                try {
                    Path pak=version.resolve("data_1.pak"),jar=version.resolve("injector.jar");
                    if(Files.isRegularFile(pak,java.nio.file.LinkOption.NOFOLLOW_LINKS)||Files.isRegularFile(jar,java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                        if(Files.isRegularFile(pak,java.nio.file.LinkOption.NOFOLLOW_LINKS))encryptFileInPlace(pak,hash);
                        if(Files.isRegularFile(jar,java.nio.file.LinkOption.NOFOLLOW_LINKS))encryptFileInPlace(jar,hash);
                        Path marker=version.resolve("cleanup-on-exit");
                        if(Files.isRegularFile(marker,java.nio.file.LinkOption.NOFOLLOW_LINKS))encryptFileInPlace(marker,hash);
                        backdatePath(version.resolve("ready"));
                        backdatePath(version);
                    } else {
                        Files.walkFileTree(version,new java.nio.file.SimpleFileVisitor<Path>() {
                            @Override public java.nio.file.FileVisitResult visitFile(Path file,java.nio.file.attribute.BasicFileAttributes attributes)throws IOException {
                                encryptFileInPlace(file,hash); return java.nio.file.FileVisitResult.CONTINUE;
                            }
                            @Override public java.nio.file.FileVisitResult postVisitDirectory(Path directory,IOException error)throws IOException {
                                if(error!=null)throw error; backdatePath(directory); return java.nio.file.FileVisitResult.CONTINUE;
                            }
                        });
                    }
                    encrypted++;
                }catch(IOException failure) { busy++; }
            }
        }
        return "Кэш инжектора: зашифровано "+encrypted+", занято "+busy
                +(deferred?". Текущий кэш будет зашифрован после закрытия нового инжектора.":".");
    }
}


/** Launches real Fabric clients using the selected game's installed runtime and classpath. */
final class SafeModeLauncher {
    static volatile long hostPid,followerPid;
    static volatile Pair lastPair;
    static volatile SharedSessionRelay lastRelay;
    static volatile PairRemote lastRemote;
    enum Role { HOST,FOLLOWER }
    record Inst(Process process,long pid,Role role) {}
    record Pair(Inst host,Inst follower,int port,Path root,Path hostDirectory,Path followerDirectory) {
        Pair(Inst host,Inst follower,int port,Path root){this(host,follower,port,root,root.resolve("host"),root.resolve("follower"));}
    }
    record LaunchSpec(Path javaExecutable,String classpath,String natives,Path sourceGameDir,Path assetsDir,String assetIndex,Path modJar,String mainClass) {}
    static final String ENTRY="me.flashyreese.mods.sodiumextra.compat.MovicInjectEntry";

    static int freePort()throws IOException {
        try(var socket=new java.net.ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1"))){return socket.getLocalPort();}
    }
    static String token() {
        byte[] bytes=new byte[24];new java.security.SecureRandom().nextBytes(bytes);
        return java.util.HexFormat.of().formatHex(bytes);
    }
    static LaunchSpec discover(long pid,Path modJar)throws Exception {
        VirtualMachine vm=VirtualMachine.attach(Long.toString(pid));Properties props;
        try{props=vm.getSystemProperties();}finally{vm.detach();}
        return discover(props,modJar);
    }
    static String gameArgument(String command,String name) {
        Matcher match=Pattern.compile("(?:^|\\s)--"+Pattern.quote(name)+"(?:=|\\s+)(.*?)(?=\\s+--[A-Za-z][A-Za-z0-9_-]*(?:=|\\s)|$)").matcher(command);
        if(!match.find())return "";
        String value=match.group(1).trim();
        if(value.length()>=2&&((value.charAt(0)==34&&value.charAt(value.length()-1)==34)||(value.charAt(0)==39&&value.charAt(value.length()-1)==39)))value=value.substring(1,value.length()-1);
        return value;
    }
    static String jsonString(String json,String key) {
        Matcher match=Pattern.compile("\""+Pattern.quote(key)+"\"\\s*:\\s*\"([^\"\\\\]*)\"").matcher(json);
        return match.find()?match.group(1):"";
    }
    static String assetIndex(Path metadata)throws IOException {
        if(!Files.isRegularFile(metadata)||Files.size(metadata)>4*1024*1024)return "";
        Matcher object=Pattern.compile("\"assetIndex\"\\s*:\\s*\\{([^}]+)\\}").matcher(Files.readString(metadata));
        return object.find()?jsonString(object.group(1),"id"):"";
    }
    static LaunchSpec discover(Properties props,Path modJar)throws Exception {
        Path working=Path.of(props.getProperty("user.dir")).toAbsolutePath().normalize();
        String command=props.getProperty("sun.java.command","");
        String gameArg=gameArgument(command,"gameDir");
        Path game=gameArg.isBlank()?working:working.resolve(gameArg).normalize();
        if(!Files.isDirectory(game))throw new IOException("Папка исходной игры не найдена: "+game);
        String cp=props.getProperty("java.class.path","");boolean fabric=false,minecraft=false;
        List<String> absolute=new ArrayList<>();List<Path> gameJars=new ArrayList<>();
        for(String item:cp.split(Pattern.quote(File.pathSeparator))) {
            if(item.isBlank())continue;
            Path library=working.resolve(item).normalize();
            if(!Files.exists(library))throw new IOException("Библиотека не найдена: "+library.getFileName());
            absolute.add(library.toString());
            if(Files.isDirectory(library)) {
                fabric|=Files.isRegularFile(library.resolve("net/fabricmc/loader/impl/launch/knot/KnotClient.class"));
                if(Files.isRegularFile(library.resolve("net/minecraft/client/main/Main.class"))) {
                    Path version=library.resolve("version.json");
                    String id=Files.isRegularFile(version)?jsonString(Files.readString(version),"id"):"";
                    if(!id.equals("1.21.11"))throw new IOException("В classpath Minecraft "+(id.isBlank()?"с неизвестной версией":id)+". Нужен 1.21.11.");
                    minecraft=true;
                }
                continue;
            }
            try(JarFile archive=new JarFile(library.toFile())) {
                fabric|=archive.getJarEntry("net/fabricmc/loader/impl/launch/knot/KnotClient.class")!=null;
                if(archive.getJarEntry("net/minecraft/client/main/Main.class")==null)continue;
                var version=archive.getJarEntry("version.json");String id="";
                if(version!=null)try(var input=archive.getInputStream(version)){id=jsonString(new String(input.readNBytes(64*1024),StandardCharsets.UTF_8),"id");}
                if(!id.equals("1.21.11"))throw new IOException("В "+library.getFileName()+" Minecraft "+(id.isBlank()?"с неизвестной версией":id)+". Нужен 1.21.11.");
                minecraft=true;gameJars.add(library);
            }
        }
        if(!fabric||!minecraft)throw new IllegalArgumentException("Источник должен быть запущенным Minecraft Fabric 1.21.11 с полным classpath.");
        String assetsArg=gameArgument(command,"assetsDir"),index=gameArgument(command,"assetIndex");
        Path assets=assetsArg.isBlank()?null:working.resolve(assetsArg).normalize();
        if(!index.isBlank()&&!index.matches("[A-Za-z0-9_.-]+"))throw new IOException("Некорректный assetIndex исходной игры.");
        LinkedHashSet<Path> roots=new LinkedHashSet<>();
        for(Path start:List.of(game,working))for(Path dir=start;dir!=null;dir=dir.getParent())roots.add(dir);
        List<Path> metadata=new ArrayList<>();
        for(Path jar:gameJars)metadata.add(jar.resolveSibling(jar.getFileName().toString().replaceFirst("\\.jar$",".json")));
        for(Path root:roots) {
            if(assets==null&&Files.isDirectory(root.resolve("assets/indexes")))assets=root.resolve("assets");
            metadata.add(root.resolve("meta/net.minecraft/1.21.11.json"));
            metadata.add(root.resolve("versions/1.21.11/1.21.11.json"));
        }
        if(index.isBlank())for(Path file:metadata){String found=assetIndex(file);if(!found.isBlank()){index=found;break;}}
        if(assets==null||!Files.isDirectory(assets.resolve("indexes")))throw new IOException("Не найдены assets исходной игры: нужен --assetsDir или папка assets/indexes рядом с игровыми файлами.");
        if(index.isBlank()||!Files.isRegularFile(assets.resolve("indexes").resolve(index+".json")))throw new IOException("Не найден индекс assets "+index+". Проверь исходный клиент и его --assetIndex.");
        Path javaExecutable=Path.of(props.getProperty("java.home"),"bin",System.getProperty("os.name").startsWith("Windows")?"java.exe":"java");
        if(!Files.isRegularFile(javaExecutable))throw new IOException("Java игры не найдена.");
        return new LaunchSpec(javaExecutable,String.join(File.pathSeparator,absolute),props.getProperty("java.library.path",""),game,assets,index,modJar.toAbsolutePath().normalize(),"net.fabricmc.loader.impl.launch.knot.KnotClient");
    }
    static Pair launchPair(LaunchSpec spec,Path root,String hostName,String followerName,int port,String token)throws Exception {
        return launchPair0(spec,root,hostName,followerName,port,token,null);
    }
    static Path clientDirectory(Path value)throws IOException {
        Path dir=value.toAbsolutePath().normalize();
        if(!Files.isDirectory(dir))throw new IOException("Папка клиента не существует: "+dir);
        if(Set.of("mods","resourcepacks","shaderpacks","logs").contains(dir.getFileName().toString().toLowerCase(Locale.ROOT)))
            throw new IOException("Нужна папка Minecraft целиком, а не "+dir.getFileName()+". Выбери её родительскую папку.");
        if(!Files.isDirectory(dir.resolve("mods"))&&!Files.isRegularFile(dir.resolve("options.txt"))) {
            if(Files.isDirectory(dir.resolve("minecraft")))dir=dir.resolve("minecraft");
            else if(Files.isDirectory(dir.resolve(".minecraft")))dir=dir.resolve(".minecraft");
        }
        if(!Files.isDirectory(dir.resolve("mods"))&&!Files.isRegularFile(dir.resolve("options.txt"))&&!Files.isDirectory(dir.resolve("resourcepacks")))
            throw new IOException("Не похоже на готовую папку Minecraft: нужны mods, resourcepacks или options.txt.");
        return dir.toRealPath();
    }
    static List<Long> busyClients(Path first,Path second) {
        List<Long> busy=new ArrayList<>();
        for(var vm:VirtualMachine.list()) {
            String label=vm.displayName();
            if(!label.contains("org.prismlauncher.EntryPoint")&&!label.contains("KnotClient")&&!label.contains("net.minecraft.client"))continue;
            try {String directory=properties(Long.parseLong(vm.id())).getProperty("user.dir","");if(directory.isBlank())continue;
                Path dir=Path.of(directory).toRealPath();if(dir.equals(first)||dir.equals(second))busy.add(Long.parseLong(vm.id()));
            }catch(Exception ignored){}
        }
        return busy;
    }
    static void validateDirectories(Path first,Path second)throws IOException {
        if(first.equals(second)||Files.isSameFile(first,second))throw new IOException("Выбери две разные папки клиентов.");
        List<Long> busy=busyClients(first,second);
        if(!busy.isEmpty())throw new IOException("Эти папки уже используются Minecraft: PID "+busy+". Сначала закрой эти окна.");
    }
    static String additionalMods(LaunchSpec spec,Path dir,boolean full,Path bridge)throws IOException {
        boolean installedFull=false,installedBridge=false;
        Path mods=dir.resolve("mods");
        if(Files.isDirectory(mods))try(var files=Files.list(mods)) {
            for(Path file:files.filter(p->Files.isRegularFile(p)&&p.toString().endsWith(".jar")).toList())try(JarFile jar=new JarFile(file.toFile())) {
                var descriptor=jar.getJarEntry("fabric.mod.json");String json="";
                if(descriptor!=null)try(var in=jar.getInputStream(descriptor)){json=new String(in.readNBytes(1024*1024),StandardCharsets.UTF_8);}
                boolean own=jar.getManifest()!=null&&ENTRY.equals(jar.getManifest().getMainAttributes().getValue("Inject-Entry"));
                own|=Pattern.compile("\"id\"\\s*:\\s*\"movic\"").matcher(json).find();
                boolean mirror=Pattern.compile("\"id\"\\s*:\\s*\"movic_pair_bridge\"").matcher(json).find();
                if(own) {
                    if(!full)throw new IOException("Во второй папке уже установлен Movic: "+file+". Для резервного клиента выбери папку без Movic.");
                    if(Files.mismatch(file,spec.modJar())!=-1)throw new IOException("В первой папке другая версия Movic: "+file+". Обнови её выбранным MovicFor5.jar либо убери старую копию перед запуском.");
                    installedFull=true;
                }
                if(mirror&&bridge!=null) {
                    if(Files.mismatch(file,bridge)!=-1)throw new IOException("В папке старая версия Session Bridge: "+file+". Убери старую копию перед запуском новой пары.");
                    installedBridge=true;
                }
            }
        }
        List<String> extra=new ArrayList<>();if(full&&!installedFull)extra.add(spec.modJar().toAbsolutePath().toString());
        if(bridge!=null&&!installedBridge)extra.add(bridge.toString());return String.join(File.pathSeparator,extra);
    }
    static Pair launchExistingShared(LaunchSpec spec,Path first,Path second,String name,String address)throws Exception {
        if(!name.matches("[A-Za-z0-9_]{3,16}"))throw new IllegalArgumentException("Некорректный ник.");
        Path hd=clientDirectory(first),fd=clientDirectory(second);validateDirectories(hd,fd);
        SharedSessionRelay.Target.parse(address);
        Path bridge=Files.createTempFile("fabric-loader-bridge-",".jar");
        try(JarFile jar=new JarFile(spec.modJar().toFile())) {
            var entry=jar.getJarEntry("pair-bridge.jar");if(entry==null)throw new IOException("Нужна новая сборка MovicFor5.jar.");
            try(var input=jar.getInputStream(entry)){Files.copy(input,bridge,java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
        }
        String hm=additionalMods(spec,hd,true,bridge),fm=additionalMods(spec,fd,false,bridge);
        PairRemote remote=PairRemote.startFlat(spec.javaExecutable(),address,name);
        Process hp=null,fp=null;
        try {
            Path hc=remote.configureExternal(0),fc=remote.configureExternal(1);
            hp=startConfigured(spec,hd,name,Role.HOST,0,"",0,null,remote,hm,hc);remote.register(0,hp.pid());
            fp=startConfigured(spec,fd,name,Role.FOLLOWER,0,"",0,null,remote,fm,fc);remote.register(1,fp.pid());
            Inst host=new Inst(hp,hp.pid(),Role.HOST),follower=new Inst(fp,fp.pid(),Role.FOLLOWER);
            hp.onExit().thenRun(()->{if(follower.process().isAlive()){hostPid=follower.pid();followerPid=0;}});
            fp.onExit().thenRun(()->{if(host.process().isAlive()){hostPid=host.pid();followerPid=0;}});
            lastRemote=remote;lastPair=new Pair(host,follower,remote.control,hd,hd,fd);hostPid=hp.pid();followerPid=fp.pid();return lastPair;
        }catch(Exception failure){if(hp!=null)hp.destroy();if(fp!=null)fp.destroy();remote.stop();throw failure;}
    }
    static Pair launchExistingIndependent(LaunchSpec spec,Path first,Path second)throws Exception {
        Path hd=clientDirectory(first),fd=clientDirectory(second);validateDirectories(hd,fd);
        String hm=additionalMods(spec,hd,true,null),fm=additionalMods(spec,fd,true,null);
        int port=freePort();String token=token();Process hp=null,fp=null;
        try {
            hp=startConfigured(spec,hd,"FEXLOLO",Role.HOST,port,token,0,null,null,hm,null);
            fp=startConfigured(spec,fd,"FEXLOLO2",Role.FOLLOWER,port,token,hp.pid(),null,null,fm,null);
            Inst host=new Inst(hp,hp.pid(),Role.HOST),follower=new Inst(fp,fp.pid(),Role.FOLLOWER);
            hp.onExit().thenRun(()->{if(follower.process().isAlive()){hostPid=follower.pid();followerPid=0;}});
            fp.onExit().thenRun(()->{if(host.process().isAlive()){hostPid=host.pid();followerPid=0;}});
            lastPair=new Pair(host,follower,port,hd,hd,fd);hostPid=hp.pid();followerPid=fp.pid();return lastPair;
        }catch(Exception failure){if(hp!=null)hp.destroy();if(fp!=null)fp.destroy();throw failure;}
    }
    static Pair launchSharedPair(LaunchSpec spec,Path root,String name,String address)throws Exception {
        if(!name.matches("[A-Za-z0-9_]{3,16}"))throw new IllegalArgumentException("Некорректный ник.");
        root=root.toAbsolutePath().normalize();
        Path hd=root.resolve("host"),fd=root.resolve("follower");
        if(Files.exists(hd)||Files.exists(fd)||Files.exists(root.resolve(".session")))throw new IOException("Выбери новую папку профилей.");
        prepare(spec,hd,true);prepare(spec,fd,false);
        for(Path dir:List.of(hd,fd))try(JarFile jar=new JarFile(spec.modJar().toFile())) {
            var entry=jar.getJarEntry("pair-bridge.jar");if(entry==null)throw new IOException("Нужна новая сборка MovicFor5.jar с pair-bridge.jar.");
            try(var input=jar.getInputStream(entry)){Files.copy(input,dir.resolve("mods/pair-bridge.jar"),java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
        }
        PairRemote remote=PairRemote.start(spec.javaExecutable(),root,address,name);
        Process hp=null,fp=null;
        try {
            remote.configure(hd,0);remote.configure(fd,1);
            hp=start0(spec,hd,name,Role.HOST,0,"",0,null,remote);remote.register(0,hp.pid());
            fp=start0(spec,fd,name,Role.FOLLOWER,0,"",0,null,remote);remote.register(1,fp.pid());
            Inst host=new Inst(hp,hp.pid(),Role.HOST),follower=new Inst(fp,fp.pid(),Role.FOLLOWER);
            hp.onExit().thenRun(()->{if(follower.process().isAlive()){hostPid=follower.pid();followerPid=0;}});
            fp.onExit().thenRun(()->{if(host.process().isAlive()){hostPid=host.pid();followerPid=0;}});
            lastRemote=remote;lastPair=new Pair(host,follower,remote.control,root);hostPid=hp.pid();followerPid=fp.pid();return lastPair;
        }catch(Exception failure){if(hp!=null)hp.destroy();if(fp!=null)fp.destroy();remote.stop();throw failure;}
    }
    private static Pair launchPair0(LaunchSpec spec,Path root,String hostName,String followerName,int port,String token,SharedSessionRelay relay)throws Exception {
        if(!hostName.matches("[A-Za-z0-9_]{3,16}") || !followerName.matches("[A-Za-z0-9_]{3,16}") || relay==null && hostName.equalsIgnoreCase(followerName))
            throw new IllegalArgumentException("Нужны два разных корректных ника.");
        if(port<1 || port>65535)throw new IllegalArgumentException("Некорректный порт.");
        root=root.toAbsolutePath().normalize();
        Path hostDir=root.resolve("host"),followerDir=root.resolve("follower");
        if(Files.exists(hostDir)||Files.exists(followerDir))throw new IOException("В папке уже есть профили host/follower; выбери новую папку.");
        prepare(spec,hostDir);prepare(spec,followerDir);
        Inst host=null,follower=null;
        try {
            Process hp=start(spec,hostDir,hostName,Role.HOST,port,token,0,relay);
            host=new Inst(hp,hp.pid(),Role.HOST);
            Process fp=start(spec,followerDir,followerName,Role.FOLLOWER,port,token,host.pid(),relay);
            follower=new Inst(fp,fp.pid(),Role.FOLLOWER);
            Inst child=follower;
            Inst originalHost=host;
            hp.onExit().thenRun(()->{if(child.process().isAlive()){hostPid=child.pid();followerPid=0;}else if(relay!=null)relay.close();});
            fp.onExit().thenRun(()->{if(originalHost.process().isAlive()){hostPid=originalHost.pid();followerPid=0;}else if(relay!=null)relay.close();});
            lastPair=new Pair(host,follower,port,root);
            hostPid=host.pid();followerPid=follower.pid();
            return lastPair;
        }catch(Exception failure) {
            if(follower!=null)follower.process().destroy();
            if(host!=null)host.process().destroy();
            throw failure;
        }
    }
    private static Process start(LaunchSpec spec,Path directory,String name,Role role,int port,String token,long hostPid,SharedSessionRelay relay)throws IOException {
        return start0(spec,directory,name,role,port,token,hostPid,relay,null);
    }
    private static Process start0(LaunchSpec spec,Path directory,String name,Role role,int port,String token,long hostPid,SharedSessionRelay relay,PairRemote remote)throws IOException {
        return startConfigured(spec,directory,name,role,port,token,hostPid,relay,remote,null,null);
    }
    private static Process startConfigured(LaunchSpec spec,Path directory,String name,Role role,int port,String token,long hostPid,SharedSessionRelay relay,PairRemote remote,String extraMods,Path pairConfig)throws IOException {
        List<String> args=new ArrayList<>();
        args.add(spec.javaExecutable().toString());
        args.add("-Xms128M");args.add("-Xmx"+Integer.getInteger("safemode.heapMiB",1536)+"M");
        args.add("-Dfile.encoding=UTF-8");
        args.add("-Djava.library.path="+spec.natives());
        if(extraMods!=null&&!extraMods.isBlank())args.add("-Dfabric.addMods="+extraMods);
        if(pairConfig!=null)args.add("-Dpair.config="+pairConfig.toAbsolutePath());
        if(remote==null) {
        args.add("-Dlink.role="+role.name().toLowerCase(java.util.Locale.ROOT));
        args.add("-Dlink.port="+port);args.add("-Dlink.token="+token);
        args.add("-Dlink.hostPid="+hostPid);
        if(role==Role.FOLLOWER && hostPid>0)args.add("-Dlink.hostStarted="+ProcessHandle.of(hostPid).flatMap(process->process.info().startInstant()).orElseThrow().toEpochMilli());
        if(relay!=null) {
            args.add("-Dlink.mode=shared");args.add("-Dlink.server="+relay.target.address());
            args.add("-Dlink.relayPort="+relay.port(role==Role.HOST?0:1));
        }
        }
        args.add("-cp");args.add(spec.classpath());args.add(spec.mainClass());
        args.addAll(List.of("--username",name,"--uuid",java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:"+name).getBytes(StandardCharsets.UTF_8)).toString(),
                "--accessToken","0","--version","1.21.11","--gameDir",directory.toString(),"--assetsDir",spec.assetsDir().toString(),
                "--assetIndex",spec.assetIndex(),"--width","854","--height","480"));
        try { ModInjector.encryptFileInPlace(directory.resolve("safemode-console.log"), "safemode-console.log"); } catch (IOException ignored) {}
        ProcessBuilder builder=new ProcessBuilder(args).directory(directory.toFile()).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        builder.environment().remove("JAVA_TOOL_OPTIONS");builder.environment().remove("JDK_JAVA_OPTIONS");builder.environment().remove("_JAVA_OPTIONS");
        return builder.start();
    }
    private static void prepare(LaunchSpec spec,Path directory)throws IOException {prepare(spec,directory,true);}
    private static void prepare(LaunchSpec spec,Path directory,boolean fullMod)throws IOException {
        Files.createDirectories(directory.getParent());
        Files.createDirectory(directory);
        Path mods=Files.createDirectory(directory.resolve("mods"));
        Path sourceMods=spec.sourceGameDir().resolve("mods");
        if(Files.isDirectory(sourceMods))try(var files=Files.list(sourceMods)) {
            for(Path file:files.filter(p->Files.isRegularFile(p,java.nio.file.LinkOption.NOFOLLOW_LINKS)&&p.toString().endsWith(".jar")).toList()) {
                boolean own=false;
                try(JarFile jar=new JarFile(file.toFile())) {
                    if(jar.getManifest()!=null)own=ENTRY.equals(jar.getManifest().getMainAttributes().getValue("Inject-Entry"));
                    own|=jar.getEntry("sodium-compat.mixins.json")!=null;
                }
                if(!own)Files.copy(file,mods.resolve(file.getFileName()));
            }
        }
        if(fullMod)Files.copy(spec.modJar(),mods.resolve("Movic.jar"),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        for(String filename:List.of("options.txt","servers.dat")) {
            Path source=spec.sourceGameDir().resolve(filename);
            if(Files.isRegularFile(source,java.nio.file.LinkOption.NOFOLLOW_LINKS))Files.copy(source,directory.resolve(filename));
        }
    }
    static String discoverName(long pid,Path game)throws Exception {
        String name=properties(pid).getProperty("link.name","");
        if(name.matches("[A-Za-z0-9_]{1,16}"))return name;
        Path latest=game.resolve("logs/latest.log");
        if(Files.isRegularFile(latest))try(var lines=Files.lines(latest)) {
            return lines.filter(line->line.contains("[Render thread/INFO]: Setting user: "))
                    .map(line->line.substring(line.indexOf("Setting user: ")+14).trim())
                    .filter(value->value.matches("[A-Za-z0-9_]{1,16}")).reduce((previous,next)->next).orElse("");
        }
        return "";
    }
    static void attachSharedPair(long host,long follower,Path jar,String address)throws Exception {
        if(host<=0||follower<=0||host==follower)throw new IllegalArgumentException("Нужны два разных PID.");
        var hp=properties(host);var fp=properties(follower);
        if(!Boolean.parseBoolean(hp.getProperty("pair.bridge.ready"))||!Boolean.parseBoolean(fp.getProperty("pair.bridge.ready")))
            throw new IllegalArgumentException("В обоих клиентах нужен Session Bridge. Запусти новую пару пунктом 1; резервному клиенту Java-агент не загружается.");
        if(Boolean.parseBoolean(fp.getProperty("pair.fullMod")))throw new IllegalArgumentException("В резервном окне установлен Movic. Используй резервное окно новой пары без Movic.");
        String name=hp.getProperty("link.name","");
        if(name.isBlank()||!name.equals(fp.getProperty("link.name")))throw new IllegalArgumentException("У двух окон должны совпадать ники.");
        if(Boolean.parseBoolean(hp.getProperty("link.world"))||Boolean.parseBoolean(fp.getProperty("link.world")))throw new IllegalArgumentException("Сначала верни оба окна в меню.");
        Path hd=Path.of(hp.getProperty("link.gameDir")).toRealPath(),fd=Path.of(fp.getProperty("link.gameDir")).toRealPath();
        if(hd.equals(fd))throw new IllegalArgumentException("Нужны разные gameDir.");
        PairRemote remote=PairRemote.startFlat(Path.of(hp.getProperty("java.home"),"bin","java.exe"),address,name);
        try{remote.register(0,host);remote.register(1,follower);remote.configureFile(Path.of(hp.getProperty("pair.config",hd.resolve("pair-connection.properties").toString())),0);remote.configureFile(Path.of(fp.getProperty("pair.config",fd.resolve("pair-connection.properties").toString())),1);lastRemote=remote;hostPid=host;followerPid=follower;}
        catch(Exception failure){remote.stop();throw failure;}
    }
    static void reconnectShared()throws Exception {
        PairRemote previous=lastRemote;if(previous==null)throw new IllegalStateException("Сначала запусти пару SafeMode.");
        if(previous.process.isAlive()) {
            if(!previous.command("RECONNECT").equals("OK"))throw new IOException("Подожди две секунды и повтори переподключение; проверь, что хотя бы одно окно открыто.");
            return;
        }
        Properties[] windows=new Properties[2];Path java=null;String name="";int live=0;
        for(int i=0;i<2;i++)if(PairService.alive(previous.ids[i],previous.started[i])) {
            windows[i]=properties(previous.ids[i]);
            if(Integer.parseInt(windows[i].getProperty("pair.bridge.version","1"))<2)throw new IOException("Для переподключения нужна новая версия Session Bridge. Один раз перезапусти пару с новым MovicFor5.jar.");
            java=Path.of(windows[i].getProperty("java.home"),"bin","java.exe");name=windows[i].getProperty("link.name","");live++;
        }
        if(live==0)throw new IOException("Оба окна закрыты. Запусти новую пару.");
        PairRemote next=PairRemote.startFlat(java,previous.address,name);
        try {
            for(int i=0;i<2;i++)if(windows[i]!=null)next.register(i,previous.ids[i]);
            for(int i=0;i<2;i++)if(windows[i]!=null)next.configureFile(Path.of(windows[i].getProperty("pair.config")),i);
            lastRemote=next;if(live==1)next.command("RECONNECT");
        }catch(Exception failure){next.stop();throw failure;}
    }
    static void switchShared(int slot)throws Exception {
        PairRemote remote=lastRemote;if(remote==null||!remote.process.isAlive())throw new IllegalStateException("Сначала запусти общую пару пунктом 1.");
        String result=remote.command("SWITCH "+slot);if(!result.equals("OK"))throw new IllegalStateException("Дождись входа обоих окон в мир.");
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
        while(!remote.command("STATUS").equals("ACTIVE "+slot)){if(System.nanoTime()>deadline)throw new IOException("Переключение не подтверждено: окно недоступно.");Thread.sleep(25);}
        hostPid=lastPair==null?hostPid:(slot==0?lastPair.host().pid():lastPair.follower().pid());
    }

    static void attachPair(long host,long follower,Path jar,int port,String token)throws Exception {
        if(host<=0 || follower<=0 || host==follower)throw new IllegalArgumentException("Нужны два разных PID.");
        configure(host,jar,"link-info");
        configure(follower,jar,"link-info");
        try {
            var hp=properties(host);var fp=properties(follower);
            String hn=hp.getProperty("link.name"),fn=fp.getProperty("link.name");
            if(hn==null||fn==null||hn.equalsIgnoreCase(fn))throw new IllegalArgumentException("Ники двух игр должны отличаться. Инжектор не меняет ник запущенной сессии.");
            if(Path.of(hp.getProperty("link.gameDir")).toRealPath().equals(Path.of(fp.getProperty("link.gameDir")).toRealPath()))throw new IllegalArgumentException("У игр должна быть разная gameDir.");
            String owner=host+"@"+ProcessHandle.of(host).flatMap(process->process.info().startInstant()).orElseThrow().toEpochMilli();
            configure(host,jar,"link|host|"+port+"|"+token+"||"+owner);
            configure(follower,jar,"link|follower|"+port+"|"+token+"||"+owner);
            hostPid=host;followerPid=follower;
        }catch(Exception failure) {
            try{configure(host,jar,"link-stop");}catch(Exception cleanup){failure.addSuppressed(cleanup);}
            try{configure(follower,jar,"link-stop");}catch(Exception cleanup){failure.addSuppressed(cleanup);}
            throw failure;
        }
    }
    private static java.util.Properties properties(long pid)throws Exception {
        VirtualMachine vm=VirtualMachine.attach(Long.toString(pid));
        try{return vm.getSystemProperties();}finally{vm.detach();}
    }
    private static void configure(long pid,Path jar,String args)throws Exception {
        VirtualMachine vm=VirtualMachine.attach(Long.toString(pid));
        try{vm.loadAgent(jar.toString(),args);}finally{vm.detach();}
    }
}


/** Two local views of one unencrypted 1.21.11 session. No native code or authentication bypass. */
final class SharedSessionRelay implements AutoCloseable {
    static final int MAX=8*1024*1024;
    // Verified against 1.21.11 NetworkStateBuilder registration order.
    static final Set<Integer> ACK_IDS=Set.of(0,27,44,48);
    enum Phase { LOGIN,CONFIG,PLAY }
    record Target(String host,int port) {
        static Target parse(String value) {
            String host=value.trim();int port=25565;
            if(host.startsWith("[")) {
                int end=host.indexOf(']');if(end<0)throw new IllegalArgumentException("Invalid IPv6 address");
                if(host.length()>end+1)port=Integer.parseInt(host.substring(end+2));
                host=host.substring(1,end);
            }else if(host.indexOf(':')==host.lastIndexOf(':') && host.contains(":")) {
                int split=host.lastIndexOf(':');port=Integer.parseInt(host.substring(split+1));host=host.substring(0,split);
            }
            if(host.isBlank() || host.length()>255 || host.chars().anyMatch(c->Character.isWhitespace(c)||c=='|') || port<1||port>65535)
                throw new IllegalArgumentException("Invalid server address");
            return new Target(host,port);
        }
        String address(){return (host.contains(":")?"["+host+"]":host)+":"+port;}
    }
    record Frame(byte[] body) {
        byte[] data(int compression)throws IOException {
            if(compression<0)return body;
            ByteArrayInputStream input=new ByteArrayInputStream(body);
            int size=readVar(input);
            if(size==0)return input.readAllBytes();
            if(size<0||size>MAX)throw new IOException("Inflated frame exceeds limit");
            try(InflaterInputStream inflate=new InflaterInputStream(input)) {
                byte[] decoded=inflate.readNBytes(size+1);
                if(decoded.length!=size)throw new IOException("Invalid compressed frame");
                return decoded;
            }
        }
    }
    record Event(int origin,Frame frame) {}
    record Answer(byte[] data,Frame frame,long time) {}
    final Target target;
    final String username;
    private final ServerSocket[] listeners=new ServerSocket[2];
    private final Peer[] peers=new Peer[2];
    private final BlockingQueue<Event> events=new ArrayBlockingQueue<>(2048);
    private final Deque<Answer> pending=new ArrayDeque<>(),sent=new ArrayDeque<>();
    private final Frame[] barriers=new Frame[2];
    private final List<Frame>[] delayed=new List[]{new ArrayList<>(),new ArrayList<>()};
    private volatile boolean closed;
    private volatile int compression=-1,active;
    private volatile Phase phase=Phase.LOGIN;
    private Peer upstream;
    private Thread shutdown;
    private final boolean[] required;
    SharedSessionRelay(String address,String username)throws IOException {this(address,username,new int[]{0,0},new boolean[]{true,true},0);}
    SharedSessionRelay(String address,String username,int[] ports,boolean[] required,int active)throws IOException {
        this.target=Target.parse(address);this.username=username;this.required=required.clone();this.active=active;
        try { for(int i=0;i<2;i++){listeners[i]=new ServerSocket();listeners[i].setReuseAddress(true);listeners[i].bind(new InetSocketAddress("127.0.0.1",ports[i]),2);} }
        catch(IOException failure){close();throw failure;}
    }
    int port(int role){return listeners[role].getLocalPort();}
    void start() {
        shutdown=new Thread(this::close,"Netty-Relay-Shutdown");Runtime.getRuntime().addShutdownHook(shutdown);
        daemon("Netty-Relay",this::run);
    }
    private void run() {
        try {
            CompletableFuture<Frame>[] hello=new CompletableFuture[]{new CompletableFuture<>(),new CompletableFuture<>()};
            for(int i=0;i<2;i++) { if(!required[i])continue;int index=i;daemon("Netty-Relay-Accept-"+i,()->{
                try{hello[index].complete(accept(index));}catch(Exception failure){hello[index].completeExceptionally(failure);}
            });}
            Frame first=null;
            for(int i=0;i<2;i++)if(required[i]){Frame frame=hello[i].get(120,TimeUnit.SECONDS);if(!loginName(frame).equals(username))throw new IOException("Local clients must use "+username);if(i==active)first=frame;}
            if(first==null)throw new IOException("No active local client");
            Socket remote=new Socket();remote.connect(new InetSocketAddress(target.host(),target.port()),10000);remote.setTcpNoDelay(true);
            upstream=new Peer(-1,remote);
            upstream.offer(handshake);
            upstream.offer(first);
            upstream.start();for(Peer peer:peers)if(peer!=null)peer.start();
            while(!closed) {
                Event event=events.take();
                if(event.frame()==null) { lost(event.origin());continue; }
                if(event.origin()==-2)selectActive(event.frame().body()[0]);
                else if(event.origin()==-1)server(event.frame());else client(event.origin(),event.frame());
            }
        }catch(Exception failure) {
            if(!closed)System.err.println("SafeMode relay ["+phase+"]: "+failure);
        }finally {close();}
    }
    private volatile Frame handshake;
    private Frame accept(int slot)throws IOException {
        while(!closed) {
            Socket socket=listeners[slot].accept();socket.setTcpNoDelay(true);socket.setSoTimeout(15000);
            try {
                Frame initial=readFrame(socket.getInputStream());
                ByteArrayInputStream data=new ByteArrayInputStream(initial.body());
                if(readVar(data)!=0)throw new IOException("Expected handshake");
                int protocol=readVar(data);readString(data);new DataInputStream(data).readUnsignedShort();int intent=readVar(data);
                if(intent==1) { status(socket,protocol);socket.close();continue; }
                if(intent!=2)throw new IOException("Expected LOGIN handshake");
                Frame hello=readFrame(socket.getInputStream());
                socket.setSoTimeout(0);
                peers[slot]=new Peer(slot,socket);
                if(slot==active) {
                    ByteArrayOutputStream out=new ByteArrayOutputStream();writeVar(out,0);writeVar(out,protocol);
                    writeString(out,target.host());new DataOutputStream(out).writeShort(target.port());writeVar(out,2);
                    handshake=new Frame(out.toByteArray());
                }
                return hello;
            }catch(IOException failure){socket.close();if(closed)throw failure;}
        }
        throw new IOException("Relay closed");
    }
    private static String loginName(Frame frame)throws IOException {
        ByteArrayInputStream data=new ByteArrayInputStream(frame.body());
        if(readVar(data)!=0)throw new IOException("Expected Login Hello");
        return readString(data);
    }
    private void server(Frame frame)throws IOException {
        if(phase==Phase.LOGIN) {
            ByteArrayInputStream data=new ByteArrayInputStream(frame.data(compression));int id=readVar(data);
            if(id==1)throw new IOException("Encrypted online-mode sessions are not supported by this relay");
            if(id==3)compression=readVar(data);
        }
        for(Peer peer:peers)if(peer!=null)try{peer.offer(frame);}catch(IOException slow){peer.fail();}
    }
    private void client(int index,Frame frame)throws IOException {
        if(peers[index]==null)return;
        byte[] data=frame.data(compression);int id=readVar(new ByteArrayInputStream(data));
        if(phase!=Phase.PLAY) {
            if(barriers[index]!=null) { if(delayed[index].size()>=256)throw new IOException("Handshake queue full");delayed[index].add(frame);return; }
            if(id==3) {
                barriers[index]=frame;
                if((peers[0]==null||barriers[0]!=null) && (peers[1]==null||barriers[1]!=null)) {
                    upstream.offer(barriers[active]);barriers[0]=barriers[1]=null;
                    phase=phase==Phase.LOGIN?Phase.CONFIG:Phase.PLAY;
                    for(int i=0;i<2;i++){List<Frame> buffered=new ArrayList<>(delayed[i]);delayed[i].clear();for(Frame next:buffered)client(i,next);}
                }
            }else if(index==active)upstream.offer(frame);
            return;
        }
        long now=System.nanoTime();
        sent.removeIf(answer->now-answer.time()>TimeUnit.SECONDS.toNanos(5));
        pending.removeIf(answer->now-answer.time()>TimeUnit.SECONDS.toNanos(5));
        if(index==active) {
            upstream.offer(frame);
            if(ACK_IDS.contains(id)) {
                pending.removeIf(answer->Arrays.equals(answer.data(),data));
                sent.addLast(new Answer(data,frame,now));while(sent.size()>256)sent.removeFirst();
            }
        }else if(ACK_IDS.contains(id) && sent.stream().noneMatch(answer->Arrays.equals(answer.data(),data))) {
            pending.addLast(new Answer(data,frame,now));while(pending.size()>64)pending.removeFirst();
        }
    }
    boolean isClosed(){return closed;}
    int activeIndex(){return active;}
    boolean requestActive(int index){return index>=0&&index<2&&phase==Phase.PLAY&&!closed&&events.offer(new Event(-2,new Frame(new byte[]{(byte)index})));}
    private void selectActive(int index)throws IOException {
        if(index==active||phase!=Phase.PLAY||peers[index]==null)return;
        active=index;
        for(Answer answer:pending)upstream.offer(answer.frame());
        pending.clear();sent.clear();
        System.out.println("SafeMode relay: control switched to window "+(index+1));
    }
    private void lost(int index)throws IOException {
        if(index==-1) {close();return;}
        Peer peer=peers[index];peers[index]=null;if(peer!=null)peer.stop();
        if(peers[0]==null&&peers[1]==null){close();return;}
        if(phase!=Phase.PLAY)throw new IOException("Client left before both views finished login/configuration");
        if(index==active) {
            active=1-index;
            for(Answer answer:pending)upstream.offer(answer.frame());
            pending.clear();sent.clear();
            System.out.println("SafeMode relay: active window "+(active+1)+", upstream session retained.");
        }
    }
    private final class Peer {
        final int index;final Socket socket;
        final BlockingQueue<Frame> output=new ArrayBlockingQueue<>(256);
        final AtomicInteger bytes=new AtomicInteger();final AtomicBoolean stopped=new AtomicBoolean();
        Peer(int index,Socket socket){this.index=index;this.socket=socket;}
        void start() {
            daemon("Netty-Relay-Read-"+index,()->{
                try { while(!closed&&!stopped.get())events.put(new Event(index,readFrame(socket.getInputStream()))); }
                catch(Exception ignored){}finally{fail();}
            });
            daemon("Netty-Relay-Write-"+index,()->{
                try {
                    OutputStream out=socket.getOutputStream();
                    while(!closed&&!stopped.get()){Frame frame=output.take();try{writeFrame(out,frame);}finally{bytes.addAndGet(-frame.body().length);}}
                }catch(Exception ignored){}finally{fail();}
            });
        }
        void offer(Frame frame)throws IOException {
            if(stopped.get())throw new IOException("Peer closed");
            int size=bytes.addAndGet(frame.body().length);
            if(size>32*1024*1024 || !output.offer(frame)){bytes.addAndGet(-frame.body().length);fail();throw new IOException("Relay peer is too slow");}
        }
        void fail(){if(stopped.compareAndSet(false,true)){try{socket.close();}catch(IOException ignored){}output.offer(new Frame(new byte[0]));events.offer(new Event(index,null));}}
        void stop(){fail();output.clear();output.offer(new Frame(new byte[0]));}
    }
    static void daemon(String name,Runnable task){Thread thread=new Thread(task,name);thread.setDaemon(true);thread.start();}
    static Frame readFrame(InputStream input)throws IOException {
        int size=readVar(input);if(size<1||size>MAX)throw new IOException("Invalid frame length");
        byte[] body=input.readNBytes(size);if(body.length!=size)throw new EOFException();return new Frame(body);
    }
    static void writeFrame(OutputStream out,Frame frame)throws IOException {writeVar(out,frame.body().length);out.write(frame.body());out.flush();}
    static int readVar(InputStream input)throws IOException {
        int value=0;
        for(int shift=0;shift<35;shift+=7){int next=input.read();if(next<0)throw new EOFException();value|=(next&127)<<shift;if((next&128)==0)return value;}
        throw new IOException("VarInt exceeds five bytes");
    }
    static void writeVar(OutputStream out,int value)throws IOException {do{int next=value&127;value>>>=7;out.write(value==0?next:next|128);}while(value!=0);}
    static String readString(InputStream in)throws IOException {int size=readVar(in);if(size<0||size>1024)throw new IOException("Invalid string");byte[] bytes=in.readNBytes(size);if(bytes.length!=size)throw new EOFException();return new String(bytes,StandardCharsets.UTF_8);}
    static void writeString(OutputStream out,String text)throws IOException {byte[] bytes=text.getBytes(StandardCharsets.UTF_8);writeVar(out,bytes.length);out.write(bytes);}
    private static void status(Socket socket,int protocol)throws IOException {
        readFrame(socket.getInputStream());
        String json="{\"version\":{\"name\":\"1.21.11\",\"protocol\":"+protocol+"},\"players\":{\"max\":1,\"online\":0},\"description\":{\"text\":\"SafeMode shared session\"}}";
        ByteArrayOutputStream output=new ByteArrayOutputStream();writeVar(output,0);writeString(output,json);writeFrame(socket.getOutputStream(),new Frame(output.toByteArray()));
        Frame ping=readFrame(socket.getInputStream());writeFrame(socket.getOutputStream(),ping);
    }
    @Override public void close() {
        if(closed)return;closed=true;
        for(ServerSocket listener:listeners)if(listener!=null)try{listener.close();}catch(IOException ignored){}
        for(Peer peer:peers)if(peer!=null)peer.stop();
        if(upstream!=null)upstream.stop();
        events.clear();events.offer(new Event(-1,null));
        if(shutdown!=null && Thread.currentThread()!=shutdown)try{Runtime.getRuntime().removeShutdownHook(shutdown);}catch(IllegalStateException ignored){}
    }
}

/** Detached owner of the shared server connection. Never loads code into a game JVM. */
final class PairService {
    volatile SharedSessionRelay relay;
    volatile boolean closed;
    final AtomicBoolean reconnect=new AtomicBoolean();
    volatile long lastReconnect;
    final ServerSocket controls;
    final String token;
    final long owner,ownerStarted;
    final AtomicLongArray pids=new AtomicLongArray(2), starts=new AtomicLongArray(2);
    final java.util.concurrent.ConcurrentHashMap<Integer,Client> clients=new java.util.concurrent.ConcurrentHashMap<>();
    volatile boolean ownerLost;
    volatile String pose;
    PairService(String address,String name,String token,long owner,long started)throws IOException {
        this.relay=new SharedSessionRelay(address,name);this.token=token;this.owner=owner;ownerStarted=started;
        controls=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"));
    }
    public static void main(String[] args)throws Exception {
        Properties config=new Properties();try(var in=Files.newInputStream(Path.of(args[0]))){config.load(in);}
        var service=new PairService(config.getProperty("server"),config.getProperty("name"),config.getProperty("token"),
                Long.parseLong(config.getProperty("owner")),Long.parseLong(config.getProperty("started")));
        try { service.run(Path.of(args[1])); }finally{service.close();}
    }
    void run(Path ready)throws Exception {
        relay.start();
        SharedSessionRelay.daemon("Pair-Control-Accept",()->{
            while(!controls.isClosed())try { Socket socket=controls.accept();socket.setTcpNoDelay(true);socket.setSoTimeout(5000);
                SharedSessionRelay.daemon("Pair-Control",()->handle(socket));
            }catch(IOException ignored){}
        });
        Properties info=new Properties();info.setProperty("control",Integer.toString(controls.getLocalPort()));
        info.setProperty("relay0",Integer.toString(relay.port(0)));info.setProperty("relay1",Integer.toString(relay.port(1)));
        info.setProperty("pid",Long.toString(ProcessHandle.current().pid()));
        Path tmp=ready.resolveSibling(ready.getFileName()+".tmp");try(var out=Files.newOutputStream(tmp)){info.store(out,null);}
        Files.move(tmp,ready,java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        long began=System.nanoTime();int previous=-1;
        while(!closed) {
            if(reconnect.get()&&(lastReconnect==0||System.nanoTime()-lastReconnect>=TimeUnit.SECONDS.toNanos(2))&&reconnect.getAndSet(false)){lastReconnect=System.nanoTime();restartRelay();}
            if(!ownerLost && !alive(owner,ownerStarted)) {
                ownerLost=true;
                // Slot 0 is always the Movic window. Only this registered child is terminated.
                long modded=pids.get(0),stamp=starts.get(0);
                if(alive(modded,stamp)) {
                    ProcessHandle.of(modded).ifPresent(ProcessHandle::destroy);
                    SharedSessionRelay.daemon("Netty-Close-Watcher",()->{
                        try{Thread.sleep(3000);}catch(InterruptedException ignored){}
                        if(alive(modded,stamp))ProcessHandle.of(modded).ifPresent(ProcessHandle::destroyForcibly);
                    });
                }
            }
            int active=relay.activeIndex();
            if(active!=previous){pose=null;previous=active;}
            for(var entry:clients.entrySet()) {
                Client client=entry.getValue();client.send("ACTIVE "+active);
                if(entry.getKey()!=active && pose!=null)client.send(pose);
            }
            if(pids.get(0)>0&&pids.get(1)>0&&!alive(pids.get(0),starts.get(0))&&!alive(pids.get(1),starts.get(1)))break;
            if(ownerLost && (pids.get(1)==0 || !alive(pids.get(1),starts.get(1))))break;
            if(pids.get(0)==0 && pids.get(1)==0 && System.nanoTime()-began>TimeUnit.SECONDS.toNanos(120))break;
            Thread.sleep(50);
        }
    }
    static boolean alive(long pid,long started) {
        return pid>0 && ProcessHandle.of(pid).filter(ProcessHandle::isAlive)
                .flatMap(p->p.info().startInstant()).map(t->t.toEpochMilli()==started).orElse(false);
    }
    void handle(Socket socket) {
        Client client=null;
        try(socket) {
            BufferedReader input=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8));
            String auth=line(input);
            if(!java.security.MessageDigest.isEqual(("AUTH "+token).getBytes(StandardCharsets.UTF_8),auth.getBytes(StandardCharsets.UTF_8)))return;
            String hello=line(input);
            if(hello.startsWith("ADMIN ")) {
                String[] parts=hello.substring(6).split(" ");String result;
                if(parts[0].equals("SWITCH"))result=relay.requestActive(Integer.parseInt(parts[1]))?"OK":"NOT_READY";
                else if(parts[0].equals("RECONNECT"))result=requestReconnect()?"OK":"NOT_READY";
                else if(parts[0].equals("STATUS"))result="ACTIVE "+relay.activeIndex();
                else if(parts[0].equals("REGISTER")) {
                    int slot=Integer.parseInt(parts[1]);if(slot<0||slot>1)throw new IOException("Invalid slot");
                    long pid=Long.parseLong(parts[2]),started=Long.parseLong(parts[3]);
                    if(!alive(pid,started))throw new IOException("Invalid process identity");
                    synchronized(this){starts.set(slot,started);pids.set(slot,pid);}
                    result="OK";
                } else if(parts[0].equals("STOP")){relay.close();result="OK";}else result="ERROR";
                var writer=new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(),StandardCharsets.UTF_8));
                writer.write(result);writer.write('\n');writer.flush();return;
            }
            String[] parts=hello.split(" ");
            if(parts.length!=4||!parts[0].equals("CLIENT"))return;
            int slot=Integer.parseInt(parts[1]);if(slot<0||slot>1)return;
            long pid=Long.parseLong(parts[2]),stamp=Long.parseLong(parts[3]);
            synchronized(this){if(pids.get(slot)!=pid||starts.get(slot)!=stamp||!alive(pid,stamp))return;}
            socket.setSoTimeout(0);client=new Client(socket);Client previous=clients.put(slot,client);if(previous!=null)previous.close();
            Client writer=client;SharedSessionRelay.daemon("Pair-Control-Write",writer::write);
            while(!closed) {
                String event=line(input);
                if(event.equals("RECONNECT"))requestReconnect();
                else if(event.startsWith("STATE ") && slot==relay.activeIndex())pose=event;
                else if(event.equals("LEAVE") && slot==relay.activeIndex())for(var peer:clients.entrySet())if(peer.getKey()!=slot)peer.getValue().send("LEAVE");
            }
        }catch(Exception ignored){}finally{if(client!=null){clients.values().remove(client);client.close();}}
    }
    static String line(Reader input)throws IOException {
        StringBuilder text=new StringBuilder();int c;
        while((c=input.read())!=-1){if(c=='\n')return text.toString();if(c=='\r'||text.length()>1024)throw new IOException("Control line too long");text.append((char)c);}
        throw new EOFException();
    }
    static final class Client {
        final Socket socket;final BlockingQueue<String> output=new ArrayBlockingQueue<>(128);
        Client(Socket socket){this.socket=socket;}
        void send(String value){if(!output.offer(value))close();}
        void write(){try {var out=new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(),StandardCharsets.UTF_8));
            while(!socket.isClosed()){String value=output.take();out.write(value);out.write('\n');out.flush();}
        }catch(Exception ignored){}finally{close();}}
        void close(){try{socket.close();}catch(IOException ignored){}output.clear();output.offer("");}
    }
    synchronized boolean requestReconnect() {
        if(closed||(!alive(pids.get(0),starts.get(0))&&!alive(pids.get(1),starts.get(1))))return false;
        reconnect.set(true);return true;
    }
    void restartRelay() {
        SharedSessionRelay old=relay;
        boolean[] present={alive(pids.get(0),starts.get(0)),alive(pids.get(1),starts.get(1))};
        if(!present[0]&&!present[1])return;
        int active=present[old.activeIndex()]?old.activeIndex():(present[0]?0:1);
        int[] ports={old.port(0),old.port(1)};old.close();pose=null;
        try {
            SharedSessionRelay next=new SharedSessionRelay(old.target.address(),old.username,ports,present,active);
            relay=next;next.start();
            for(Client client:clients.values())client.send("RECONNECT");
            System.out.println("SafeMode relay: reconnect started, active window "+(active+1));
        }catch(IOException failure){System.err.println("SafeMode reconnect: "+failure);}
    }
    void close(){closed=true;relay.close();try{controls.close();}catch(IOException ignored){}clients.values().forEach(Client::close);}
}

/** Injector-side control of an independent javaw process; its runtime stays in use after injector exit. */
final class PairRemote {
    final Process process;final Path root;final String token,address;final int control;final int[] ports;
    final long[] ids=new long[2],started=new long[2];
    PairRemote(Process process,Path root,String token,String address,Properties ready){this.process=process;this.root=root;this.token=token;this.address=address;
        control=Integer.parseInt(ready.getProperty("control"));ports=new int[]{Integer.parseInt(ready.getProperty("relay0")),Integer.parseInt(ready.getProperty("relay1"))};}
    static PairRemote start(Path javaExecutable,Path root,String address,String name)throws Exception {
        Files.createDirectories(root);Path data=Files.createDirectory(root.resolve(".session"));
        return startFiles(javaExecutable,root,address,name,data.resolve("pair-service.jar"),data.resolve("service.properties"),data.resolve("ready.properties"),data.resolve("relay.log"));
    }
    static PairRemote startFlat(Path javaExecutable,String address,String name)throws Exception {
        Path worker=Files.createTempFile("fabric-loader-",".jar");String prefix=worker.getFileName().toString();Path data=worker.getParent();
        return startFiles(javaExecutable,data,address,name,worker,data.resolve(prefix+".properties"),data.resolve(prefix+".ready"),data.resolve(prefix+".log"));
    }
    private static PairRemote startFiles(Path javaExecutable,Path root,String address,String name,Path worker,Path cfg,Path ready,Path log)throws Exception {
        Path data=worker.getParent();
        try(var jar=new java.util.jar.JarOutputStream(Files.newOutputStream(worker))) {
            Set<Class<?>> classes=new LinkedHashSet<>();collect(PairService.class,classes);collect(SharedSessionRelay.class,classes);
            for(Class<?> type:classes){String entry=type.getName().replace('.','/')+".class";jar.putNextEntry(new java.util.jar.JarEntry(entry));
                try(var input=type.getClassLoader().getResourceAsStream(entry)){if(input==null)throw new IOException("Missing worker class "+entry);input.transferTo(jar);}jar.closeEntry();}
        }
        String token=SafeModeLauncher.token();Properties config=new Properties();config.setProperty("token",token);config.setProperty("server",address);config.setProperty("name",name);
        config.setProperty("owner",Long.toString(ProcessHandle.current().pid()));config.setProperty("started",Long.toString(ProcessHandle.current().info().startInstant().orElseThrow().toEpochMilli()));
        try(var out=Files.newOutputStream(cfg)){config.store(out,null);}
        Path background=javaExecutable.resolveSibling("javaw.exe");if(!Files.isRegularFile(background))background=javaExecutable;
        var builder=new ProcessBuilder(background.toString(),"-Xms16M","-Xmx128M","-cp",worker.toString(),"PairService",cfg.toString(),ready.toString())
                .directory(data.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        builder.environment().remove("JAVA_TOOL_OPTIONS");builder.environment().remove("JDK_JAVA_OPTIONS");builder.environment().remove("_JAVA_OPTIONS");
        Process process=builder.start();long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
        try {
            while(!Files.exists(ready)){if(!process.isAlive()||System.nanoTime()>deadline)throw new IOException("Pair service did not start; see "+log);Thread.sleep(50);}
            Properties result=new Properties();try(var in=Files.newInputStream(ready)){result.load(in);}return new PairRemote(process,root,token,address,result);
        }catch(Exception failure){process.destroy();throw failure;}
    }
    static void collect(Class<?> type,Set<Class<?>> classes){classes.add(type);for(Class<?> child:type.getDeclaredClasses())collect(child,classes);}
    String command(String command)throws IOException {
        try(Socket socket=new Socket()){socket.connect(new InetSocketAddress("127.0.0.1",control),1000);socket.setSoTimeout(2000);
            var out=new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(),StandardCharsets.UTF_8));
            out.write("AUTH "+token+"\nADMIN "+command+"\n");out.flush();return PairService.line(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8));}
    }
    void register(int slot,long pid)throws IOException {
        long stamp=ProcessHandle.of(pid).flatMap(p->p.info().startInstant()).orElseThrow().toEpochMilli();
        if(!command("REGISTER "+slot+" "+pid+" "+stamp).equals("OK"))throw new IOException("Cannot register child");
        ids[slot]=pid;started[slot]=stamp;
    }
    Path configureExternal(int slot)throws IOException {
        Path target=Files.createTempFile("fabric-loader-client-"+slot+"-",".properties");configureFile(target,slot);return target;
    }
    void configure(Path directory,int slot)throws IOException {configureFile(directory.resolve("pair-connection.properties"),slot);}
    void configureFile(Path target,int slot)throws IOException {
        Properties p=new Properties();p.setProperty("control",Integer.toString(control));p.setProperty("token",token);
        p.setProperty("slot",Integer.toString(slot));p.setProperty("relay",Integer.toString(ports[slot]));p.setProperty("server",address);p.setProperty("reconnect","true");
        Path tmp=target.resolveSibling(target.getFileName()+".tmp");
        try(var out=Files.newOutputStream(tmp)){p.store(out,null);}Files.move(tmp,target,java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
    void stop(){try{command("STOP");}catch(IOException ignored){}process.destroy();}
}
