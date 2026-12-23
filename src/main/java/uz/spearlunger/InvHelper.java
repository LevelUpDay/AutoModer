package uz.spearlunger;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.slot.SlotActionType;

/**
 * Inventar <-> hotbar almashtirish. Ko'p serverlar inventar ochilmasdan qilingan bosishlarni qaytaradi, shuning
 * uchun (Anti-cheat: "Inventarni ochib olish") vanilla'dagidek qilinadi: E (inventar ochiladi), raqam tugmasi
 * (SWAP), inventar yopiladi - yopish paketi serverga ketadi.
 */
public final class InvHelper {
    /** O'zimiz ochgan inventarni necha tickdan keyin yopamiz (-1 = ochmaganmiz). */
    private static int closeIn = -1;
    private static InventoryScreen ours = null;
    private static int openTicks = 0;

    private InvHelper() {}

    /** invSlot: PlayerScreenHandler slot raqami (9-35 inventar), hotbar: 0-8. */
    public static void swap(MinecraftClient c, ClientPlayerEntity p, int invSlot, int hotbar) {
        click(c, p, invSlot, hotbar, SlotActionType.SWAP);
    }

    /** Shift + bosish (QUICK_MOVE) - masalan kiyilgan zirhni inventarga olish (slot 5-8 = zirh). */
    public static void quickMove(MinecraftClient c, ClientPlayerEntity p, int slot) {
        click(c, p, slot, 0, SlotActionType.QUICK_MOVE);
    }

    /** Ctrl+Q dagidek: slotdagi butun to'plamni yerga tashlash. */
    public static void drop(MinecraftClient c, ClientPlayerEntity p, int slot) {
        click(c, p, slot, 1, SlotActionType.THROW);
    }

    /** Modullar oxirgi marta shu slotga (0-8 hotbar, 40 chap qo'l) qachon tekkan (o'yinchi yoshi) - Auto Refill uchun. */
    private static final int[] touched = new int[41];

    /** Oxirgi ticks tick ichida biror modul shu slotdagi narsani almashtirganmi. */
    public static boolean touched(ClientPlayerEntity p, int slot, int ticks) {
        int ago = p.age - touched[slot];
        return touched[slot] != 0 && ago >= 0 && ago < ticks;
    }

    private static void click(MinecraftClient c, ClientPlayerEntity p, int slot, int button, SlotActionType type) {
        if (type == SlotActionType.SWAP && button < 41) touched[button] = p.age;
        if (slot >= 36 && slot < 45) touched[slot - 36] = p.age;
        if (slot == 45) touched[40] = p.age;
        Config.AntiCheat ac = Config.get().ac();
        if (ac.openInventory && c.currentScreen == null) {
            // E: inventar ochiladi va bir necha tick ochiq turadi (ko'rinadi)
            ours = new InventoryScreen(p);
            c.setScreen(ours);
            closeIn = Math.max(0, ac.invShowTicks);
        } else if (ours != null && c.currentScreen == ours) {
            closeIn = Math.max(closeIn, Math.max(0, ac.invShowTicks));   // yana narsa olinyapti - ochiq tursin
        }
        PacketGate.click(() -> c.interactionManager.clickSlot(p.playerScreenHandler.syncId, slot, button, type, p));
        if (closeIn == 0) close(c);
    }

    /** Ketma-ket ko'p bosishdan oldin inventarni ochadi. true = bosish mumkin (ochilganiga kamida 2 tick bo'ldi). */
    public static boolean open(MinecraftClient c, ClientPlayerEntity p) {
        if (!Config.get().ac().openInventory || c.currentScreen instanceof InventoryScreen && c.currentScreen != ours) return true;
        if (ours == null || c.currentScreen != ours) {
            ours = new InventoryScreen(p);
            c.setScreen(ours);
            openTicks = 0;
            closeIn = 10;
            return false;
        }
        return openTicks >= 2;
    }

    /** O'zimiz ochgan inventar kamida shuncha tick ochiq tursin. */
    public static void keepOpen(int ticks) {
        if (closeIn >= 0) closeIn = Math.max(closeIn, ticks);
    }

    /** Haqiqiy (o'yinchi ochgan) oyna ochiqmi - modul o'zi ochgan inventar hisobga olinmaydi. */
    public static boolean screenOpen(MinecraftClient c) {
        return c.currentScreen != null && c.currentScreen != ours;
    }

    /** Har tick (END_CLIENT_TICK): vaqti kelsa o'zimiz ochgan inventarni yopamiz. */
    public static void tick(MinecraftClient c) {
        if (closeIn < 0) return;
        if (ours == null || c.currentScreen != ours) {   // o'yinchi o'zi yopdi yoki boshqa oyna ochildi
            ours = null;
            closeIn = -1;
            return;
        }
        openTicks++;
        if (--closeIn <= 0) close(c);
    }

    private static void close(MinecraftClient c) {
        // close() yopish paketini ham yuboradi (vanilla E bilan yopgandek)
        if (ours != null && c.currentScreen == ours) ours.close();
        ours = null;
        closeIn = -1;
    }

    /** Olingan narsani eski joyiga qaytarish kerakmi (Anti-cheat: "Joyiga qaytarish"). */
    public static boolean returnItems() {
        return Config.get().ac().returnItems;
    }

    /**
     * Hotbar slotini almashtiradi VA serverga xabar beradi (UpdateSelectedSlotC2SPacket) - xuddi raqam tugmasini
     * bosgandek. setSelectedSlot() yolg'iz o'zi faqat mahalliy (client) holatni o'zgartiradi: shu paket yuborilmasa
     * server hamon eski slot tanlangan deb biladi va siz "qo'lingizda yo'q" narsani ishlatganingizni ko'radi - bu
     * anti-cheat tomonidan ban sababi bo'lishi mumkin. Barcha modullar hotbar slotini almashtirishdan oldin (va
     * keyin eski slotga qaytarishda ham) shu metoddan foydalanishi kerak, to'g'ridan-to'g'ri
     * `getInventory().setSelectedSlot(...)` emas.
     */
    public static void select(ClientPlayerEntity p, int slot) {
        if (slot < 0 || slot >= 9 || p.getInventory().getSelectedSlot() == slot) return;
        p.getInventory().setSelectedSlot(slot);
        p.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
    }
}
