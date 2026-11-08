package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Auction item filters, price highlights, and search controls. */
public final class AuctionHelperFeature {
    static final class FilterGroup {
        final String id;
        final String label;
        final String[] keys;
        final String[] labels;
        final boolean[] selected;
        boolean open;

        FilterGroup(String id, String label, String[] keys, String[] labels) {
            this.id = id;
            this.label = label;
            this.keys = keys;
            this.labels = labels;
            this.selected = new boolean[keys.length];
        }

        boolean has(String key) {
            for (int i = 0; i < keys.length; i++) if (keys[i].equals(key)) return selected[i];
            return false;
        }
    }

    static final FilterGroup ARMOR = group("armor", "Броня",
            "WITHOUT_THORNS:Без шипов", "PROTECTION5:Защита V", "UNBREAKING5:Прочность V", "MENDING:Починка");
    static final FilterGroup ELYTRA = group("elytra", "Элитры",
            "UNBREAKING5:Прочность V", "MENDING:Починка");
    static final FilterGroup SWORDS = group("swords", "Мечи",
            "SHARPNESS:Острота", "UNBREAKING:Прочность", "POISON:Яд", "DETECTION:Детектор",
            "OXIDATION:Окисление", "VAMPIRISM:Вампиризм", "WITHOUT_KNOCKBACK:Без отдачи");
    static final FilterGroup PICKAXES = group("pickaxes", "Кирки",
            "MENDING:Починка", "EFFICIENCY:Эффективность", "FORTUNE:Удача", "UNBREAKING:Прочность",
            "SILK_TOUCH:Шёлковое касание", "SMELTING:Плавка", "MAGNET:Магнит", "BULLDOZING:Бульдозер", "WITHOUT_HEAVY:Без тяжести");
    static final FilterGroup AXES = group("axes", "Топоры",
            "EFFICIENCY:Эффективность", "FORTUNE:Удача", "MENDING:Починка", "PINGER:Пингер",
            "MAGNET:Магнит", "LUMBERJACK:Лесоруб", "BULLDOZING:Бульдозер", "UNBREAKING:Прочность");
    static final FilterGroup SHOVELS = group("shovels", "Лопаты",
            "BULLDOZING:Бульдозер", "MAGNET:Магнит", "UNBREAKING:Прочность", "MENDING:Починка",
            "FORTUNE:Удача", "EFFICIENCY:Эффективность");
    static final FilterGroup EXCLUDES = group("excludes", "Исключить категории",
            "ARMOR:Броня", "ELYTRA:Элитры", "TOTEMS:Тотемы", "PLAYER_HEADS:Головы игроков",
            "SWORDS:Мечи", "PICKAXE:Кирки", "AXE:Топоры", "SHOVEL:Лопаты", "HOE:Мотыги",
            "TRIDENT:Трезубцы", "BOWS:Луки", "CROSSBOWS:Арбалеты", "ARROWS:Стрелы",
            "FLINT_AND_STEEL:Огниво", "HORSE_ARMOR:Конская броня", "POTIONS:Зелья",
            "GLASS_BOTTLES:Бутылочки", "DRAGON_BREATH:Дыхание дракона");
    static final FilterGroup[] GROUPS = {ARMOR, ELYTRA, SWORDS, PICKAXES, AXES, SHOVELS, EXCLUDES};

    static boolean countEnabled;
    static boolean countExact = true;
    static int countValue = 1;
    static boolean calculator = true;
    static int durability = 95;
    static boolean balanceInclusion = true;
    static boolean enchantmentsOnly;
    static boolean filtersEnabled;
    static int searchKey = -1;
    static String searchCommand = "ah search";
    private static boolean searchKeyWasDown;
    private static final Pattern MULTIPLICATION = Pattern.compile("(\\d+)\\*(\\d+)");

    private AuctionHelperFeature() {}

    private static FilterGroup group(String id, String label, String... options) {
        String[] keys = new String[options.length];
        String[] labels = new String[options.length];
        for (int i = 0; i < options.length; i++) {
            String[] parts = options[i].split(":", 2);
            keys[i] = parts[0]; labels[i] = parts[1];
        }
        return new FilterGroup(id, label, keys, labels);
    }

