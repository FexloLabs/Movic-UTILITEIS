package me.flashyreese.mods.sodiumextra.compat;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class EncryptedStrings {
    private static final ConcurrentHashMap<Integer, String> CACHE = new ConcurrentHashMap<>();
    private static volatile int integritySalt = computeIntegritySalt();

    private EncryptedStrings() {}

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
            String pkg = EncryptedStrings.class.getPackageName();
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

    public static String d(int[] enc, int seed) {
        if (integritySalt != 0) return "";
        String cached = CACHE.get(seed);
        if (cached != null) return cached;
        int pkgHash = EncryptedStrings.class.getPackageName().hashCode() ^ integritySalt;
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
        int state = 0x5A3C9E71 ^ EncryptedStrings.class.getPackageName().hashCode();
        for (int i = 0; i < data.length; i++) {
            state = state * 1664525 + 1013904223;
            out[i] = (byte) (data[i] ^ (state >>> 16));
        }
        return out;
    }

    // === Зашифрованные строки (комментарии вырезаются компилятором и НЕ попадают в .jar) ===

    // "MOVIC" (Заголовок)
    private static final int[] _TITLE = {10343,51606,60314,36282,44965};
    public static String TITLE() { return d(_TITLE, 101); }

    // "MovicDLC" (Элитный заголовок слева сверху)
    private static final int[] _TITLE_DLC = {26123,34778,42454,50166,57833,4029,11704,19360};
    public static String TITLE_DLC() { return d(_TITLE_DLC, 2001); }

    // "Visuals" (Вкладка Visuals)
    private static final int[] _CAT_VISUALS = {25993,33861,42570,49267,57970,3084,11806};
    public static String CAT_VISUALS() { return d(_CAT_VISUALS, 2038); }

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
    private static final int[] _DESC_CAMO = {1893,59071,50338,41711,32896,28292,18667,10978,2270,63178,54342,45624,36896,32278,23558,15976,7273,531,57387,50768,41405,35766,28070,19356,10630,6128,62951,54245,45525,40907,31011,23336,14631,10014,1295,59232,49511,44891,36136,27454,19137,10410,4743,61646,55004,46252,39585,30861,24202,15572,8802,127,58945,50200,43601,34879,28222,19468,12889};
    public static String DESC_CAMO() { return d(_DESC_CAMO, 508); }

    // Элементы интерфейса (поиск, кнопки, подсказки, ошибки)
    // "Search modules or type..."
    private static final int[] _SEARCH_PH = {1701,59232,50545,41821,33113,28449,19812,11061,2305,63247,54696,46050,37374,32708,24017,15278,6568,1953,58771,50129,40996,36407};
    public static String SEARCH_PH() { return d(_SEARCH_PH, 545); }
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

    private static final int[] _TFD_CLS = {63749,6379,15083,23709,32458,37026,45746,54440,63134,2255,10849,19567,28263,32849,41486,50211,58931,63527,6661,15365,24562,29099,37852,46550,55244,59816,2946,11682,20370,24968,33620,42350,51051,55637,64323,7476,16181};
    public static String TFD_CLS() { return d(_TFD_CLS, 1701); }
    private static final int[] _TFD_SAVE = {64663,7545,16235,22851,31561,38200,46862,53557,62234,3358,12280,18900,27630,34264,42956,49562,58298,64929,8089,14725,23160};
    public static String TFD_SAVE() { return d(_TFD_SAVE, 1738); }
    private static final int[] _TFD_OPEN = {61452,4578,13296,21976,30674,39331,48021,56754,65424,406,9064,17743,26485,35139,43863,52481,61217,61754,4866,13598,22243};
    public static String TFD_OPEN() { return d(_TFD_OPEN, 1775); }
    private static final int[] _PTR_BUF = {63390,5744,13424,20998,28753,40505,48169,55859,63493,1620,9439,17135,24828,36552,44239,51881,59571,63120,5266,12958,20843,32635,40289};
    public static String PTR_BUF() { return d(_PTR_BUF, 1812); }
    private static final int[] _DEF_CFG = {60221,2770,10444,20222,27895,33436,41169,50824,58553,6827,14422,24150,31821,37431,45159,54805,62489};
    public static String DEF_CFG() { return d(_DEF_CFG, 1849); }
    private static final int[] _CFG_FLT = {61060,3931,11599,19320,26978,34591,42325,49994,57717,8034,15834,23504,31172,38841};
    public static String CFG_FLT() { return d(_CFG_FLT, 1886); }
    private static final int[] _PS_SAVE = {57863,1004,8661,18411,26083,35724,43394,53148,60825,5101,12568,22370,30029,39807,47462,57108,64792,58170,292,10038,17615,27351,35031,44775,52467,62170,4265,13998,21681,31400,38994,48724,56401,49697,57422,1536,9224,18999,26720,36380,45002,52692,62445,4585,14321,21893,31633,39324,49142,56805,50047,57697,1862,9515,19237,26920,36624,44323,54143,61705,5841,13515,23267,30897,40625,48302,41609,49334,59061,1102,10828,18517,28285,35929,45571,53248,63005,5227,14853,23512,31199,40907,48623,41976,49614,59300,1431,11175,18864,28488,36165,45902,53542,63325,5385,15107,22801,32572,40289,33409,41174,50878,58560,2812,10387,20186,27789,37551,45234,54862,62549,6773,14380,24140,31763,25094,32820,42550,50227,58759,3043,10734,20476,28153,37767,45452,55221,62975,7066,14656,24392,32104,25443,33101,42813,50456,60210,2354,12004,19652,29396,37102,46802,54408,64141,6291,16037,23730,16923,24599,34392,42023,51794,59406,3614,11273,21037,28713,37275,46998,54783,64480,6644,16259,23961,17316,25070,34801,42254,51993,59745,3947,11647,21328,29020,38767,46382,56118,63684,7836,15612,8889,16560,26250,33938,43680,51433,61175,3078,12889,20591,30335,37984,47662,55318,65065,7280,15755,9092,16791,26542,34238,43934,51655,61398,3553,13297,20762,30472,38233,47908,55635,65289,7455,795,8455,18229,25802,35543,43136,52911,60648,4745,12437,22165,29882,39607,47112,56915,64620,57952,127,9741,17424,27244,34862,44606,53196,60817,5050,12773,22521,30146,39889,47526,57341,64909,58177,347,10096,17750,27508,35081,44823,52521,62262,4468,13958,21658,31400,39157,48786,56526,49886,57483,1692,9221,18948,26691,36444,44132,53768,61464,5658,13415,23066,31701,39367,49102,56828,50144,57799,2006,9627,19430,27037,36687,44381,54105,61761,6011,13576,23317,31038};
    public static String PS_SAVE() { return d(_PS_SAVE, 1923); }
    private static final int[] _PS_OPEN = {57742,101,8796,17506,26218,34821,43531,52245,60944,4196,12945,21739,30404,39158,47855,56477,65169,57523,685,9407,18246,26974,35678,44398,53114,61779,4896,13607,22328,31009,39899,48605,57304,49576,58311,1417,10113,18878,27625,36245,44099,52829,61540,4704,13432,22028,30744,39445,48255,56940,49398,58088,1231,9890,18604,27297,35993,44714,53494,62080,5464,14146,22890,31544,40248,48935,41216,49983,58684,1991,10693,19420,28148,36816,45450,54153,62868,6114,14732,22609,31318,40002,48742,41073,49735,58413,1566,10286,19001,27841,36556,45255,53935,62676,5760,14474,23192,31925,40680,33032,41823,50487,59209,2421,11034,19795,28420,37158,45883,54727,63452,6652,15269,24005,32666,24975,33725,42431,51130,58894,2154,10855,19573,28272,36878,45573,54332,63094,6163,15049,23745,32481,24810,33476,42152,50816,59560,2736,11629,20301,29021,37735,46427,55041,63748,6938,15660,24379,16786,25502,34257,42926,51675,60295,3479,12160,20900,29600,37394,46111,54902,63593,6781,15370,24080,16429,25191,33912,42631,51344,60136,3298,12022,20697,29397,38118,46759,55487,64333,7445,16245,8496,17209,25859,34587,43305,52064,60798,3983,12752,21478,30198,38889,47527,56223,64928,8185,15874,8205,16926,25639,34359,43031,51790,60511,3688,12408,21139,29900,38608,47275,55992,64655,7892,164,8872,17586,26457,35199,43869,52576,61310,4352,13087,21853,30575,39283,48001,56796,65531,57767,951,9634,18357,27116,35821,44458,52341,61005,4193,12913,21619,30286,38963,47676,56366,65063,57557,713,9390,18111,26866,35535,44212,52902,61620,4784,13672,22354,31073,39804,48407};
    public static String PS_OPEN() { return d(_PS_OPEN, 1960); }

    // "TargetESP"
    private static final int[] _MOD_TARGET_ESP = {24730,33116,41818,50544,59239,2309,11065,19768,28422};
    public static String MOD_TARGET_ESP() { return d(_MOD_TARGET_ESP, 3001); }

    // "Подсветка последней атакованной цели с плавным угасанием за 5 секунд."
    private static final int[] _DESC_TARGET_ESP = {51116,9854,1121,25131,16461,44601,35907,59948,51227,12824,5362,29436,20630,48863,40140,64186,55486,50853,9372,1690,24959,20254,44385,35676,59717,55098,13613,4911,28954,24330,48624,40958,63893,59349,50638,9138,1471,28653,18817,43913,35440,59496,54879,13407,4668,28728,23097,48237,39440,63488,59012,50410,8914,196,28356,19642,44731,34975,63117,53394,14194,5492,32552,23883,47945,39235,34600,58654,50961};
    public static String DESC_TARGET_ESP() { return d(_DESC_TARGET_ESP, 3002); }

    // "Warden ESP"
    private static final int[] _MOD_WARDEN_ESP = {30777,39420,48122,56787,65479,4543,13308,21902,30629,35253};
    public static String MOD_WARDEN_ESP() { return d(_MOD_WARDEN_ESP, 3033); }

    // "Отображает таймер респавна сундуков Вардена"
    private static final int[] _DESC_WARDEN_ESP = {57165,16098,7307,31419,22751,46812,38103,62150,53502,11930,2061,27232,18439,42557,33829,57947,49187,55888,15365,6767,31214,22403,46465,37812,61862,53208,10717,2995,27012,18409,42269,33661,57609,65342,56615,16202,6509,30588,21761,45922,37534,61573,52925};
    public static String DESC_WARDEN_ESP() { return d(_DESC_WARDEN_ESP, 3034); }

    // "Души"
    private static final int[] _MODE_SOULS = {10080,50884,58586,33429};
    public static String MODE_SOULS() { return d(_MODE_SOULS, 3003); }

    // "Души 2"
    private static final int[] _MODE_SOULS_2 = {48628,23632,32334,6145,15884,53357};
    public static String MODE_SOULS_2() { return d(_MODE_SOULS_2, 3031); }

    // "Мечи"
    private static final int[] _MODE_SWORDS = {7353,64867,57092,47428};
    public static String MODE_SWORDS() { return d(_MODE_SWORDS, 3032); }

    // "Искры"
    private static final int[] _MODE_SPARKS = {34337,26507,17893,9120,446};
    public static String MODE_SPARKS() { return d(_MODE_SPARKS, 3004); }

    // "Квадрат"
    private static final int[] _MODE_SQUARE = {59896,2083,10804,19471,28270,32877,41490};
    public static String MODE_SQUARE() { return d(_MODE_SQUARE, 3005); }

    // "Квадрат 2"
    private static final int[] _MODE_SQUARE_2 = {23077,48126,39401,65490,56755,13232,4559,29626,20885};
    public static String MODE_SQUARE_2() { return d(_MODE_SQUARE_2, 3030); }

    // "Цилиндр"
    private static final int[] _MODE_CYLINDER = {27184,35805,43467,53239,60903,925,8676};
    public static String MODE_CYLINDER() { return d(_MODE_CYLINDER, 3009); }

    // "Размер"
    private static final int[] _SIZE_LBL = {18567,43364,35702,60738,53086,8536};
    public static String SIZE_LBL() { return d(_SIZE_LBL, 3006); }

    // "Количество"
    private static final int[] _COUNT_LBL = {43122,18853,27573,3465,12259,49634,58267,34191,42946,23005};
    public static String COUNT_LBL() { return d(_COUNT_LBL, 3007); }

    // "Скорость"
    private static final int[] _SPEED_LBL = {2828,60132,51445,44724,36063,25299,16605,9924};
    public static String SPEED_LBL() { return d(_SPEED_LBL, 3008); }

    // "Скорость подъёма"
    private static final int[] _UP_SPEED_LBL = {61227,3779,11474,19091,26872,34548,42234,49891,58546,7870,15434,23119,30756,38412,46204,53767};
    public static String UP_SPEED_LBL() { return d(_UP_SPEED_LBL, 3013); }

    // "Цвет"
    private static final int[] _COLOR_LBL = {52733,11290,3592,26688};
    public static String COLOR_LBL() { return d(_COLOR_LBL, 3010); }

    // "Радуга"
    private static final int[] _RAINBOW_LBL = {11452,52575,61262,35078,43875,17683};
    public static String RAINBOW_LBL() { return d(_RAINBOW_LBL, 3011); }

    // "Оттенок"
    private static final int[] _HUE_LBL = {35935,28144,20453,10669,2992,58816,51145};
    public static String HUE_LBL() { return d(_HUE_LBL, 3012); }

    // "AimAssist"
    private static final int[] _MOD_AIM_ASSIST = {38440,30707,21986,13297,4566,65445,56754,48063,39301};
    public static String MOD_AIM_ASSIST() { return d(_MOD_AIM_ASSIST, 3020); }

    // "Плавная легитная доводка прицела до цели с настройкой скорости, FOV и дистанции."
    private static final int[] _DESC_AIM_ASSIST = {62797,5274,13956,20665,29347,40157,48815,56535,64241,1260,9759,16411,25204,35896,44584,51232,60994,62533,5754,12393,21392,32137,40842,47543,57274,58838,1980,8651,17280,28128,36627,43279,53010,54581,63274,5451,13112,23928,32635,39279,48266,56056,57516,1726,8358,17060,27834,36495,43260,51944,54302,62981,4151,13885,23633,32349,38980,47625,50274,58898,484,9101,18852,27583,36308,44974,45474,54251,61926,5901,15636,24335,31051,39771,42332,51038,57648,893,11616,18561};
    public static String DESC_AIM_ASSIST() { return d(_DESC_AIM_ASSIST, 3021); }

    // "Доводка"
    private static final int[] _AIM_MODE_ASSIST = {21507,46554,38851,61936,54255,15762,8085};
    public static String AIM_MODE_ASSIST() { return d(_AIM_MODE_ASSIST, 3022); }

    // "Магнит"
    private static final int[] _AIM_MODE_MAGNET = {47044,22043,29709,4668,12332,56869};
    public static String AIM_MODE_MAGNET() { return d(_AIM_MODE_MAGNET, 3023); }

    // "Захват"
    private static final int[] _AIM_MODE_CAPTURE = {5770,63326,54590,45942,37217,32608};
    public static String AIM_MODE_CAPTURE() { return d(_AIM_MODE_CAPTURE, 3024); }

    // "FOV"
    private static final int[] _AIM_FOV_LBL = {29184,37882,45558};
    public static String AIM_FOV_LBL() { return d(_AIM_FOV_LBL, 3025); }

    // "Высота"
    private static final int[] _AIM_HEIGHT_LBL = {55577,14515,6828,31980,24197,45188};
    public static String AIM_HEIGHT_LBL() { return d(_AIM_HEIGHT_LBL, 3026); }

    // "Дрожание"
    private static final int[] _AIM_SHAKE_LBL = {14552,55679,64276,40227,48944,20814,29510,5468};
    public static String AIM_SHAKE_LBL() { return d(_AIM_SHAKE_LBL, 3027); }

    // "Скорость"
    private static final int[] _AIM_SPEED_LBL = {39824,31352,22633,15912,7235,62031,53313,46680};
    public static String AIM_SPEED_LBL() { return d(_AIM_SPEED_LBL, 3028); }

    // "Дистанция"
    private static final int[] _AIM_DIST_LBL = {64366,6833,14557,24289,31878,37624,45198,55015,62637};
    public static String AIM_DIST_LBL() { return d(_AIM_DIST_LBL, 3029); }

    // "InvisibleSee"
    private static final int[] _MOD_INVISIBLE_SEE = {25407,33515,41190,50886,58569,2720,10406,20159,27787,37550,45165,54882};
    public static String MOD_INVISIBLE_SEE() { return d(_MOD_INVISIBLE_SEE, 4001); }

    // "Позволяет видеть невидимых игроков и сущностей с настраиваемой прозрачностью."
    private static final int[] _DESC_INVISIBLE_SEE = {50724,10230,1514,25552,16841,44991,36294,60331,51681,13200,5495,29554,20843,48985,40243,64330,56619,50981,9496,768,24831,20192,44257,35538,59576,54981,12469,4770,28828,24316,48255,39532,63589,58970,49245,8762,1079,28261,19562,43639,35838,59886,55204,13736,5066,29109,23473,48615,40843,63877,59261,50451,8997,308,28489,19766,43809,35088,63232,54534,13041,4325,31425,23753,47803,39094,34474,58594,49799,8195,3700,27744,18978,43058,38473,62532,54833};
    public static String DESC_INVISIBLE_SEE() { return d(_DESC_INVISIBLE_SEE, 4002); }

    // "Невидимость:"
    private static final int[] _INVIS_OPACITY_LBL = {10721,51258,59944,35869,44548,16507,25202,1127,9765,55349,64206,39095};
    public static String INVIS_OPACITY_LBL() { return d(_INVIS_OPACITY_LBL, 4003); }

    // "Arrow"
    private static final int[] _MOD_ARROW = {28095,35967,44650,51272,59973};
    public static String MOD_ARROW() { return d(_MOD_ARROW, 5001); }

    // "Отображает стрелки с дистанцией в метрах к ближайшим игрокам."
    private static final int[] _DESC_ARROW = {51389,10514,2939,27979,20271,41260,33575,58678,50958,14698,8189,32147,24453,45492,37852,62885,55209,51640,12181,3563,27263,16504,41593,33847,58921,55336,14896,7236,32271,20497,45792,37102,63217,60624,51929,11439,3789,24828,17025,42211,33147,59250,56669,15171,7516,32556,20799,45838,38154,63336,59885,52214,10719,4052,25042,17366,42421,34690,63901,56222,14457};
    public static String DESC_ARROW() { return d(_DESC_ARROW, 5002); }

    // "Радиус:"
    private static final int[] _ARROW_RADIUS_LBL = {10308,51623,60342,36229,45035,16794,26604};
    public static String ARROW_RADIUS_LBL() { return d(_ARROW_RADIUS_LBL, 5003); }
}
