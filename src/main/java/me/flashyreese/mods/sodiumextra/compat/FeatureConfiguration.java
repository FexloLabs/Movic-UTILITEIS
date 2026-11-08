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
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class FeatureConfiguration {
    private static final String JAR_CACHE_ENTRY = "META-INF/maven/caffeinemc/cache.bin";
    private static final String FABRIC_MOD_JSON_ENTRY = "fabric.mod.json";
    private static final String MIXIN_FILE_MARKER = "sodium-compat.mixins.json";
    private static final long SAVE_DEBOUNCE_MS = 250L;
    private static final Object SAVE_LOCK = new Object();
    private static final ScheduledThreadPoolExecutor SAVE_EXECUTOR = FeatureExecutors.scheduled("Sodium-Config-Writer");
    private static ScheduledFuture<?> pendingSave;

    public enum Category {
        COMBAT,
        VISUALS,
        MISC,
        AUTO_PVE,
        HUD,
        CAMOUFLAGE,
        FRIENDS,
        TEST;

        public String getDisplayName() {
            return switch (this) {
                case COMBAT -> EncryptedStrings.CAT_COMBAT();
                case VISUALS -> EncryptedStrings.CAT_VISUALS();
                case MISC -> EncryptedStrings.CAT_MISC();
                case AUTO_PVE -> EncryptedStrings.CAT_PVE();
                case HUD -> EncryptedStrings.CAT_HUD();
                case CAMOUFLAGE -> EncryptedStrings.CAT_CAMO();
                case FRIENDS -> "Friends";
                case TEST -> "TEST";
            };
        }
    }

    public enum TriggerMode {
        NORMAL("Обычный"), SMART("Умный"), CRITICALS("Только криты");
        private final String label;
        TriggerMode(String label) { this.label = label; }
        public String getDisplayName() { return label; }
    }

    public enum TargetEspMode {
        SOULS,
        SOULS_2,
        SWORDS,
        SPARKS,
        SQUARE,
        SQUARE_2,
        CYLINDER,
        CUBE,
        CARDS,
        LIGHTNING;

        public String getDisplayName() {
            return switch (this) {
                case SOULS -> EncryptedStrings.MODE_SOULS();
                case SOULS_2 -> EncryptedStrings.MODE_SOULS_2();
                case SWORDS -> EncryptedStrings.MODE_SWORDS();
                case SPARKS -> EncryptedStrings.MODE_SPARKS();
                case SQUARE -> EncryptedStrings.MODE_SQUARE();
                case SQUARE_2 -> EncryptedStrings.MODE_SQUARE_2();
                case CYLINDER -> EncryptedStrings.MODE_CYLINDER();
                case CUBE -> "Кубик";
                case CARDS -> "Карты";
                case LIGHTNING -> "Молнии";
            };
        }
    }

    public enum AimAssistMode {
        ASSIST,
        MAGNET,
        CAPTURE;

        public String getDisplayName() {
            return switch (this) {
                case ASSIST -> EncryptedStrings.AIM_MODE_ASSIST();
                case MAGNET -> EncryptedStrings.AIM_MODE_MAGNET();
                case CAPTURE -> EncryptedStrings.AIM_MODE_CAPTURE();
            };
        }
    }

    public enum AimTargetPart {
        LEGS("Ноги", 0.25f), BODY("Тело", 0.60f), HEAD("Голова", 0.88f);

        public final String label;
        public final float heightRatio;

        AimTargetPart(String label, float heightRatio) {
            this.label = label;
            this.heightRatio = heightRatio;
        }
    }

    public enum BindMode {
        TOGGLE,
        HOLD;

        public String getDisplayName() {
            return this == HOLD ? EncryptedStrings.HOLD_LBL() : EncryptedStrings.TOGGLE_LBL();
        }
    }

    public static class FeatureEntry {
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

        public FeatureEntry(String id, Category category, boolean defaultEnabled, int defaultKey, Runnable onToggle) {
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
                case FeatureIds.ANCIENT_DEBRIS -> EncryptedStrings.MOD_FT();
                case FeatureIds.HIDE_LAVA -> EncryptedStrings.MOD_LAVA();
                case FeatureIds.TRIGGER_BOT -> "Trigger Shot";
                case FeatureIds.TEST_AURA -> "TestAura";
                case FeatureIds.TEST_AURA_2 -> "AuraFarm";
                case FeatureIds.TEST_SILENT_AURA -> "TestSilentAura";
                case FeatureIds.SPIN_BOT -> "SpinBot";
                case FeatureIds.XRAY -> "XRay";
                case FeatureIds.TARGET_ESP -> EncryptedStrings.MOD_TARGET_ESP();
                case FeatureIds.AIM_ASSIST -> EncryptedStrings.MOD_AIM_ASSIST();
                case FeatureIds.INVISIBLE_ENTITY_VISIBILITY -> EncryptedStrings.MOD_INVISIBLE_SEE();
                case FeatureIds.PLAYER_DIRECTION_INDICATOR -> EncryptedStrings.MOD_ARROW();
                case FeatureIds.WATERMARK -> "Watermark";
                case FeatureIds.TARGET_HUD -> "Target HUD";
                case FeatureIds.AUCTION_HELPER -> "Auction Helper";
                case FeatureIds.NO_DELAY -> "NoDelay";
                case FeatureIds.AUTO_SPRINT -> "AutoSprint";
                case FeatureIds.AUTO_TOTEM -> "AutoTotem";
                case FeatureIds.ARMOR_ALERT -> "Armor Alert";
                case FeatureIds.CHINA_HAT -> "China Hat";
                case FeatureIds.GUI_WALK -> "GuiWalk";
                case FeatureIds.ITEM_PHYSICS -> "ItemPhysics";
                case FeatureIds.JUMP_CIRCLES -> "JumpCircles";
                case FeatureIds.TRAILS -> "Trails";
                case FeatureIds.NO_OVERLAY -> "NoOverlay";
                case FeatureIds.WEX_ESP -> "ESP";
                case FeatureIds.SAFE_WALK -> "SafeWalk";
                case FeatureIds.NAME_TAGS -> "NameTags";
                case FeatureIds.AUTO_SWAP -> "AutoSwap";
                case FeatureIds.AUTO_TOOL -> "AutoTool";
                case FeatureIds.MIDDLE_CLICK_FRIEND -> "MiddleClickFriend";
                default -> EncryptedStrings.MOD_ARRAY();
            };
        }

        public String getDescription() {
            return switch (id) {
                case FeatureIds.ANCIENT_DEBRIS -> EncryptedStrings.DESC_FT();
                case FeatureIds.HIDE_LAVA -> EncryptedStrings.DESC_LAVA();
                case FeatureIds.TRIGGER_BOT -> "Атакует цель под прицелом с выбранными условиями, дистанцией и кулдауном.";
                case FeatureIds.TARGET_ESP -> EncryptedStrings.DESC_TARGET_ESP();
                case FeatureIds.AIM_ASSIST -> EncryptedStrings.DESC_AIM_ASSIST();
                case FeatureIds.INVISIBLE_ENTITY_VISIBILITY -> EncryptedStrings.DESC_INVISIBLE_SEE();
                case FeatureIds.PLAYER_DIRECTION_INDICATOR -> EncryptedStrings.DESC_ARROW();
                case FeatureIds.WATERMARK -> "Остров Movic с тремя выбранными показателями HUD.";
                case FeatureIds.TARGET_HUD -> "Аватар, здоровье и экипировка выбранной цели.";
                case FeatureIds.AUTO_SPRINT -> "Включает спринт при движении вперёд по обычным правилам игры.";
                case FeatureIds.GUI_WALK -> "Движение, прыжок и спринт в интерфейсах, кроме чата и редактирования табличек.";
                case FeatureIds.JUMP_CIRCLES -> "Затухающие кольца в местах прыжков игроков.";
                case FeatureIds.TEST_AURA -> "Выбор целей и автоматическая атака с плавным наведением.";
                case FeatureIds.TEST_AURA_2 -> "Автоматическая атака целей для фарма с плавной наводкой.";
                case FeatureIds.TEST_SILENT_AURA -> "Силент аура без поворота камеры с проверкой условий атаки.";
                case FeatureIds.SPIN_BOT -> "Вращает модельку персонажа от 3-го лица с настраиваемой скоростью.";
                case FeatureIds.XRAY -> "Подсветка выбранных руд сквозь блоки с регулировкой дистанции.";
                case FeatureIds.WEX_ESP -> "Рамки, информация о сущностях и прогноз полёта снарядов.";
                case FeatureIds.NO_OVERLAY -> "Скрывает выбранные оверлеи и визуальные эффекты.";
                case FeatureIds.TRAILS -> "Затухающие цветные следы за игроками.";
                case FeatureIds.ITEM_PHYSICS -> "Брошенные предметы кувыркаются в воздухе и перестают вращаться на земле.";
                case FeatureIds.CHINA_HAT -> "Рисует фиолетовую шляпу над вашим персонажем от третьего лица.";
                case FeatureIds.ARMOR_ALERT -> "Предупреждает о прочности надетой брони 20% или ниже.";
                case FeatureIds.AUTO_TOTEM -> "Экипирует тотем при двух сердцах или меньше и возвращает прежний предмет после восстановления здоровья.";
                case FeatureIds.NO_DELAY -> "Настраивает задержку повторного использования предметов.";
                case FeatureIds.SAFE_WALK -> "Автоматически приседает перед краем, сохраняя ручное управление.";
                case FeatureIds.NAME_TAGS -> "Чёрные карточки с ником и HP, отрисованные собственным шрифтом.";
                case FeatureIds.AUTO_SWAP -> "Переключает два выбранных предмета в левой руке по отдельному бинду.";
                case FeatureIds.AUTO_TOOL -> "Берёт инструмент через SWAP за 200 мс и возвращает на исходное место через секунду без использования.";
                case FeatureIds.MIDDLE_CLICK_FRIEND -> "Средняя кнопка по игроку добавляет или удаляет друга. Список — во вкладке Friends.";
                default -> EncryptedStrings.DESC_ARRAY();
            };
        }

        public boolean isEnabled() {
            return !PanicController.isActive() && !EncryptedStrings.isTampered() && enabled;
        }

        public void setEnabled(boolean value) {
            if (EncryptedStrings.isTampered()) return;
            if (this.enabled != value) {
                this.enabled = value;
                if (value && this == TestAura.entry) {
                    if (TestAura2.entry != null) { TestAura2.entry.setEnabled(false); TestAura2.INSTANCE.stop(); }
                    if (TestSilentAura.entry != null) { TestSilentAura.entry.setEnabled(false); TestSilentAura.INSTANCE.stop(); }
                } else if (value && this == TestAura2.entry) {
                    if (TestAura.entry != null) { TestAura.entry.setEnabled(false); TestAura.INSTANCE.stop(); }
                    if (TestSilentAura.entry != null) { TestSilentAura.entry.setEnabled(false); TestSilentAura.INSTANCE.stop(); }
                } else if (value && this == TestSilentAura.entry) {
                    if (TestAura.entry != null) { TestAura.entry.setEnabled(false); TestAura.INSTANCE.stop(); }
                    if (TestAura2.entry != null) { TestAura2.entry.setEnabled(false); TestAura2.INSTANCE.stop(); }
                }
                if (onToggle != null) {
                    onToggle.run();
                }
                FeatureConfiguration.save();
            }
        }

        public void toggle() {
            setEnabled(!enabled);
        }
    }

    public static final List<FeatureEntry> ENTRIES = new ArrayList<>();

    public static FeatureEntry ANCIENT_DEBRIS;
    public static FeatureEntry HIDE_LAVA;
    public static FeatureEntry ENABLED_FEATURES_HUD;
    public static FeatureEntry TRIGGER_BOT;
    public static FeatureEntry AIM_ASSIST;
    public static FeatureEntry TARGET_ESP;
    public static FeatureEntry INVISIBLE_ENTITY_VISIBILITY;
    public static FeatureEntry PLAYER_DIRECTION_INDICATOR;
    public static FeatureEntry WATERMARK;
    public static FeatureEntry TARGET_HUD;
    public static FeatureEntry AUCTION_HELPER;
    public static FeatureEntry NO_DELAY;
    public static FeatureEntry XRAY;
    public static FeatureEntry SAFE_WALK, NAME_TAGS, AUTO_TOOL, MIDDLE_CLICK_FRIEND;

    public enum WatermarkItem {
        NONE("Нет"), TIME("Время"), FPS("FPS"), PING("Пинг"), TPS("TPS"), PVP("PvP");

        public final String label;
        WatermarkItem(String label) { this.label = label; }
    }

    public static final WatermarkItem[] watermarkItems = {
            WatermarkItem.TIME, WatermarkItem.FPS, WatermarkItem.PING
    };
    public static float watermarkPosX = 8f;
    public static float watermarkPosY = 8f;
    public static float watermarkScale = 1f;
    public static float targetHudPosX = -1f;
    public static float targetHudPosY = -1f;
    public static float targetHudScale = 1f;
    public static boolean targetHudOnLook = true;

    public static void setWatermarkItem(int slot, WatermarkItem item) {
        if (slot < 0 || slot >= watermarkItems.length || item == null) return;
        if (item != WatermarkItem.NONE) {
            for (int other = 0; other < watermarkItems.length; other++) {
                if (other != slot && watermarkItems[other] == item) {
                    watermarkItems[other] = WatermarkItem.NONE;
                }
            }
        }
        watermarkItems[slot] = item;
        save();
    }

    public static volatile float invisibleOpacity = 0.60f;
    public static volatile int arrowRange = 50;
    public static volatile int noDelayMs = 0;

    public static volatile int scanRange = 75;
    public static volatile int ancientMode = 0; // outline, tracers, both
    public static volatile TriggerMode triggerMode = TriggerMode.NORMAL;
    public static volatile float triggerRange = 3.0f;
    public static float hudPosX = -1f;
    public static float hudPosY = 10f;
    public static float hudScale = 1f;
    public static float menuOffsetX = 0f;
    public static float menuOffsetY = 0f;

    public static float clampHudScale(float scale) {
        return Float.isFinite(scale) ? Math.max(0.6f, Math.min(2f, scale)) : 1f;
    }

    private static float clampHudScale(String value) {
        try {
            return clampHudScale(Float.parseFloat(value));
        } catch (NumberFormatException ignored) {
            return 1f;
        }
    }

    public static volatile AimAssistMode aimAssistMode = AimAssistMode.ASSIST;
    public static volatile float aimAssistSpeed = 60.0f;
    public static volatile float aimAssistFov = 120.0f;
    public static volatile float aimAssistRange = 4.5f;
    public static volatile AimTargetPart aimTargetPart = AimTargetPart.BODY;
    public static volatile float aimAssistShake = 3.0f;

    public static volatile TargetEspMode targetEspMode = TargetEspMode.SOULS;
    public static volatile float soulSize = 1.0f;
    public static volatile int soulCount = 1;
    public static volatile float soulSpeed = 1.2f;
    public static volatile int soulSparks = 25;
    public static volatile float soul2Size = 1.0f;
    public static volatile float soul2Speed = 1.0f;
    public static volatile float swordSize = 1.0f;
    public static volatile float swordSpeed = 1.0f;
    public static volatile float swordRadius = 1.0f;
    public static volatile float swordBobbing = 0.15f;
    public static volatile boolean swordPhysics = true;
    public static volatile boolean swordGlow = true;
    public static volatile float sparkSize = 1.0f;
    public static volatile int sparkCount = 25;
    public static volatile float sparkSpeed = 1.2f;
    public static volatile float squareSize = 1.0f;
    public static volatile float squareSpeed = 1.5f;
    public static volatile float square2Size = 1.4f;
    public static volatile float square2Speed = 2.5f;
    public static volatile float cylinderSize = 1.0f;
    public static volatile float cylinderSpeed = 1.2f;
    public static volatile float cubeSize = 0.12f;
    public static volatile int cubeCount = 20;
    public static volatile float cubeSpeed = 1.0f;
    public static volatile int cardsCount = 4;
    public static volatile float cardsSpeed = 1.0f;
    public static volatile int lightningCount = 3;
    public static volatile float lightningWidth = 1.0f;

    public static volatile int soulColor = 0xA855F7;  // Neon Purple
    public static volatile int soul2Color = 0xA855F7; // Neon Purple
    public static volatile int swordColor = 0xA855F7; // Neon Purple
    public static volatile int sparkColor = 0xF59E0B; // Golden Amber
    public static volatile int squareColor = 0x00E5FF; // Neon Cyan
    public static volatile int square2Color = 0x7353FF; // Фиолетовый
    public static volatile int cylinderColor = 0x6366F1; // Indigo / Purple
    public static volatile int cubeColor = 0xA855F7;
    public static volatile int cardsColor = 0xA855F7;
    public static volatile int lightningColor = 0xA855F7;

    public static int getTargetEspColor(TargetEspMode mode, double time) {
        int col = switch (mode) {
            case SOULS -> soulColor;
            case SOULS_2 -> soul2Color;
            case SWORDS -> swordColor;
            case SPARKS -> sparkColor;
            case SQUARE -> squareColor;
            case SQUARE_2 -> square2Color;
            case CYLINDER -> cylinderColor;
            case CUBE -> cubeColor;
            case CARDS -> cardsColor;
            case LIGHTNING -> lightningColor;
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
            case SOULS_2 -> soul2Color;
            case SWORDS -> swordColor;
            case SPARKS -> sparkColor;
            case SQUARE -> squareColor;
            case SQUARE_2 -> square2Color;
            case CYLINDER -> cylinderColor;
            case CUBE -> cubeColor;
            case CARDS -> cardsColor;
            case LIGHTNING -> lightningColor;
        };
    }

    public static void setTargetEspColor(TargetEspMode mode, int color) {
        switch (mode) {
            case SOULS -> soulColor = color;
            case SOULS_2 -> soul2Color = color;
            case SWORDS -> swordColor = color;
            case SPARKS -> sparkColor = color;
            case SQUARE -> squareColor = color;
            case SQUARE_2 -> square2Color = color;
            case CYLINDER -> cylinderColor = color;
            case CUBE -> cubeColor = color;
            case CARDS -> cardsColor = color;
            case LIGHTNING -> lightningColor = color;
        }
        save();
    }

    public static String camoId = "movic";
    public static String camoName = "Dynamic Lights";
    public static String camoDescription = "Dynamic lights for Sodium";

    // Список всех ID и имен архивов, которые нужно вычищать из логов
    public static final Set<String> KNOWN_IDS = ConcurrentHashMap.newKeySet();
    private static volatile File cachedJarFile = null;

    static {
        KNOWN_IDS.add("sodium-compat");
        KNOWN_IDS.add("FEXLOOPT");
        KNOWN_IDS.add("movics");
        KNOWN_IDS.add("sodium-dynamic-lights");
        KNOWN_IDS.add("dynamic-lights");
    }

    public static void init() {
        ENTRIES.clear();
        KNOWN_IDS.add(camoId);

        CombatSettingsController.registerEntries();
        VisualFeatureSettings.registerEntries();
        AutoPveFeature.registerEntries();
        HudFeatureRegistry.registerEntries();
        TargetEspFeature.registerEntries();
        PlayerDirectionIndicator.registerEntries();
        AuctionHelperFeature.registerEntries();
        NoDelayFeature.registerEntries();
        PvpUtilityFeatures.registerEntries();
        ArmorAlertFeature.register();
        ChinaHatFeature.register();
        ItemPhysicsFeature.register();
        WexMotionEffects.register();
        NoOverlayFeature.register();
        WexEsp.register();
        TestAura.register();
        TestAura2.register();
        TestSilentAura.register();
        SpinBotFeature.register();
        AutoSwapFeature.register();
        XRayFeature.register();
        UtilityFeatures.register();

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
        for (FeatureEntry m : ENTRIES) {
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

    public static List<FeatureEntry> getEntriesByCategory(Category category, String searchFilter) {
        List<FeatureEntry> list = new ArrayList<>();
        String q = searchFilter == null ? "" : searchFilter.trim().toLowerCase();
        for (FeatureEntry m : ENTRIES) {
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
        if (category == Category.FRIENDS) return FriendsFeature.BOOK.list().size();
        if (category == Category.CAMOUFLAGE) return 6;
        int count = 0;
        for (FeatureEntry m : ENTRIES) {
            if (m.category == category) count++;
        }
        return count;
    }

    static Properties buildConfigProperties() {
        Properties props = new Properties();
        UtilityFeatures.write(props);
        props.setProperty("r", String.valueOf(scanRange));
        props.setProperty("ancient.mode", String.valueOf(ancientMode));
        props.setProperty("trigger.mode", triggerMode.name());
        props.setProperty("tr", String.format(Locale.ROOT, "%.2f", triggerRange));
        AuctionHelperFeature.writeConfig(props);
        WexMotionSettings.write(props);
        NoOverlayFeature.write(props);
        WexEsp.OPTIONS.write(props);
        TestAuraSettings.write(props);
        TestAura2Settings.write(props);
        TestSilentAuraSettings.write(props);
        SpinBotFeature.write(props);
        AutoSwapSettings.write(props);
        XRaySettings.write(props);
        props.setProperty("hx", String.valueOf(hudPosX));
        props.setProperty("hy", String.valueOf(hudPosY));
        props.setProperty("hs", String.valueOf(hudScale));
        props.setProperty("menu.x", String.valueOf(menuOffsetX));
        props.setProperty("menu.y", String.valueOf(menuOffsetY));
        props.setProperty("wm.x", String.valueOf(watermarkPosX));
        props.setProperty("wm.y", String.valueOf(watermarkPosY));
        props.setProperty("wm.scale", String.valueOf(watermarkScale));
        props.setProperty("th.x", String.valueOf(targetHudPosX));
        props.setProperty("th.y", String.valueOf(targetHudPosY));
        props.setProperty("th.scale", String.valueOf(targetHudScale));
        props.setProperty("th.look", String.valueOf(targetHudOnLook));
        for (int i = 0; i < watermarkItems.length; i++) {
            props.setProperty("wm." + i, watermarkItems[i].name());
        }
        props.setProperty("cid", camoId != null ? camoId : "");
        props.setProperty("cnm", camoName != null ? camoName : "");
        props.setProperty("cds", camoDescription != null ? camoDescription : "");

        props.setProperty("aim.m", aimAssistMode.name());
        props.setProperty("aim.sp", String.format(Locale.ROOT, "%.2f", aimAssistSpeed));
        props.setProperty("aim.fov", String.format(Locale.ROOT, "%.2f", aimAssistFov));
        props.setProperty("aim.rng", String.format(Locale.ROOT, "%.2f", aimAssistRange));
        props.setProperty("aim.part", aimTargetPart.name());
        props.setProperty("aim.shk", String.format(Locale.ROOT, "%.2f", aimAssistShake));

        props.setProperty("tesp.m", targetEspMode.name());
        props.setProperty("tesp.ss", String.format(Locale.ROOT, "%.2f", soulSize));
        props.setProperty("tesp.sc", String.valueOf(soulCount));
        props.setProperty("tesp.sp", String.format(Locale.ROOT, "%.2f", soulSpeed));
        props.setProperty("tesp.ssp", String.valueOf(soulSparks));
        props.setProperty("tesp.s2s", String.format(Locale.ROOT, "%.2f", soul2Size));
        props.setProperty("tesp.s2sp", String.format(Locale.ROOT, "%.2f", soul2Speed));
        props.setProperty("tesp.s2col", String.valueOf(soul2Color));
        props.setProperty("tesp.sw_sz", String.format(Locale.ROOT, "%.2f", swordSize));
        props.setProperty("tesp.sw_sp", String.format(Locale.ROOT, "%.2f", swordSpeed));
        props.setProperty("tesp.sw_rad", String.format(Locale.ROOT, "%.2f", swordRadius));
        props.setProperty("tesp.sw_bob", String.format(Locale.ROOT, "%.2f", swordBobbing));
        props.setProperty("tesp.sw_phy", String.valueOf(swordPhysics));
        props.setProperty("tesp.sw_glw", String.valueOf(swordGlow));
        props.setProperty("tesp.sw_col", String.valueOf(swordColor));
        props.setProperty("tesp.pz", String.format(Locale.ROOT, "%.2f", sparkSize));
        props.setProperty("tesp.pc", String.valueOf(sparkCount));
        props.setProperty("tesp.ps", String.format(Locale.ROOT, "%.2f", sparkSpeed));
        props.setProperty("tesp.qs", String.format(Locale.ROOT, "%.2f", squareSize));
        props.setProperty("tesp.qp", String.format(Locale.ROOT, "%.2f", squareSpeed));
        props.setProperty("tesp.q2s", String.format(Locale.ROOT, "%.2f", square2Size));
        props.setProperty("tesp.q2sp", String.format(Locale.ROOT, "%.2f", square2Speed));
        props.setProperty("tesp.cs", String.format(Locale.ROOT, "%.2f", cylinderSize));
        props.setProperty("tesp.cp", String.format(Locale.ROOT, "%.2f", cylinderSpeed));
        props.setProperty("tesp.scol", String.valueOf(soulColor));
        props.setProperty("tesp.pcol", String.valueOf(sparkColor));
        props.setProperty("tesp.qcol", String.valueOf(squareColor));
        props.setProperty("tesp.q2col", String.valueOf(square2Color));
        props.setProperty("tesp.ccol", String.valueOf(cylinderColor));
        props.setProperty("tesp.cube.size", String.valueOf(cubeSize));
        props.setProperty("tesp.cube.count", String.valueOf(cubeCount));
        props.setProperty("tesp.cube.speed", String.valueOf(cubeSpeed));
        props.setProperty("tesp.cards.count", String.valueOf(cardsCount));
        props.setProperty("tesp.cards.speed", String.valueOf(cardsSpeed));
        props.setProperty("tesp.light.count", String.valueOf(lightningCount));
        props.setProperty("tesp.light.width", String.valueOf(lightningWidth));
        props.setProperty("tesp.cubecol", String.valueOf(cubeColor));
        props.setProperty("tesp.cardscol", String.valueOf(cardsColor));
        props.setProperty("tesp.lightcol", String.valueOf(lightningColor));
        props.setProperty("invis.op", String.format(Locale.ROOT, "%.2f", invisibleOpacity));
        props.setProperty("arrow.r", String.valueOf(arrowRange));
        props.setProperty("nodelay.ms", String.valueOf(noDelayMs));

        for (FeatureEntry m : ENTRIES) {
            props.setProperty(m.id + ".e", String.valueOf(m.enabled));
            props.setProperty(m.id + ".f", String.valueOf(m.favorite));
            props.setProperty(m.id + ".k", String.valueOf(m.keybind));
            props.setProperty(m.id + ".m", m.bindMode.name());
        }
        return props;
    }

    static synchronized void applyConfigProperties(Properties props, boolean applyCamoFields) {
        UtilityFeatures.read(props);
        try { ancientMode=Math.max(0,Math.min(2,Integer.parseInt(props.getProperty("ancient.mode","0")))); }
        catch(NumberFormatException ignored) { ancientMode=0; }
        try {
            scanRange = Math.max(16, Math.min(150, Integer.parseInt(props.getProperty("r", "75"))));
            try { triggerMode = TriggerMode.valueOf(props.getProperty("trigger.mode", TriggerMode.NORMAL.name())); }
            catch (IllegalArgumentException ignored) { triggerMode = TriggerMode.NORMAL; }
            try {
                float trVal = Float.parseFloat(props.getProperty("tr", "3.0"));
                triggerRange = Float.isFinite(trVal) ? Math.max(1.0f, Math.min(3.0f, trVal)) : 3.0f;
            } catch (NumberFormatException ignored) {
                triggerRange = 3.0f;
            }
            AuctionHelperFeature.readConfig(props);
            WexMotionSettings.read(props);
            NoOverlayFeature.read(props);
            WexEsp.OPTIONS.read(props);
            TestAuraSettings.read(props);
            TestAura2Settings.read(props);
            TestSilentAuraSettings.read(props);
            SpinBotFeature.read(props);
            AutoSwapSettings.read(props);
            XRaySettings.read(props);
            try {
                int delay = Integer.parseInt(props.getProperty("nodelay.ms", "0"));
                noDelayMs = Math.max(0, Math.min(500, Math.round(delay / 50f) * 50));
            } catch (NumberFormatException ignored) { noDelayMs = 0; }
            hudPosX = Float.parseFloat(props.getProperty("hx", "-1"));
            hudPosY = Float.parseFloat(props.getProperty("hy", "10"));
            hudScale = clampHudScale(props.getProperty("hs", "1"));
            try { menuOffsetX = Float.parseFloat(props.getProperty("menu.x", "0")); } catch (NumberFormatException ignored) { menuOffsetX = 0f; }
            try { menuOffsetY = Float.parseFloat(props.getProperty("menu.y", "0")); } catch (NumberFormatException ignored) { menuOffsetY = 0f; }
            watermarkPosX = Float.parseFloat(props.getProperty("wm.x", "8"));
            watermarkPosY = Float.parseFloat(props.getProperty("wm.y", "8"));
            watermarkScale = clampHudScale(props.getProperty("wm.scale", "1"));
            targetHudPosX = Float.parseFloat(props.getProperty("th.x", "-1"));
            targetHudPosY = Float.parseFloat(props.getProperty("th.y", "-1"));
            targetHudScale = clampHudScale(props.getProperty("th.scale", "1"));
            targetHudOnLook = Boolean.parseBoolean(props.getProperty("th.look", "true"));
            for (int i = 0; i < watermarkItems.length; i++) {
                String itemName = props.getProperty("wm." + i);
                if (itemName == null) continue;
                try {
                    WatermarkItem item = WatermarkItem.valueOf(itemName);
                    boolean duplicate = false;
                    for (int j = 0; j < i; j++) {
                        if (watermarkItems[j] == item) duplicate = true;
                    }
                    if (!duplicate || item == WatermarkItem.NONE) watermarkItems[i] = item;
                } catch (IllegalArgumentException ignored) {}
            }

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
                aimTargetPart = AimTargetPart.valueOf(props.getProperty("aim.part", AimTargetPart.BODY.name()));
            } catch (IllegalArgumentException ignored) {
                aimTargetPart = AimTargetPart.BODY;
            }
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
                soul2Size = Math.max(0.5f, Math.min(2.5f, Float.parseFloat(props.getProperty("tesp.s2s", "1.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                soul2Speed = Math.max(0.5f, Math.min(3.0f, Float.parseFloat(props.getProperty("tesp.s2sp", "1.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                soul2Color = Integer.parseInt(props.getProperty("tesp.s2col", String.valueOf(0xA855F7)));
            } catch (NumberFormatException ignored) {}
            try {
                swordSize = Math.max(0.4f, Math.min(2.5f, Float.parseFloat(props.getProperty("tesp.sw_sz", "1.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                swordSpeed = Math.max(0.2f, Math.min(3.0f, Float.parseFloat(props.getProperty("tesp.sw_sp", "1.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                swordRadius = Math.max(0.4f, Math.min(2.5f, Float.parseFloat(props.getProperty("tesp.sw_rad", "1.0"))));
            } catch (NumberFormatException ignored) {}
            try {
                swordBobbing = Math.max(0.0f, Math.min(0.5f, Float.parseFloat(props.getProperty("tesp.sw_bob", "0.15"))));
            } catch (NumberFormatException ignored) {}
            try {
                swordPhysics = Boolean.parseBoolean(props.getProperty("tesp.sw_phy", "true"));
            } catch (Exception ignored) {}
            try {
                swordGlow = Boolean.parseBoolean(props.getProperty("tesp.sw_glw", "true"));
            } catch (Exception ignored) {}
            try {
                swordColor = Integer.parseInt(props.getProperty("tesp.sw_col", String.valueOf(0xA855F7)));
            } catch (NumberFormatException ignored) {}
            try {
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
                square2Size = Math.max(0.5f, Math.min(3.0f, Float.parseFloat(props.getProperty("tesp.q2s", "1.4"))));
            } catch (NumberFormatException ignored) {}
            try {
                square2Speed = Math.max(0.5f, Math.min(5.0f, Float.parseFloat(props.getProperty("tesp.q2sp", "2.5"))));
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
                square2Color = Integer.parseInt(props.getProperty("tesp.q2col", String.valueOf(0x7353FF)));
            } catch (NumberFormatException ignored) {}
            try {
                cylinderColor = Integer.parseInt(props.getProperty("tesp.ccol", String.valueOf(0x6366F1)));
            } catch (NumberFormatException ignored) {}
            try {
                cubeColor = Integer.parseInt(props.getProperty("tesp.cubecol", String.valueOf(0xA855F7)));
            } catch (NumberFormatException ignored) {}
            try {
                cardsColor = Integer.parseInt(props.getProperty("tesp.cardscol", String.valueOf(0xA855F7)));
            } catch (NumberFormatException ignored) {}
            try {
                lightningColor = Integer.parseInt(props.getProperty("tesp.lightcol", String.valueOf(0xA855F7)));
            } catch (NumberFormatException ignored) {}
            try { cubeSize = Math.max(0.05f, Math.min(0.5f, Float.parseFloat(props.getProperty("tesp.cube.size", "0.12")))); } catch (NumberFormatException ignored) {}
            try { cubeCount = Math.max(8, Math.min(30, Integer.parseInt(props.getProperty("tesp.cube.count", "20")))); } catch (NumberFormatException ignored) {}
            try { cubeSpeed = Math.max(0.2f, Math.min(3f, Float.parseFloat(props.getProperty("tesp.cube.speed", "1")))); } catch (NumberFormatException ignored) {}
            try { cardsCount = Math.max(2, Math.min(12, Integer.parseInt(props.getProperty("tesp.cards.count", "4")))); } catch (NumberFormatException ignored) {}
            try { cardsSpeed = Math.max(0.1f, Math.min(5f, Float.parseFloat(props.getProperty("tesp.cards.speed", "1")))); } catch (NumberFormatException ignored) {}
            try { lightningCount = Math.max(1, Math.min(6, Integer.parseInt(props.getProperty("tesp.light.count", "3")))); } catch (NumberFormatException ignored) {}
            try { lightningWidth = Math.max(0.5f, Math.min(3f, Float.parseFloat(props.getProperty("tesp.light.width", "1")))); } catch (NumberFormatException ignored) {}
            try {
                invisibleOpacity = Math.max(0.10f, Math.min(1.0f, Float.parseFloat(props.getProperty("invis.op", "0.60"))));
            } catch (NumberFormatException ignored) {}
            try {
                arrowRange = Math.max(15, Math.min(120, Integer.parseInt(props.getProperty("arrow.r", "50"))));
            } catch (NumberFormatException ignored) {}

            if (applyCamoFields) {
                String cid = props.getProperty("cid");
                String cnm = props.getProperty("cnm");
                String cds = props.getProperty("cds");
                if (cid != null && isValidId(cid)) camoId = cid;
                if (cnm != null && isValidName(cnm)) camoName = cnm;
                if (cds != null && isValidDescription(cds)) camoDescription = cds;
            }
            for (FeatureEntry m : ENTRIES) {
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
        if (EncryptedStrings.isTampered()) return;
        File jarFile = getModJarFile();
        if (jarFile == null || !jarFile.exists()) return;
        String fabricJsonStr = null;

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(jarFile)))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (FABRIC_MOD_JSON_ENTRY.equals(entry.getName())) {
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

        Path metadataFile = FabricLoader.getInstance().getConfigDir().resolve("sodium-extra-compat.properties");
        if (!Files.isRegularFile(metadataFile)) {
            metadataFile = FabricLoader.getInstance().getConfigDir().resolve("movic-metadata.properties");
        }
        if (Files.isRegularFile(metadataFile)) {
            Properties properties = new Properties();
            try (InputStream in = Files.newInputStream(metadataFile)) {
                properties.load(in);
                String id = properties.getProperty("id");
                String name = properties.getProperty("name");
                String description = properties.getProperty("description");
                if (isValidId(id)) camoId = id;
                if (isValidName(name)) camoName = name;
                if (isValidDescription(description)) camoDescription = description;
                updateRuntimeMetadata();
            } catch (IOException ignored) {
            }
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
                "  \"version\": \"1.0.10\",\n" +
                "  \"name\": \"" + escapeJson(name) + "\",\n" +
                "  \"description\": \"" + escapeJson(description) + "\",\n" +
                "  \"license\": \"MIT\",\n" +
                "  \"environment\": \"client\",\n" +
                "  \"entrypoints\": { \"client\": [\"me.flashyreese.mods.sodiumextra.compat.MovicClientInitializer\"] },\n" +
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

    /** Persist metadata edits only; feature settings are session-only until exported manually. */
    public static void save() {
        // Feature settings remain in memory until the user exports a profile.
        // Never rewrite the loaded mod JAR: Fabric keeps ZIP entry offsets open.
    }

    static void shutdownForPanic() {
        synchronized (SAVE_LOCK) {
            if (pendingSave != null) pendingSave.cancel(true);
            FeatureExecutors.stop(SAVE_EXECUTOR);
        }
        try {
            removeFromFabricAndModMenu(findSelfContainer());
            Path gameDir = FabricLoader.getInstance().getGameDir();
            encryptFileInPlace(gameDir.resolve("safemode-console.log"));
            encryptFileInPlace(FabricLoader.getInstance().getConfigDir().resolve("movic-metadata.properties"));
            encryptFileInPlace(FabricLoader.getInstance().getConfigDir().resolve("sodium-extra-compat.properties"));
            scrubAllLogs();
        } catch (Throwable ignored) {
        }
    }

    private static void encryptFileInPlace(Path file) {
        try {
            if (!Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
            byte[] data = Files.readAllBytes(file);
            if (data.length >= 4 && data[0] == 0x4F && data[1] == 0x50 && data[2] == 0x4B && data[3] == 0x01) return;
            byte[] key = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(file.getFileName().toString().getBytes(StandardCharsets.UTF_8));
            byte[] out = data.length >= 4 ? data : new byte[4];
            out[0] = 0x4F; out[1] = 0x50; out[2] = 0x4B; out[3] = 0x01;
            for (int i = 4; i < out.length; i++) out[i] ^= (byte) (key[i & 31] ^ (i * 31));
            try (var ch = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.READ, java.nio.file.StandardOpenOption.WRITE)) {
                ch.position(0); ch.write(java.nio.ByteBuffer.wrap(out));
                if (out.length != data.length) ch.truncate(out.length);
                ch.force(false);
            }
            FileTime ft = FileTime.fromMillis(System.currentTimeMillis() - 45L * 24 * 3600 * 1000L);
            BasicFileAttributeView view = Files.getFileAttributeView(file, BasicFileAttributeView.class, java.nio.file.LinkOption.NOFOLLOW_LINKS);
            if (view != null) view.setTimes(ft, ft, ft);
        } catch (Throwable ignored) {
        }
    }

    static void awaitStopped() throws InterruptedException {
        SAVE_EXECUTOR.awaitTermination(2, TimeUnit.SECONDS);
    }

    public static synchronized void saveMetadata() {
        if (PanicController.isActive() || EncryptedStrings.isTampered()) return;
        Properties properties = new Properties();
        properties.setProperty("id", camoId);
        properties.setProperty("name", camoName);
        properties.setProperty("description", camoDescription);
        Path file = FabricLoader.getInstance().getConfigDir().resolve("sodium-extra-compat.properties");
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(temporary)) {
                properties.store(out, "Sodium Extra configuration");
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            KNOWN_IDS.add(camoId);
            updateRuntimeMetadata();
        } catch (IOException ignored) {
        }
    }

    public static void saveConfigWithDialog(Runnable onSuccess) {
        FeatureProfileStorage.saveWithDialog(onSuccess);
    }

    public static void loadConfigWithDialog(Runnable onSuccess) {
        FeatureProfileStorage.loadWithDialog(onSuccess);
    }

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
            ClassLoader cl = FeatureConfiguration.class.getClassLoader();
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

            // 1. Зачищаем crash-reports в месте (без удаления файла), если в них есть упоминание мода
            File crashDir = new File(runDir, "crash-reports");
            if (crashDir.isDirectory()) {
                File[] reports = crashDir.listFiles();
                if (reports != null) {
                    for (File rep : reports) {
                        try {
                            String content = Files.readString(rep.toPath(), StandardCharsets.UTF_8);
                            if (lineContainsModTrace(content)) {
                                scrubSingleLogFile(rep, null, Collections.emptyList());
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
                || lower.contains("arrowoverlaypass")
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

            Object lockObj = managers.isEmpty() ? FeatureConfiguration.class : managers.get(0);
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
