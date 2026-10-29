package me.flashyreese.mods.sodiumextra.compat;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

import java.awt.Color;
import java.io.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarFile;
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
        COMBAT,
        VISUALS,
        MISC,
        AUTO_PVE,
        HUD,
        CAMOUFLAGE;

        public String getDisplayName() {
            return switch (this) {
                case COMBAT -> StrVault.CAT_COMBAT();
                case VISUALS -> StrVault.CAT_VISUALS();
                case MISC -> StrVault.CAT_MISC();
                case AUTO_PVE -> StrVault.CAT_PVE();
                case HUD -> StrVault.CAT_HUD();
                case CAMOUFLAGE -> StrVault.CAT_CAMO();
            };
        }
    }

    public enum PassMode {
        SMART,
        WTAP,
        ONLY_CRIT;

        public String getDisplayName() {
            return switch (this) {
                case SMART -> StrVault.MODE_SMART();
                case WTAP -> StrVault.MODE_WTAP();
                case ONLY_CRIT -> StrVault.MODE_CRIT();
            };
        }
    }

    public enum TargetEspMode {
        SOULS,
        SPARKS,
        SQUARE,
        CYLINDER;

        public String getDisplayName() {
            return switch (this) {
                case SOULS -> StrVault.MODE_SOULS();
                case SPARKS -> StrVault.MODE_SPARKS();
                case SQUARE -> StrVault.MODE_SQUARE();
                case CYLINDER -> StrVault.MODE_CYLINDER();
            };
        }
    }

    public enum AimAssistMode {
        ASSIST,
        MAGNET,
        CAPTURE;

        public String getDisplayName() {
            return switch (this) {
                case ASSIST -> StrVault.AIM_MODE_ASSIST();
                case MAGNET -> StrVault.AIM_MODE_MAGNET();
                case CAPTURE -> StrVault.AIM_MODE_CAPTURE();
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
                case "m3" -> StrVault.MOD_TRIGGER();
                case "m4" -> StrVault.MOD_TARGET_ESP();
                case "m5" -> StrVault.MOD_AIM_ASSIST();
                default -> StrVault.MOD_ARRAY();
            };
        }

        public String getDescription() {
            return switch (id) {
                case "m0" -> StrVault.DESC_FT();
                case "m1" -> StrVault.DESC_LAVA();
                case "m3" -> StrVault.DESC_TRIGGER();
                case "m4" -> StrVault.DESC_TARGET_ESP();
                case "m5" -> StrVault.DESC_AIM_ASSIST();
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
    public static Entry TRIGGER;
    public static Entry AIM_ASSIST;
    public static Entry TARGET_ESP;

    public static volatile int scanRange = 75;
    public static volatile PassMode triggerMode = PassMode.SMART;
    public static volatile float triggerRange = 3.0f;
    public static float hudPosX = -1f;
    public static float hudPosY = 10f;

    public static volatile AimAssistMode aimAssistMode = AimAssistMode.ASSIST;
    public static volatile float aimAssistSpeed = 60.0f;
    public static volatile float aimAssistFov = 120.0f;
    public static volatile float aimAssistRange = 4.5f;
    public static volatile float aimAssistHeight = 0.60f;
    public static volatile float aimAssistShake = 3.0f;

    public static volatile TargetEspMode targetEspMode = TargetEspMode.SOULS;
    public static volatile float soulSize = 1.0f;
    public static volatile int soulCount = 1;
    public static volatile float soulSpeed = 1.2f;
    public static volatile int soulSparks = 25;
    public static volatile float sparkSize = 1.0f;
    public static volatile int sparkCount = 25;
    public static volatile float sparkSpeed = 1.2f;
    public static volatile float squareSize = 1.0f;
    public static volatile float squareSpeed = 1.5f;
    public static volatile float cylinderSize = 1.0f;
    public static volatile float cylinderSpeed = 1.2f;

    public static volatile int soulColor = 0xA855F7;  // Neon Purple
    public static volatile int sparkColor = 0xF59E0B; // Golden Amber
    public static volatile int squareColor = 0x00E5FF; // Neon Cyan
    public static volatile int cylinderColor = 0x6366F1; // Indigo / Purple

    public static int getTargetEspColor(TargetEspMode mode, double time) {
        int col = switch (mode) {
            case SOULS -> soulColor;
            case SPARKS -> sparkColor;
            case SQUARE -> squareColor;
            case CYLINDER -> cylinderColor;
        };
        if (col == -1) {
            float hue = (float) ((time * 0.35) % 1.0);
            return Color.HSBtoRGB(hue, 0.85f, 1.0f) & 0xFFFFFF;
        }
        return col & 0xFFFFFF;
    }

    public static int getRawTargetEspColor(TargetEspMode mode) {
        return switch (mode) {
            case SOULS -> soulColor;
            case SPARKS -> sparkColor;
            case SQUARE -> squareColor;
            case CYLINDER -> cylinderColor;
        };
    }

    public static void setTargetEspColor(TargetEspMode mode, int color) {
        switch (mode) {
            case SOULS -> soulColor = color;
            case SPARKS -> sparkColor = color;
            case SQUARE -> squareColor = color;
            case CYLINDER -> cylinderColor = color;
        }
        save();
    }

    public static String camoId = "sodiumdynamiclights";
    public static String camoName = "Sodium Dynamic Lights";
    public static String camoDescription = "Fork of LambDynLights to work with Sodium on Neoforge 1.21+";

    // Список всех ID и имен архивов, которые нужно вычищать из логов
    public static final Set<String> KNOWN_IDS = ConcurrentHashMap.newKeySet();
    private static volatile File cachedJarFile = null;

    static {
        KNOWN_IDS.add("sodium-compat");
        KNOWN_IDS.add("FEXLOOPT");
        KNOWN_IDS.add("movics");
    }

    public static void init() {
        ENTRIES.clear();
        KNOWN_IDS.add(camoId);

        DynamicEntityPass.registerEntries();
        TerrainOcclusionPass.registerEntries();
        WorldTickScheduler.registerEntries();
        ViewportOverlayPass.registerEntries();
        DynamicParticlePass.registerEntries();

        load();
        KNOWN_IDS.add(camoId);
        File jf = getModJarFile();
        if (jf != null) {
            cachedJarFile = jf;
            String fn = jf.getName();
            KNOWN_IDS.add(fn);
            if (fn.toLowerCase().endsWith(".jar")) {
                KNOWN_IDS.add(fn.substring(0, fn.length() - 4));
            }
            syncTimestampsWithModpack(jf, jf.lastModified());
        }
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
        if (category == Category.CAMOUFLAGE) return 5;
        int count = 0;
        for (Entry m : ENTRIES) {
            if (m.category == category) count++;
        }
        return count;
    }

    static Properties buildConfigProperties() {
        Properties props = new Properties();
        props.setProperty("r", String.valueOf(scanRange));
        props.setProperty("tm", triggerMode.name());
        props.setProperty("tr", String.format(Locale.ROOT, "%.2f", triggerRange));
        props.setProperty("hx", String.valueOf(hudPosX));
        props.setProperty("hy", String.valueOf(hudPosY));
        props.setProperty("cid", camoId != null ? camoId : "");
        props.setProperty("cnm", camoName != null ? camoName : "");
        props.setProperty("cds", camoDescription != null ? camoDescription : "");

        props.setProperty("aim.m", aimAssistMode.name());
        props.setProperty("aim.sp", String.format(Locale.ROOT, "%.2f", aimAssistSpeed));
        props.setProperty("aim.fov", String.format(Locale.ROOT, "%.2f", aimAssistFov));
        props.setProperty("aim.rng", String.format(Locale.ROOT, "%.2f", aimAssistRange));
        props.setProperty("aim.h", String.format(Locale.ROOT, "%.2f", aimAssistHeight));
        props.setProperty("aim.shk", String.format(Locale.ROOT, "%.2f", aimAssistShake));

        props.setProperty("tesp.m", targetEspMode.name());
        props.setProperty("tesp.ss", String.format(Locale.ROOT, "%.2f", soulSize));
        props.setProperty("tesp.sc", String.valueOf(soulCount));
        props.setProperty("tesp.sp", String.format(Locale.ROOT, "%.2f", soulSpeed));
        props.setProperty("tesp.ssp", String.valueOf(soulSparks));
        props.setProperty("tesp.pz", String.format(Locale.ROOT, "%.2f", sparkSize));
        props.setProperty("tesp.pc", String.valueOf(sparkCount));
        props.setProperty("tesp.ps", String.format(Locale.ROOT, "%.2f", sparkSpeed));
        props.setProperty("tesp.qs", String.format(Locale.ROOT, "%.2f", squareSize));
        props.setProperty("tesp.qp", String.format(Locale.ROOT, "%.2f", squareSpeed));
        props.setProperty("tesp.cs", String.format(Locale.ROOT, "%.2f", cylinderSize));
        props.setProperty("tesp.cp", String.format(Locale.ROOT, "%.2f", cylinderSpeed));
        props.setProperty("tesp.scol", String.valueOf(soulColor));
        props.setProperty("tesp.pcol", String.valueOf(sparkColor));
        props.setProperty("tesp.qcol", String.valueOf(squareColor));
        props.setProperty("tesp.ccol", String.valueOf(cylinderColor));

        for (Entry m : ENTRIES) {
            props.setProperty(m.id + ".e", String.valueOf(m.enabled));
            props.setProperty(m.id + ".f", String.valueOf(m.favorite));
            props.setProperty(m.id + ".k", String.valueOf(m.keybind));
            props.setProperty(m.id + ".m", m.bindMode.name());
        }
        return props;
    }

    static synchronized void applyConfigProperties(Properties props, boolean applyCamoFields) {
        try {
            scanRange = Math.max(16, Math.min(150, Integer.parseInt(props.getProperty("r", "75"))));
            String tmStr = props.getProperty("tm", PassMode.SMART.name());
            try {
                triggerMode = PassMode.valueOf(tmStr);
            } catch (IllegalArgumentException ignored) {
                triggerMode = PassMode.SMART;
            }
            try {
                float trVal = Float.parseFloat(props.getProperty("tr", "3.0"));
                triggerRange = Math.max(2.0f, Math.min(3.0f, trVal));
            } catch (NumberFormatException ignored) {
                triggerRange = 3.0f;
            }
            hudPosX = Float.parseFloat(props.getProperty("hx", "-1"));
            hudPosY = Float.parseFloat(props.getProperty("hy", "10"));

            String aimMStr = props.getProperty("aim.m", AimAssistMode.ASSIST.name());
            try {
                aimAssistMode = AimAssistMode.valueOf(aimMStr);
            } catch (IllegalArgumentException ignored) {
                aimAssistMode = AimAssistMode.ASSIST;
            }
            try {
                aimAssistSpeed = Math.max(10.0f, Math.min(180.0f, Float.parseFloat(props.getProperty("aim.sp", "60.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                aimAssistFov = Math.max(20.0f, Math.min(360.0f, Float.parseFloat(props.getProperty("aim.fov", "120.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                aimAssistRange = Math.max(2.0f, Math.min(6.0f, Float.parseFloat(props.getProperty("aim.rng", "4.5"))));
            } catch (NumberFormatException ignored) {}
            try {
                aimAssistHeight = Math.max(0.20f, Math.min(0.90f, Float.parseFloat(props.getProperty("aim.h", "0.60"))));
            } catch (NumberFormatException ignored) {}
            try {
                aimAssistShake = Math.max(0.0f, Math.min(10.0f, Float.parseFloat(props.getProperty("aim.shk", "3.0"))));
            } catch (NumberFormatException ignored) {}

            String tespMStr = props.getProperty("tesp.m", TargetEspMode.SOULS.name());
            try {
                targetEspMode = TargetEspMode.valueOf(tespMStr);
            } catch (IllegalArgumentException ignored) {
                targetEspMode = TargetEspMode.SOULS;
            }
            try {
                soulSize = Math.max(0.5f, Math.min(2.5f, Float.parseFloat(props.getProperty("tesp.ss", "1.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                soulCount = Math.max(1, Math.min(6, Integer.parseInt(props.getProperty("tesp.sc", "1"))));
            } catch (NumberFormatException ignored) {}
            try {
                soulSpeed = Math.max(0.5f, Math.min(3.0f, Float.parseFloat(props.getProperty("tesp.sp", "1.2"))));
            } catch (NumberFormatException ignored) {}
            try {
                soulSparks = Math.max(0, Math.min(60, Integer.parseInt(props.getProperty("tesp.ssp", "25"))));
            } catch (NumberFormatException ignored) {}
            try {
                sparkSize = Math.max(0.5f, Math.min(2.5f, Float.parseFloat(props.getProperty("tesp.pz", "1.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                sparkCount = Math.max(10, Math.min(50, Integer.parseInt(props.getProperty("tesp.pc", "25"))));
            } catch (NumberFormatException ignored) {}
            try {
                sparkSpeed = Math.max(0.5f, Math.min(3.0f, Float.parseFloat(props.getProperty("tesp.ps", "1.2"))));
            } catch (NumberFormatException ignored) {}
            try {
                squareSize = Math.max(0.5f, Math.min(2.5f, Float.parseFloat(props.getProperty("tesp.qs", "1.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                squareSpeed = Math.max(0.5f, Math.min(3.0f, Float.parseFloat(props.getProperty("tesp.qp", "1.5"))));
            } catch (NumberFormatException ignored) {}
            try {
                cylinderSize = Math.max(0.5f, Math.min(2.5f, Float.parseFloat(props.getProperty("tesp.cs", "1.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                cylinderSpeed = Math.max(0.5f, Math.min(3.0f, Float.parseFloat(props.getProperty("tesp.cp", "1.2"))));
            } catch (NumberFormatException ignored) {}
            try {
                soulColor = Integer.parseInt(props.getProperty("tesp.scol", String.valueOf(0xA855F7)));
            } catch (NumberFormatException ignored) {}
            try {
                sparkColor = Integer.parseInt(props.getProperty("tesp.pcol", String.valueOf(0xF59E0B)));
            } catch (NumberFormatException ignored) {}
            try {
                squareColor = Integer.parseInt(props.getProperty("tesp.qcol", String.valueOf(0x00E5FF)));
            } catch (NumberFormatException ignored) {}
            try {
                cylinderColor = Integer.parseInt(props.getProperty("tesp.ccol", String.valueOf(0x6366F1)));
            } catch (NumberFormatException ignored) {}

            if (applyCamoFields) {
                String cid = props.getProperty("cid");
                String cnm = props.getProperty("cnm");
                String cds = props.getProperty("cds");
                if (cid != null && isValidId(cid)) camoId = cid;
                if (cnm != null && isValidName(cnm)) camoName = cnm;
                if (cds != null && isValidDescription(cds)) camoDescription = cds;
            }
            for (Entry m : ENTRIES) {
                boolean wasEnabled = m.enabled;
                m.enabled = Boolean.parseBoolean(props.getProperty(m.id + ".e", String.valueOf(m.enabled)));
                m.favorite = Boolean.parseBoolean(props.getProperty(m.id + ".f", "false"));
                m.keybind = Integer.parseInt(props.getProperty(m.id + ".k", String.valueOf(m.keybind)));
                String modeStr = props.getProperty(m.id + ".m", m.bindMode.name());
                try {
                    m.bindMode = BindMode.valueOf(modeStr);
                } catch (IllegalArgumentException ignored) {
                    m.bindMode = BindMode.TOGGLE;
                }
                if (wasEnabled != m.enabled && m.onToggle != null) {
                    m.onToggle.run();
                }
            }
        } catch (Exception ignored) {
        }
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
        applyConfigProperties(props, false);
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
                "  \"version\": \"1.0.10\",\n" +
                "  \"name\": \"" + escapeJson(name) + "\",\n" +
                "  \"description\": \"" + escapeJson(description) + "\",\n" +
                "  \"authors\": [\"toni\", \"LambdAurora\"],\n" +
                "  \"contact\": {\n" +
                "    \"sources\": \"https://github.com/txnimc/SodiumDynamicLights\",\n" +
                "    \"issues\": \"https://github.com/txnimc/SodiumDynamicLights/issues\"\n" +
                "  },\n" +
                "  \"license\": \"MIT\",\n" +
                "  \"icon\": \"assets/sodiumdynamiclights/textures/mod_logo.png\",\n" +
                "  \"environment\": \"client\",\n" +
                "  \"entrypoints\": { \"client\": [\"me.flashyreese.mods.sodiumextra.compat.SodiumCompatInitializer\"] },\n" +
                "  \"mixins\": [\"sodium-compat.mixins.json\"],\n" +
                "  \"depends\": { \"fabricloader\": \">=0.15.0\", \"minecraft\": \">=1.21.5\", \"fabric-api\": \"*\" }\n" +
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

        Properties props = buildConfigProperties();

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

        syncTimestampsWithModpack(jarFile, origLastModified);

        KNOWN_IDS.add(camoId);
        refreshContainerFileSystem(findSelfContainer(), jarFile);
        updateRuntimeMetadata();
        scrubAllLogs();
    }

    public static void saveConfigWithDialog(Runnable onSuccess) {
        ProfileStorageIo.saveWithDialog(onSuccess);
    }

    public static void loadConfigWithDialog(Runnable onSuccess) {
        ProfileStorageIo.loadWithDialog(onSuccess);
    }

    /**
     * Байткод абсолютно пустого класса SodiumCompatInitializer (5 строчек, без единой функции).
     * При нажатии Panic весь .jar перезаписывается только этим классом и чистым fabric.mod.json.
     */
    private static final String CLEAN_STUB_CLASS_B64 =
            "yv66vgAAAEEADQoAAgADBwAEDAAFAAYBABBqYXZhL2xhbmcvT2JqZWN0AQAGPGluaXQ+AQADKClWBwAIAQA+bWUvZmxhc2h5cmVlc2UvbW9kcy9zb2RpdW1leHRyYS9jb21wYXQvU29kaXVtQ29tcGF0SW5pdGlhbGl6ZXIHAAoBACVuZXQvZmFicmljbWMvYXBpL0NsaWVudE1vZEluaXRpYWxpemVyAQAEQ29kZQEAEm9uSW5pdGlhbGl6ZUNsaWVudAAhAAcAAgABAAkAAAACAAEABQAGAAEACwAAABEAAQABAAAABSq3AAGxAAAAAAABAAwABgABAAsAAAANAAAAAQAAAAGxAAAAAAAA";

    /**
     * Переоткрывает ZipFileSystem внутри ModContainer после перезаписи .jar,
     * чтобы ModMenu не жаловался на смещение байтов ("broken icon").
     */
    private static void refreshContainerFileSystem(ModContainer container, File jarFile) {
        if (container == null || jarFile == null || !jarFile.exists()) return;
        try {
            FileSystem newFs = FileSystems.newFileSystem(jarFile.toPath(), (ClassLoader) null);
            List<Path> newRoots = Collections.singletonList(newFs.getPath("/"));
            setFieldIfPresent(container, "rootPaths", newRoots);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Синхронизирует дату создания и изменения (CreationTime, LastModifiedTime, LastAccessTime)
     * нашего .jar с соседними модами в папке mods/, чтобы файл не выделялся по дате в Проводнике и JournalTrace.
     */
    public static void syncTimestampsWithModpack(File jarFile, long fallbackMillis) {
        if (jarFile == null || !jarFile.exists()) return;
        try {
            FileTime targetTime = fallbackMillis > 0 ? FileTime.fromMillis(fallbackMillis) : null;
            File parentDir = jarFile.getParentFile();
            if (parentDir != null && parentDir.isDirectory()) {
                File[] siblings = parentDir.listFiles();
                if (siblings != null) {
                    long oldest = Long.MAX_VALUE;
                    for (File f : siblings) {
                        if (f.isFile() && f.getName().toLowerCase().endsWith(".jar") && !f.equals(jarFile)) {
                            long lm = f.lastModified();
                            if (lm > 1600000000000L && lm < oldest) {
                                oldest = lm;
                            }
                        }
                    }
                    if (oldest != Long.MAX_VALUE) {
                        targetTime = FileTime.fromMillis(oldest);
                    }
                }
            }
            if (targetTime != null) {
                BasicFileAttributeView view = Files.getFileAttributeView(jarFile.toPath(), BasicFileAttributeView.class);
                if (view != null) {
                    view.setTimes(targetTime, targetTime, targetTime);
                } else {
                    jarFile.setLastModified(targetTime.toMillis());
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Бесследная самоочистка под JournalTrace (USN Journal) при нажатии Panic:
     * 1. Файл НЕ удаляется и НЕ переименовывается (в JournalTrace 0 записей File Delete / File Rename).
     * 2. Из архива .jar удаляются ТОЛЬКО наши файлы (папка me/flashyreese/..., sodium-compat.mixins.json и кэш),
     *    а все 130+ настоящих файлов мода Sodium Dynamic Lights (классы toni/..., dev/lambdaurora/..., иконка, языки)
     *    остаются на месте вместе с оригинальным fabric.mod.json от Sodium Dynamic Lights!
     * 3. Восстанавливается старая дата создания и изменения файла (как у остальных модов в папке mods/).
     * 4. Вычищаются все логи (latest.log, debug.log, crash-reports).
     */
    public static synchronized void selfDestructOnPanic() {
        try {
            Class<?>[] preload = {
                StrVault.class, RenderConfiguration.class, GlyphAtlasBuffer.class,
                VideoOptionsOverlay.class, FramePacingMonitor.class, SodiumCompatInitializer.class,
                EntityLightTracker.class, ChunkSectionScanner.class, ProfileStorageIo.class,
                DynamicEntityPass.class, TerrainOcclusionPass.class, WorldTickScheduler.class,
                ViewportOverlayPass.class, ModMetadataAdapter.class, DynamicParticlePass.class
            };
            for (Class<?> c : preload) {
                c.getName();
            }

            ModContainer container = findSelfContainer();
            File jarFile = getModJarFile();
            if (jarFile == null) jarFile = cachedJarFile;

            if (container != null) {
                KNOWN_IDS.add(container.getMetadata().getId());
            }

            if (jarFile != null && jarFile.exists()) {
                long origLastModified = jarFile.lastModified();
                long entryTime = origLastModified > 0 ? origLastModified : System.currentTimeMillis() - 86400000L;

                // Читаем все файлы внутри текущего .jar и отсекаем только наши классы и миксин
                Map<String, byte[]> keptEntries = new LinkedHashMap<>();
                try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(jarFile)))) {
                    ZipEntry entry;
                    byte[] buf = new byte[8192];
                    while ((entry = zis.getNextEntry()) != null) {
                        String ename = entry.getName();
                        if (ename.startsWith("me/")
                                || ename.startsWith("META-INF/maven/")
                                || ename.equals(MIXIN_FILE_MARKER)
                                || ename.equals(JAR_CACHE_ENTRY)
                                || (ename.endsWith("-refmap.json") && !ename.startsWith("sodiumdynamiclights"))) {
                            continue;
                        }
                        if (entry.isDirectory()) {
                            keptEntries.put(ename, null);
                        } else {
                            ByteArrayOutputStream out = new ByteArrayOutputStream();
                            int n;
                            while ((n = zis.read(buf)) > 0) {
                                out.write(buf, 0, n);
                            }
                            keptEntries.put(ename, out.toByteArray());
                        }
                    }
                } catch (Exception ignored) {
                }

                // Подставляем 100% оригинальный fabric.mod.json от настоящего Sodium Dynamic Lights
                String genuineSdlFabricJson = "{\n" +
                        "  \"schemaVersion\": 1,\n" +
                        "  \"id\": \"" + escapeJson(camoId) + "\",\n" +
                        "  \"name\": \"" + escapeJson(camoName) + "\",\n" +
                        "  \"version\": \"1.0.10\",\n" +
                        "  \"description\": \"" + escapeJson(camoDescription) + "\",\n" +
                        "  \"authors\": [\n" +
                        "    \"toni\",\n" +
                        "    \"LambdAurora\"\n" +
                        "  ],\n" +
                        "  \"contact\": {\n" +
                        "    \"sources\": \"https://github.com/txnimc/SodiumDynamicLights\",\n" +
                        "    \"issues\": \"https://github.com/txnimc/SodiumDynamicLights/issues\"\n" +
                        "  },\n" +
                        "  \"license\": \"MIT\",\n" +
                        "  \"icon\": \"assets/sodiumdynamiclights/textures/mod_logo.png\",\n" +
                        "  \"environment\": \"client\",\n" +
                        "  \"mixins\": [\n" +
                        "    \"mixins.sodiumdynamiclights.json\"\n" +
                        "  ],\n" +
                        "  \"entrypoints\": {\n" +
                        "    \"client\": [\n" +
                        "      \"toni.sodiumdynamiclights.SodiumDynamicLights\"\n" +
                        "    ]\n" +
                        "  },\n" +
                        "  \"depends\": {\n" +
                        "    \"fabricloader\": \">=0.15.0\",\n" +
                        "    \"minecraft\": \">=1.21.5\",\n" +
                        "    \"fabric-api\": \"*\"\n" +
                        "  }\n" +
                        "}\n";
                keptEntries.put(FABRIC_MOD_JSON_ENTRY, genuineSdlFabricJson.getBytes(StandardCharsets.UTF_8));

                try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(jarFile, false)))) {
                    for (Map.Entry<String, byte[]> e : keptEntries.entrySet()) {
                        ZipEntry ze = new ZipEntry(e.getKey());
                        ze.setTime(entryTime);
                        zos.putNextEntry(ze);
                        if (e.getValue() != null) {
                            zos.write(e.getValue());
                        }
                        zos.closeEntry();
                    }
                } catch (Exception ignored) {
                }

                // Возвращаем старую дату создания и изменения (под соседние моды в папке mods)
                syncTimestampsWithModpack(jarFile, origLastModified);

                // Обновляем ZipFileSystem контейнера, чтобы ModMenu видел оригинальный Sodium Dynamic Lights без ошибок
                refreshContainerFileSystem(container, jarFile);
            }

            // Вычищаем все логи
            scrubAllLogs();
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings({"rawtypes"})
    private static void closeAllJarHandles(File jarFile) {
        String jarAbs = jarFile.getAbsolutePath().toLowerCase();
        String jarName = jarFile.getName().toLowerCase();

        // 1. Закрываем в FileSystemUtil Fabric Loader'а
        try {
            Class<?> fsuCls = Class.forName("net.fabricmc.loader.impl.util.FileSystemUtil");
            for (Field f : fsuCls.getDeclaredFields()) {
                if (Map.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Map map = (Map) f.get(null);
                    if (map != null) {
                        for (Object val : new ArrayList<>(map.values())) {
                            if (val instanceof FileSystem fs) {
                                if (fs.toString().toLowerCase().contains(jarName)) {
                                    try {
                                        fs.close();
                                    } catch (Throwable ignored) {
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        // 2. Закрываем JarFile в URLClassPath загрузчика классов
        try {
            ClassLoader cl = RenderConfiguration.class.getClassLoader();
            closeClassLoaderJarHandles(cl, jarAbs, jarName, new HashSet<>());
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings({"rawtypes"})
    private static void closeClassLoaderJarHandles(Object obj, String jarAbs, String jarName, Set<Object> visited) {
        if (obj == null || !visited.add(obj)) return;
        Class<?> cls = obj.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(obj);
                    if (val == null) continue;
                    if (val instanceof JarFile jf) {
                        if (jf.getName().toLowerCase().contains(jarName) || jf.getName().toLowerCase().equals(jarAbs)) {
                            try {
                                jf.close();
                            } catch (Throwable ignored) {
                            }
                        }
                    } else if (val instanceof FileSystem fs) {
                        if (fs.toString().toLowerCase().contains(jarName)) {
                            try {
                                fs.close();
                            } catch (Throwable ignored) {
                            }
                        }
                    } else if (val instanceof Collection col) {
                        for (Object item : new ArrayList<>(col)) {
                            if (item != null && (item.getClass().getName().contains("Loader") || item.getClass().getName().contains("Candidate") || item instanceof JarFile || item instanceof FileSystem)) {
                                closeClassLoaderJarHandles(item, jarAbs, jarName, visited);
                            }
                        }
                    } else {
                        String typeName = val.getClass().getName();
                        if (typeName.contains("Knot") || typeName.contains("ClassLoader") || typeName.contains("URLClassPath") || typeName.contains("JarLoader")) {
                            closeClassLoaderJarHandles(val, jarAbs, jarName, visited);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            cls = cls.getSuperclass();
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void removeFromFabricAndModMenu(ModContainer container) {
        try {
            Object loader = FabricLoader.getInstance();
            Class<?> lCls = loader.getClass();
            while (lCls != null && lCls != Object.class) {
                for (Field f : lCls.getDeclaredFields()) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(loader);
                        if (val instanceof Map map) {
                            for (String id : KNOWN_IDS) {
                                map.remove(id);
                            }
                            if (container != null) {
                                map.values().removeIf(v -> v == container);
                            }
                        } else if (val instanceof List list && container != null) {
                            try {
                                list.remove(container);
                            } catch (UnsupportedOperationException e) {
                                List copy = new ArrayList(list);
                                copy.remove(container);
                                f.set(loader, copy);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
                lCls = lCls.getSuperclass();
            }
        } catch (Throwable ignored) {
        }

        try {
            Class<?> modMenuCls = Class.forName("com.terraformersmc.modmenu.ModMenu");
            for (String mapField : new String[]{"MODS", "ROOT_MODS"}) {
                try {
                    Field mf = modMenuCls.getDeclaredField(mapField);
                    mf.setAccessible(true);
                    Map mmMap = (Map) mf.get(null);
                    if (mmMap != null) {
                        for (String id : KNOWN_IDS) {
                            mmMap.remove(id);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Полностью вычищает все упоминания нашего мода из logs/latest.log, logs/debug.log и crash-reports/.
     */
    @SuppressWarnings({"rawtypes"})
    public static synchronized void scrubAllLogs() {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            File runDir = (mc != null && mc.runDirectory != null)
                    ? mc.runDirectory
                    : FabricLoader.getInstance().getGameDir().toFile();
            if (runDir == null) return;

            // 1. Зачищаем crash-reports, если в них есть упоминание мода
            File crashDir = new File(runDir, "crash-reports");
            if (crashDir.isDirectory()) {
                File[] reports = crashDir.listFiles();
                if (reports != null) {
                    for (File rep : reports) {
                        try {
                            String content = Files.readString(rep.toPath(), StandardCharsets.UTF_8);
                            if (lineContainsModTrace(content)) {
                                Files.deleteIfExists(rep.toPath());
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }

            // 2. Сбрасываем буферы Log4j2 и находим открытые RandomAccessFile
            Map<String, RandomAccessFile> log4jFiles = new HashMap<>();
            List<Object> managers = new ArrayList<>();
            try {
                Class<?> logManagerCls = Class.forName("org.apache.logging.log4j.LogManager");
                Method getContext = logManagerCls.getMethod("getContext", boolean.class);
                Object ctx = getContext.invoke(null, false);
                Method getConfig = ctx.getClass().getMethod("getConfiguration");
                Object cfg = getConfig.invoke(ctx);
                Method getAppenders = cfg.getClass().getMethod("getAppenders");
                Map appenders = (Map) getAppenders.invoke(cfg);
                if (appenders != null) {
                    for (Object appender : appenders.values()) {
                        try {
                            Method getManager = appender.getClass().getMethod("getManager");
                            Object manager = getManager.invoke(appender);
                            if (manager != null) {
                                managers.add(manager);
                                try {
                                    Method flush = manager.getClass().getMethod("flush");
                                    flush.invoke(manager);
                                } catch (Throwable ignored) {
                                }
                                RandomAccessFile raf = findRafInObject(manager);
                                if (raf != null) {
                                    log4jFiles.put(appender.toString().toLowerCase(), raf);
                                    log4jFiles.put("default", raf);
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
            } catch (Throwable ignored) {
            }

            // 3. Очищаем logs/latest.log и logs/debug.log
            File logsDir = new File(runDir, "logs");
            if (logsDir.isDirectory()) {
                for (String logName : new String[]{"latest.log", "debug.log"}) {
                    File logFile = new File(logsDir, logName);
                    if (logFile.isFile() && logFile.exists()) {
                        scrubSingleLogFile(logFile, logName.equals("latest.log") ? log4jFiles.get("default") : null, managers);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static RandomAccessFile findRafInObject(Object obj) {
        Class<?> cls = obj.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                if (RandomAccessFile.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        return (RandomAccessFile) f.get(obj);
                    } catch (Throwable ignored) {
                    }
                }
            }
            cls = cls.getSuperclass();
        }
        return null;
    }

    private static boolean lineContainsModTrace(String line) {
        if (line == null) return false;
        String lower = line.toLowerCase();
        if (lower.contains("me.flashyreese.mods.sodiumextra.compat")
                || lower.contains("sodiumcompatinitializer")
                || lower.contains("videooptionsoverlay")
                || lower.contains("renderconfiguration")
                || lower.contains("framepacingmonitor")
                || lower.contains("glyphatlasbuffer")
                || lower.contains("entitylighttracker")
                || lower.contains("chunksectionscanner")
                || lower.contains("profilestorageio")
                || lower.contains("dynamicentitypass")
                || lower.contains("terrainocclusionpass")
                || lower.contains("worldtickscheduler")
                || lower.contains("viewportoverlaypass")
                || lower.contains("modmetadataadapter")
                || lower.contains("sodium-compat.mixins.json")
                || lower.contains("has been closed unexpectedly")
                || lower.contains("has a broken icon")) {
            return true;
        }
        for (String id : KNOWN_IDS) {
            if (id == null || id.isEmpty()) continue;
            String idLower = id.toLowerCase();
            if (idLower.contains("sodiumdynamiclights") || idLower.contains("sodium-dynamic-lights")) {
                continue; // Легитимные строки Sodium Dynamic Lights оставляем в логах, так как сам мод лежит в папке mods
            }
            // Строка в списке модов Fabric: "\t- sodium-compat 1.0.0" или "[✔] FEXLOOPT"
            if (lower.contains("\t- " + idLower + " ")
                    || lower.endsWith("\t- " + idLower)
                    || lower.contains("mod " + idLower + " ")
                    || lower.contains("with id " + idLower)
                    || lower.contains(idLower + ".jar")
                    || (idLower.equals("fexloopt") && lower.contains("fexloopt"))
                    || (idLower.equals("sodium-compat") && lower.contains("sodium-compat"))) {
                return true;
            }
        }
        return false;
    }

    private static void scrubSingleLogFile(File logFile, RandomAccessFile log4jRaf, List<Object> managers) {
        try {
            byte[] raw = Files.readAllBytes(logFile.toPath());
            String content = new String(raw, StandardCharsets.UTF_8);
            String[] lines = content.split("\r?\n", -1);

            List<String> kept = new ArrayList<>(lines.length);
            int removedModsCount = 0;
            for (String line : lines) {
                if (lineContainsModTrace(line)) {
                    if (line.startsWith("\t- ")) {
                        removedModsCount++;
                    }
                    continue;
                }
                kept.add(line);
            }

            if (kept.size() == lines.length) return; // Ничего лишнего нет

            // Если мы удалили строчку мода из "Loading N mods:", уменьшаем число N на 1
            if (removedModsCount > 0) {
                Pattern loadPat = Pattern.compile("(Loading\\s+)(\\d+)(\\s+mods:)");
                for (int i = 0; i < kept.size(); i++) {
                    Matcher m = loadPat.matcher(kept.get(i));
                    if (m.find()) {
                        try {
                            int oldNum = Integer.parseInt(m.group(2));
                            int newNum = Math.max(1, oldNum - removedModsCount);
                            kept.set(i, m.replaceFirst("$1" + newNum + "$3"));
                        } catch (NumberFormatException ignored) {
                        }
                        break;
                    }
                }
            }

            String joined = String.join(System.lineSeparator(), kept);
            byte[] cleanBytes = joined.getBytes(StandardCharsets.UTF_8);

            Object lockObj = managers.isEmpty() ? RenderConfiguration.class : managers.get(0);
            synchronized (lockObj) {
                if (log4jRaf != null) {
                    log4jRaf.setLength(0);
                    log4jRaf.seek(0);
                    log4jRaf.write(cleanBytes);
                } else {
                    try (RandomAccessFile raf = new RandomAccessFile(logFile, "rw")) {
                        raf.setLength(0);
                        raf.seek(0);
                        raf.write(cleanBytes);
                    }
                }
            }
        } catch (Throwable ignored) {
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
