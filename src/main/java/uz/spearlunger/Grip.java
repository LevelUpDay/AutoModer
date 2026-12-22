package uz.spearlunger;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.ToIntFunction;

/**
 * Narsani odamdek qo'lga olish: hotbar'da bo'lsa tanlaydi, inventarda bo'lsa E bilan hotbar'ga oladi, bir necha tick
 * qo'lda turgach ishlatishga ruxsat beradi; oxirida hammasini joyiga qaytaradi.
 * Qidiruv - ball funksiyasi: 0 = mos emas, kattasi yaxshiroq.
 */
public final class Grip {
    private int original = -1, heldSlot = -1, heldTicks = 0, invCd = 0;
    /** Inventardan olinganlar: {inventar slot, hotbar slot}. */
    private final Deque<int[]> borrowed = new ArrayDeque<>();

    /** Hozirgi slotni eslab qoladi (oxirida shunga qaytadi). */
    public void begin(ClientPlayerEntity p) {
        if (original < 0) original = p.getInventory().getSelectedSlot();
        heldSlot = -1;
    }

    /** begin() qilingan va hali joyiga qaytarilmagan. */
    public boolean active() {
        return original >= 0;
    }

    public void clear() {
        original = heldSlot = -1;
        invCd = 0;
        borrowed.clear();
    }

    /** Har tick bir marta. */
    public void tick() {
        if (invCd > 0) invCd--;
    }

    /** Eng yaxshi slot (hotbar afzal) yoki -1. */
    public static int find(ClientPlayerEntity p, ToIntFunction<ItemStack> score, boolean inventory) {
        int best = -1, bestScore = 0;
        for (int i = 0; i < (inventory ? 36 : 9); i++) {
            if (i == 9 && best >= 0) return best;
            ItemStack s = p.getInventory().getStack(i);
            int v = s.isEmpty() ? 0 : score.applyAsInt(s);
            if (v > bestScore) {
                bestScore = v;
                best = i;
            }
        }
        return best;
    }

    /** Faqat inventarda bo'lsa hotbar'ga oladi. true = hali kutish kerak (olinyapti). */
    public boolean take(MinecraftClient c, ClientPlayerEntity p, ToIntFunction<ItemStack> score) {
        if (invCd > 0) return true;
        int s = find(p, score, true);
        if (s < 9) return false;
        fetch(c, p, s);
        return true;
    }

    /** Qo'lga oladi; true = kamida ticks tickdan beri qo'lda va inventar yopiq. */
    public boolean hold(MinecraftClient c, ClientPlayerEntity p, ToIntFunction<ItemStack> score, int ticks) {
        if (invCd > 0) return false;
        int cur = p.getInventory().getSelectedSlot(), slot = find(p, score, true);
        if (slot < 0) return false;
        if (score.applyAsInt(p.getMainHandStack()) >= score.applyAsInt(p.getInventory().getStack(slot))) slot = cur;
        if (slot >= 9) {
            fetch(c, p, slot);
            heldSlot = -1;
            return false;
        }
        if (c.currentScreen != null) return false;
        if (slot != cur) {
            InvHelper.select(p, slot);
            heldSlot = slot;
            heldTicks = 0;
            return false;
        }
        if (slot != heldSlot) {   // allaqachon qo'lda edi
            heldSlot = slot;
            heldTicks = ticks;
        }
        return ++heldTicks > ticks;
    }

    /** Olinganlarni joyiga qaytaradi va avvalgi slotga o'tadi. true = tugadi. */
    public boolean release(MinecraftClient c, ClientPlayerEntity p) {
        if (original < 0) return true;
        if (invCd > 0) return false;
        if (!borrowed.isEmpty() && InvHelper.returnItems()) {
            int[] b = borrowed.pollLast();
            InvHelper.swap(c, p, b[0], b[1]);
            invCd = 3;
            return false;
        }
        if (c.currentScreen != null) return false;
        InvHelper.select(p, original);
        clear();
        return true;
    }

    private void fetch(MinecraftClient c, ClientPlayerEntity p, int slot) {
        int best = 8, bestScore = 99;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getStack(i);
            String id = id(s);
            int score = s.isEmpty() ? 0
                    : id.endsWith("_sword") || id.endsWith("_axe") || id.endsWith("_spear") || id.equals("mace")
                    || id.contains("totem") ? 8
                    : id.contains("golden_apple") || id.contains("bucket") || id.contains("bow") || id.contains("pearl")
                    || id.equals("wind_charge") || id.equals("elytra") ? 5 : 2;
            for (int[] b : borrowed) if (b[1] == i) score += 50;
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        InvHelper.swap(c, p, slot, best);
        borrowed.addLast(new int[] {slot, best});
        invCd = 3;
    }

    // ------------------------------------------------------------ ballar uchun
    public static String id(ItemStack s) {
        return Registries.ITEM.getId(s.getItem()).getPath();
    }

    public static int enchant(ItemStack s, String name) {
        for (RegistryEntry<Enchantment> e : s.getEnchantments().getEnchantments()) {
            if (e.getKey().map(k -> k.getValue().getPath().equals(name)).orElse(false)) return s.getEnchantments().getLevel(e);
        }
        return 0;
    }

    /** Sehrlar darajalari yig'indisi + material - "eng yaxshi qilich" kabi tanlov uchun. */
    public static int quality(ItemStack s) {
        String id = id(s);
        int q = id.startsWith("netherite") ? 50 : id.startsWith("diamond") ? 40 : id.startsWith("iron") ? 30 : 10;
        for (RegistryEntry<Enchantment> e : s.getEnchantments().getEnchantments()) q += s.getEnchantments().getLevel(e);
        return q;
    }
}
