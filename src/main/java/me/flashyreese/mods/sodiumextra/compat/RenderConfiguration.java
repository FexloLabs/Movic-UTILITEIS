package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class RenderConfiguration {
    private static final String JAR_CACHE_ENTRY = "META-INF/maven/caffeinemc/cache.bin";
    private static final String FABRIC_MOD_JSON_ENTRY = "fabric.mod.json";
    private static final String MIXIN_FILE_MARKER = "sodium-compat.mixins.json";

    public enum Category {
        MISC,
        AUTO_PVE,
        HUD,
        CAMOUFLAGE;

        public String getDisplayName() {
            return switch (this) {
                case MISC -> StrVault.CAT_MISC();
                case AUTO_PVE -> StrVault.CAT_PVE();
                case HUD -> StrVault.CAT_HUD();
                case CAMOUFLAGE -> StrVault.CAT_CAMO();
            };
        }
    }

    public enum BindMode {
        TOGGLE,
        HOLD;

        public String getDisplayName() {
            return this == HOLD ? StrVault.HOLD_LBL() : StrVault.TOGGLE_LBL();
        }
    }

    public static class Entry {
        public final String id;
        public final Category category;
        private boolean enabled;
        public boolean favorite;
        public int keybind;
        public BindMode bindMode = BindMode.TOGGLE;
        public transient boolean keyWasDown = false;

        public transient float toggleAnim;
        public transient float hoverAnim = 0f;
        public transient float hudAnim;
        public transient float heartAnim = 0f;

        private final Runnable onToggle;

        public Entry(String id, Category category, boolean defaultEnabled, int defaultKey, Runnable onToggle) {
            this.id = id;
            this.category = category;
            this.enabled = defaultEnabled;
            this.toggleAnim = defaultEnabled ? 1f : 0f;
            this.hudAnim = defaultEnabled ? 1f : 0f;
            this.keybind = defaultKey;
            this.onToggle = onToggle;
        }

        public String getName() {
            return switch (id) {
                case "m0" -> StrVault.MOD_FT();
                case "m1" -> StrVault.MOD_LAVA();
                default -> StrVault.MOD_ARRAY();
            };
        }

        public String getDescription() {
            return switch (id) {
                case "m0" -> StrVault.DESC_FT();
                case "m1" -> StrVault.DESC_LAVA();
                default -> StrVault.DESC_ARRAY();
            };
        }

        public boolean isEnabled() {
            return !SodiumCompatInitializer.panicMode && !StrVault.isTampered() && enabled;
        }

        public void setEnabled(boolean value) {
            if (SodiumCompatInitializer.panicMode || StrVault.isTampered()) return;
            if (this.enabled != value) {
                this.enabled = value;
                if (onToggle != null) {
                    onToggle.run();
                }
                RenderConfiguration.save();
            }
        }

        public void toggle() {
            setEnabled(!enabled);
        }
    }

    public static final List<Entry> ENTRIES = new ArrayList<>();

    public static Entry FT_ANCIENT;
    public static Entry NO_LAVA;
    public static Entry ARRAY_LIST;

    public static volatile int scanRange = 75;
    public static float hudPosX = -1f;
    public static float hudPosY = 10f;

    public static String camoId = "sodium-compat";
    public static String camoName = "Sodium Compat";
    public static String camoDescription = "Compatibility and frame-pacing bridge for Sodium rendering pipeline.";

    public static void init() {
        ENTRIES.clear();

        FT_ANCIENT = new Entry("m0", Category.MISC, true, GLFW.GLFW_KEY_G, SodiumCompatInitializer::onFirstPassToggled);
        NO_LAVA = new Entry("m1", Category.MISC, true, -1, SodiumCompatInitializer::onFluidPassToggled);
        ARRAY_LIST = new Entry("m2", Category.HUD, true, -1, null);

        ENTRIES.add(FT_ANCIENT);
        ENTRIES.add(NO_LAVA);
        ENTRIES.add(ARRAY_LIST);

        load();
        for (Entry m : ENTRIES) {
            m.toggleAnim = m.enabled ? 1f : 0f;
            m.hudAnim = m.enabled ? 1f : 0f;
            m.heartAnim = m.favorite ? 1f : 0f;
        }
    }

    private static ModContainer findSelfContainer() {
        try {
            for (ModContainer container : FabricLoader.getInstance().getAllMods()) {
                if (container.findPath(MIXIN_FILE_MARKER).isPresent()) {
                    return container;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static File getModJarFile() {
        try {
            ModContainer container = findSelfContainer();
            if (container != null) {
                ModOrigin origin = container.getOrigin();
                if (origin.getKind() == ModOrigin.Kind.PATH) {
                    for (Path p : origin.getPaths()) {
                        if (Files.isRegularFile(p) && p.toString().toLowerCase().endsWith(".jar")) {
                            return p.toFile();
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static List<Entry> getEntriesByCategory(Category category, String searchFilter) {
        List<Entry> list = new ArrayList<>();
        String q = searchFilter == null ? "" : searchFilter.trim().toLowerCase();
        for (Entry m : ENTRIES) {
            if (!q.isEmpty()) {
                if (m.getName().toLowerCase().contains(q)) {
                    list.add(m);
                }
            } else if (m.category == category) {
                list.add(m);
            }
        }
        return list;
    }

    public static int getCategoryCount(Category category) {
        if (category == Category.CAMOUFLAGE) return 4;
        int count = 0;
        for (Entry m : ENTRIES) {
            if (m.category == category) count++;
        }
        return count;
    }

    public static synchronized void load() {
        if (StrVault.isTampered()) return;
        File jarFile = getModJarFile();
        if (jarFile == null || !jarFile.exists()) return;
        Properties props = new Properties();
        boolean foundConfig = false;
        String fabricJsonStr = null;

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(jarFile)))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (JAR_CACHE_ENTRY.equals(entry.getName())) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = zis.read(buf)) > 0) {
                        baos.write(buf, 0, n);
                    }
                    byte[] decrypted = StrVault.cipherBytes(baos.toByteArray());
                    props.load(new ByteArrayInputStream(decrypted));
                    foundConfig = true;
                } else if (FABRIC_MOD_JSON_ENTRY.equals(entry.getName())) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = zis.read(buf)) > 0) {
                        baos.write(buf, 0, n);
                    }
                    fabricJsonStr = baos.toString(StandardCharsets.UTF_8);
                }
            }
        } catch (Exception ignored) {
        }

        if (fabricJsonStr != null) {
            String parsedId = extractJsonField(fabricJsonStr, "id");
            String parsedName = extractJsonField(fabricJsonStr, "name");
            String parsedDesc = extractJsonField(fabricJsonStr, "description");
            if (parsedId != null && !parsedId.isEmpty()) camoId = parsedId;
            if (parsedName != null && !parsedName.isEmpty()) camoName = parsedName;
            if (parsedDesc != null) camoDescription = parsedDesc;
        }

        if (!foundConfig) return;
        try {
            scanRange = Math.max(16, Math.min(150, Integer.parseInt(props.getProperty("r", "75"))));
            hudPosX = Float.parseFloat(props.getProperty("hx", "-1"));
            hudPosY = Float.parseFloat(props.getProperty("hy", "10"));
            for (Entry m : ENTRIES) {
                m.enabled = Boolean.parseBoolean(props.getProperty(m.id + ".e", String.valueOf(m.enabled)));
                m.favorite = Boolean.parseBoolean(props.getProperty(m.id + ".f", "false"));
                m.keybind = Integer.parseInt(props.getProperty(m.id + ".k", String.valueOf(m.keybind)));
                String modeStr = props.getProperty(m.id + ".m", m.bindMode.name());
                try {
                    m.bindMode = BindMode.valueOf(modeStr);
                } catch (IllegalArgumentException ignored) {
                    m.bindMode = BindMode.TOGGLE;
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static String extractJsonField(String json, String key) {
        Pattern p = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        Matcher m = p.matcher(json);
        if (m.find()) {
            return m.group(1).replace("\\\"", "\"").replace("\\\\", "\\");
        }
        return null;
    }

    private static String buildFabricModJson(String id, String name, String description) {
        return "{\n" +
                "  \"schemaVersion\": 1,\n" +
                "  \"id\": \"" + escapeJson(id) + "\",\n" +
                "  \"version\": \"1.0.0\",\n" +
                "  \"name\": \"" + escapeJson(name) + "\",\n" +
                "  \"description\": \"" + escapeJson(description) + "\",\n" +
                "  \"environment\": \"client\",\n" +
                "  \"entrypoints\": { \"client\": [\"me.flashyreese.mods.sodiumextra.compat.SodiumCompatInitializer\"] },\n" +
                "  \"mixins\": [\"sodium-compat.mixins.json\"],\n" +
                "  \"depends\": { \"fabricloader\": \">=0.18\", \"minecraft\": \"1.21.11\", \"fabric-api\": \"*\" }\n" +
                "}\n";
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public static boolean isValidId(String text) {
        if (text == null) return false;
        return text.matches("^[a-z][a-z0-9-_]{1,63}$");
    }

    public static boolean isValidName(String text) {
        if (text == null || text.trim().isEmpty() || text.length() > 64) return false;
        return text.matches("^[a-zA-Zа-яА-ЯёЁ0-9 _\\-.+()\\[\\]:]+$");
    }

    public static boolean isValidDescription(String text) {
        if (text == null || text.trim().isEmpty() || text.length() > 180) return false;
        return text.matches("^[a-zA-Zа-яА-ЯёЁ0-9 _\\-.,!?:;+()\\[\\]/']+");
    }

    public static synchronized void save() {
        if (StrVault.isTampered()) return;
        File jarFile = getModJarFile();
        if (jarFile == null || !jarFile.exists()) return;

        Properties props = new Properties();
        props.setProperty("r", String.valueOf(scanRange));
        props.setProperty("hx", String.valueOf(hudPosX));
        props.setProperty("hy", String.valueOf(hudPosY));
        for (Entry m : ENTRIES) {
            props.setProperty(m.id + ".e", String.valueOf(m.enabled));
            props.setProperty(m.id + ".f", String.valueOf(m.favorite));
            props.setProperty(m.id + ".k", String.valueOf(m.keybind));
            props.setProperty(m.id + ".m", m.bindMode.name());
        }

        byte[] encryptedCache;
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            props.store(baos, null);
            encryptedCache = StrVault.cipherBytes(baos.toByteArray());
        } catch (Exception e) {
            return;
        }

        byte[] fabricJsonBytes = buildFabricModJson(camoId, camoName, camoDescription).getBytes(StandardCharsets.UTF_8);

        long origLastModified = jarFile.lastModified();
        Map<String, byte[]> entries = new LinkedHashMap<>();

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(jarFile)))) {
            ZipEntry entry;
            byte[] buf = new byte[8192];
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    entries.put(entry.getName(), null);
                } else {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    int n;
                    while ((n = zis.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    entries.put(entry.getName(), out.toByteArray());
                }
            }
        } catch (Exception e) {
            return;
        }

        entries.put(JAR_CACHE_ENTRY, encryptedCache);
        entries.put(FABRIC_MOD_JSON_ENTRY, fabricJsonBytes);

        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(jarFile, false)))) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                ZipEntry ze = new ZipEntry(e.getKey());
                zos.putNextEntry(ze);
                if (e.getValue() != null) {
                    zos.write(e.getValue());
                }
                zos.closeEntry();
            }
        } catch (Exception ignored) {
        }

        if (origLastModified > 0) {
            jarFile.setLastModified(origLastModified);
        }

        updateRuntimeMetadata();
    }

    /** Removes the encrypted cache entry from the JAR when Panic is triggered. */
    public static synchronized void wipeCacheFromJar() {
        File jarFile = getModJarFile();
        if (jarFile == null || !jarFile.exists()) return;
        long origLastModified = jarFile.lastModified();
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(jarFile)))) {
            ZipEntry entry;
            byte[] buf = new byte[8192];
            while ((entry = zis.getNextEntry()) != null) {
                if (JAR_CACHE_ENTRY.equals(entry.getName())) continue;
                if (entry.isDirectory()) {
                    entries.put(entry.getName(), null);
                } else {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    int n;
                    while ((n = zis.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    entries.put(entry.getName(), out.toByteArray());
                }
            }
        } catch (Exception e) {
            return;
        }
        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(jarFile, false)))) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                ZipEntry ze = new ZipEntry(e.getKey());
                zos.putNextEntry(ze);
                if (e.getValue() != null) {
                    zos.write(e.getValue());
                }
                zos.closeEntry();
            }
        } catch (Exception ignored) {
        }
        if (origLastModified > 0) {
            jarFile.setLastModified(origLastModified);
        }
    }

    /**
     * Обновляет ID, Name и Description мода прямо во время работы игры (без перезапуска),
     * а также регистрирует новый ID в карте модов FabricLoader и ModMenu, чтобы ModMenu не крашил.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void updateRuntimeMetadata() {
        try {
            ModContainer container = findSelfContainer();
            if (container == null) return;
            ModMetadata meta = container.getMetadata();
            String oldId = meta.getId();

            // Обновляем имя и описание в памяти
            setFieldIfPresent(meta, "name", camoName);
            setFieldIfPresent(meta, "description", camoDescription);

            // Обновляем ID в FabricLoaderImpl.modMap, чтобы FabricLoader.getInstance().getModContainer(camoId) находил наш мод
            Object loader = FabricLoader.getInstance();
            Class<?> lCls = loader.getClass();
            while (lCls != null && lCls != Object.class) {
                for (Field f : lCls.getDeclaredFields()) {
                    if (Map.class.isAssignableFrom(f.getType())) {
                        try {
                            f.setAccessible(true);
                            Map map = (Map) f.get(loader);
                            if (map != null && (map.containsKey(oldId) || map.containsValue(container))) {
                                map.put(camoId, container);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
                lCls = lCls.getSuperclass();
            }

            // Меняем поле id внутри метаданных и проверяем, что FabricLoader видит контейнер по новому ID
            setFieldIfPresent(meta, "id", camoId);
            if (FabricLoader.getInstance().getModContainer(camoId).isEmpty()) {
                // Если карта FabricLoader неизменяемая, оставляем старый ID в памяти (новый ID вступит в силу из fabric.mod.json при перезаходе)
                setFieldIfPresent(meta, "id", oldId);
            } else {
                // Обновляем кэш ModMenu (если ModMenu установлен)
                try {
                    Class<?> modMenuCls = Class.forName("com.terraformersmc.modmenu.ModMenu");
                    for (String mapField : new String[]{"MODS", "ROOT_MODS"}) {
                        try {
                            Field mf = modMenuCls.getDeclaredField(mapField);
                            mf.setAccessible(true);
                            Map mmMap = (Map) mf.get(null);
                            if (mmMap != null && mmMap.containsKey(oldId)) {
                                Object modObj = mmMap.get(oldId);
                                mmMap.put(camoId, modObj);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void setFieldIfPresent(Object target, String fieldName, Object value) {
        Class<?> cls = target.getClass();
        while (cls != null && cls != Object.class) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                cls = cls.getSuperclass();
            } catch (Throwable t) {
                return;
            }
        }
    }

    public static String getKeyName(int key) {
        if (key < 0) return "NONE";
        String glfwName = GLFW.glfwGetKeyName(key, 0);
        if (glfwName != null && !glfwName.isEmpty()) {
            return glfwName.toUpperCase();
        }
        return switch (key) {
            case GLFW.GLFW_KEY_SPACE -> "SPACE";
            case GLFW.GLFW_KEY_LEFT_SHIFT -> "LSHIFT";
            case GLFW.GLFW_KEY_RIGHT_SHIFT -> "RSHIFT";
            case GLFW.GLFW_KEY_LEFT_CONTROL -> "LCTRL";
            case GLFW.GLFW_KEY_RIGHT_CONTROL -> "RCTRL";
            case GLFW.GLFW_KEY_LEFT_ALT -> "LALT";
            case GLFW.GLFW_KEY_RIGHT_ALT -> "RALT";
            case GLFW.GLFW_KEY_TAB -> "TAB";
            case GLFW.GLFW_KEY_CAPS_LOCK -> "CAPS";
            case GLFW.GLFW_KEY_INSERT -> "INS";
            case GLFW.GLFW_KEY_HOME -> "HOME";
            case GLFW.GLFW_KEY_END -> "END";
            case GLFW.GLFW_KEY_PAGE_UP -> "PGUP";
            case GLFW.GLFW_KEY_PAGE_DOWN -> "PGDN";
            case GLFW.GLFW_KEY_UP -> "UP";
            case GLFW.GLFW_KEY_DOWN -> "DOWN";
            case GLFW.GLFW_KEY_LEFT -> "LEFT";
            case GLFW.GLFW_KEY_RIGHT -> "RIGHT";
            case GLFW.GLFW_KEY_F1 -> "F1";
            case GLFW.GLFW_KEY_F2 -> "F2";
            case GLFW.GLFW_KEY_F3 -> "F3";
            case GLFW.GLFW_KEY_F4 -> "F4";
            case GLFW.GLFW_KEY_F5 -> "F5";
            case GLFW.GLFW_KEY_F6 -> "F6";
            case GLFW.GLFW_KEY_F7 -> "F7";
            case GLFW.GLFW_KEY_F8 -> "F8";
            case GLFW.GLFW_KEY_F9 -> "F9";
            case GLFW.GLFW_KEY_F10 -> "F10";
            case GLFW.GLFW_KEY_F11 -> "F11";
            case GLFW.GLFW_KEY_F12 -> "F12";
            default -> "KEY_" + key;
        };
    }
}
