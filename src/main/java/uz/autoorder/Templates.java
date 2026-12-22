package uz.autoorder;

import uz.autoorder.OrderConfig.Profile;
import uz.autoorder.OrderConfig.Rule;

/** Tayyor profillar - noldan boshlamaslik uchun. */
public final class Templates {
    public static final String[] NAMES = {"Crystal PvP", "Mace SMP", "BedWars", "Axe / UHC"};

    private static final String[] SWORDS = {"netherite_sword", "diamond_sword", "iron_sword", "stone_sword", "golden_sword", "wooden_sword"};
    private static final String[] AXES = {"netherite_axe", "diamond_axe", "iron_axe", "stone_axe", "golden_axe", "wooden_axe"};
    private static final String[] PICKS = {"netherite_pickaxe", "diamond_pickaxe", "iron_pickaxe", "stone_pickaxe", "golden_pickaxe", "wooden_pickaxe"};
    private static final String[] GAPPLES = {"golden_apple", "enchanted_golden_apple", "golden_carrot", "cooked_beef"};

    private Templates() {}

    public static Profile create(int n) {
        Profile p = new Profile(NAMES[n]);
        Rule sword = new Rule(ItemKind.WEAPONS, SWORDS), axe = new Rule(ItemKind.WEAPONS, AXES);
        Rule food = new Rule(ItemKind.FOOD, GAPPLES), totem = pvp("totem_of_undying"), pearl = pvp("ender_pearl");
        switch (n) {
            case 0 -> {
                put(p, sword, pvp("obsidian"), pvp("end_crystal"), pearl, food, pvp("respawn_anchor"), pvp("glowstone"),
                        new Rule(ItemKind.TOOLS, PICKS), totem);
                p.slots.put(40, totem.copy());
            }
            case 1 -> {
                put(p, sword, axe, new Rule(ItemKind.WEAPONS, "mace"), pvp("wind_charge"), pearl, food, pvp("elytra"),
                        pvp("firework_rocket"), totem);
                p.slots.put(40, pvp("totem_of_undying", "shield"));
            }
            case 2 -> put(p, sword, new Rule(ItemKind.BLOCKS), new Rule(ItemKind.TOOLS, PICKS), new Rule(ItemKind.TOOLS, AXES),
                    new Rule(ItemKind.WEAPONS, "bow", "crossbow"), food, pvp("tnt"), pvp("ender_pearl", "fire_charge"),
                    new Rule(ItemKind.TOOLS, "shears"));
            default -> {
                put(p, axe, sword, new Rule(ItemKind.WEAPONS, "bow", "crossbow"), new Rule(ItemKind.WEAPONS, "crossbow"), food,
                        new Rule(ItemKind.BUCKETS, "water_bucket"), new Rule(ItemKind.BUCKETS, "lava_bucket"), pvp("cobweb"),
                        new Rule(ItemKind.BLOCKS));
                p.slots.put(40, pvp("shield"));
            }
        }
        for (int i = 36; i < 40; i++) p.slots.put(i, new Rule(ItemKind.ARMOR));
        return p;
    }

    private static Rule pvp(String... ids) { return new Rule(ItemKind.PVP, ids); }

    private static void put(Profile p, Rule... hotbar) {
        for (int i = 0; i < hotbar.length; i++) p.slots.put(i, hotbar[i]);
    }
}
