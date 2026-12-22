package uz.autoorder;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import uz.autoorder.OrderConfig.Profile;
import uz.autoorder.OrderConfig.Rule;
import uz.spearlunger.Grip;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Lang;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Auto Order: profil tugmasi bosilganda inventar ochiladi va narsalar birma-bir (raqam tugmasi / F bilan
 * almashtirgandek) o'z slotiga qo'yiladi. Har bosishdan keyin hozirgi holat bo'yicha qayta hisoblanadi.
 */
public class OrderController {
    private static final int OFFHAND = 40;
    /** Avval jangda kerak bo'ladiganlari: hotbar, chap qo'l, zirh (boshdan), keyin inventar. */
    private static final int[] ORDER = new int[41];

    static {
        int n = 0;
        for (int i = 0; i < 9; i++) ORDER[n++] = i;
        ORDER[n++] = OFFHAND;
        for (int i = 39; i >= 36; i--) ORDER[n++] = i;
        for (int i = 9; i < 36; i++) ORDER[n++] = i;
    }

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    private final Random rng = new Random();
    /** Navbatdagi bosishlar: {slot (oynadagi raqam), tugma}. */
    private final Deque<int[]> clicks = new ArrayDeque<>();
    /** Qaysi slotni necha marta qo'yishga urindik - server qaytarsa cheksiz urinmaymiz. */
    private final Map<Integer, Integer> tries = new HashMap<>();
    private Profile running = null;
    private int wait = 0, moves = 0;

    public boolean busy() { return running != null; }

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        OrderConfig cfg = OrderConfig.get();
        for (int i = 0; i < AutoOrderClient.KEYS.length; i++) {
            boolean pressed = false;
            while (AutoOrderClient.KEYS[i].wasPressed()) pressed = true;
            if (pressed && p != null && i < cfg.profiles.size()) start(cfg.profiles.get(i));
        }
        if (running == null) return;
        if (p == null || c.interactionManager == null || !p.isAlive() || p.isSpectator() || moves > 150) {
            running = null;
            return;
        }
        // boshqa oyna (sandiq, chat) ochilsa yoki sichqonchada narsa tursa - to'xtaymiz
        if (InvHelper.screenOpen(c) && !(c.currentScreen instanceof InventoryScreen)
                || !p.playerScreenHandler.getCursorStack().isEmpty()) {
            running = null;
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        if (clicks.isEmpty() && !next(p, cfg)) {
            finish(p, cfg);
            return;
        }
        if (!InvHelper.open(c, p)) return;
        int[] click = clicks.pollFirst();
        InvHelper.swap(c, p, click[0], click[1]);
        moves++;
        wait = Math.max(0, cfg.clickDelay - 1) + rng.nextInt(Math.max(0, cfg.randomDelay) + 1);
        InvHelper.keepOpen(wait + 3);
    }

    public void start(Profile pr) {
        running = pr;
        clicks.clear();
        tries.clear();
        wait = moves = 0;
    }

    private void finish(ClientPlayerEntity p, OrderConfig cfg) {
        if (cfg.messages) {
            int missing = 0;
            int[] plan = plan(p, running, cfg);
            for (int t : running.slots.keySet()) if (plan[t] < 0 && t < 41 && (t < 36 || t == OFFHAND)) missing++;
            p.sendMessage(Text.literal("§aAuto Order: §f" + running.name
                    + (missing > 0 ? String.format(Lang.t(" §7(%d ta slotga narsa topilmadi)"), missing) : "")), true);
        }
        running = null;
    }

    /** Navbatdagi noto'g'ri slot uchun bosishlarni tayyorlaydi; hammasi joyida bo'lsa false. */
    private boolean next(ClientPlayerEntity p, OrderConfig cfg) {
        int[] plan = plan(p, running, cfg);
        for (int t : ORDER) {
            int s = plan[t];
            if (s < 0 || s == t || tries.merge(t, 1, Integer::sum) > 3) continue;
            if (t < 9 || t == OFFHAND) click(s, t);
            else if (s < 9 || s == OFFHAND) click(t, s);
            else {
                // ikkalasi ham hotbar'da emas: hotbar sloti orqali, u oxirida o'z holiga qaytadi
                click(s, 8);
                click(t, 8);
                click(s, 8);
            }
            return true;
        }
        return false;
    }

    private void click(int inv, int button) { clicks.addLast(new int[] {handlerSlot(inv), button}); }

    /** O'yinchi inventari raqami -> inventar oynasidagi slot raqami. */
    static int handlerSlot(int i) {
        return i < 9 ? 36 + i : i < 36 ? i : i == OFFHAND ? 45 : 44 - i;
    }

    // ------------------------------------------------------------ qaysi slotga qaysi narsa
    /** Har bir slot uchun narsa hozir turgan slot raqami, qoida yoki narsa bo'lmasa -1. */
    static int[] plan(ClientPlayerEntity p, Profile pr, OrderConfig cfg) {
        int[] out = new int[41];
        boolean[] used = new boolean[41];
        java.util.Arrays.fill(out, -1);
        for (int t : ORDER) {
            Rule r = pr.slots.get(t);
            boolean worn = t >= 36 && t < OFFHAND;
            if (r == null || worn && !cfg.armor) continue;
            long best = Long.MIN_VALUE;
            for (int s = 0; s < 41; s++) {
                if (used[s] || s >= 36 && s != t) continue;   // kiyilgan zirh va chap qo'ldagi narsa olib qo'yilmaydi
                ItemStack st = p.getInventory().getStack(s);
                if (st.isEmpty() || worn && !fits(st, ARMOR[t - 36])) continue;
                int rank = rank(r, st);
                if (rank < 0) continue;
                long score = -rank * 1_000_000L + Math.min(999, Grip.quality(st)) * 1000L + Math.min(99, st.getCount()) * 10L
                        + (s == t ? 5 : pr.slots.containsKey(s) ? 0 : 1);
                if (score > best) {
                    best = score;
                    out[t] = s;
                }
            }
            if (out[t] >= 0) used[out[t]] = true;
        }
        return out;
    }

    private static int rank(Rule r, ItemStack s) {
        if (r.items.isEmpty()) return r.kind().rank(s.getItem());
        return r.items.indexOf(Registries.ITEM.getId(s.getItem()).toString());
    }

    private static boolean fits(ItemStack s, EquipmentSlot slot) {
        EquippableComponent e = s.get(DataComponentTypes.EQUIPPABLE);
        return e != null && e.slot() == slot;
    }
}
