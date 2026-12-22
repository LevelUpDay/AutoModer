package uz.autorefill;

import uz.friends.Friends;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import uz.autoorder.AutoOrderClient;
import uz.autototem.TotemConfig;
import uz.playerchase.PlayerChaseClient;
import uz.spearlunger.Grip;
import uz.spearlunger.InvHelper;
import uz.spearlunger.KeyCombo;
import uz.spearlunger.Lang;
import uz.spearlunger.SpearLungerClient;

import java.util.Random;

/**
 * Auto Refill: hotbar'dagi (va chap qo'ldagi) narsa ishlatilib tugasa yoki oz qolsa, inventardagi shunday narsa bilan
 * bitta almashtirishda (raqam tugmasi) to'ldiradi. Har slotda oxirgi turgan narsa eslab qolinadi; o'yinchi o'zi olib
 * qo'ysa, tashlasa yoki boshqa modul almashtirsa - bu "tugadi" deb hisoblanmaydi.
 */
public class RefillController {
    private static final int OFFHAND = 40;

    private final Random rng = new Random();
    private final ItemStack[] seen = new ItemStack[41];
    private int wait = 0, need = -1, closed = 0;
    private boolean dropped = false;

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        RefillConfig cfg = RefillConfig.get();
        while (AutoRefillClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            RefillConfig.save();
            if (p != null) p.sendMessage(Text.literal(cfg.enabled ? "§aAuto Refill: ON" : "§cAuto Refill: OFF"), true);
        }
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive() || p.isSpectator() || !cfg.enabled) {
            java.util.Arrays.fill(seen, null);
            need = -1;
            return;
        }
        // o'yinchi inventarda o'zi joylashtiryapti: yopilgach (server javobi ham kelgach) yangi holat eslab qolinadi
        if (InvHelper.screenOpen(c) || AutoOrderClient.CONTROLLER.busy()) closed = 6;
        else if (closed > 0) closed--;
        dropped = c.options.dropKey.isPressed() || KeyCombo.pressedWithin(c.options.dropKey, 400);
        if (closed > 0) {
            for (int s = 0; s < 41; s = next(s)) seen[s] = p.getInventory().getStack(s).copy();
            need = -1;
            return;
        }

        int want = -1;
        boolean empty = false;
        for (int s = 0; s < 41; s = next(s)) {
            ItemStack now = p.getInventory().getStack(s);
            boolean held = s == OFFHAND || s == p.getInventory().getSelectedSlot();
            if (InvHelper.touched(p, s, 12) || dropped && held) {
                seen[s] = now.copy();
                continue;
            }
            if (!now.isEmpty()) {
                // paqir quyildi, eliksir ichildi - o'rnida boshqa narsa qoldi: slot endi shu narsaniki emas
                seen[s] = now.copy();
                if (cfg.percent == 0 || now.getMaxCount() < 2 || now.getCount() > Math.max(1, now.getMaxCount() * cfg.percent / 100)) continue;
            } else if (seen[s] == null || seen[s].isEmpty()) continue;
            if (s == OFFHAND && !cfg.offhand || skip(seen[s], s, cfg) || source(p, seen[s], now.getCount(), cfg) < 0) continue;
            // tugagani va qo'ldagisi birinchi
            if (want < 0 || now.isEmpty() && !empty || held && now.isEmpty() == empty) {
                want = s;
                empty = now.isEmpty();
            }
        }
        if (want < 0) {
            need = -1;
            return;
        }
        if (want != need) {
            need = want;
            wait = Math.max(0, cfg.delay) + rng.nextInt(3);
        }
        if (p.isUsingItem() || c.currentScreen != null || PlayerChaseClient.CONTROLLER.busy() || SpearLungerClient.CONTROLLER.targeting()) return;
        if (!empty && (c.options.useKey.isPressed() || c.options.attackKey.isPressed() || cfg.calm && enemyNear(c, p))) return;
        if (wait-- > 0) return;

        ItemStack old = seen[want];
        int from = source(p, old, p.getInventory().getStack(want).getCount(), cfg);
        if (from < 0) return;
        String name = p.getInventory().getStack(from).getName().getString();
        InvHelper.swap(c, p, from, want);
        need = -1;
        if (cfg.messages) p.sendMessage(Text.literal("§aAuto Refill: §f" + name), true);
    }

    private static int next(int s) { return s == 8 ? OFFHAND : s + 1; }

    private static boolean skip(ItemStack s, int slot, RefillConfig cfg) {
        return cfg.off.contains(Registries.ITEM.getId(s.getItem()).toString())
                || slot == OFFHAND && s.isOf(Items.TOTEM_OF_UNDYING) && TotemConfig.get().enabled;
    }

    private static boolean enemyNear(MinecraftClient c, ClientPlayerEntity p) {
        for (PlayerEntity e : c.world.getPlayers()) {
            if (e != p && e.isAlive() && !e.isSpectator() && !p.isTeammate(e) && !Friends.is(e) && e.distanceTo(p) < 8) return true;
        }
        return false;
    }

    /** Inventardagi (9-35) eng mos to'plam yoki -1. count - slotda hozir nechta qolgani. */
    private static int source(ClientPlayerEntity p, ItemStack old, int count, RefillConfig cfg) {
        int best = -1, bestScore = 0;
        for (int i = 9; i < 36; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s.isEmpty() || s.isDamageable() && s.willBreakNextUse()) continue;
            boolean same = s.isOf(old.getItem()) && (old.get(DataComponentTypes.POTION_CONTENTS) == null
                    || java.util.Objects.equals(old.get(DataComponentTypes.POTION_CONTENTS), s.get(DataComponentTypes.POTION_CONTENTS)));
            // oz qolgan (tugamagan) narsani faqat aynan o'zi bilan va kattaroq to'plamga almashtiramiz
            if (count > 0 && (!same || s.getCount() <= Math.max(count, s.getMaxCount() * cfg.percent / 100))) continue;
            if (!same && !(cfg.similar && similar(old, s))) continue;
            int score = (same ? 10_000 : 0) + (s.isStackable() ? s.getCount() : Grip.quality(s)) + 1;
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    private static boolean similar(ItemStack a, ItemStack b) {
        String x = Grip.id(a), y = Grip.id(b);
        for (String end : new String[] {"_sword", "_axe", "_pickaxe", "_shovel", "_spear"}) if (x.endsWith(end)) return y.endsWith(end);
        if (building(a)) return building(b);
        if (a.contains(DataComponentTypes.FOOD)) {
            // oltin olma o'rniga non kelib qolmasin; oddiy ovqat o'rniga esa boshqa oddiy ovqat
            return !x.contains("golden_apple") && !y.contains("golden_apple") && b.contains(DataComponentTypes.FOOD)
                    && !y.contains("rotten") && !y.contains("poison") && !y.contains("spider") && !y.contains("puffer") && !y.contains("chorus");
        }
        return false;
    }

    /** Qurilish bloki: qimmatbaho va maxsus bloklar (obsidian, sandiq) bir-birining o'rnini bosmaydi. */
    private static boolean building(ItemStack s) {
        return s.getItem() instanceof BlockItem b && !(b.getBlock() instanceof BlockWithEntity) && uz.autobridge.BridgeController.score(s) > 0;
    }
}
