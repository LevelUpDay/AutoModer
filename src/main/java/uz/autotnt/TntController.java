package uz.autotnt;

import uz.friends.Friends;
import uz.spearlunger.Lang;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ChargedProjectilesComponent;
import net.minecraft.item.BowItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;
import uz.spearlunger.Config;
import uz.autocpvp.Blast;
import uz.spearlunger.Guard;
import uz.spearlunger.PacketGate;
import uz.spearlunger.TargetMotion;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Rotations;
import uz.spearlunger.gui.Module;
import uz.spearlunger.gui.ModuleScreen;
import uz.spearlunger.gui.Modules;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Nishon rejimi (tugma yoki Auto PvP): yaqindagi dushman oyog'iga o'zi rail + cart qo'yib portlatadi.
 * Qo'l rejimi: rail (sariq/oddiy/detector - farqi yo'q) qo'lda, o'ng tugmani yerga qarab bosib turasiz -
 * rail qo'yilgani bilanoq (vanilla UseBlockCallback) o'zi TNT minecart qo'yadi, kerak bo'lsa yo'liga olov
 * qo'yadi va (kamonda Flame bo'lmasa) kamondan otib yoqadi - hammasi portlagunga qadar. O'ng tugmani
 * qo'yib yuborsangiz, hali bajarilmagan qadamlar (joylashtirish/otish) bekor qilinadi - faqat
 * qarz olingan narsalar joyiga qaytariladi.
 */
public class TntController {

    /** true = qadam tugadi, false = kutish (keyingi tickda yana urinadi). */
    private interface Step { boolean run(); }

    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private int cooldown = 0;
    /** true bo'lganda qolgan qadamlar haqiqiy amal (qo'yish/otish) bajarmasdan, faqat tozalab o'tadi. */
    private boolean aborting = false;

    // qo'lda qo'yilgan rail
    private boolean internal = false;     // o'zimiz blok qo'yayotganimizda callback'ni e'tiborsiz qoldiramiz
    private BlockPos pendingRail = null;
    private int pendingTicks = 0;
    private boolean drawing = false;      // kamonni o'zimiz tortib turibmiz (useKey bosilgan, ignition uchun)

    /** Hozir rail/minecart/yoqish bajarilyapti - Bow Aim kabi modullar kameraga tegmasin. */
    public boolean busy() {
        return !steps.isEmpty() || pendingRail != null || drawing;
    }

    // ------------------------------------------------------------ tick
    public void tick(MinecraftClient client) {
        ClientPlayerEntity p = client.player;
        if (p == null || client.world == null || client.interactionManager == null) {
            if (drawing) client.options.useKey.setPressed(false);
            drawing = false;
            pendingRail = null;
            steps.clear();
            aborting = false;
            return;
        }
        AutoTntConfig cfg = AutoTntConfig.get();

        while (AutoTntClient.keyProfile.wasPressed()) {
            cfg.active = (cfg.active + 1) % cfg.profiles.length;
            AutoTntConfig.save();
            say(p, Lang.t("§bProfil: ") + (cfg.active + 1) + "/" + cfg.profiles.length, true);
        }
        while (AutoTntClient.keySettings.wasPressed()) {
            Module m = Modules.byName("Auto TNT Cart");
            if (client.currentScreen == null && m != null) client.setScreen(new ModuleScreen(m, null));
        }
        while (AutoTntClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            AutoTntConfig.save();
            say(p, cfg.enabled ? "§aAuto TNT Cart: ON" : "§cAuto TNT Cart: OFF", true);
        }
        while (AutoTntClient.keyTarget.wasPressed()) {
            if (!cfg.enabled || client.currentScreen != null) continue;
            LivingEntity t = aimed(client, p);
            String err = t == null ? Lang.t("yaqinda o'yinchi yo'q") : attack(client, p, t, cfg.p().maxSelf, true);
            if (err != null) {
                say(p, "§cAuto TNT: " + err, true);
                bad(p);
            }
        }
        if (!cfg.enabled && !auto) {
            pendingRail = null;
            if (!steps.isEmpty()) cancelSteps();
            if (drawing) {
                client.options.useKey.setPressed(false);
                drawing = false;
            }
        }

        // O'ng tugma qo'yib yuborilsa - hali bajarilmagan qadamlar (joylashtirish/otish) bekor qilinadi.
        // Haqiqiy (fizik) sichqoncha holatini tekshiramiz - o'zimiz useKey'ni mantiqan false/true qilib
        // qo'yganimiz (flint/kamonni avtomatik boshqarish uchun) bunga ta'sir qilmaydi.
        boolean rightDown = rightMouseHeld(client) || drawing || auto;
        if (!rightDown) {
            if (pendingRail != null) pendingRail = null;
            if (!steps.isEmpty()) abortSteps(p);
        }

        if (pendingRail != null && steps.isEmpty()) {
            if (client.world.getBlockState(pendingRail).isIn(BlockTags.RAILS)) {
                BlockPos rp = pendingRail;
                pendingRail = null;
                String err = planManual(client, p, rp);
                if (err != null) {
                    say(p, "§cAuto TNT: " + err, false);
                    bad(p);
                }
            } else if (++pendingTicks > 10) {
                pendingRail = null;
            }
        }

        runSteps(cfg.p());
    }

