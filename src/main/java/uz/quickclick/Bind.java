package uz.quickclick;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import uz.spearlunger.ElytraHelper;
import uz.spearlunger.Grip;
import uz.spearlunger.Lang;

import java.util.ArrayList;
import java.util.List;

/** Bitta bog'lash: qo'lda "held" turganda o'ng/chap tugma bosilsa "act" bajariladi. Hammasi ALL jadvalida. */
public record Bind(Held held, boolean right, Act act) {

    /** Qo'lda nima turibdi. */
    public enum Held {
        GLIDING("Elytrada uchayotganda"), SWORD("Qilich"), AXE("Bolta"), MACE("Mace"), ELYTRA("Elytra (qo'lda)"),
        PICKAXE("Cho'kich"), TOTEM("Totem"), EMPTY("Bo'sh qo'l"), FIREWORK("Firework"), PEARL("Ender pearl"),
        WIND("Wind charge"), GAPPLE("Oltin olma"), BOW("Kamon / arbalet"), OBSIDIAN("Obsidian"), CRYSTAL("End crystal");

        public final String title;

        Held(String title) { this.title = title; }

        /** Chap tugma bilan uriladi/qaziladi: dushmanga yoki blokka qarab turganda vanilla ishi buzilmaydi. */
        boolean weapon() { return this == SWORD || this == AXE || this == MACE || this == PICKAXE || this == GLIDING; }

        boolean matches(ClientPlayerEntity p) {
            ItemStack s = p.getMainHandStack();
            String id = Grip.id(s);
            return switch (this) {
                case GLIDING -> p.isGliding();
                case SWORD -> id.endsWith("_sword");
                case AXE -> id.endsWith("_axe");
                case MACE -> s.isOf(Items.MACE);
                case ELYTRA -> s.isOf(Items.ELYTRA);
                case PICKAXE -> id.endsWith("_pickaxe");
                case TOTEM -> s.isOf(Items.TOTEM_OF_UNDYING);
                case EMPTY -> s.isEmpty();
                case FIREWORK -> s.isOf(Items.FIREWORK_ROCKET);
                case PEARL -> s.isOf(Items.ENDER_PEARL);
                case WIND -> s.isOf(Items.WIND_CHARGE);
                case GAPPLE -> s.isOf(Items.GOLDEN_APPLE) || s.isOf(Items.ENCHANTED_GOLDEN_APPLE);
                case BOW -> s.isOf(Items.BOW) || s.isOf(Items.CROSSBOW);
                case OBSIDIAN -> s.isOf(Items.OBSIDIAN);
                case CRYSTAL -> s.isOf(Items.END_CRYSTAL);
            };
        }
    }

    /** Qanday ishlatiladi: USE - o'ng tugma, FEET - oyoq ostiga qarab, EAT - yeb bo'lguncha, HIT - zarba. */
    enum Kind { USE, FEET, EAT, HIT, OFFHAND, LUNGE }

    /** Nima ishlatiladi. */
    public enum Act {
        PEARL("Ender pearl", "Qarab turgan joyingizga pearl otadi", Kind.USE),
        WIND("Wind charge", "Qarab turgan joyingizga wind charge otadi", Kind.USE),
        WIND_JUMP("Wind charge sakrash", "Oyoq ostiga wind charge - tepaga uchiradi", Kind.FEET),
        FIREWORK("Firework", "Firework ishlatadi (elytrada tezlashtiradi)", Kind.USE),
        GAPPLE("Oltin olma yeyish", "Bir bosishda bitta oltin olma yeydi", Kind.EAT),
        HEAL("Davolovchi splash", "Oyoq ostiga healing/regeneration splash potion", Kind.FEET),
        COBWEB("Cobweb", "Qarab turgan blokka cobweb qo'yadi", Kind.USE),
        WATER("Suv paqiri", "Qarab turgan blokka suv quyadi", Kind.USE),
        LAVA("Lava paqiri", "Qarab turgan blokka lava quyadi", Kind.USE),
        ROD("Qarmoq", "Qarmoq tashlaydi (dushmanni itaradi)", Kind.USE),
        SNOWBALL("Qor to'pi / tuxum", "Qor to'pi yoki tuxum otadi", Kind.USE),
        CRYSTAL("End crystal", "Qarab turgan obsidianga crystal qo'yadi", Kind.USE),
        OBSIDIAN("Obsidian", "Qarab turgan joyga obsidian qo'yadi", Kind.USE),
        TORCH("Mash'ala", "Qarab turgan joyga mash'ala qo'yadi", Kind.USE),
        ELYTRA("Elytra ↔ nagrudnik", "Elytra kiyadi; kiyilgan bo'lsa nagrudnikka almashtiradi", Kind.USE),
        TOTEM("Totem chap qo'lga", "Totemni chap qo'lga o'tkazadi", Kind.OFFHAND),
        MACE("Mace zarbasi", "Mace'ni olib, qarab turgan dushmanni uradi", Kind.HIT),
        AXE("Bolta zarbasi", "Boltani olib uradi (qalqonni o'chiradi)", Kind.HIT),
        LUNGE("Nayza lunge", "Nayza bilan bitta lunge qiladi", Kind.LUNGE);

        public final String title, desc;
        final Kind kind;

        Act(String title, String desc, Kind kind) {
            this.title = title;
            this.desc = desc;
            this.kind = kind;
        }

