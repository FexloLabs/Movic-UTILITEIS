package me.flashyreese.mods.sodiumextra.compat;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class StrVault {
    private static final ConcurrentHashMap<Integer, String> CACHE = new ConcurrentHashMap<>();
    private static volatile int integritySalt = computeIntegritySalt();

    private StrVault() {}

    private static int computeIntegritySalt() {
        try {
            List<String> args = ManagementFactory.getRuntimeMXBean().getInputArguments();
            for (String arg : args) {
                String lower = arg.toLowerCase();
                if (lower.contains("-agentlib:jdwp") || lower.contains("-xdebug")
                        || lower.contains("-xrunjdwp") || lower.contains("byteman")
                        || lower.contains("recaf") || lower.contains("arthas")) {
                    return 0x7F3A91C5; // Corrupt decryption key when a cracker/debugger is attached
                }
            }
            // Verify package integrity so renaming package breaks decryption
            String pkg = StrVault.class.getPackageName();
            if (!pkg.endsWith("sodiumextra.compat")) {
                return 0x3E91B42A;
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    public static boolean isTampered() {
        return integritySalt != 0;
    }

    public static void wipeCache() {
        CACHE.clear();
    }

    public static String d(int[] enc, int seed) {
        if (integritySalt != 0) return "";
        String cached = CACHE.get(seed);
        if (cached != null) return cached;
        int pkgHash = StrVault.class.getPackageName().hashCode() ^ integritySalt;
        char[] out = new char[enc.length];
        for (int i = 0; i < enc.length; i++) {
            int k = (pkgHash ^ (seed * 0x45D9F3B) ^ (i * 0x119DE1F3)) & 0xFFFF;
            out[i] = (char) (enc[i] ^ k);
        }
        String res = new String(out);
        CACHE.put(seed, res);
        return res;
    }

    public static byte[] cipherBytes(byte[] data) {
        byte[] out = new byte[data.length];
        int state = 0x5A3C9E71 ^ StrVault.class.getPackageName().hashCode();
        for (int i = 0; i < data.length; i++) {
            state = state * 1664525 + 1013904223;
            out[i] = (byte) (data[i] ^ (state >>> 16));
        }
        return out;
    }

    // === Зашифрованные строки (комментарии вырезаются компилятором и НЕ попадают в .jar) ===

    // "MOVICS UTILITEIS" (Заголовок клик-гуи слева сверху)
    private static final int[] _TITLE = {10343,51606,60314,36282,44965,16838,25528,1498,10214,55784,64280,40210,48922,20792,29481,5444};
    public static String TITLE() { return d(_TITLE, 101); }

    // "Misc" (Вкладка Misc)
    private static final int[] _CAT_MISC = {12270,52793,60470,35353};
    public static String CAT_MISC() { return d(_CAT_MISC, 138); }

    // "Auto PVE" (Вкладка Auto PVE)
    private static final int[] _CAT_PVE = {9081,49854,57514,34446,42196,19159,26844,3800};
    public static String CAT_PVE() { return d(_CAT_PVE, 175); }

    // "HUD" (Вкладка HUD)
    private static final int[] _CAT_HUD = {9977,50967,58643};
    public static String CAT_HUD() { return d(_CAT_HUD, 212); }

    // "Camouflage" (Вкладка маскировки мода)
    private static final int[] _CAT_CAMO = {6733,64412,55685,49080,40375,29655,20944,14282,5617,60384};
    public static String CAT_CAMO() { return d(_CAT_CAMO, 249); }

    // "FT Ancient" (Функция подсветки древних обломков)
    private static final int[] _MOD_FT = {6593,63520,55873,48159,40485,28763,21084,13383,5745,59512};
    public static String MOD_FT() { return d(_MOD_FT, 286); }

    // "No Lava" (Функция скрытия лавы и тумана лавы)
    private static final int[] _MOD_LAVA = {7506,64640,57050,47241,39601,29909,22223};
    public static String MOD_LAVA() { return d(_MOD_LAVA, 323); }

    // "ArrayList" (Список активных функций в углу экрана)
    private static final int[] _MOD_ARRAY = {4308,61716,54017,46381,38688,31078,23374,15683,8057};
    public static String MOD_ARRAY() { return d(_MOD_ARRAY, 360); }

    // Описания модулей в карточках ClickGUI
    private static final int[] _DESC_FT = {4146,61913,54197,46472,38891,31215,24448,15756,8114,57764,50004,42331,33622,28013,19226,11631,3863,4360,62277,54574,46766,39094,32473,22759,16096,1161,57992,50419,42675,34983,27221,19527,11854,13409,4714,62490,54789,47155,39484,31789,24026,16325,1516,58353,49654,42907,35322,27573,19906,12250,12582,4912,62731,54141,47471,39698,32115,24380,8540,803,58531,49883,44264,35522,27874,20192,20726,13003,5294,63061,55378,47687,40063,32283,16493,8812,22,58949,51240,43483,35802,28082,20357,22011,13201,5507,63368,55750,48032,40281,31580,16717,9079,1390,59158,51459,43784,36159,28454,29893};
    public static String DESC_FT() { return d(_DESC_FT, 397); }
    private static final int[] _DESC_LAVA = {3199,60845,53174,43394,35730,26006,17401,8693,963,64978,57174,48442,39735,28956,22290,12565,4890,3338,61251,51547,44727,33990,26314,16514,8851,7405,64229,55544,47810,38063,30291,20550,12851,10264,3606,59490,51829,42047,33369,24657,16813,9147,7560,65412,55790,48030,38285,30648,21979,13271,11613,3900,59648,52068,42265,34585,24958,17211,15705,8018,64703,55992,46218,38633,29835,21151,19701,11955,2213,59946,50218,42544,33811,25118,23652,15981,6257,64060,54353,45496};
    public static String DESC_LAVA() { return d(_DESC_LAVA, 434); }
    private static final int[] _DESC_ARRAY = {3070,59985,51256,44552,35948,25199,16484,9845,1101,64041,56510,48848,40123,29327,20715,14051,5354,3811,59588,52947,44327,33601,24901,18176,9493,7014,63749,57092,47444,37667,29145,22448,13754,11253,2462,61408,51692,41918,33229,26533,17960,9273,6670,64529,56933,48229,37503,28733,22069,13344,11960,3241,61090,52461,41624,32917,26358,17602,15020,6356,64308,56640,45834,37231,29452,20851,19201,10555,3922,60846,50137,42405,34695,26014,23454,14820,8070,64967,54179,45605,36946,30287,20502,19048,10339,3703,60419,49739,41042,33467,25778,23242,14588,7837,64740,54004,46318};
    public static String DESC_ARRAY() { return d(_DESC_ARRAY, 471); }
    private static final int[] _DESC_CAMO = {1893,59071,50338,41711,32896,28292,18667,10978,2270,63178,54342,45624,36896,32278,23558,15976,7273,531,57387,50768,41405,35766,28070,19356,10630,6128,62951,54245,45525,40907,31011,23336,14631,10014,1295,59232,49511,44891,36136,27454,19137,10410,4743,61646,55004,46252,39585,30861,24202,15572,8802,127,58945,50200,43601,34879,28222,19468,12889,4184,63453,54783,48077,39389,32730,24042,18401,9634,975,57661,53061,44379,35601,26887,22277,12648,4975,61743,57158,47780,40123,31394,22680,18163,9461,749,57488,51916,44233,36386,26669,22051,13341,4620,61563,56860,48154,40522,31792,25504,17825,9112,1419,61315,52724,43922,35282,30687,21965,13131,4397,65296,56601,48916};
    public static String DESC_CAMO() { return d(_DESC_CAMO, 508); }

    // Элементы интерфейса (поиск, кнопки, подсказки, ошибки)
    // "Search modules or type..."
    private static final int[] _SEARCH_PH = {1701,59232,50545,41821,33113,28449,19812,11061,2305,63247,54696,46050,37374,32708,24017,15278,6568,1953,58771,50129,40996,36407};
    public static String SEARCH_PH() { return d(_SEARCH_PH, 545); }
    // "CommandLine"
    private static final int[] _CMD_LINE = {64117,7068,14729,24502,31161,38862,46529,54234,61930,4080,11521};
    public static String CMD_LINE() { return d(_CMD_LINE, 582); }
    // "Enabled:"
    private static final int[] _ENABLED_LBL = {64982,7181,15897,22611,31311,37966,46667,53343};
    public static String ENABLED_LBL() { return d(_ENABLED_LBL, 619); }
    // "Debris Radius:"
    private static final int[] _RADIUS_LBL = {63869,6302,14991,23740,32466,37027,46799,54476,63216,2279,10851,19476,28280,32826};
    public static String RADIUS_LBL() { return d(_RADIUS_LBL, 656); }
    // "Middle-Click (СКМ): Bind"
    private static final int[] _BIND_BTN = {62663,5401,14205,20801,29526,40283,48976,55613,64270,369,10133,16787,25475,36281,43952,52687,60370,62914,6132,13811,20999,31791,40484,48166};
    public static String BIND_BTN() { return d(_BIND_BTN, 693); }
    // "{press a key}"
    private static final int[] _PRESS_KEY = {62504,5584,14279,20975,29676,40351,49089,55703,64491,1459,10056,16731,25418};
    public static String PRESS_KEY() { return d(_PRESS_KEY, 730); }
    // "Hold"
    private static final int[] _HOLD_LBL = {60384,2612,10274,19989};
    public static String HOLD_LBL() { return d(_HOLD_LBL, 767); }
    // "Toggle"
    private static final int[] _TOGGLE_LBL = {61301,3773,11424,19103,26753,34555};
    public static String TOGGLE_LBL() { return d(_TOGGLE_LBL, 804); }
    // "ArrayList (Drag here)"
    private static final int[] _DRAG_HINT = {58111,831,8490,18182,25867,35661,43365,53096,60754,4885,12776,21456,29167,40873,48577,56257,63934,59348,1424,9205,16503,27256};
    public static String DRAG_HINT() { return d(_DRAG_HINT, 841); }
    // "(No active modules)"
    private static final int[] _NO_ACTIVE = {57898,1009,8595,17358,26059,35762,43463,53162,60829,4993,12546,22275,29043,39716,47422,57143,64829,58194,281,9991};
    public static String NO_ACTIVE() { return d(_NO_ACTIVE, 878); }
    // "Panic"
    private static final int[] _PANIC_LBL = {58844,1054,9732,16444,25123};
    public static String PANIC_LBL() { return d(_PANIC_LBL, 915); }
    // "Enable"
    private static final int[] _ENABLE_BTN = {55616,14488,6786,31934,24229,45279};
    public static String ENABLE_BTN() { return d(_ENABLE_BTN, 952); }
    // "Save"
    private static final int[] _SAVE_BTN = {56529,15632,7954,31038};
    public static String SAVE_BTN() { return d(_SAVE_BTN, 989); }
    // "write text..."
    private static final int[] _WRITE_TEXT = {53324,12698,5012,30134,22450,47492,39901,64987,57339,8676,843,25924,18257};
    public static String WRITE_TEXT() { return d(_WRITE_TEXT, 1026); }
    // "Error: the text is invalid!"
    private static final int[] _ERR_INVALID = {55253,13841,5124,29222,20526,48661,39938,64065,55392,9854,1230,25237,16529,44735,36014,60045,51401,54976,13478,4848,28930,24329,48403,39721,63793,51023,9503};
    public static String ERR_INVALID() { return d(_ERR_INVALID, 1063); }
    // "Error: the text is invalid! (only a-z, 0-9, -, _)"
    private static final int[] _ERR_INVALID_ID = {52140,10856,2173,28255,19543,41580,32891,58936,50201,14855,6327,32492,23784,45766,37079,63220,54448,51897,10463,3721,28027,17264,41322,34640,58696,56118,14694,8040,32085,21307,45536,38881,62889,60379,51586,12202,3561,25558,16843,42945,34344,58414,55831,14357,7681,31870,21020,45149};
    public static String ERR_INVALID_ID() { return d(_ERR_INVALID_ID, 1100); }
    // "Saved to fabric.mod.json!"
    private static final int[] _SAVED_OK = {53045,12020,3318,27354,18638,42745,33952,58028,49374,16011,7289,31349,22640,46680,37967,62069,53307,52778,11284,2625,27120,18426,42475,33757,57743};
    public static String SAVED_OK() { return d(_SAVED_OK, 1137); }

    // "Combat" (Вкладка Combat)
    private static final int[] _CAT_COMBAT = {49852,9059,372,26436,17746,43828};
    public static String CAT_COMBAT() { return d(_CAT_COMBAT, 1174); }
    // "Trigger" (Функция Trigger)
    private static final int[] _MOD_TRIGGER = {50720,10229,1531,25546,16863,44974,36276};
    public static String MOD_TRIGGER() { return d(_MOD_TRIGGER, 1211); }
    // Описание Trigger
    private static final int[] _DESC_TRIGGER = {50572,9291,1631,24699,17004,44051,36363,59393,51766,13351,5855,28880,21200,48314,40678,63620,55945,50319,9912,175,25410,19714,44891,35193,60279,54545,14086,4376,29561,23843,49113,39296,64462,58860,51172,8583,914,28090,20414,43425,34887,59910,54372,13941,4221,29202,23623,48675,38960,64047,58569,50896,8369,737,27901,20113,43153,35493,62703,55020,12654,4990,32118,24432,47405,39709,34052,59193,49443,9181,3475,28552,18932,44008,38295,63452,53640,13236,7603,31833,24158,47174,39550,33893,58885,49218,8717,3105,28213,18647,43728,38111,63159};
    public static String DESC_TRIGGER() { return d(_DESC_TRIGGER, 1248); }
    // "Mode:"
    private static final int[] _MODE_LBL = {47367,22742,31432,7414,16060};
    public static String MODE_LBL() { return d(_MODE_LBL, 1285); }
    // "Smart"
    private static final int[] _MODE_SMART = {48272,23901,32580,6504,15227};
    public static String MODE_SMART() { return d(_MODE_SMART, 1322); }
    // "WTap"
    private static final int[] _MODE_WTAP = {45071,20991,29663,5617};
    public static String MODE_WTAP() { return d(_MODE_WTAP, 1359); }
    // "Only Crit"
    private static final int[] _MODE_CRIT = {47006,22092,29787,4721,12349,56877,64529,39453,47165};
    public static String MODE_CRIT() { return d(_MODE_CRIT, 1396); }
    // "Distance:"
    private static final int[] _DIST_LBL = {43882,19124,26811,3715,11395,49919,57599,34542,42124};
    public static String DIST_LBL() { return d(_DIST_LBL, 1433); }
    // "Config Manager"
    private static final int[] _CFG_TITLE = {44772,20283,27951,2840,10498,51071,58677,33615,41310,24386,32184,7089,14758,55170};
    public static String CFG_TITLE() { return d(_CFG_TITLE, 1470); }
    // "Export or import your current module settings and keybinds to any file on disk."
    private static final int[] _CFG_DESC = {41593,17335,25002,1930,9602,52215,59822,36854,44502,21399,28971,5920,13608,56068,63748,40821,48428,41830,16709,26432,1202,10995,51389,61084,35974,45813,20727,30451,5340,15003,55339,65086,39992,33306,40982,18016,25648,2640,10315,52813,61360,36286,45964,20874,30603,5547,15351,55759,65480,40351,33569,41264,18201,25873,2839,10599,53104,60756,37650,45385,22183,29947,6791,14495,56965,64687,58108,32972,42716,17446,27246,2102,11786,52311,62054,36964,46699,21568,31256};
    public static String CFG_DESC() { return d(_CFG_DESC, 1507); }
    // "Save Config..."
    private static final int[] _SAVE_CFG_BTN = {41446,16423,25125,1033,9817,51273,60008,35966,44619,20567,29356,5354,14079,55500};
    public static String SAVE_CFG_BTN() { return d(_SAVE_CFG_BTN, 1544); }
    // "Load Config..."
    private static final int[] _LOAD_CFG_BTN = {42366,17582,26293,143,8926,52430,61167,35065,43724,21712,30251,4205,12920,56395};
    public static String LOAD_CFG_BTN() { return d(_LOAD_CFG_BTN, 1581); }
    // "Config saved successfully!"
    private static final int[] _CFG_SAVED = {39112,30999,23299,15668,7982,61779,54041,46429,38770,26998,19344,11678,4047,57775,50100,42453,34776,39373,31726,24049,15889,4113,61957,54322,46650,34833};
    public static String CFG_SAVED() { return d(_CFG_SAVED, 1618); }
    // "Config loaded successfully!"
    private static final int[] _CFG_LOADED = {40003,32156,24456,14783,7077,62936,55186,45513,37879,28138,20250,10516,2816,58743,51001,41288,33619,40256,32627,22906,14991,5257,63127,53433,45732,36034,28303};
    public static String CFG_LOADED() { return d(_CFG_LOADED, 1655); }
}
