package uz.spearlunger;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInputC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Random;
import java.util.Set;

/**
 * Serverga ketadigan harakatlar tartibi (Anti-cheat). Ko'p modullar bir tickning o'zida slotni almashtirib yoki
 * inventardan olib, narsani ishlatib, hammasini joyiga qaytaradi - odam buni qila olmaydi. Bu darvoza hamma modul uchun
 * markazda ishlaydi (ClientCommonNetworkHandler.sendPacket mixin'i):
 *  - "Odamdek hotbar": slot almashtirish va ishlatish (o'ng/chap tugma, qazish, qo'l silkitish) BIR tickda ketmaydi,
 *    slot tanlangach kamida holdTicks tick o'tadi;
 *  - "Inventar tartibi": modullarning inventar bosishlari alohida ticklarda (clickGap), narsa ishlatilishidan oldin
 *    inventar serverda ham yopiladi;
 *  - bir xil slotni ketma-ket qayta yuborish olib tashlanadi, ketma-ket slot paketlaridan oxirgisi qoladi.
 * Kerak bo'lsa harakat keyingi tickka suriladi, harakatlarning o'zaro tartibi saqlanadi. Yurish, keep-alive va boshqa
 * paketlar hech qachon kutmaydi (aks holda server lag/blink deb ko'radi).
 */
public final class PacketGate {
    private static final int MAX_AGE = 24;

    private static final ArrayDeque<Packet<?>> queue = new ArrayDeque<>();
    private static ClientPlayNetworkHandler owner = null;
    private static boolean sending = false;
    private static boolean slotThisTick = false;
    private static boolean actionThisTick = false;
    private static int lastSentSlot = -1;
    private static final Random RNG = new Random();
    private static int now = 0, slotAt = -99, nextClick = 0;
    private static boolean clickThisTick = false;
    /** Modul bosgan inventar (serverga ko'ra) hali yopilmagan; yopish paketini o'zimiz oldinroq yubordik. */
    private static boolean invOpen = false, closedEarly = false;
    /** Hozirgi ClickSlot paketini modul yuboryapti (o'yinchining o'z bosishlari kutmaydi). */
    private static boolean moduleClick = false;
    private static int queuedTicks = 0;
    private static int bypassDepth = 0;

    private PacketGate() {}

    public static boolean enabled() {
        return Config.get().ac().humanHotbar;
    }

    private static boolean ordered() {
        return Config.get().ac().invOrder;
    }

    /** InvHelper: ichidagi inventar bosishi modulniki. */
    public static void click(Runnable r) {
        moduleClick = true;
        try {
            r.run();
        } finally {
            moduleClick = false;
        }
    }

    /** Bu ichida yuborilgan paketlar darvozadan o'tmaydi (masalan, foydalanuvchi ataylab yoqqan cooldown skip). */
    public static void bypass(Runnable r) {
        flushAll();
        bypassDepth++;
        try {
            r.run();
        } finally {
            bypassDepth--;
        }
    }

    /** Mixin: true qaytsa paket hozir yuborilmaydi (navbatga qo'yildi yoki keraksiz). */
    public static boolean onSend(ClientPlayNetworkHandler handler, Packet<?> pk) {
        if (sending) return false;
        if (!MinecraftClient.getInstance().isOnThread()) return false;
        if (handler != owner) reset(handler);
        if (!isSlot(pk) && !isAction(pk) && !isOther(pk)) return false;
        if (pk instanceof CloseHandledScreenC2SPacket x && x.getSyncId() == 0 && closedEarly && !invOpen) {   // allaqachon yopilgan
            closedEarly = false;
            return true;
        }
        if (!enabled() && !ordered() || bypassDepth > 0) {
            if (!queue.isEmpty()) flushAll();
            if (isDuplicateSlot(pk)) return true;
            mark(pk);
            return false;
        }
        if (!queue.isEmpty() || conflicts(pk)) {
            enqueue(pk);
            return true;
        }
        if (isDuplicateSlot(pk)) return true;
        mark(pk);
        return false;
    }

    /** Navbat bo'sh: hozirgi amal shu tickning o'zida ketadi (kamon tortish vaqti serverda ham to'g'ri bo'lishi uchun). */
    public static boolean idle() { return queue.isEmpty(); }

