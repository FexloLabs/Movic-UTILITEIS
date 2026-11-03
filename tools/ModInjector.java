import com.sun.tools.attach.VirtualMachine;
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
            System.out.println("  4  Освободить классы мода");
            System.out.println("  0  Выход");
            System.out.print("\n  Выбор > ");
            if (!in.hasNextLine()) return;
            String choice = in.nextLine().trim();
            if (choice.equals("0") || choice.equalsIgnoreCase("q")) return;
            try {
                switch (choice) {
                    case "1", "2", "4" -> {
                        Path requested = askJar(in, null);
                        if (requested != null) {
                            selected = requested;
                            String action = choice.equals("1") ? "inject" : choice.equals("2") ? "unload" : "purge";
                            run(in, new String[]{action, requested.toString()});
                        }
                    }
                    case "3" -> {
                        String key = PROP_PREFIX + (selected == null ? "Movic.jar" : selected.getFileName());
                        List<Row> rows = listProcesses(key);
                        rows.sort(Comparator.comparing((Row r) -> !r.mc()));
                        if (rows.isEmpty()) printNoProcesses();
                        else printRows(rows);
                    }
                    default -> {
                        System.out.println("\n  Выбери 1, 2, 3, 4 или 0.");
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
            vm.loadAgent(jar.toString(), "purge");
            String state = vm.getSystemProperties().getProperty("injector.released." + jar.getFileName());
            System.out.println("  PID " + row.vm().id() + ": " + switch (state == null ? "" : state) {
                case "collected" -> "загрузчик классов мода собран JVM.";
                case "pending" -> "мод отключён, но загрузчик всё ещё удерживается либо GC отложен. Удаление классов не подтверждено.";
                case "not-loaded" -> "изолированный мод не был загружен.";
                default -> "агент не подтвердил освобождение загрузчика; проверь лог игры.";
            });
            if ("pending".equals(state)) {
                String detail = vm.getSystemProperties().getProperty("injector.releaseDetail." + jar.getFileName());
                if (detail != null) System.out.println("  Диагностика: " + detail);
            }
            String cleanup = vm.getSystemProperties().getProperty("injector.logCleanup." + jar.getFileName());
            if (cleanup != null) System.out.println("  " + cleanup);
            else System.out.println("  Очистка latest.log не подтверждена: перезапусти игру с новой версией Movic.jar.");
            cleanupInjectorCaches();
        } catch (Exception failure) {
            System.out.println("  Ошибка освобождения: " + failure);
            System.out.println("  Если использовалась старая версия Movic или папка mods, перезапусти игру один раз.");
        } finally { detach(vm); }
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
            vm.loadAgent(agentJar.toString(), agentArg);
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
            vm.loadAgent(agentJar.toString(), agentArg);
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
        String n = v.displayName().toLowerCase();
        return n.contains("minecraft") || n.contains("knot") || n.contains("fabric")
                || n.contains("lunar") || n.contains("badlion") || n.contains("prismlauncher");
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

    static void cleanupInjectorCaches() {
        String local=System.getenv("LOCALAPPDATA");
        if(local==null)return;
        Path root=Path.of(local,"MovicInjector").toAbsolutePath().normalize();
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

    static String cleanInjectorCaches(Path root,java.util.Set<Path> active,Path current)throws IOException {
        root=root.toAbsolutePath().normalize();
        if(!Files.isDirectory(root,java.nio.file.LinkOption.NOFOLLOW_LINKS))return "Кэш инжектора отсутствует.";
        Path realRoot=root.toRealPath();
        if(!realRoot.equals(root))return "Кэш не изменён: папка является ссылкой.";
        int deleted=0,busy=0;
        boolean deferred=false;
        try(var versions=Files.list(root)) {
            for(Path version:versions.toList()) {
                if(!version.getFileName().toString().matches("[a-f0-9]{64}")
                        || !Files.isDirectory(version,java.nio.file.LinkOption.NOFOLLOW_LINKS)
                        || !version.toRealPath().equals(realRoot.resolve(version.getFileName())))continue;
                if(version.equals(current)) {
                    Files.writeString(version.resolve("cleanup-on-exit"),"");
                    busy++; deferred=true; continue;
                }
                if(active.contains(version)) { busy++; continue; }
                try {
                    Files.walkFileTree(version,new java.nio.file.SimpleFileVisitor<Path>() {
                        @Override public java.nio.file.FileVisitResult visitFile(Path file,java.nio.file.attribute.BasicFileAttributes attributes)throws IOException {
                            Files.delete(file); return java.nio.file.FileVisitResult.CONTINUE;
                        }
                        @Override public java.nio.file.FileVisitResult postVisitDirectory(Path directory,IOException error)throws IOException {
                            if(error!=null)throw error; Files.delete(directory); return java.nio.file.FileVisitResult.CONTINUE;
                        }
                    });
                    deleted++;
                }catch(IOException failure) { busy++; }
            }
        }
        return "Кэш инжектора: удалено "+deleted+", занято "+busy
                +(deferred?". Текущий кэш будет удалён после закрытия нового инжектора.":".");
    }
}
