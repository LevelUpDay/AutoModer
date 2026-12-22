package uz.playerchase;

import uz.spearlunger.Lang;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.autotnt.AutoTntConfig;
import uz.spearlunger.ElytraHelper;
import uz.spearlunger.InvHelper;
import uz.spearlunger.PearlHelper;
import uz.spearlunger.Rotations;
import uz.spearlunger.SmoothLook;
import uz.spearlunger.TargetMotion;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Predicate;

/**
 * Player Chase: yoqilsa qochayotgan o'yinchiga yetib boradi va o'zi o'chadi.
 *  - elytra + firework bo'lsa: kiyadi, uchadi, tepasiga kelganda elytra'ni yechib (nagrudnik kiyib) mace bilan tushadi;
 *    mace bo'lmasa pastroqdan yoniga tushib, qilich bilan uradi;
 *  - bo'lmasa: pearl'ni o'yinchining hozirgi joyiga emas, pearl tushganda u bo'ladigan joyga otadi, orada yuguradi.
 * Har bir narsa avval qo'lga olinadi (inventardan bo'lsa E bilan), bir necha tick turadi, keyin ishlatiladi.
 */
public class PlayerChaseController {
    private enum Phase { IDLE, PREPARE, GROUND, TAKEOFF, CRUISE, FALL, FINISH }

    /** Narsa qo'lda shuncha tick turgandan keyin ishlatiladi. */
    private static final int HOLD_TICKS = 2;

    private Phase phase = Phase.IDLE;
    private PlayerEntity target;
    private int phaseTicks = 0, running = 0, fwCd = 0, invCd = 0, flights = 0;
    private int original = -1, heldSlot = -1, heldTicks = 0;
    private int pearls = 0, pearlAir = 0;
    private Vec3d pearlFrom = null;
    private boolean overshoot = false, struck = false;
    private float cruiseYaw = 0, cruisePitch = 0;
    private double lastMiss = Double.MAX_VALUE;
    /** Inventardan olinganlar: {inventar slot, hotbar slot}. */
    private final Deque<int[]> borrowed = new ArrayDeque<>();
    private String status = "";

    /** Auto PvP bergan nishon va ruxsatlar (null = foydalanuvchining o'zi yoqqan). */
    private static PlayerEntity hired = null;
    private static boolean hiredFly = false, hiredPearl = false;

    public void engage(PlayerEntity t, boolean fly, boolean pearl) {
        if (phase != Phase.IDLE) return;
        hired = t;
        hiredFly = fly;
        hiredPearl = pearl;
        PlayerChaseConfig.get().enabled = true;
    }

    public void dismiss() { if (hired != null) PlayerChaseConfig.get().enabled = false; }

    public boolean idle() { return phase == Phase.IDLE && !PlayerChaseConfig.get().enabled; }

    /** Elytra va firework bormi, tepasi ochiqmi. */
    public static boolean flightReady(MinecraftClient c, ClientPlayerEntity p) {
        PlayerChaseConfig cfg = PlayerChaseConfig.get();
        boolean use = cfg.useElytra;
        PlayerEntity was = hired;
        hired = null;
        cfg.useElytra = true;
        boolean ok = canFly(p, cfg) && openSky(c, p);
        cfg.useElytra = use;
        hired = was;
        return ok;
    }

    public boolean busy() {
        return phase != Phase.IDLE && phase != Phase.FINISH;
    }

    /** Mace bilan ustiga tushyapti va urolmay qolsa ham o'lmaydi - Auto Clutch aralashmasin. */
    public boolean diving(ClientPlayerEntity p) {
        if (phase != Phase.FALL || target == null) return false;
        double damage = p.fallDistance + Math.max(0, p.getY() - target.getY()) - 3;
        return damage < p.getHealth() - 2;
    }