        /** Grip uchun ball (0 = mos emas). */
        int score(ClientPlayerEntity p, ItemStack s) {
            String id = Grip.id(s);
            boolean ok = switch (this) {
                case PEARL -> s.isOf(Items.ENDER_PEARL);
                case WIND, WIND_JUMP -> s.isOf(Items.WIND_CHARGE);
                case FIREWORK -> s.isOf(Items.FIREWORK_ROCKET);
                case GAPPLE -> s.isOf(Items.GOLDEN_APPLE);   // enchanted olmani bilmasdan yeb qo'ymaydi
                case HEAL -> s.isOf(Items.SPLASH_POTION) && heals(s);
                case COBWEB -> s.isOf(Items.COBWEB);
                case WATER -> s.isOf(Items.WATER_BUCKET);
                case LAVA -> s.isOf(Items.LAVA_BUCKET);
                case ROD -> s.isOf(Items.FISHING_ROD);
                case SNOWBALL -> s.isOf(Items.SNOWBALL) || s.isOf(Items.EGG);
                case CRYSTAL -> s.isOf(Items.END_CRYSTAL);
                case OBSIDIAN -> s.isOf(Items.OBSIDIAN);
                case TORCH -> s.isOf(Items.TORCH);
                case ELYTRA -> ElytraHelper.wearingElytra(p) ? id.endsWith("_chestplate")
                        : s.isOf(Items.ELYTRA) && ElytraHelper.durability(s) > 5;
                case TOTEM -> s.isOf(Items.TOTEM_OF_UNDYING);
                case MACE -> s.isOf(Items.MACE);
                case AXE -> id.endsWith("_axe");
                case LUNGE -> false;
            };
            return ok ? Grip.quality(s) : 0;
        }

        private static boolean heals(ItemStack s) {
            PotionContentsComponent pc = s.get(DataComponentTypes.POTION_CONTENTS);
            if (pc == null) return false;
            for (var e : pc.getEffects()) {
                if (e.equals(StatusEffects.INSTANT_HEALTH) || e.equals(StatusEffects.REGENERATION)) return true;
            }
            return false;
        }
    }

    public String id() {
        return held.name().toLowerCase() + (right ? "_right_" : "_left_") + act.name().toLowerCase();
    }

    public String title() {
        return Lang.t(right ? "O'ng: " : "Chap: ") + Lang.t(act.title);
    }

    /** Ikkalasi bir vaqtda ishlay olmaydi (bir narsa, bir tugma). */
    boolean conflicts(Bind o) {
        return o != this && o.held == held && o.right == right;
    }

    public static final List<Bind> ALL = new ArrayList<>();

    private static void add(Held h, boolean right, Act... acts) {
        for (Act a : acts) ALL.add(new Bind(h, right, a));
    }

    static {
        add(Held.SWORD, true, Act.PEARL, Act.WIND, Act.WIND_JUMP, Act.GAPPLE, Act.HEAL, Act.COBWEB, Act.WATER, Act.LAVA,
                Act.ROD, Act.SNOWBALL, Act.FIREWORK, Act.CRYSTAL, Act.MACE, Act.AXE, Act.LUNGE);
        add(Held.SWORD, false, Act.PEARL, Act.WIND, Act.LUNGE);
        add(Held.AXE, true, Act.PEARL, Act.WIND, Act.WIND_JUMP, Act.GAPPLE, Act.HEAL, Act.COBWEB, Act.ROD, Act.MACE, Act.LUNGE);
        add(Held.MACE, true, Act.PEARL, Act.WIND, Act.WIND_JUMP, Act.GAPPLE, Act.HEAL, Act.FIREWORK, Act.ELYTRA, Act.COBWEB,
                Act.AXE, Act.LUNGE);
        add(Held.MACE, false, Act.PEARL, Act.WIND_JUMP);
        add(Held.ELYTRA, false, Act.WIND, Act.WIND_JUMP, Act.PEARL, Act.FIREWORK);
        add(Held.GLIDING, true, Act.FIREWORK, Act.PEARL, Act.ELYTRA, Act.GAPPLE);
        add(Held.GLIDING, false, Act.FIREWORK, Act.WIND, Act.PEARL, Act.ELYTRA);
        add(Held.PICKAXE, true, Act.PEARL, Act.TORCH, Act.WATER, Act.GAPPLE, Act.OBSIDIAN);
        add(Held.TOTEM, true, Act.TOTEM, Act.PEARL, Act.WIND, Act.GAPPLE);
        add(Held.EMPTY, true, Act.PEARL, Act.WIND, Act.WIND_JUMP, Act.GAPPLE);
        add(Held.FIREWORK, false, Act.ELYTRA, Act.PEARL, Act.WIND);
        add(Held.PEARL, false, Act.WIND, Act.WIND_JUMP, Act.GAPPLE);
        add(Held.WIND, false, Act.PEARL, Act.MACE, Act.LUNGE);
        add(Held.GAPPLE, false, Act.PEARL, Act.HEAL, Act.TOTEM);
        add(Held.BOW, false, Act.PEARL, Act.WIND, Act.GAPPLE);
        add(Held.OBSIDIAN, false, Act.CRYSTAL);
        add(Held.CRYSTAL, true, Act.PEARL, Act.GAPPLE);
    }
}
