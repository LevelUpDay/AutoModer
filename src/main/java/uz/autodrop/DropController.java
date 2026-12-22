package uz.autodrop;

import uz.friends.Friends;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import uz.autobridge.AutoBridgeClient;
import uz.autolibrarian.LibrarianConfig;
import uz.autoorder.AutoOrderClient;
import uz.autopvp.PvpConfig;
import uz.playerchase.PlayerChaseClient;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Lang;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Auto Drop: ro'yxatdagi narsalarni inventarni ochib, Ctrl+Q dagidek butun to'plam qilib tashlaydi. Tashlangan narsa
 * qaytib yig'ilib qolsa, dam olish vaqti har safar ikki barobar uzayadi - bir joyda tashlab-yig'ib turmasin.
 */
public class DropController {
    private final Random rng = new Random();
    private int wait = 20, dropped = 0, back = 1, sinceDrop = 9999;
    private boolean working = false;
    /** Oxirgi tashlashda ketgan turlar. */
    private final Set<String> last = new HashSet<>();

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        DropConfig cfg = DropConfig.get();
        while (AutoDropClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            DropConfig.save();
            if (p != null) p.sendMessage(Text.literal(cfg.enabled ? "§aAuto Drop: ON" : "§cAuto Drop: OFF"), true);
        }
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive() || p.isSpectator() || p.isCreative()
                || !cfg.enabled || cfg.items.isEmpty()) {
            working = false;
            return;
        }
        sinceDrop++;
        if (wait > 0) wait--;
        if (InvHelper.screenOpen(c) || !working && c.currentScreen != null) {   // o'yinchi yoki boshqa modul inventarda
            if (working) finish(p, cfg);
            wait = Math.max(wait, 20);
            return;
        }
        if (wait > 0) return;
        int slot = next(p, cfg);
        if (!working) {
            if (slot < 0 || cfg.whenFull && p.getInventory().getEmptySlot() >= 0 || busy(c, p, cfg)) return;
            boolean again = sinceDrop < 20 * cfg.pause * back + 100 && last.contains(id(p.playerScreenHandler.getSlot(slot).getStack()));
            back = again ? Math.min(16, back * 2) : 1;
            working = true;
            dropped = 0;
            last.clear();
        }
        if (slot < 0) {
            finish(p, cfg);
            return;
        }
        if (!InvHelper.open(c, p)) return;
        ItemStack s = p.playerScreenHandler.getSlot(slot).getStack();
        dropped += s.getCount();
        last.add(id(s));
        InvHelper.drop(c, p, slot);
        wait = Math.max(1, cfg.delay) + rng.nextInt(3);
        InvHelper.keepOpen(wait + 4);
    }

    private void finish(ClientPlayerEntity p, DropConfig cfg) {
        working = false;
        sinceDrop = 0;
        wait = 20 * cfg.pause * back;
        if (cfg.messages && dropped > 0) p.sendMessage(Text.literal("§aAuto Drop: §f" + dropped + Lang.t(" ta tashlandi")), true);
    }

    private static boolean busy(MinecraftClient c, ClientPlayerEntity p, DropConfig cfg) {
        if (p.isUsingItem() || c.options.useKey.isPressed() || c.options.attackKey.isPressed() || p.isGliding() || !p.isOnGround()
                || PvpConfig.get().enabled || LibrarianConfig.get().enabled || AutoOrderClient.CONTROLLER.busy()
                || AutoBridgeClient.CONTROLLER.busy() || PlayerChaseClient.CONTROLLER.busy()) return true;
        if (cfg.calm) for (PlayerEntity e : c.world.getPlayers()) {
            if (e != p && e.isAlive() && !e.isSpectator() && !p.isTeammate(e) && !Friends.is(e) && e.distanceTo(p) < 12) return true;
        }
        return false;
    }

    private static String id(ItemStack s) { return Registries.ITEM.getId(s.getItem()).toString(); }

    /** Keyingi tashlanadigan slot (PlayerScreenHandler raqami: 9-35 inventar, 36-44 hotbar) yoki -1. */
    private static int next(ClientPlayerEntity p, DropConfig cfg) {
        Map<String, Integer> seen = new HashMap<>();
        // hotbar'dagilar oldin sanaladi: qoldiriladigani o'sha yerdagisi bo'lsin
        for (int i = 44; i >= 9; i--) {
            ItemStack s = p.playerScreenHandler.getSlot(i).getStack();
            if (s.isEmpty() || !cfg.items.contains(id(s)) || cfg.protect && valuable(s)) continue;
            if (seen.merge(id(s), 1, Integer::sum) <= cfg.keep) continue;
            if (i < 36 || cfg.hotbar) return i;
        }
        return -1;
    }

    private static boolean valuable(ItemStack s) {
        ContainerComponent in = s.get(DataComponentTypes.CONTAINER);
        return s.hasEnchantments() || s.contains(DataComponentTypes.CUSTOM_NAME) || in != null && in.iterateNonEmpty().iterator().hasNext();
    }
}