    // ------------------------------------------------------------ tick
    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        PlayerChaseConfig cfg = PlayerChaseConfig.get();
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive()) {
            if (phase != Phase.IDLE) releaseKeys(c);
            phase = Phase.IDLE;
            target = hired = null;
            borrowed.clear();
            cfg.enabled = false;
            return;
        }
        while (PlayerChaseClient.keyChase.wasPressed()) cfg.enabled = !cfg.enabled;
        if (InvHelper.screenOpen(c)) {
            if (phase != Phase.IDLE) releaseKeys(c);
            return;
        }
        if (fwCd > 0) fwCd--;
        if (invCd > 0) invCd--;
        if (cfg.enabled && phase == Phase.IDLE) start(c, p, cfg);
        if (!cfg.enabled && busy()) end(c, Lang.t("§eChase: to'xtatildi"));
        if (phase == Phase.IDLE) return;
        phaseTicks++;
        if (phase == Phase.FINISH) {
            finish(c, p);
            return;
        }
        if (target == null || !target.isAlive() || target.isRemoved()) {
            end(c, Lang.t("§eChase: nishon yo'qoldi"));
            return;
        }
        if (++running > cfg.timeoutTicks) {
            end(c, Lang.t("§eChase: vaqt tugadi"));
            return;
        }
        switch (phase) {
            case PREPARE -> prepare(c, p, cfg);
            case GROUND -> ground(c, p, cfg);
            case TAKEOFF -> takeoff(c, p, cfg);
            case CRUISE -> cruise(c, p, cfg);
            case FALL -> fall(c, p, cfg);
            default -> { }
        }
    }

    private void set(Phase ph) {
        phase = ph;
        phaseTicks = 0;
    }

    private void start(MinecraftClient c, ClientPlayerEntity p, PlayerChaseConfig cfg) {
        target = hired != null ? hired : pick(c, p, cfg);
        if (target == null) {
            say(p, "§cChase: " + cfg.range + Lang.t(" blok ichida o'yinchi yo'q"));
            cfg.enabled = false;
            return;
        }
        running = flights = pearls = pearlAir = 0;
        struck = false;
        heldSlot = -1;
        borrowed.clear();
        original = p.getInventory().getSelectedSlot();
        set(p.isGliding() ? Phase.CRUISE : Phase.PREPARE);
        overshoot = false;
        lastMiss = Double.MAX_VALUE;
        say(p, "§aChase: " + target.getName().getString());
    }

    private void end(MinecraftClient c, String msg) {
        releaseKeys(c);
        PlayerChaseConfig.get().enabled = false;
        PlayerChaseConfig.save();
        if (c.player != null && msg != null) say(c.player, msg);
        set(Phase.FINISH);
    }

    /** Yerga tushgach olingan narsalarni joyiga qaytaradi va avvalgi slotga o'tadi. */
    private void finish(MinecraftClient c, ClientPlayerEntity p) {
        if (!p.isOnGround() && phaseTicks < 100) return;
        if (phaseTicks < 5 || invCd > 0) return;
        if (!borrowed.isEmpty() && InvHelper.returnItems()) {
            int[] b = borrowed.pollLast();
            InvHelper.swap(c, p, b[0], b[1]);
            invCd = 3;
            return;
        }
        if (c.currentScreen != null) return;
        InvHelper.select(p, original);
        borrowed.clear();
        target = hired = null;
        set(Phase.IDLE);
    }

    private static void releaseKeys(MinecraftClient c) {
        c.options.forwardKey.setPressed(false);
        c.options.backKey.setPressed(false);
        c.options.leftKey.setPressed(false);
        c.options.rightKey.setPressed(false);
        c.options.sprintKey.setPressed(false);
        c.options.jumpKey.setPressed(false);
    }

    // ------------------------------------------------------------ narsalar
    private static boolean firework(ItemStack s) { return s.isOf(Items.FIREWORK_ROCKET); }

    private static boolean pearl(ItemStack s) { return s.isOf(Items.ENDER_PEARL); }

    private static boolean mace(ItemStack s) { return s.isOf(Items.MACE); }

    private static boolean chestplate(ItemStack s) { return id(s).endsWith("_chestplate"); }

    private static boolean elytra(ItemStack s) {
        return s.isOf(Items.ELYTRA) && ElytraHelper.durability(s) > PlayerChaseConfig.get().minDurability;
    }

    private static String id(ItemStack s) { return Registries.ITEM.getId(s.getItem()).getPath(); }

    /** Eng mos slot (hotbar afzal), yo'q bo'lsa -1. */
    private static int find(ClientPlayerEntity p, Predicate<ItemStack> f) {
        int end = PlayerChaseConfig.get().fromInventory ? 36 : 9, best = -1;
        double bestScore = -1;
        for (int i = 0; i < end; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s.isEmpty() || !f.test(s)) continue;
            double score = (i < 9 ? 100 : 0) + enchantments(s) + (chestplate(s) ? material(s) * 5 : 0);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    private static int enchantments(ItemStack s) {
        int n = 0;
        for (RegistryEntry<Enchantment> e : s.getEnchantments().getEnchantments()) n += s.getEnchantments().getLevel(e);
        return n;
    }

    private static int material(ItemStack s) {
        String id = id(s);
        return id.startsWith("netherite") ? 5 : id.startsWith("diamond") ? 4 : id.startsWith("iron") ? 3 : 1;
    }

    /** Inventardagi narsani hotbar'ning keraksiz slotiga oladi (E ochiladi). */
    private void fetch(MinecraftClient c, ClientPlayerEntity p, int slot) {
        int best = 8, bestScore = 99;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getStack(i);
            String id = id(s);
            int score = s.isEmpty() ? 0
                    : firework(s) || pearl(s) || mace(s) || s.isOf(Items.ELYTRA) || chestplate(s) ? 10
                    : id.endsWith("_sword") || id.endsWith("_axe") || id.contains("spear") || id.contains("totem") ? 8
                    : id.contains("golden_apple") || id.contains("bucket") || id.contains("bow") ? 5 : 2;
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        InvHelper.swap(c, p, slot, best);
        borrowed.addLast(new int[] {slot, best});
        invCd = 3;
    }

    /** Narsani qo'lga oladi. true = bir necha tickdan beri qo'lda, ishlatsa bo'ladi. */
    private boolean hold(MinecraftClient c, ClientPlayerEntity p, Predicate<ItemStack> f) {
        if (invCd > 0) return false;
        int cur = p.getInventory().getSelectedSlot();
        int slot = f.test(p.getMainHandStack()) ? cur : find(p, f);
        if (slot < 0) return false;
        if (slot >= 9) {
            fetch(c, p, slot);
            heldSlot = -1;
            return false;
        }
        if (c.currentScreen != null) return false;   // o'zimiz ochgan inventar hali yopilmagan
        if (slot != cur) InvHelper.select(p, slot);
        if (slot != heldSlot) {
            heldSlot = slot;
            heldTicks = slot == cur ? HOLD_TICKS : 0;
            return heldTicks >= HOLD_TICKS;
        }
        return ++heldTicks >= HOLD_TICKS;
    }

    private static void use(MinecraftClient c, ClientPlayerEntity p, Hand hand) {
        c.interactionManager.interactItem(p, hand);
        p.swingHand(hand);
    }

    private static boolean canFly(ClientPlayerEntity p, PlayerChaseConfig cfg) {
        return (hired != null ? hiredFly : cfg.useElytra) && (firework(p.getOffHandStack()) || find(p, PlayerChaseController::firework) >= 0)
                && (elytra(p.getEquippedStack(EquipmentSlot.CHEST)) || find(p, PlayerChaseController::elytra) >= 0);
    }

    /** Kerakli hamma narsani bir marta inventar ochishda hotbar'ga oladi. */
    private void prepare(MinecraftClient c, ClientPlayerEntity p, PlayerChaseConfig cfg) {
        status = Lang.t("tayyorlanish");
        if (invCd > 0) return;
        if (canFly(p, cfg)) {
            boolean worn = elytra(p.getEquippedStack(EquipmentSlot.CHEST));
            if (!worn && take(c, p, PlayerChaseController::elytra)) return;
            if (!firework(p.getOffHandStack()) && take(c, p, PlayerChaseController::firework)) return;
            if (take(c, p, PlayerChaseController::mace)) return;
            if (worn && take(c, p, PlayerChaseController::chestplate)) return;
        } else if ((hired != null ? hiredPearl : cfg.usePearl) && take(c, p, PlayerChaseController::pearl)) {
            return;
        }
        if (c.currentScreen == null) set(Phase.GROUND);
    }

    private boolean take(MinecraftClient c, ClientPlayerEntity p, Predicate<ItemStack> f) {
        int s = find(p, f);
        if (s < 9) return false;
        fetch(c, p, s);
        return true;
    }

    // ------------------------------------------------------------ yerda: uchamizmi, pearl'mi, yuguramizmi
    private void ground(MinecraftClient c, ClientPlayerEntity p, PlayerChaseConfig cfg) {
        if (p.isGliding()) {
            releaseKeys(c);
            set(Phase.CRUISE);
            return;
        }
        double d = p.distanceTo(target);
        if (d < 3.2 || (d < 5 && phaseTicks > 0 && struck)) {
            arrive(c, p, cfg);
            return;
        }
        if (pearlAir > 0) {
            // pearl uchyapti: teleport bo'lishini kutamiz
            if (p.getEntityPos().distanceTo(pearlFrom) > 6) pearlAir = 0;
            else pearlAir--;
            pearlFrom = pearlAir > 0 ? p.getEntityPos() : null;
        } else {
            if ((d > 10 || d > 6 && phaseTicks > 40) && flights < 3 && canFly(p, cfg) && openSky(c, p)) {
                releaseKeys(c);
                flights++;
                set(Phase.TAKEOFF);
                return;
            }
            // qochayotgan odam ham biz kabi tez yuguradi - yaqinroqda ham pearl kerak
            double away = TargetMotion.velocity(target, 8).horizontalLength();
            if (d > (away > 0.2 ? 5.5 : 8) && (hired != null ? hiredPearl : cfg.usePearl) && pearls < cfg.maxPearls && find(p, PlayerChaseController::pearl) >= 0
                    && !p.getItemCooldownManager().isCoolingDown(new ItemStack(Items.ENDER_PEARL)) && throwPearl(c, p, cfg)) {
                run(c, p, d);
                return;
            }
        }
        status = String.format(Lang.t("yugurish %.0f m"), d);
        Vec3d eye = p.getEyePos(), at = target.getEyePos();
        SmoothLook.towards(p, Rotations.yawTo(eye, at), Rotations.pitchTo(eye, at) * 0.5f, cfg.turnSpeed);
        run(c, p, d);
    }

    private void run(MinecraftClient c, ClientPlayerEntity p, double d) {
        float off = Math.abs(MathHelper.wrapDegrees(Rotations.yawTo(p.getEntityPos(), target.getEntityPos()) - p.getYaw()));
        c.options.forwardKey.setPressed(off < 50);
        c.options.sprintKey.setPressed(off < 30 && d > 4);
        // sakrab yugurish tezroq
        c.options.jumpKey.setPressed(p.isTouchingWater()
                || p.isOnGround() && (p.horizontalCollision || (d > 6 && p.isSprinting() && off < 20)));
    }

    /** Pearl'ni u tushadigan paytda nishon bo'ladigan joyga otadi. false = yo'l yo'q (yuguramiz). */
    private boolean throwPearl(MinecraftClient c, ClientPlayerEntity p, PlayerChaseConfig cfg) {
        double lat = TargetMotion.latency(c), t = 20;
        float[] aim = null;
        Vec3d dest = null;
        for (int i = 0; i < 3; i++) {
            Vec3d at = TargetMotion.predict(c.world, target, t + lat);
            float[] a = PearlHelper.plan(c, p, at, 3.0);
            if (a == null) break;
            aim = a;
            dest = at;
            if (Math.abs(a[2] - t) < 0.5) break;
            t = a[2];
        }
        if (aim == null) return false;
        status = String.format("pearl %.0f m", p.distanceTo(target));
        SmoothLook.towards(p, aim[0], aim[1], cfg.turnSpeed);
        boolean ready = hold(c, p, PlayerChaseController::pearl);
        double miss = p.getEntityPos().distanceTo(dest) * Math.toRadians(Math.hypot(
                MathHelper.wrapDegrees(aim[0] - p.getYaw()), aim[1] - p.getPitch()));
        if (!ready || miss > 0.8) return true;
        use(c, p, Hand.MAIN_HAND);
        pearls++;
        pearlFrom = p.getEntityPos();
        pearlAir = (int) (aim[2] + lat + 10);
        return true;
    }

    /** Yetib keldik: qilich bilan bir marta uramiz va tugatamiz. */
    private void arrive(MinecraftClient c, ClientPlayerEntity p, PlayerChaseConfig cfg) {
        if (!cfg.hitOnArrive || struck || find(p, PlayerChaseController::melee) < 0) {
            end(c, "§aChase: " + target.getName().getString() + Lang.t(" ga yetib keldi"));
            uz.autocpvp.AutoCpvpClient.CONTROLLER.onArrive();
            return;
        }
        status = Lang.t("zarba");
        lookAtBody(p, cfg);
        run(c, p, p.distanceTo(target));
        if (hold(c, p, PlayerChaseController::melee) && p.getAttackCooldownProgress(0.5f) > 0.92f && onTarget(p, 3.0)) {
            hit(c, p);
        }
    }

    private static boolean melee(ItemStack s) {
        String id = id(s);
        return id.endsWith("_sword") || id.endsWith("_axe") || mace(s);
    }

    private void hit(MinecraftClient c, ClientPlayerEntity p) {
        c.interactionManager.attackEntity(p, target);
        p.swingHand(Hand.MAIN_HAND);
        struck = true;
        end(c, "§aChase: " + target.getName().getString() + Lang.t(" ga yetib urdi"));
        uz.autocpvp.AutoCpvpClient.CONTROLLER.onArrive();
    }

    private void lookAtBody(ClientPlayerEntity p, PlayerChaseConfig cfg) {
        Vec3d eye = p.getEyePos(), at = target.getBoundingBox().getCenter();
        SmoothLook.towards(p, Rotations.yawTo(eye, at), Rotations.pitchTo(eye, at), Math.max(cfg.turnSpeed, 25));
    }

    private boolean onTarget(ClientPlayerEntity p, double reach) {
        Vec3d eye = p.getEyePos();
        Box b = target.getBoundingBox();
        return b.contains(eye) || b.raycast(eye, eye.add(p.getRotationVec(1f).multiply(reach))).isPresent();
    }

    // ------------------------------------------------------------ uchish
    private static boolean openSky(MinecraftClient c, ClientPlayerEntity p) {
        Vec3d a = p.getEyePos();
        return c.world.raycast(new RaycastContext(a, a.add(0, 10, 0), RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, p)).getType() == HitResult.Type.MISS;
    }

    private void takeoff(MinecraftClient c, ClientPlayerEntity p, PlayerChaseConfig cfg) {
        status = Lang.t("ko'tarilish");
        c.options.jumpKey.setPressed(false);
        if (phaseTicks > 100 || p.isTouchingWater()) {
            set(Phase.GROUND);
            return;
        }
        SmoothLook.towards(p, Rotations.yawTo(p.getEntityPos(), target.getEntityPos()), -40f, cfg.turnSpeed);
        if (!elytra(p.getEquippedStack(EquipmentSlot.CHEST))) {
            if (hold(c, p, PlayerChaseController::elytra)) {
                use(c, p, Hand.MAIN_HAND);
                heldSlot = -1;
            }
            return;
        }
        boolean ready = firework(p.getOffHandStack()) || hold(c, p, PlayerChaseController::firework);
        if (p.isGliding()) {
            if (ready) {
                boost(c, p, cfg);
                overshoot = false;
                lastMiss = Double.MAX_VALUE;
                set(Phase.CRUISE);
            }
            return;
        }
        if (p.isOnGround()) c.options.jumpKey.setPressed(ready);
        else if (p.getVelocity().y < 0.1) ElytraHelper.deploy(p);
    }

    private void boost(MinecraftClient c, ClientPlayerEntity p, PlayerChaseConfig cfg) {
        use(c, p, firework(p.getOffHandStack()) ? Hand.OFF_HAND : Hand.MAIN_HAND);
        fwCd = cfg.fireworkDelay;
    }

    private void cruise(MinecraftClient c, ClientPlayerEntity p, PlayerChaseConfig cfg) {
        if (!p.isGliding()) {
            if (p.isOnGround() || p.isTouchingWater()) set(Phase.GROUND);
            else if (p.getVelocity().y < 0) ElytraHelper.deploy(p);
            return;
        }
        boolean smash = find(p, PlayerChaseController::mace) >= 0;
        Vec3d pos = p.getEntityPos(), v = p.getVelocity();
        double hs = v.horizontalLength();
        Vec3d now = TargetMotion.serverPos(target);
        double hd = horizontal(pos, now), alt = pos.y - now.y;
        boolean near = hd < Math.max(25, hs * 25);

        // ustidan o'tib ketsak: to'g'ri uchib uzoqlashamiz, keyin keng burilib qaytamiz
        float direct = Rotations.yawTo(pos, TargetMotion.predict(c.world, target, Math.min(20, hd / Math.max(0.5, hs))));
        if (hd < 7) overshoot = true;
        else if (hd > 22) overshoot = false;
        if (!overshoot) cruiseYaw = direct;

        // mace yo'q bo'lsa pastroq: yechgandan keyin yiqilish zarari bo'lmasin
        double wanted = now.y + (smash ? cfg.attackHeight : 5);
        Vec3d dir = Vec3d.fromPolar(0, cruiseYaw);
        wanted = Math.max(wanted, ElytraHelper.terrainAhead(c.world, pos, dir, Math.min(48, Math.max(8, hd))) + (smash ? 5 : 3));
        double dy = wanted - pos.y - v.y * 8;   // tezlik bo'yicha oldindan - balandlik tebranmasin
        float pitch = (float) MathHelper.clamp(-dy * 2.5, -45, near ? 25 : 18);
        boolean slow = hs < (near ? 0.7 : 1.2) || (dy > 6 && v.y < 0.3);
        if (ElytraHelper.wallAhead(c.world, p, dir, Math.max(10, hs * 18))) {
            pitch = -55f;
            slow = true;
        }
        cruisePitch = pitch;
        boolean needBoost = slow && fwCd == 0;
        if (!needBoost && !overshoot) {
            // tushish hisobi: hozir yechsak qayerga tushamiz va nishon o'shanda qayerda bo'ladi
            Drop drop = drop(p, now.y, TargetMotion.latency(c));
            Vec3d there = seen(c, drop.ticks);
            double miss = horizontal(drop.at, there);
            boolean plate = find(p, PlayerChaseController::chestplate) >= 0;
            boolean ready = near && (!plate || hold(c, p, PlayerChaseController::chestplate));
            if (alt >= (smash ? 5 : 2) && ready && (miss < 1.2 || (miss < 3 && miss > lastMiss))) {
                if (plate) use(c, p, Hand.MAIN_HAND);
                else ElytraHelper.unequipElytra(c, p);
                heldSlot = -1;
                set(Phase.FALL);
                return;
            }
            lastMiss = near ? miss : Double.MAX_VALUE;
        }

        SmoothLook.towards(p, cruiseYaw, pitch, cfg.turnSpeed);
        status = String.format(Lang.t("uchish %.0f m, +%.0f"), hd, alt);

        if (needBoost && (firework(p.getOffHandStack()) || hold(c, p, PlayerChaseController::firework))) boost(c, p, cfg);
    }

    /** Nishon t tickdan keyin EKRANDA qayerda ko'rinadi (serverdagidan ~2 tick orqada) - mace shunga uriladi. */
    private Vec3d seen(MinecraftClient c, int t) {
        return TargetMotion.predict(c.world, target, Math.max(0, t - 2));
    }

    private record Drop(Vec3d at, int ticks) {}

    /** Elytra shu tickda yechilsa (yana glide tick sirpanadi) y balandlikka qayerda va necha tickda tushamiz. */
    private static Drop drop(ClientPlayerEntity p, double y, double glide) {
        Vec3d pos = p.getEntityPos(), v = p.getVelocity();
        int t = 0;
        for (; t < glide; t++) pos = pos.add(v);
        for (; t < 120 && pos.y > y + 1.8; t++) {
            pos = pos.add(v);
            v = new Vec3d(v.x * 0.91, (v.y - 0.08) * 0.98, v.z * 0.91);
        }
        return new Drop(pos, t);
    }

    private void fall(MinecraftClient c, ClientPlayerEntity p, PlayerChaseConfig cfg) {
        status = Lang.t("tushish");
        if (p.isOnGround() || p.isTouchingWater() || phaseTicks > 80) {
            releaseKeys(c);
            set(Phase.GROUND);
            return;
        }
        if (p.isGliding() && ElytraHelper.wearingElytra(p) && phaseTicks > 15) {   // server yechdirmadi
            set(Phase.CRUISE);
            return;
        }
        // server elytra'ni yechguncha hali uchyapmiz: qarashni o'zgartirsak yo'nalish buzilib, hisob adashadi
        if (p.isGliding()) SmoothLook.towards(p, cruiseYaw, cruisePitch, cfg.turnSpeed);
        else lookAtBody(p, cfg);
        // havoda W/A/S/D bilan nishon ustiga to'g'rilanamiz
        Drop drop = drop(p, target.getY(), 0);
        Vec3d off = seen(c, drop.ticks).subtract(drop.at);
        double rad = Math.toRadians(p.getYaw());
        double fwd = -Math.sin(rad) * off.x + Math.cos(rad) * off.z, left = Math.cos(rad) * off.x + Math.sin(rad) * off.z;
        c.options.forwardKey.setPressed(fwd > 0.3);
        c.options.backKey.setPressed(fwd < -0.3);
        c.options.leftKey.setPressed(left > 0.3);
        c.options.rightKey.setPressed(left < -0.3);

        if (p.isGliding()) return;
        boolean ready = hold(c, p, PlayerChaseController::mace);
        if (!ready || p.fallDistance < 1.6) return;
        Vec3d eye = p.getEyePos();
        double gap = eye.distanceTo(closest(target.getBoundingBox(), eye));
        if (gap <= 3.0 && onTarget(p, 3.0)) {
            releaseKeys(c);
            hit(c, p);
        }
    }

    // ------------------------------------------------------------ yordamchi
    private static Vec3d closest(Box b, Vec3d e) {
        return new Vec3d(MathHelper.clamp(e.x, b.minX, b.maxX), MathHelper.clamp(e.y, b.minY, b.maxY),
                MathHelper.clamp(e.z, b.minZ, b.maxZ));
    }

    private static double horizontal(Vec3d a, Vec3d b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    private static PlayerEntity pick(MinecraftClient c, ClientPlayerEntity p, PlayerChaseConfig cfg) {
        PlayerEntity best = null;
        double bestScore = Double.MAX_VALUE;
        Vec3d eye = p.getEyePos(), look = p.getRotationVec(1f);
        for (PlayerEntity e : c.world.getPlayers()) {
            if (e == p || !e.isAlive() || e.isSpectator() || e.isCreative() || e.distanceTo(p) > cfg.range) continue;
            if (cfg.ignoreFriends && AutoTntConfig.get().friends.stream()
                    .anyMatch(f -> f.equalsIgnoreCase(e.getName().getString()))) continue;
            double score = cfg.targetSelect == 1
                    ? -look.dotProduct(e.getBoundingBox().getCenter().subtract(eye).normalize()) : e.distanceTo(p);
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private static void say(ClientPlayerEntity p, String msg) {
        if (PlayerChaseConfig.get().messages && hired == null) p.sendMessage(Text.literal(msg), true);
    }

    public String hudLine() {
        if (!PlayerChaseConfig.get().hud || !busy() || target == null) return null;
        return "§dChase: §f" + target.getName().getString() + " §7" + status;
    }
}
