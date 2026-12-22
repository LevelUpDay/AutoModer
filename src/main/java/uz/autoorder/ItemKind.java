package uz.autoorder;

import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.stat.Stats;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Slotga qo'yiladigan narsalar bo'limlari. Har birida eng ko'p ishlatiladiganlari boshida turadi. */
public enum ItemKind {
    WEAPONS("Qurollar", Items.DIAMOND_SWORD, false,
            "netherite_sword diamond_sword mace netherite_axe diamond_axe netherite_spear diamond_spear bow crossbow trident "
                    + "iron_sword iron_axe iron_spear stone_sword stone_axe golden_sword wooden_sword"),
    TOOLS("Asboblar", Items.DIAMOND_PICKAXE, false,
            "netherite_pickaxe diamond_pickaxe iron_pickaxe netherite_axe diamond_axe iron_axe netherite_shovel diamond_shovel "
                    + "iron_shovel shears flint_and_steel fishing_rod stone_pickaxe golden_pickaxe wooden_pickaxe stone_axe wooden_axe"),
    BLOCKS("Bloklar", Items.GRASS_BLOCK, true,
            "white_wool oak_planks cobblestone stone dirt end_stone obsidian terracotta white_terracotta red_wool blue_wool "
                    + "green_wool yellow_wool cobbled_deepslate deepslate netherrack sandstone sand gravel glass oak_log spruce_planks "
                    + "birch_planks stone_bricks white_concrete black_concrete scaffolding slime_block ladder torch "
                    + "crafting_table furnace chest ender_chest shulker_box"),
    PVP("PvP narsalar", Items.TOTEM_OF_UNDYING, true,
            "totem_of_undying ender_pearl end_crystal obsidian golden_apple enchanted_golden_apple wind_charge shield "
                    + "respawn_anchor glowstone cobweb experience_bottle firework_rocket water_bucket lava_bucket tnt tnt_minecart "
                    + "rail snowball egg chorus_fruit fire_charge elytra"),
    FOOD("Ovqat", Items.GOLDEN_APPLE, true,
            "golden_apple enchanted_golden_apple golden_carrot cooked_beef cooked_porkchop bread cooked_chicken baked_potato "
                    + "cooked_mutton cooked_salmon chorus_fruit apple"),
    POTIONS("Potion", Items.POTION, false, "splash_potion potion lingering_potion experience_bottle milk_bucket"),
    ARROWS("O'q va otiladigan", Items.ARROW, true,
            "arrow spectral_arrow tipped_arrow ender_pearl wind_charge firework_rocket snowball egg trident fire_charge"),
    ARMOR("Zirh", Items.DIAMOND_CHESTPLATE, false,
            "netherite_helmet netherite_chestplate netherite_leggings netherite_boots diamond_helmet diamond_chestplate "
                    + "diamond_leggings diamond_boots elytra iron_helmet iron_chestplate iron_leggings iron_boots turtle_helmet"),
    BUCKETS("Paqirlar", Items.WATER_BUCKET, false,
            "water_bucket lava_bucket powder_snow_bucket milk_bucket bucket"),
    REDSTONE("Redstone, rels", Items.REDSTONE, true,
            "tnt tnt_minecart rail activator_rail powered_rail redstone lever stone_button oak_button redstone_torch repeater "
                    + "comparator piston sticky_piston observer hopper dispenser dropper minecart"),
    VALUABLES("Qimmatbaho", Items.DIAMOND, false,
            "netherite_ingot diamond emerald gold_ingot iron_ingot enchanted_book netherite_scrap ancient_debris lapis_lazuli "
                    + "gold_block diamond_block emerald_block iron_block shulker_box"),
    ALL("Hammasi", Items.CHEST, true, "");

    public final String title;
    public final Item icon;
    /** Tartibga o'yinchining o'z statistikasi (nechta ishlatgani) ham ta'sir qiladi. */
    private final boolean stats;
    private final Map<String, Integer> popular = new HashMap<>();

    private List<Item> sorted = null;
    private Map<Item, Integer> rank = null;
    private long sortedAt = 0;

    ItemKind(String title, Item icon, boolean stats, String popular) {
        this.title = title;
        this.icon = icon;
        this.stats = stats;
        for (String s : popular.split(" ")) if (!s.isEmpty()) this.popular.putIfAbsent(s, this.popular.size());
    }

    public static ItemKind of(String name) {
        for (ItemKind k : values()) if (k.name().equals(name)) return k;
        return ALL;
    }

    private static String path(Item it) { return Registries.ITEM.getId(it).getPath(); }

    public boolean has(Item it) {
        if (it == Items.AIR) return false;
        String id = path(it);
        ItemStack s = it.getDefaultStack();
        return switch (this) {
            case ALL -> true;
            case WEAPONS -> id.endsWith("_sword") || id.endsWith("_axe") || id.endsWith("_spear") || popular.containsKey(id);
            case TOOLS -> id.endsWith("_pickaxe") || id.endsWith("_axe") || id.endsWith("_shovel") || id.endsWith("_hoe")
                    || id.equals("brush") || id.equals("spyglass") || popular.containsKey(id);
            case BLOCKS -> it instanceof BlockItem b && b.getBlock() != Blocks.AIR && !s.contains(DataComponentTypes.FOOD);
            case FOOD -> s.contains(DataComponentTypes.FOOD);
            case ARMOR -> s.contains(DataComponentTypes.EQUIPPABLE) && !id.endsWith("_carpet") && !id.contains("harness")
                    && !id.contains("horse_armor") && !id.contains("nautilus_armor") && !id.equals("saddle");
            case ARROWS -> id.endsWith("arrow") || popular.containsKey(id);
            case BUCKETS -> id.endsWith("bucket");
            case VALUABLES -> id.endsWith("_ingot") || popular.containsKey(id);
            default -> popular.containsKey(id);
        };
    }

    /** Bo'limdagi barcha itemlar: o'yinchi ko'p ishlatganlari, keyin mashhurlari, keyin qolganlari. */
    public List<Item> sorted() {
        long now = System.currentTimeMillis();
        if (sorted != null && (!stats || now - sortedAt < 2000)) return sorted;
        sortedAt = now;
        List<Item> l = new ArrayList<>();
        for (Item it : Registries.ITEM) if (has(it)) l.add(it);
        Map<Item, Integer> used = new HashMap<>();
        if (stats) for (Item it : l) used.put(it, used(it));
        l.sort(Comparator.<Item>comparingInt(it -> -used.getOrDefault(it, 0))
                .thenComparingInt(it -> popular.getOrDefault(path(it), 10_000)));
        Map<Item, Integer> r = new HashMap<>();
        for (Item it : l) r.put(it, r.size());
        rank = r;
        sorted = l;
        return l;
    }

    /** 0 = eng ma'qul; bo'limda yo'q bo'lsa -1. */
    public int rank(Item it) {
        sorted();
        return rank.getOrDefault(it, -1);
    }

    /** Serverdagi shaxsiy statistika (Statistics > Items > Times Used). */
    private static int used(Item it) {
        MinecraftClient c = MinecraftClient.getInstance();
        return c.player == null ? 0 : c.player.getStatHandler().getStat(Stats.USED.getOrCreateStat(it));
    }
}
