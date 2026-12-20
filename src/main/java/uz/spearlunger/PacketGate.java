package uz.spearlunger;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * "Odamdek hotbar" (Anti-cheat): ko'p modullar bir tickning o'zida slotni almashtirib, narsani ishlatib, eski slotga
 * qaytadi. Odam buni qila olmaydi va anti-cheat'lar ("silent swap") shu uchun ban beradi. Bu darvoza barcha
 * modullar uchun markazda ishlaydi (ClientCommonNetworkHandler.sendPacket mixin'i):
 *  - slot almashtirish va ishlatish (o'ng/chap tugma, blok qo'yish/qazish, zarba, qo'l silkitish) hech qachon
 *    BIR tickda serverga ketmaydi - kerak bo'lsa keyingi tickka suriladi (tartib saqlanadi);
 *  - bir xil slotni ketma-ket qayta yuborish (BadPackets) olib tashlanadi;
 *  - ketma-ket kelgan slot paketlaridan faqat oxirgisi qoladi.
 * Shunday qilib server har doim "avval hotbar'dan tanladi, keyingi tickda ishlatdi" holatini ko'radi.
 */
public final class PacketGate {
    private static final int MAX_AGE = 10;

    private static final ArrayDeque<Packet<?>> queue = new ArrayDeque<>();
    private static ClientPlayNetworkHandler owner = null;
    private static boolean sending = false;
    private static boolean slotThisTick = false;
    private static boolean actionThisTick = false;
    private static int lastSentSlot = -1;
    private static int queuedTicks = 0;
    private static int bypassDepth = 0;

    private PacketGate() {}

    public static boolean enabled() {
        return Config.get().ac().humanHotbar;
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
        if (handler != owner) {
            queue.clear();
            owner = handler;
            lastSentSlot = -1;
        }
        if (!enabled() || bypassDepth > 0) {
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

    /** START_CLIENT_TICK boshida (boshqa modullardan oldin) chaqiriladi. */
    public static void tick(MinecraftClient c) {
        slotThisTick = false;
        actionThisTick = false;
        ClientPlayNetworkHandler h = c.getNetworkHandler();
        if (h == null || h != owner) {
            queue.clear();
            owner = h;
            lastSentSlot = -1;
            queuedTicks = 0;
            return;
        }
        if (queue.isEmpty()) {
            queuedTicks = 0;
            return;
        }
        if (++queuedTicks > MAX_AGE || !enabled()) {
            flushAll();
            return;
        }
        while (!queue.isEmpty()) {
            Packet<?> pk = queue.peekFirst();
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

    // ------------------------------------------------------------
    private static void enqueue(Packet<?> pk) {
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
        return (isSlot(pk) && actionThisTick) || (isAction(pk) && slotThisTick);
    }

    private static void mark(Packet<?> pk) {
        if (pk instanceof UpdateSelectedSlotC2SPacket s) {
            slotThisTick = true;
            lastSentSlot = s.getSelectedSlot();
        } else if (isAction(pk)) {
            actionThisTick = true;
        }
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