    /** Modul o'chirilganda: qolgan qadamlarni (tayyor bo'lmasa ham) bitta-bitta ishga tushirib tugatamiz -
     *  shunda ularning oxiridagi "inventarni joyiga qaytarish" qadami ham ishlaydi, borrow qilingan narsa
     *  hotbar'da osilib qolmaydi. Haqiqiy portlatish/joylashtirish bajarilmasligi mumkin - bu kutilgan holat. */
    private void cancelSteps() {
        int guard = 0;
        while (!steps.isEmpty() && guard++ < 200) {
            steps.poll().run();
        }
    }

    /** O'ng tugma qo'yib yuborilganda: haqiqiy amal (qo'yish/otish) bajarmasdan, faqat qarz olingan
     *  narsalarni joyiga qaytaramiz va tanlangan slotni qaytaramiz - "aborting" flagini qadamlarning o'zi
     *  tekshiradi (addUse/addFire/WaitCartStep/BowShotStep). */
    private void abortSteps(ClientPlayerEntity p) {
        aborting = true;
        try {
            cancelSteps();
        } finally {
            aborting = false;
        }
        say(p, Lang.t("§7Auto TNT: to'xtatildi (mishka qo'yib yuborildi)."), true);
    }

    private void runSteps(AutoTntConfig.Profile cf) {
        if (steps.isEmpty()) return;
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        int n = 0;
        while (!steps.isEmpty() && n++ < 60) {
            if (!steps.peek().run()) return;   // kutish kerak
            steps.poll();
            cooldown = Math.max(0, cf.delayTicks);
            if (cooldown > 0) break;
        }
    }

    // ------------------------------------------------------------ rail rejimi
    /** O'yinchi rail qo'yganda (UseBlockCallback, o'ng tugmani yerga qarab bosib turganda). Rail haqiqatan
     *  paydo bo'lgach tick() ishga tushiradi. Qanaqa rail bo'lishi farqi yo'q (oddiy/powered/detector). */
    public ActionResult onUseBlock(PlayerEntity player, World world, Hand hand, BlockHitResult hit) {
        if (internal || !(player instanceof ClientPlayerEntity p)) return ActionResult.PASS;
        AutoTntConfig cfg = AutoTntConfig.get();
        if (!cfg.enabled || !steps.isEmpty()) return ActionResult.PASS;
        if (!p.getStackInHand(hand).isIn(ItemTags.RAILS)) return ActionResult.PASS;
        BlockPos pos = hit.getBlockPos();
        if (!world.getBlockState(pos).isReplaceable()) pos = pos.offset(hit.getSide());
        pendingRail = pos;
        pendingTicks = 0;
        return ActionResult.PASS;
    }

    // ------------------------------------------------------------ yoqish usuli
    /** TNT minecart'ni vanilla'da faqat shular portlatadi: yonayotgan o'q yoki tok berilgan activator rail. */
    private enum Shot { CROSSBOW, FLAME_BOW, BOW, REDSTONE }

    private static final Predicate<ItemStack> FIRE = s -> s.isOf(Items.FLINT_AND_STEEL) || s.isOf(Items.FIRE_CHARGE);
    private static final Predicate<ItemStack> FLAME = s -> s.isOf(Items.BOW) && hasEnchant(s, "flame");
    private static final Predicate<ItemStack> LOADED = s -> {
        ChargedProjectilesComponent cp = s.isOf(Items.CROSSBOW) ? s.get(DataComponentTypes.CHARGED_PROJECTILES) : null;
        return cp != null && !cp.isEmpty() && cp.getProjectiles().get(0).isIn(ItemTags.ARROWS);
    };
    /** Bitta qadam bajarilmadi - qolgan haqiqiy amallar o'tkazib yuboriladi, narsalar joyiga qaytadi. */
    private boolean broken = false;
    /** Nishon rejimi (tugma yoki Auto PvP): o'ng tugma bosib turilishi shart emas. */
    private boolean auto = false;
    private boolean useInv = true;

    private boolean skip() { return aborting || broken; }

    private boolean have(ClientPlayerEntity p, Predicate<ItemStack> item) {
        for (int i = 0; i < (useInv ? 36 : 9); i++) if (item.test(p.getInventory().getStack(i))) return true;
        return false;
    }

    /** Bor narsalar bilan mumkin bo'lgan usullar, tezidan boshlab. */
    private List<Shot> shots(ClientPlayerEntity p, AutoTntConfig.Profile cf, boolean activator) {
        int mode = Math.floorMod(cf.ignition, 4);
        List<Shot> l = new ArrayList<>();
        boolean fire = have(p, FIRE);
        if ((mode == 0 || mode == 2) && fire && have(p, LOADED)) l.add(Shot.CROSSBOW);
        if (mode < 2 && arrows(p) && have(p, FLAME)) l.add(Shot.FLAME_BOW);
        if (mode < 2 && arrows(p) && fire && have(p, s -> s.isOf(Items.BOW))) l.add(Shot.BOW);
        if ((mode == 0 || mode == 3) && activator && have(p, s -> s.isOf(Items.REDSTONE_BLOCK))) l.add(Shot.REDSTONE);
        return l;
    }