    static void registerEntries() {
        FeatureConfiguration.AUCTION_HELPER = new FeatureConfiguration.FeatureEntry(
                FeatureIds.AUCTION_HELPER, FeatureConfiguration.Category.MISC, false, -1, null);
        FeatureConfiguration.ENTRIES.add(FeatureConfiguration.AUCTION_HELPER);
    }

    static void writeConfig(Properties props) {
        props.setProperty("auction.count", Boolean.toString(countEnabled));
        props.setProperty("auction.count.exact", Boolean.toString(countExact));
        props.setProperty("auction.count.value", Integer.toString(countValue));
        props.setProperty("auction.calculator", Boolean.toString(calculator));
        props.setProperty("auction.durability", Integer.toString(durability));
        props.setProperty("auction.balance", Boolean.toString(balanceInclusion));
        props.setProperty("auction.enchanted", Boolean.toString(enchantmentsOnly));
        props.setProperty("auction.filters", Boolean.toString(filtersEnabled));
        props.setProperty("auction.search.key", Integer.toString(searchKey));
        props.setProperty("auction.search.command", searchCommand);
        for (FilterGroup group : GROUPS) for (int i = 0; i < group.keys.length; i++)
            props.setProperty("auction." + group.id + "." + group.keys[i], Boolean.toString(group.selected[i]));
    }

    static void readConfig(Properties props) {
        countEnabled = Boolean.parseBoolean(props.getProperty("auction.count", "false"));
        countExact = Boolean.parseBoolean(props.getProperty("auction.count.exact", "true"));
        countValue = boundedInt(props.getProperty("auction.count.value"), 1, 64, 1);
        calculator = Boolean.parseBoolean(props.getProperty("auction.calculator", "true"));
        durability = boundedInt(props.getProperty("auction.durability"), 0, 100, 95);
        balanceInclusion = Boolean.parseBoolean(props.getProperty("auction.balance", "true"));
        enchantmentsOnly = Boolean.parseBoolean(props.getProperty("auction.enchanted", "false"));
        filtersEnabled = Boolean.parseBoolean(props.getProperty("auction.filters", "false"));
        searchKey = boundedInt(props.getProperty("auction.search.key"), -1, GLFW.GLFW_KEY_LAST, -1);
        searchCommand = props.getProperty("auction.search.command", "ah search");
        if (searchCommand.length() > 50) searchCommand = searchCommand.substring(0, 50);
        for (FilterGroup group : GROUPS) for (int i = 0; i < group.keys.length; i++)
            group.selected[i] = Boolean.parseBoolean(props.getProperty("auction." + group.id + "." + group.keys[i], "false"));
    }

    private static int boundedInt(String raw, int min, int max, int fallback) {
        try { return Math.max(min, Math.min(max, Integer.parseInt(raw))); }
        catch (NumberFormatException ignored) { return fallback; }
    }

    static void tick(MinecraftClient client) {
        if (client.getWindow() == null || searchKey < 0) return;
        boolean down = GLFW.glfwGetKey(client.getWindow().getHandle(), searchKey) == GLFW.GLFW_PRESS;
        if (down && !searchKeyWasDown && client.currentScreen == null && client.player != null
                && FeatureConfiguration.AUCTION_HELPER != null && FeatureConfiguration.AUCTION_HELPER.isEnabled()) {
            ItemStack stack = client.player.getMainHandStack();
            if (!stack.isEmpty()) {
                String name = stack.getName().getString().replace("\"", "\\\"").replace("[★]", "")
                        .replace("fff", "").replace("ggg", "").replace("xxx", "").trim();
                if (!name.isEmpty()) client.player.networkHandler.sendChatCommand(
                        normalizedSearchCommand() + " " + name);
            }
        }
        searchKeyWasDown = down;
    }

    private static String normalizedSearchCommand() {
        String command = searchCommand == null || searchCommand.isBlank() ? "ah search" : searchCommand.strip();
        return command.startsWith("/") ? command.substring(1) : command;
    }