    /** START_CLIENT_TICK boshida (boshqa modullardan oldin) chaqiriladi. */
    public static void tick(MinecraftClient c) {
        now++;
        slotThisTick = false;
        actionThisTick = false;
        clickThisTick = false;
        ClientPlayNetworkHandler h = c.getNetworkHandler();
        if (h == null || h != owner) {
            reset(h);
            return;
        }
        if (queue.isEmpty()) {
            queuedTicks = 0;
            return;
        }
        if (++queuedTicks > MAX_AGE || !enabled() && !ordered()) {
            flushAll();
            return;
        }
        while (!queue.isEmpty()) {
            Packet<?> pk = queue.peekFirst();
            if (invOpen && ordered() && !clickThisTick && (isSlot(pk) || isAction(pk))) {
                // ochiq inventar bilan hech narsa ishlatib bo'lmaydi: avval yopamiz, ishlatish keyingi tickda
                Packet<?> close = new CloseHandledScreenC2SPacket(0);
                mark(close);
                send(close);
                closedEarly = true;
            }
            if (conflicts(pk)) break;
            queue.pollFirst();
            if (isDuplicateSlot(pk)) continue;
            mark(pk);
            send(pk);
        }
        if (queue.isEmpty()) queuedTicks = 0;
    }

    /** Server slot o'zgartirganda (S2C). */
    public static void onServerSlot(int slot) {
        lastSentSlot = slot;
    }

    private static void reset(ClientPlayNetworkHandler h) {
        queue.clear();
        clicks.clear();
        owner = h;
        lastSentSlot = -1;
        queuedTicks = 0;
        invOpen = closedEarly = false;
    }

    // ------------------------------------------------------------
    private static void enqueue(Packet<?> pk) {
        if (isModuleClick(pk)) clicks.add(pk);
        // ketma-ket slot paketlari: oxirgisi yetarli
        if (pk instanceof UpdateSelectedSlotC2SPacket && queue.peekLast() instanceof UpdateSelectedSlotC2SPacket) {
            queue.pollLast();
        }
        queue.addLast(pk);
    }

    private static void flushAll() {
        if (owner == null) {
            queue.clear();
            return;
        }
        Iterator<Packet<?>> it = queue.iterator();
        while (it.hasNext()) {
            Packet<?> pk = it.next();
            it.remove();
            if (isDuplicateSlot(pk)) continue;
            mark(pk);
            send(pk);
        }
        queuedTicks = 0;
    }

    private static void send(Packet<?> pk) {
        sending = true;
        try {
            owner.sendPacket(pk);
        } finally {
            sending = false;
        }
    }

    private static boolean conflicts(Packet<?> pk) {
        boolean slot = isSlot(pk), action = isAction(pk);
        if (enabled() && (slot && actionThisTick || action && (slotThisTick || now - slotAt < Config.get().ac().holdTicks))) return true;
        if (!ordered()) return false;
        if (slot || action) return clickThisTick || invOpen;
        return isModuleClick(pk) && (actionThisTick || slotThisTick || now < nextClick);
    }

    private static void mark(Packet<?> pk) {
        if (pk instanceof UpdateSelectedSlotC2SPacket s) {
            slotThisTick = true;
            slotAt = now;
            lastSentSlot = s.getSelectedSlot();
        } else if (isAction(pk)) {
            actionThisTick = true;
        } else if (isModuleClick(pk)) {
            Config.AntiCheat ac = Config.get().ac();
            clickThisTick = invOpen = true;
            closedEarly = false;
            nextClick = now + ac.clickGap + (ac.clickRandom > 0 ? RNG.nextInt(ac.clickRandom + 1) : 0);
            clicks.remove(pk);
        } else if (pk instanceof ClickSlotC2SPacket) {
            closedEarly = false;   // o'yinchining o'z bosishi - inventar serverda yana ochiq, yopilishi kerak
        } else if (pk instanceof CloseHandledScreenC2SPacket) {
            clickThisTick = true;
            invOpen = false;
        }
    }

    /** Navbatdagi modul bosishlari (paketning o'zida kim bosgani yozilmagan). */
    private static final Set<Packet<?>> clicks = Collections.newSetFromMap(new IdentityHashMap<>());

    private static boolean isModuleClick(Packet<?> pk) {
        return pk instanceof ClickSlotC2SPacket && (moduleClick && !sending || clicks.contains(pk));
    }

    /** Navbat bo'lsa shular ham tartibini saqlab kutadi (masalan elytra kiyilgach uni ochish). */
    private static boolean isOther(Packet<?> pk) {
        return pk instanceof ClickSlotC2SPacket || pk instanceof CloseHandledScreenC2SPacket
                || pk instanceof ClientCommandC2SPacket || pk instanceof PlayerInputC2SPacket;
    }

    private static boolean isDuplicateSlot(Packet<?> pk) {
        return pk instanceof UpdateSelectedSlotC2SPacket s && s.getSelectedSlot() == lastSentSlot;
    }

    private static boolean isSlot(Packet<?> pk) {
        return pk instanceof UpdateSelectedSlotC2SPacket;
    }

    private static boolean isAction(Packet<?> pk) {
        return pk instanceof PlayerInteractItemC2SPacket || pk instanceof PlayerInteractBlockC2SPacket
                || pk instanceof PlayerInteractEntityC2SPacket || pk instanceof HandSwingC2SPacket
                || (pk instanceof PlayerActionC2SPacket a && a.getAction() != PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND);
    }
}