    private static boolean arrows(ClientPlayerEntity p) {
        if (p.getAbilities().creativeMode || p.getOffHandStack().isIn(ItemTags.ARROWS)) return true;
        for (int i = 0; i < 36; i++) if (p.getInventory().getStack(i).isIn(ItemTags.ARROWS)) return true;
        return false;
    }

    /** O'q tezligi portlashni kuchaytiradi (vanilla: 4 + tasodifiy 0..1.5 * tezlik); luck: 0.5 - o'rtacha, 1 - eng kuchlisi. */
    private static float power(Shot shot, int pull, double luck) {
        double v = shot == Shot.REDSTONE ? 0 : shot == Shot.CROSSBOW ? 3.15 : BowItem.getPullProgress(pull) * 3.0;
        return (float) (4 + 1.5 * v * luck);
    }

    private static Vec3d boom(BlockPos rail) { return Vec3d.ofBottomCenter(rail).add(0, 0.0625, 0); }

    /** Shu portlash bizga ortiqcha zarar beradimi: limit (yarim yurak, 0 = faqat o'ldirmasa bas). Totem bo'lsa o'lim hisobga olinmaydi. */
    private static boolean tooRisky(ClientWorld w, ClientPlayerEntity p, BlockPos rail, Shot shot, int limit) {
        int pull = Math.max(4, AutoTntConfig.get().bowPullTicks);
        if (limit > 0 && Blast.damage(w, boom(rail), p, power(shot, pull, 0.5)) > limit) return true;
        float d = Blast.damage(w, boom(rail), p, power(shot, pull, 1));
        return !p.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING) && d >= p.getHealth() + p.getAbsorptionAmount() - 1;
    }

    /** O'q olovdan o'tishi uchun: rail'ning biz tomondagi qo'shni blokiga olov. */
    private static BlockPos fireBase(ClientWorld w, ClientPlayerEntity p, BlockPos rail, double reach) {
        Vec3d eye = p.getEyePos();
        BlockPos b = rail.down().offset(horizDir(eye.x - (rail.getX() + 0.5), eye.z - (rail.getZ() + 0.5)));
        if (!canPlaceOnTop(w, b) || p.getBoundingBox().intersects(new Box(b.up())) || eye.distanceTo(top(w, b)) > reach) return null;
        return sees(w, p, b) ? b : null;
    }

    private static boolean sees(ClientWorld w, ClientPlayerEntity p, BlockPos base) {
        Vec3d to = top(w, base), eye = p.getEyePos();
        BlockHitResult hit = w.raycast(new RaycastContext(eye, to.add(to.subtract(eye).normalize().multiply(0.1)),
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, p));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(base) && hit.getSide() == Direction.UP;
    }

    // ------------------------------------------------------------ nishon rejimi
    /** Dushman oyog'iga rail + TNT minecart qo'yib portlatadi. true = boshlandi. maxSelf - bizga eng ko'p zarar. */
    public boolean engage(MinecraftClient c, ClientPlayerEntity p, LivingEntity t, int maxSelf, boolean inventory) {
        return attack(c, p, t, maxSelf, inventory) == null;
    }

    /** Auto PvP o'chdi - boshlaganini to'xtatadi. */
    public void dismiss() {
        if (auto && MinecraftClient.getInstance().player != null && !steps.isEmpty()) cancelSteps();
    }

    private String attack(MinecraftClient c, ClientPlayerEntity p, LivingEntity t, int maxSelf, boolean inventory) {
        if (!steps.isEmpty() || c.currentScreen != null || p.isUsingItem()) return Lang.t("hozir band");
        useInv = inventory;
        AutoTntConfig cfg = AutoTntConfig.get();
        AutoTntConfig.Profile cf = cfg.p();
        if (!have(p, s -> s.isOf(Items.TNT_MINECART))) return Lang.t("TNT minecart yo'q (hotbar/inventar)");
        boolean activator = have(p, s -> s.isOf(Items.ACTIVATOR_RAIL));
        if (!have(p, s -> s.isIn(ItemTags.RAILS))) return Lang.t("rail yo'q (hotbar/inventar)");
        List<Shot> can = shots(p, cf, activator);
        if (can.isEmpty()) return Lang.t(NO_FIRE);
        // arbalet o'qi tez - portlash juda kuchli, yaqindan o'zimizni ham o'ldirishi mumkin: unda kamonga o'tamiz
        Shot shot = null;
        BlockPos spot = null;
        for (int i = 0; i < can.size() && spot == null; i++) spot = spot(c, p, t, cf, shot = can.get(i), maxSelf);
        if (spot == null) return Lang.t("mos joy yo'q (uzoq, yaqin yoki o'zingizga zarar ko'p)");
        auto = true;
        String err = planRail(c, p, spot, shot, true);
        if (err != null) auto = false;
        return err;
    }

    private static final String NO_FIRE = "yoqadigan narsa yo'q: Flame kamon, kamon/o'qlangan arbalet + flint yoki activator rail + redstone block";

    /** Dushmanga eng ko'p, bizga kam zarar beradigan katak. */
    private BlockPos spot(MinecraftClient c, ClientPlayerEntity p, LivingEntity t, AutoTntConfig.Profile cf, Shot shot, int maxSelf) {
        ClientWorld w = c.world;
        Vec3d at = cf.predictTarget ? TargetMotion.predict(w, t, TargetMotion.latency(c) + cf.lookaheadTicks) : t.getEntityPos();
        double reach = Math.min(cf.reachTenths / 10.0, p.getBlockInteractionRange());
        float power = power(shot, Math.max(4, AutoTntConfig.get().bowPullTicks), 0.5);
        Box now = t.getBoundingBox().expand(0.35), then = now.offset(at.subtract(t.getEntityPos()));
        Vec3d eye = p.getEyePos();
        BlockPos mid = BlockPos.ofFloored(at.x, at.y + 0.2, at.z), best = null;
        double most = 3;   // bundan kam zarar uchun TNT sarflamaymiz
        for (BlockPos q : BlockPos.iterate(mid.add(-2, -1, -2), mid.add(2, 1, 2))) {
            boolean rail = w.getBlockState(q).isIn(BlockTags.RAILS);
            if (!rail && !canPlaceOnTop(w, q.down())) continue;
            BlockPos b = q.toImmutable(), click = rail ? b : b.down();
            if (eye.distanceTo(top(w, click)) > reach || boom(b).distanceTo(p.getEntityPos()) < cf.minSelfDistTenths / 10.0) continue;
            if (!sees(w, p, click) || t.getBoundingBox().raycast(eye, top(w, click)).isPresent()) continue;
            if (shot != Shot.FLAME_BOW && shot != Shot.REDSTONE && fireBase(w, p, b, reach) == null) continue;
            // o'q avval odamning o'ziga tegib qolmasin: cart uning oldida yoki yonida bo'lsin
            if (shot != Shot.REDSTONE && (blocks(now, eye, b) || blocks(then, eye, b))) continue;
            if (tooRisky(w, p, b, shot, maxSelf) || cf.friendRadius > 0 && nearFriend(w, Vec3d.ofCenter(b), cf.friendRadius)) continue;
            double hurt = Blast.damage(w, boom(b).subtract(at).add(t.getEntityPos()), t, power) - 0.4 * Blast.damage(w, boom(b), p, power);
            if (hurt > most) {
                most = hurt;
                best = b;
            }
        }
        return best;
    }

    /** O'q cart'ga yetguncha shu gavdaga tegadimi. */
    private static boolean blocks(Box body, Vec3d eye, BlockPos rail) {
        Vec3d cart = boom(rail).add(0, 0.25, 0);
        return body.contains(eye) || body.raycast(eye, cart.add(eye.subtract(cart).normalize().multiply(0.5))).isPresent();
    }

    /** Tugma: pritselga eng yaqin (qo'l yetadigan) o'yinchi. */
    private LivingEntity aimed(MinecraftClient c, ClientPlayerEntity p) {
        LivingEntity best = null;
        double most = 0.3;   // ~70 gradus ichida
        for (PlayerEntity e : c.world.getPlayers()) {
            if (e == p || !e.isAlive() || e.isSpectator() || e.isCreative() || Friends.is(e) || e.distanceTo(p) > 7) continue;
            double dot = e.getBoundingBox().getCenter().subtract(p.getEyePos()).normalize().dotProduct(p.getRotationVec(1f));
            if (dot > most) {
                most = dot;
                best = e;
            }
        }
        return best;
    }

    // ------------------------------------------------------------ reja
    private String planRail(MinecraftClient c, ClientPlayerEntity p, BlockPos rail, Shot shot, boolean placeRail) {
        List<int[]> swaps = new ArrayList<>();
        String err = planRailInner(c, p, rail, shot, placeRail, swaps);
        if (err != null) {
            steps.clear();
            if (AutoTntConfig.get().restoreInventory) restoreSwaps(c, p, swaps);
        }
        return err;
    }

    /** O'yinchi qo'ygan rail. */
    private String planManual(MinecraftClient c, ClientPlayerEntity p, BlockPos rail) {
        AutoTntConfig.Profile cf = AutoTntConfig.get().p();
        useInv = true;
        auto = false;
        boolean activator = c.world.getBlockState(rail).isOf(Blocks.ACTIVATOR_RAIL);
        if (Math.floorMod(cf.ignition, 4) == 3 && !activator) return Lang.t("olov rejimi Activator: activator rail qo'ying");
        List<Shot> can = shots(p, cf, activator);
        if (can.isEmpty()) return Lang.t(NO_FIRE);
        for (Shot shot : can) if (!tooRisky(c.world, p, rail, shot, cf.maxSelf)) return planRail(c, p, rail, shot, false);
        return Lang.t("juda yaqin - portlash o'zingizga ko'p zarar beradi");
    }

    /**
     * Qadamlar: (rail) -> TNT minecart (bir nechta bo'lsa hammasi bitta rail ustiga, bittasi portlasa qolganlari ham) ->
     * kerak bo'lsa o'q yo'liga olov -> otish yoki redstone block. Cart'ni ekranda ko'rishni kutmaymiz: joyi ma'lum,
     * paketlar esa serverga tartib bilan yetadi - ping katta bo'lsa ham tez.
     */
    private String planRailInner(MinecraftClient c, ClientPlayerEntity p, BlockPos rail, Shot shot, boolean placeRail, List<int[]> swaps) {
        AutoTntConfig cfg = AutoTntConfig.get();
        AutoTntConfig.Profile cf = cfg.p();
        final Config.AntiCheat ac = Config.get().ac();
        ClientWorld w = c.world;
        final float origYaw = p.getYaw(), origPitch = p.getPitch();
        final int original = p.getInventory().getSelectedSlot();
        boolean[] reserved = new boolean[9];
        reserved[original] = true;
        broken = false;
        // o'ng tugma bosib turilsa vanilla boshqa narsani (flint, kamon) ishlatib yubormasin
        c.options.useKey.setPressed(false);

        if (cf.friendRadius > 0 && nearFriend(w, Vec3d.ofCenter(rail), cf.friendRadius)) return Lang.t("portlash joyi yaqinida do'st bor");
        double reach = Math.min(cf.reachTenths / 10.0, p.getBlockInteractionRange());
        boolean fire = shot == Shot.BOW || shot == Shot.CROSSBOW;
        final BlockPos fireAt = fire ? fireBase(w, p, rail, reach) : null;
        if (fire && fireAt == null) return Lang.t("rail oldida olov uchun joy yo'q");
        BlockPos power = null;
        if (shot == Shot.REDSTONE) {
            Direction toMe = horizDir(p.getX() - (rail.getX() + 0.5), p.getZ() - (rail.getZ() + 0.5));
            for (Direction d : new Direction[] { toMe, toMe.rotateYClockwise(), toMe.rotateYCounterclockwise() }) {
                BlockPos b = rail.down().offset(d);
                if (canPlaceOnTop(w, b) && sees(w, p, b) && !p.getBoundingBox().intersects(new Box(b.up()))) { power = b; break; }
            }
            if (power == null) return Lang.t("redstone block uchun joy yo'q");
        }

        // narsalar: avval hammasi hotbar'da bo'lsin
        final boolean needRail = placeRail && !w.getBlockState(rail).isIn(BlockTags.RAILS);
        int railSlot = -1, fireSlot = -1;
        if (needRail) {
            railSlot = ensure(c, p, swaps, shot == Shot.REDSTONE ? s -> s.isOf(Items.ACTIVATOR_RAIL) : s -> s.isIn(ItemTags.RAILS), reserved);
            if (railSlot < 0) return Lang.t("rail yo'q (hotbar/inventar)");
        }
        final int cartSlot = ensure(c, p, swaps, Items.TNT_MINECART, reserved);
        if (cartSlot < 0) return Lang.t("TNT minecart yo'q (hotbar/inventar)");
        if (fire) {
            fireSlot = ensure(c, p, swaps, FIRE, reserved);
            if (fireSlot < 0) return Lang.t(NO_FIRE);
        }
        int shotSlot = ensure(c, p, swaps, shot == Shot.CROSSBOW ? LOADED : shot == Shot.FLAME_BOW ? FLAME
                : shot == Shot.BOW ? s -> s.isOf(Items.BOW) : s -> s.isOf(Items.REDSTONE_BLOCK), reserved);
        if (shotSlot < 0) return Lang.t(NO_FIRE);

        if (needRail) {
            addUse(c, p, railSlot, rail.down());
            int[] waited = {0};
            steps.add(() -> {
                if (skip() || w.getBlockState(rail).isIn(BlockTags.RAILS)) return true;
                if (++waited[0] < 10) return false;
                give(p, "§eRail qo'yilmadi.");
                return true;
            });
        }
        int carts = Math.max(1, cf.cartCount);
        for (int i = 0; i < carts; i++) addUse(c, p, cartSlot, rail);
        if (fire) addUse(c, p, fireSlot, fireAt);
        if (shot == Shot.REDSTONE) addUse(c, p, shotSlot, power);
        else steps.add(new ShotStep(c, p, shotSlot, rail, shot == Shot.CROSSBOW, Math.max(4, cfg.bowPullTicks)));

        if (ac.restoreView) steps.add(() -> aborting || Rotations.turn(p, origYaw, origPitch));
        steps.add(() -> {
            if (cfg.restoreInventory) restoreSwaps(c, p, swaps);
            InvHelper.select(p, original);
            auto = false;
            return true;
        });
        say(p, "§aAuto TNT" + (carts > 1 ? " x" + carts : "") + " §7(" + Lang.t(shotName(shot)) + ")", true);
        ok(p);
        return null;
    }

    static String shotName(Enum<?> shot) {
        return shot == Shot.CROSSBOW ? "olov + arbalet" : shot == Shot.FLAME_BOW ? "Flame kamon" : shot == Shot.BOW ? "olov + kamon" : "activator + redstone";
    }

    /** HUD: hozir nima bilan yoqadi (yo'q bo'lsa null). */
    String ready(ClientPlayerEntity p) {
        useInv = true;
        List<Shot> can = shots(p, AutoTntConfig.get().p(), have(p, x -> x.isOf(Items.ACTIVATOR_RAIL)));
        return can.isEmpty() ? null : shotName(can.get(0));
    }

    private void give(ClientPlayerEntity p, String why) {
        broken = true;
        say(p, Lang.t(why), false);
        bad(p);
    }

    /** Cart turgan joyga kamonni qisqa tortib yoki o'qlangan arbaletdan otadi. */
    private class ShotStep implements Step {
        private final MinecraftClient c;
        private final ClientPlayerEntity p;
        private final int slot;
        private final BlockPos rail;
        private final boolean cross;
        private final int pull;
        private int phase = 0, t = 0, shots = 0;

        ShotStep(MinecraftClient c, ClientPlayerEntity p, int slot, BlockPos rail, boolean cross, int pull) {
            this.c = c; this.p = p; this.slot = slot; this.rail = rail; this.cross = cross; this.pull = pull;
        }

        @Override
        public boolean run() {
            if (skip()) {
                if (phase == 1) release();
                return true;
            }
            if (phase == 2) {   // o'q yetib borib portladimi; yo'q bo'lsa yana otamiz
                boolean there = !c.world.getEntitiesByClass(Entity.class, new Box(rail).expand(0.8), e -> e.getType() == EntityType.TNT_MINECART).isEmpty();
                if (++t < 6 + TargetMotion.latency(c)) return !there && t > 3 + TargetMotion.latency(c);
                if (!there || shots >= 3 || !arrows(p)) return true;
                phase = 0;
                t = 0;
            }
            List<Entity> found = c.world.getEntitiesByClass(Entity.class, new Box(rail).expand(0.8), e -> e.getType() == EntityType.TNT_MINECART);
            Vec3d target = found.isEmpty() ? boom(rail).add(0, 0.25, 0) : found.get(0).getBoundingBox().getCenter().add(0, -0.1, 0);
            int use = phase == 1 ? Math.max(pull, p.getItemUseTime()) : pull;
            float[] aim = bowAim(p.getEyePos(), target, cross ? 3.15 : BowItem.getPullProgress(use) * 3.0);
            boolean aimed = Rotations.turn(p, aim[0], aim[1], 1.5f);
            if (phase == 0) {
                if (p.getInventory().getSelectedSlot() != slot) {   // tanlash va tortish alohida tickda
                    InvHelper.select(p, slot);
                    return false;
                }
                if (c.currentScreen != null || !PacketGate.idle()) return false;   // paketlar navbatda - tortish vaqti serverda qisqarib qolardi
                if (cross) {
                    if (!aimed || t++ == 0) {
                        if (t > 60) give(p, "§eNishonga olib bo'lmadi.");
                        return broken;
                    }
                    c.interactionManager.interactItem(p, Hand.MAIN_HAND);
                    p.swingHand(Hand.MAIN_HAND);
                    return true;
                }
                c.interactionManager.interactItem(p, Hand.MAIN_HAND);   // burilayotganda ham tortila beradi
                c.options.useKey.setPressed(true);   // aks holda vanilla kamonni darhol qo'yib yuboradi
                drawing = true;
                phase = 1;
                t = 0;
                return false;
            }
            if (!p.isUsingItem() || !p.getActiveItem().isOf(Items.BOW)) {
                if (++t <= 3) return false;
                release();
                give(p, "§eKamon tortilmadi.");
                return true;
            }
            if (p.getItemUseTime() < pull || !aimed && p.getItemUseTime() < pull + 30) return false;
            release();
            c.interactionManager.stopUsingItem(p);
            shots++;
            phase = 2;
            t = 0;
            return false;
        }

        private void release() {
            c.options.useKey.setPressed(false);
            drawing = false;
        }
    }

    /** O'qning uchish yo'lini (gravitatsiya + qarshilik) hisoblab, tegadigan blokni topadi - faqat HUD preview uchun. */
    public String preview(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null) return null;
        Vec3d vel = null;
        if (p.isUsingItem() && p.getActiveItem().isOf(Items.BOW)) {
            vel = p.getRotationVec(1.0f).multiply(BowItem.getPullProgress(p.getItemUseTime()) * 3.0);
        } else if (p.getMainHandStack().isOf(Items.CROSSBOW)) {
            ChargedProjectilesComponent cp = p.getMainHandStack().get(DataComponentTypes.CHARGED_PROJECTILES);
            if (cp != null && !cp.isEmpty()) vel = p.getRotationVec(1.0f).multiply(3.15);
        }
        if (vel == null || vel.lengthSquared() < 0.01) return null;
        Vec3d eye = p.getEyePos();
        BlockHitResult hit = simulate(c.world, p, eye, vel);
        if (hit == null) return Lang.t("§7O'q tushadigan joy: yo'q");
        BlockPos g = findGround(c.world, hit);
        if (g == null) return Lang.t("§7O'q tushadigan joy: yer yo'q");
        AutoTntConfig.Profile cf = AutoTntConfig.get().p();
        double d = eye.distanceTo(Vec3d.ofCenter(g.up()));
        String tag = d > cf.reachTenths / 10.0 ? Lang.t("§c(uzoq)") : d < cf.minSelfDistTenths / 10.0 ? Lang.t("§c(yaqin)") : "§a(OK)";
        return String.format(Lang.t("§7O'q tushadi: %.1f blok %s"), d, tag);
    }

    /** O'qning uchish yo'lini (gravitatsiya + qarshilik) hisoblab, tegadigan blokni topadi. */
    private BlockHitResult simulate(ClientWorld w, ClientPlayerEntity p, Vec3d start, Vec3d vel) {
        Vec3d pos = start, v = vel;
        for (int i = 0; i < 200; i++) {
            Vec3d next = pos.add(v);
            BlockHitResult r = w.raycast(new RaycastContext(pos, next,
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
            if (r.getType() == HitResult.Type.BLOCK) return r;
            pos = next;
            v = v.multiply(0.99).add(0, -0.05, 0);
            if (pos.y < w.getBottomY()) break;
        }
        return null;
    }

    private BlockPos findGround(ClientWorld w, BlockHitResult hit) {
        BlockPos b = hit.getBlockPos();
        if (hit.getSide() == Direction.UP) return b;
        BlockPos start = b.offset(hit.getSide());
        for (int i = 1; i <= 4; i++) {
            BlockPos g = start.down(i);
            if (w.getBlockState(g).isSideSolidFullSquare(w, g, Direction.UP)) return g;
        }
        return null;
    }

    /** O'qning tushadigan nuqtasiga qarab {yaw, pitch}ni hisoblaydi (ikki yechimdan pastroq yoyni tanlaydi). */
    private static float[] bowAim(Vec3d eye, Vec3d target, double speed) {
        float yaw = Rotations.yawTo(eye, target);
        float straight = Rotations.pitchTo(eye, target);
        double dx = target.x - eye.x, dz = target.z - eye.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        double dy = target.y - (eye.y - 0.1);   // o'q ko'zdan 0.1 pastda paydo bo'ladi
        if (dist < 0.5 || speed < 0.05) return new float[] { yaw, straight };
        float best = straight;
        double bestErr = Double.MAX_VALUE;
        for (float pitch = -60.0f; pitch <= 85.0f; pitch += 0.25f) {
            double rad = Math.toRadians(pitch);
            double vh = Math.cos(rad) * speed, vy = -Math.sin(rad) * speed;
            double x = 0, y = 0;
            for (int i = 0; i < 100 && vh > 1e-4; i++) {
                double nx = x + vh, ny = y + vy;
                if (nx >= dist) {
                    double hy = y + (ny - y) * ((dist - x) / (nx - x));
                    double err = Math.abs(hy - dy) + Math.abs(pitch - straight) * 0.002;
                    if (err < bestErr) { bestErr = err; best = pitch; }
                    break;
                }
                x = nx;
                y = ny;
                vh *= 0.99;
                vy = vy * 0.99 - 0.05;
                if (y < dy - 30) break;
            }
        }
        return new float[] { yaw, best };
    }

    // ------------------------------------------------------------ yordamchilar
    /** Sichqonchaning o'ng tugmasi haqiqatan (fizik) bosilib turgan-turmaganini tekshiradi - useKey.isPressed()
     *  biz ustidan mantiqan o'zgartirib qo'yganimiz uchun ishonchli emas. */
    private static boolean rightMouseHeld(MinecraftClient c) {
        InputUtil.Key k = KeyBindingHelper.getBoundKeyOf(c.options.useKey);
        if (k.getCode() < 0) return false;
        if (k.getCategory() == InputUtil.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(c.getWindow().getHandle(), k.getCode()) == GLFW.GLFW_PRESS;
        }
        if (k.getCategory() == InputUtil.Type.KEYSYM) {
            return InputUtil.isKeyPressed(c.getWindow(), k.getCode());
        }
        return false;
    }

    private void say(ClientPlayerEntity p, String msg, boolean actionBar) {
        if (AutoTntConfig.get().messages) p.sendMessage(Text.literal(msg), actionBar);
    }

    private void ok(ClientPlayerEntity p) {
        if (AutoTntConfig.get().sounds) p.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
    }

    private void bad(ClientPlayerEntity p) {
        if (AutoTntConfig.get().sounds) p.playSound(SoundEvents.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
    }

    /** Blokka (kerak bo'lsa avval unga silliq qarab) item ishlatish qadamlarini qo'shadi. aborting bo'lsa o'tkazib yuboradi. */
    private void addUse(MinecraftClient c, ClientPlayerEntity p, int slot, BlockPos base) {
        if (Config.get().ac().placeLook) {
            steps.add(() -> {
                if (skip()) return true;
                Vec3d point = top(c.world, base);
                Vec3d eye = p.getEyePos();
                return Rotations.turn(p, Rotations.yawTo(eye, point), Rotations.pitchTo(eye, point));
            });
        }
        int[] tries = {0};
        steps.add(() -> {
            if (skip()) return true;
            if (c.currentScreen != null) return false;
            BlockHitResult hit = new BlockHitResult(top(c.world, base), Direction.UP, base, false);
            // pritsel hali aynan shu yuzada emas (yoki juda tez) - kutamiz; umuman bo'lmasa bu qadam tashlab ketiladi
            if (!Guard.canPlace(c, p, hit)) {
                if (++tries[0] >= 25) give(p, "§ePritsel blokka tushmadi - to'xtatildi.");
                return broken;
            }
            useOnBlock(c, p, slot, base);
            return true;
        });
    }

    /** ensure() inventardan hotbar'ga ko'chirgan narsalarni joyiga qaytaradi (SWAP simmetrik). */
    private void restoreSwaps(MinecraftClient c, ClientPlayerEntity p, List<int[]> swaps) {
        for (int i = swaps.size() - 1; i >= 0; i--) {
            int[] sw = swaps.get(i);
            InvHelper.swap(c, p, sw[0], sw[1]);
        }
        swaps.clear();
    }

    private void useOnBlock(MinecraftClient c, ClientPlayerEntity p, int slot, BlockPos base) {
        InvHelper.select(p, slot);
        BlockHitResult r = new BlockHitResult(top(c.world, base), Direction.UP, base, false);
        internal = true;
        try {
            c.interactionManager.interactBlock(p, Hand.MAIN_HAND, r);
        } finally {
            internal = false;
        }
    }

    /** Blok ustki yuzasining haqiqiy markazi (rail pastak - uning ustidagi bo'shliqqa emas, o'ziga qaraymiz). */
    private static Vec3d top(ClientWorld w, BlockPos base) {
        var shape = w.getBlockState(base).getOutlineShape(w, base);
        return Vec3d.ofBottomCenter(base).add(0, shape.isEmpty() ? 1 : shape.getMax(Direction.Axis.Y), 0);
    }

    private static boolean canPlaceOnTop(ClientWorld w, BlockPos base) {
        return w.getBlockState(base).isSideSolidFullSquare(w, base, Direction.UP)
                && w.getBlockState(base.up()).isAir();
    }

    private static Direction horizDir(double x, double z) {
        return Math.abs(x) > Math.abs(z)
                ? (x > 0 ? Direction.EAST : Direction.WEST)
                : (z > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    private boolean nearFriend(ClientWorld w, Vec3d pos, double radius) {
        for (var t : w.getPlayers()) {
            if (Friends.is(t) && t.getEntityPos().distanceTo(pos) <= radius) return true;
        }
        return false;
    }

    private static int find(ClientPlayerEntity p, Predicate<ItemStack> item) {
        for (int i = 0; i < 9; i++) {
            if (item.test(p.getInventory().getStack(i))) return i;
        }
        return -1;
    }

    /** Narsa hotbar'da bo'lsa slotini qaytaradi; yo'q bo'lsa inventardan hotbar'ga ko'chiradi. */
    private int ensure(MinecraftClient c, ClientPlayerEntity p, List<int[]> swaps, Item item, boolean[] reserved) {
        return ensure(c, p, swaps, st -> st.isOf(item), reserved);
    }

    private int ensure(MinecraftClient c, ClientPlayerEntity p, List<int[]> swaps, Predicate<ItemStack> item,
                       boolean[] reserved) {
        int s = find(p, item);
        if (s >= 0) { reserved[s] = true; return s; }
        if (!AutoTntConfig.get().autoRefill || !useInv) return -1;
        for (int inv = 9; inv < 36; inv++) {
            if (!item.test(p.getInventory().getStack(inv))) continue;
            int target = -1;
            for (int h = 0; h < 9; h++) {
                if (!reserved[h] && p.getInventory().getStack(h).isEmpty()) { target = h; break; }
            }
            if (target < 0) {
                for (int h = 0; h < 9; h++) if (!reserved[h]) { target = h; break; }
            }
            if (target < 0) return -1;
            InvHelper.swap(c, p, inv, target);
            swaps.add(new int[] { inv, target });
            reserved[target] = true;
            return target;
        }
        return -1;
    }

    private static boolean hasEnchant(ItemStack s, String name) {
        for (RegistryEntry<Enchantment> e : s.getEnchantments().getEnchantments()) {
            if (e.getKey().map(k -> k.getValue().getPath().equals(name)).orElse(false)) return true;
        }
        return false;
    }
}