    public static String expandMultiplication(String command) {
        Matcher matcher = MULTIPLICATION.matcher(command);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            try { matcher.appendReplacement(result, Long.toString(Math.multiplyExact(
                    Long.parseLong(matcher.group(1)), Long.parseLong(matcher.group(2))))); }
            catch (ArithmeticException | NumberFormatException ignored) { matcher.appendReplacement(result, matcher.group()); }
        }
        matcher.appendTail(result);
        return result.toString();
    }

    public static boolean calculatorEnabled() { return calculator; }

    public static void renderAuction(DrawContext context, GenericContainerScreen screen, int x, int y) {
        if (FeatureConfiguration.AUCTION_HELPER == null || !FeatureConfiguration.AUCTION_HELPER.isEnabled()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || !isAuctionTitle(screen.getTitle().getString())) return;
        long balance = balanceInclusion ? readBalance(client) : Long.MAX_VALUE;
        Slot cheapest = null, bestUnit = null;
        long cheapestPrice = Long.MAX_VALUE;
        double bestUnitPrice = Double.MAX_VALUE;
        for (Slot slot : screen.getScreenHandler().slots) {
            if (slot.inventory == client.player.getInventory() || !slot.hasStack()) continue;
            try {
                if (!matches(slot.getStack(), client)) continue;
                long price = readPrice(slot.getStack(), client);
                if (price < 0 || price > balance) continue;
                if (price < cheapestPrice) { cheapestPrice = price; cheapest = slot; }
                if (slot.getStack().getCount() > 1) {
                    double unit = (double) price / slot.getStack().getCount();
                    if (unit < bestUnitPrice) { bestUnitPrice = unit; bestUnit = slot; }
                }
            } catch (RuntimeException ignored) {
                // An unusual server item must not break the auction screen.
            }
        }
        if (cheapest != null || bestUnit != null) context.createNewRootLayer();
        if (cheapest != null) context.fill(x + cheapest.x, y + cheapest.y, x + cheapest.x + 16,
                y + cheapest.y + 16, 0x8000FF00);
        if (bestUnit != null) context.fill(x + bestUnit.x, y + bestUnit.y, x + bestUnit.x + 16,
                y + bestUnit.y + 16, 0x8000FFFF);
    }

    private static boolean isAuctionTitle(String title) {
        String lower = Formatting.strip(title).toLowerCase(Locale.ROOT);
        return lower.contains("аукцион") || lower.contains("поиск:") || lower.contains("auction") || lower.contains("search:") || lower.contains("漢:")
                || title.contains("1A0ꀄ") || title.contains("ꈁꀀꈂꌲꈂꀁ§0ꈃꄙ");
    }

    private static long readBalance(MinecraftClient client) {
        var scoreboard = client.world.getScoreboard();
        var objective = scoreboard.getObjectiveForSlot(net.minecraft.scoreboard.ScoreboardDisplaySlot.SIDEBAR);
        if (objective == null) return Long.MAX_VALUE;
        for (var entry : scoreboard.getScoreboardEntries(objective)) {
            String value = net.minecraft.scoreboard.Team.decorateName(
                    scoreboard.getScoreHolderTeam(entry.owner()), entry.name()).getString().toLowerCase(Locale.ROOT);
            if (value.contains("монет") || value.contains("баланс")) {
                String digits = value.replaceAll("[^0-9]", "");
                try { return Long.parseLong(digits); } catch (NumberFormatException ignored) { }
            }
        }
        return Long.MAX_VALUE;
    }

    private static final Pattern PRICE = Pattern.compile(
            "(?:ц[еe]н[аa]|price)\\s*[:：»]?\\s*[$⛃]?\\s*([0-9]+(?:[ ,._\\u00A0\\u202F][0-9]{3})*)");

    private static long readPrice(ItemStack stack, MinecraftClient client) {
        var lore = stack.get(DataComponentTypes.LORE);
        if (lore != null) {
            for (Text line : lore.lines()) {
                long price = parsePrice(line);
                if (price >= 0) return price;
            }
        }
        var type = client.options.advancedItemTooltips ? net.minecraft.item.tooltip.TooltipType.ADVANCED
                : net.minecraft.item.tooltip.TooltipType.BASIC;
        List<Text> lines = stack.getTooltip(Item.TooltipContext.DEFAULT, client.player, type);
        for (int i = 1; i < lines.size(); i++) {
            long price = parsePrice(lines.get(i));
            if (price >= 0) return price;
        }
        return -1;
    }

    private static long parsePrice(Text text) {
        String line = Formatting.strip(text.getString()).toLowerCase(Locale.ROOT);
        Matcher match = PRICE.matcher(line);
        if (!match.find()) return -1;
        try {
            return Long.parseLong(match.group(1).replaceAll("[^0-9]", ""));
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static boolean matches(ItemStack stack, MinecraftClient client) {
        if (stack.isOf(Items.GRAY_DYE) && stack.getName().getString().contains("Товар не актуален")) return false;
        if (stack.isDamageable() && (100L * (stack.getMaxDamage() - stack.getDamage())) / stack.getMaxDamage() < durability) return false;
        ItemEnchantmentsComponent enchants = stack.get(DataComponentTypes.ENCHANTMENTS);
        if (enchantmentsOnly && (enchants == null || enchants.isEmpty())) return false;
        if (countEnabled && (countExact ? stack.getCount() != countValue : stack.getCount() < countValue)) return false;
        if (!filtersEnabled) return true;
        Item item = stack.getItem();
        if (EXCLUDES.has("ARROWS") && item instanceof ArrowItem) return false;
        if (EXCLUDES.has("GLASS_BOTTLES") && stack.isOf(Items.GLASS_BOTTLE)) return false;
        if (EXCLUDES.has("DRAGON_BREATH") && stack.isOf(Items.DRAGON_BREATH)) return false;
        boolean armor = stack.isIn(ItemTags.HEAD_ARMOR) || stack.isIn(ItemTags.CHEST_ARMOR)
                || stack.isIn(ItemTags.LEG_ARMOR) || stack.isIn(ItemTags.FOOT_ARMOR);
        if (armor && (EXCLUDES.has("ARMOR") || !checkArmor(stack, client))) return false;
        if (stack.isOf(Items.ELYTRA) && (EXCLUDES.has("ELYTRA") || !checkElytra(stack, client))) return false;
        if (stack.isOf(Items.TOTEM_OF_UNDYING) && EXCLUDES.has("TOTEMS")) return false;
        if (stack.isOf(Items.PLAYER_HEAD) && EXCLUDES.has("PLAYER_HEADS")) return false;
        if (item instanceof TridentItem && EXCLUDES.has("TRIDENT")) return false;
        if (item instanceof BowItem && EXCLUDES.has("BOWS")) return false;
        if (item instanceof CrossbowItem && EXCLUDES.has("CROSSBOWS")) return false;
        if (item instanceof FlintAndSteelItem && EXCLUDES.has("FLINT_AND_STEEL")) return false;
        Identifier id = Registries.ITEM.getId(item);
        if (EXCLUDES.has("HORSE_ARMOR") && id.getPath().endsWith("_horse_armor")) return false;
        if (stack.isIn(ItemTags.SWORDS) && (EXCLUDES.has("SWORDS") || !checkSword(stack, client))) return false;
        if (stack.isIn(ItemTags.PICKAXES) && (EXCLUDES.has("PICKAXE") || !checkPickaxe(stack, client))) return false;
        if (stack.isIn(ItemTags.AXES) && (EXCLUDES.has("AXE") || !checkAxe(stack, client))) return false;
        if (stack.isIn(ItemTags.SHOVELS) && (EXCLUDES.has("SHOVEL") || !checkShovel(stack, client))) return false;
        if (stack.isIn(ItemTags.HOES) && EXCLUDES.has("HOE")) return false;
        if (EXCLUDES.has("POTIONS") && (stack.isOf(Items.POTION) || stack.isOf(Items.SPLASH_POTION)
                || stack.isOf(Items.LINGERING_POTION))) return false;
        return true;
    }

    private static int enchant(ItemStack stack, MinecraftClient client, String path) {
        var registry = client.world.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT);
        var entry = registry.getEntry(Identifier.of("minecraft", path));
        return entry.map(e -> EnchantmentHelper.getLevel(e, stack)).orElse(0);
    }

    private static int customEnchant(ItemStack stack, String key) {
        NbtComponent component = stack.get(DataComponentTypes.CUSTOM_DATA);
        if (component == null) return 0;
        NbtList list = component.copyNbt().getList("custom-enchantments").orElse(null);
        if (list == null) return 0;
        for (int i = 0; i < list.size(); i++) {
            NbtCompound value = list.getCompound(i).orElse(null);
            if (value != null && key.equals(value.getString("type", ""))) return value.getInt("level", 0);
        }
        return 0;
    }

    private static boolean hasBulldozing(ItemStack stack) {
        return customEnchant(stack, "buldozing") > 0 || customEnchant(stack, "megabuldozing") > 0;
    }

    private static boolean checkArmor(ItemStack s, MinecraftClient c) {
        return (!ARMOR.has("WITHOUT_THORNS") || enchant(s,c,"thorns") == 0)
                && (!ARMOR.has("PROTECTION5") || enchant(s,c,"protection") >= 5)
                && (!ARMOR.has("UNBREAKING5") || enchant(s,c,"unbreaking") >= 5)
                && (!ARMOR.has("MENDING") || enchant(s,c,"mending") > 0);
    }
    private static boolean checkElytra(ItemStack s, MinecraftClient c) {
        return (!ELYTRA.has("UNBREAKING5") || enchant(s,c,"unbreaking") >= 5)
                && (!ELYTRA.has("MENDING") || enchant(s,c,"mending") > 0);
    }
    private static boolean checkSword(ItemStack s, MinecraftClient c) {
        return (!SWORDS.has("WITHOUT_KNOCKBACK") || enchant(s,c,"knockback") == 0)
                && (!SWORDS.has("SHARPNESS") || enchant(s,c,"sharpness") > 0)
                && (!SWORDS.has("UNBREAKING") || enchant(s,c,"unbreaking") > 0)
                && (!SWORDS.has("POISON") || customEnchant(s,"poison") > 0)
                && (!SWORDS.has("DETECTION") || customEnchant(s,"detection") > 0)
                && (!SWORDS.has("OXIDATION") || customEnchant(s,"oxidation") > 0)
                && (!SWORDS.has("VAMPIRISM") || customEnchant(s,"vampirism") > 0);
    }
    private static boolean checkPickaxe(ItemStack s, MinecraftClient c) {
        return (!PICKAXES.has("MENDING") || enchant(s,c,"mending") > 0)
                && (!PICKAXES.has("EFFICIENCY") || enchant(s,c,"efficiency") > 0)
                && (!PICKAXES.has("FORTUNE") || enchant(s,c,"fortune") > 0)
                && (!PICKAXES.has("UNBREAKING") || enchant(s,c,"unbreaking") > 0)
                && (!PICKAXES.has("SILK_TOUCH") || enchant(s,c,"silk_touch") > 0)
                && (!PICKAXES.has("SMELTING") || customEnchant(s,"smelting") > 0)
                && (!PICKAXES.has("MAGNET") || customEnchant(s,"magnet") > 0)
                && (!PICKAXES.has("BULLDOZING") || hasBulldozing(s))
                && (!PICKAXES.has("WITHOUT_HEAVY") || customEnchant(s,"heavy") == 0);
    }
    private static boolean checkAxe(ItemStack s, MinecraftClient c) {
        return (!AXES.has("EFFICIENCY") || enchant(s,c,"efficiency") > 0)
                && (!AXES.has("FORTUNE") || enchant(s,c,"fortune") > 0)
                && (!AXES.has("MENDING") || enchant(s,c,"mending") > 0)
                && (!AXES.has("PINGER") || customEnchant(s,"pinger") > 0)
                && (!AXES.has("MAGNET") || customEnchant(s,"magnet") > 0)
                && (!AXES.has("LUMBERJACK") || customEnchant(s,"lumberjack") > 0)
                && (!AXES.has("BULLDOZING") || hasBulldozing(s))
                && (!AXES.has("UNBREAKING") || enchant(s,c,"unbreaking") > 0);
    }
    private static boolean checkShovel(ItemStack s, MinecraftClient c) {
        return (!SHOVELS.has("BULLDOZING") || hasBulldozing(s))
                && (!SHOVELS.has("MAGNET") || customEnchant(s,"magnet") > 0)
                && (!SHOVELS.has("UNBREAKING") || enchant(s,c,"unbreaking") > 0)
                && (!SHOVELS.has("MENDING") || enchant(s,c,"mending") > 0)
                && (!SHOVELS.has("FORTUNE") || enchant(s,c,"fortune") > 0)
                && (!SHOVELS.has("EFFICIENCY") || enchant(s,c,"efficiency") > 0);
    }
}
