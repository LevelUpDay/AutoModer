package uz.autovault;

import uz.spearlunger.Lang;
import net.minecraft.block.BlockState;
import net.minecraft.block.VaultBlock;
import net.minecraft.block.entity.VaultBlockEntity;
import net.minecraft.block.enums.VaultState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Rotations;
import uz.spearlunger.mixin.VaultSharedDataAccessor;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Auto Vault: yonidagi vault'ga qarab, kalitni qo'lida ushlab turadi va ichida ro'yxatdagi item ko'ringandagina
 * kalitni tiqadi (oddiy o'ng tugma, bir marta - natijasini kutadi).
 *
 * Vault ichidagi item serverda har 20 tickda almashadi va block entity orqali clientga keladi. Diqqat: vanilla'da
 * mukofot ko'rinib turgan itemdan mustaqil tanlanadi; ko'ringani tushishi server plaginiga bog'liq.
 */
public class VaultController {
    /** Vanilla: ko'rinadigan item shuncha tickda bir almashadi. */
    private static final int CYCLE = 20;
    /** Shuncha tick almashmasa - item qotib turadigan (server o'zi qo'ygan) vault, almashishini kutmaymiz. */
    private static final int STATIC_AFTER = 60;
    private static final int MAX_FAILS = 3;
    private static final int SKIP_TICKS = 1200;
    /** Vault yo'qolgach shuncha tickdan keyin slot/kalit joyiga qaytadi. */
    private static final int RELEASE_AFTER = 40;

    private final Random rng = new Random();
    private final Map<BlockPos, Long> skipUntil = new HashMap<>();
    private long ticks = 0;
    private ClientWorld world = null;

    private BlockPos target = null;
    private int aimedTicks = 0;

    // ko'rinayotgan item
    private ItemStack shown = ItemStack.EMPTY;
    private int shownTicks = 0;
    /** Item vault faol paytda almashganini ko'rdik (aks holda oldingi ochilishdan qolgan bo'lishi mumkin). */
    private boolean fresh = false;
    private int reaction = 0;

    // tiqilgan kalit natijasini kutish
    private int waitTicks = 0;
    private int keysBefore = 0;
    private Item usedKey = null;
    private String wanted = "";
    private int fails = 0;

    // qo'lga olish va joyiga qaytarish
    private int originalSlot = -1;
    private int[] borrowed = null;
    private int idleTicks = 0;

    private String status = null;

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        VaultConfig cfg = VaultConfig.get();
        while (AutoVaultClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            VaultConfig.save();
            if (p != null) p.sendMessage(Text.literal(cfg.enabled ? "§aAuto Vault: ON" : "§cAuto Vault: OFF"), true);
        }
        ticks++;
        status = null;
        if (p == null || c.world == null || c.interactionManager == null || c.world != world || !p.isAlive()) {
            // boshqa dunyo yoki o'lim: inventar boshqa - hech narsani qaytarmaymiz
            world = c.world;
            forget();
            return;
        }
        if (InvHelper.screenOpen(c) || p.isSpectator()) {
            aimedTicks = 0;
            return;
        }
        if (!cfg.enabled) {
            setTarget(null);
            skipUntil.clear();
            release(c, p);
            return;
        }
        if (waitTicks > 0) checkResult(p, cfg);

        if (target == null || !keep(c.world, p, cfg, target)) setTarget(findVault(c.world, p, cfg));
        if (target == null) {
            status = Lang.t("vault yo'q");
            if (++idleTicks >= RELEASE_AFTER) release(c, p);
            return;
        }
        idleTicks = 0;
        BlockState st = c.world.getBlockState(target);
        trackShown(c.world, st);

        // ---- kalit oldindan qo'lda turadi: item ko'ringanda faqat bosish qoladi
        int key = findKey(p, cfg, st.get(VaultBlock.OMINOUS));
        if (key < 0) {
            status = Lang.t("kalit yo'q");
            aimedTicks = 0;
            return;
        }
        boolean ready = holdKey(c, p, key);

        // ---- vault'ga qarab turish
        Vec3d eye = p.getEyePos(), center = Vec3d.ofCenter(target);
        boolean aimed = Rotations.turn(p, Rotations.yawTo(eye, center), Rotations.pitchTo(eye, center), 3.0f);
        aimedTicks = aimed && ready ? aimedTicks + 1 : 0;

        if (waitTicks > 0) {
            status = Lang.t("natija kutilmoqda");
            return;
        }
        status = shown.isEmpty() ? Lang.t("kutilmoqda") : Lang.t("ko'rinyapti: ") + shown.getName().getString();
        // aimedTicks: kalit ham, qarash ham serverga oldingi ticklarda yetib borgan bo'lsin
        if (aimedTicks < 3 || c.currentScreen != null || p.isUsingItem() || p.isSneaking()) return;
        if (st.get(VaultBlock.VAULT_STATE) != VaultState.ACTIVE || !matches(cfg, shown) || !onTime(p, cfg)) return;

        HitResult hr = p.raycast(p.getBlockInteractionRange(), 1.0f, false);
        if (!(hr instanceof BlockHitResult bhr) || hr.getType() != HitResult.Type.BLOCK
                || !bhr.getBlockPos().equals(target)) return;
        insert(c, p, bhr);
    }

    // ------------------------------------------------------------ kalitni tiqish
    private void insert(MinecraftClient c, ClientPlayerEntity p, BlockHitResult hit) {
        usedKey = p.getMainHandStack().getItem();
        keysBefore = count(p, usedKey);
        wanted = shown.getName().getString();
        waitTicks = CYCLE + pingTicks(p);
        ActionResult r = c.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit);
        // vanilla kabi: vault'da qo'lni server silkitadi (SUCCESS_SERVER), ortiqcha paket yubormaymiz
        if (r instanceof ActionResult.Success s && s.swingSource() == ActionResult.SwingSource.CLIENT) {
            p.swingHand(Hand.MAIN_HAND);
        }
    }

    private void checkResult(ClientPlayerEntity p, VaultConfig cfg) {
        if (count(p, usedKey) < keysBefore) {
            waitTicks = 0;
            fails = 0;
            if (cfg.messages) p.sendMessage(Text.literal(Lang.t("§aAuto Vault: kalit tiqildi - §f") + wanted), true);
            return;
        }
        if (--waitTicks > 0 || target == null) return;
        // kalit ketmadi: server qabul qilmadi - behuda bosavermaymiz
        if (++fails >= MAX_FAILS) {
            skipUntil.put(target, ticks + SKIP_TICKS);
            if (cfg.messages) {
                p.sendMessage(Text.literal(Lang.t("§eAuto Vault: vault kalitni qabul qilmayapti - 1 daqiqa tegilmaydi")), true);
            }
        }
    }

    /** Item ko'ringaniga yetarli vaqt o'tdimi va kalit serverga yetguncha almashib ketmaydimi. */
    private boolean onTime(ClientPlayerEntity p, VaultConfig cfg) {
        if (!fresh) return shownTicks >= STATIC_AFTER;
        if (shownTicks < reaction) return false;
        return !cfg.pingCheck || shownTicks % CYCLE + pingTicks(p) + 1 < CYCLE;
    }

    private void trackShown(ClientWorld w, BlockState st) {
        ItemStack now = w.getBlockEntity(target) instanceof VaultBlockEntity be
                ? be.getSharedData().getDisplayItem() : ItemStack.EMPTY;
        if (st.get(VaultBlock.VAULT_STATE) != VaultState.ACTIVE) {
            // ochilayotganda chiqayotgan mukofot ko'rinadi - u hisobga olinmaydi
            shown = now;
            shownTicks = 0;
            fresh = false;
        } else if (!ItemStack.areEqual(shown, now)) {
            shown = now;
            shownTicks = 0;
            fresh = true;
            VaultConfig cfg = VaultConfig.get();
            reaction = Math.max(0, cfg.delay) + rng.nextInt(Math.max(0, cfg.randomDelay) + 1);
        } else {
            shownTicks++;
        }
    }

    // ------------------------------------------------------------ vault tanlash
    private void setTarget(BlockPos pos) {
        if (pos == null ? target == null : pos.equals(target)) return;
        target = pos;
        aimedTicks = 0;
        shown = ItemStack.EMPTY;
        shownTicks = 0;
        fresh = false;
        waitTicks = 0;
        fails = 0;
        if (pos != null && world.getBlockEntity(pos) instanceof VaultBlockEntity be) {
            shown = be.getSharedData().getDisplayItem();   // qachon chiqqani noma'lum - keyingi almashishni kutamiz
        }
    }

    /** Hozirgi nishonda qolamizmi (kalit tiqilgan bo'lsa natijasi ma'lum bo'lguncha qolamiz). */
    private boolean keep(ClientWorld w, ClientPlayerEntity p, VaultConfig cfg, BlockPos pos) {
        if (waitTicks > 0 && w.getBlockState(pos).getBlock() instanceof VaultBlock) return visible(w, p, pos);
        return usable(w, p, cfg, pos);
    }

    /** Pritseldagi vault, bo'lmasa kaliti bor eng yaqini, u ham bo'lmasa shunchaki eng yaqini. */
    private BlockPos findVault(ClientWorld w, ClientPlayerEntity p, VaultConfig cfg) {
        skipUntil.values().removeIf(t -> t <= ticks);
        BlockPos me = BlockPos.ofFloored(p.getEyePos());
        int r = (int) Math.ceil(p.getBlockInteractionRange());
        BlockPos looked = p.raycast(p.getBlockInteractionRange(), 1.0f, false) instanceof BlockHitResult b
                ? b.getBlockPos() : null;
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.iterate(me.add(-r, -r, -r), me.add(r, r, r))) {
            BlockState st = w.getBlockState(pos);
            if (!(st.getBlock() instanceof VaultBlock) || !usable(w, p, cfg, pos)) continue;
            double score = p.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos));
            if (findKey(p, cfg, st.get(VaultBlock.OMINOUS)) < 0) score += 10000;
            if (pos.equals(looked)) score -= 1000;
            if (score < bestScore) {
                bestScore = score;
                best = pos.toImmutable();
            }
        }
        return best;
    }

    private boolean usable(ClientWorld w, ClientPlayerEntity p, VaultConfig cfg, BlockPos pos) {
        BlockState st = w.getBlockState(pos);
        if (!(st.getBlock() instanceof VaultBlock) || st.get(VaultBlock.VAULT_STATE) != VaultState.ACTIVE) return false;
        if (!(st.get(VaultBlock.OMINOUS) ? cfg.ominous : cfg.normal)) return false;
        if (skipUntil.getOrDefault(pos, 0L) > ticks) return false;
        if (!(w.getBlockEntity(pos) instanceof VaultBlockEntity be)) return false;
        // ulanganlar ichida biz yo'q, boshqalar bor = biz bu vault'ni allaqachon ochganmiz (bo'sh = noma'lum)
        Set<UUID> connected = ((VaultSharedDataAccessor) (Object) be.getSharedData()).autovault$getConnectedPlayers();
        if (!connected.isEmpty() && !connected.contains(p.getUuid())) return false;
        return visible(w, p, pos);
    }

    /** Vault markaziga to'siqsiz yeta olamizmi. */
    private static boolean visible(ClientWorld w, ClientPlayerEntity p, BlockPos pos) {
        Vec3d eye = p.getEyePos(), center = Vec3d.ofCenter(pos);
        BlockHitResult hit = w.raycast(new RaycastContext(eye, center, RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE, p));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)
                && eye.distanceTo(hit.getPos()) <= p.getBlockInteractionRange() - 0.1;
    }

    // ------------------------------------------------------------ kalit
    private static boolean matches(VaultConfig cfg, ItemStack s) {
        return !s.isEmpty() && cfg.items.contains(Registries.ITEM.getId(s.getItem()).toString());
    }

    /** Kalit sloti (0-8 hotbar, 9-35 inventar), -1 = yo'q. Avval trial key, keyin qo'shimcha kalitlar. */
    private static int findKey(ClientPlayerEntity p, VaultConfig cfg, boolean ominous) {
        Item vanilla = ominous ? Items.OMINOUS_TRIAL_KEY : Items.TRIAL_KEY;
        int selected = p.getInventory().getSelectedSlot();
        int end = cfg.fromInventory ? 36 : 9;
        int extra = -1;
        for (int n = -1; n < end; n++) {
            int i = n < 0 ? selected : n;   // qo'ldagisi birinchi - keraksiz almashtirmaymiz
            ItemStack s = p.getInventory().getStack(i);
            if (s.isEmpty()) continue;
            if (s.isOf(vanilla)) return i;
            if (extra < 0 && cfg.extraKeys.contains(Registries.ITEM.getId(s.getItem()).toString())) extra = i;
        }
        return extra;
    }

    /** Kalitni qo'lga oladi. true = allaqachon qo'lda. */
    private boolean holdKey(MinecraftClient c, ClientPlayerEntity p, int key) {
        int selected = p.getInventory().getSelectedSlot();
        if (key == selected) return true;
        if (originalSlot < 0) originalSlot = selected;
        if (key < 9) {
            InvHelper.select(p, key);
            return false;
        }
        // inventardan: oldingi olingan joyga, bo'lmasa bo'sh hotbar slotiga, bo'lmasa qo'ldagi slotga
        int hb = selected;
        if (borrowed != null) {
            hb = borrowed[1];
        } else {
            for (int i = 0; i < 9; i++) {
                if (p.getInventory().getStack(i).isEmpty()) {
                    hb = i;
                    break;
                }
            }
        }
        InvHelper.swap(c, p, key, hb);
        if (borrowed == null) borrowed = new int[] {key, hb};
        return false;
    }

    /** Olingan kalitni va tanlangan slotni joyiga qaytaradi. */
    private void release(MinecraftClient c, ClientPlayerEntity p) {
        if (borrowed != null && InvHelper.returnItems()) InvHelper.swap(c, p, borrowed[0], borrowed[1]);
        if (originalSlot >= 0) InvHelper.select(p, originalSlot);
        borrowed = null;
        originalSlot = -1;
        idleTicks = 0;
    }

    private void forget() {
        target = null;
        waitTicks = 0;
        fails = 0;
        aimedTicks = 0;
        idleTicks = 0;
        borrowed = null;
        originalSlot = -1;
        skipUntil.clear();
    }

    private static int count(ClientPlayerEntity p, Item item) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s.isOf(item)) n += s.getCount();
        }
        return n;
    }

    /** Borib-kelish vaqti (tick). */
    private static int pingTicks(ClientPlayerEntity p) {
        PlayerListEntry e = p.networkHandler.getPlayerListEntry(p.getUuid());
        return e == null ? 0 : (int) Math.ceil(Math.max(0, e.getLatency()) / 50.0);
    }

    public String hudLine() {
        VaultConfig cfg = VaultConfig.get();
        if (!cfg.enabled || !cfg.hud || status == null) return null;
        return "§6Auto Vault: §f" + status;
    }
}
