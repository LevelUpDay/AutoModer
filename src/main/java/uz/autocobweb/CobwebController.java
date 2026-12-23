package uz.autocobweb;

import uz.friends.Friends;
import uz.spearlunger.Lang;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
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
import uz.spearlunger.InvHelper;
import uz.spearlunger.Rotations;
import uz.spearlunger.TargetMotion;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Cobweb'ni o'zi qo'yadi (ustuvorlik tartibida). Suvga, o'zingizning tagingizga/yoningizga qo'ymaydi.
 * Yiqilganda tagga qo'yish (MLG) Auto Clutch modulida. Siz ipga ilinib qolsangiz Anti-web suv bilan chiqaradi.
 *  1. 2-qavat: dushman qo'yilgan ipga tushsa (doubleWebChance ehtimol bilan) gavda balandligiga;
 *  2. Anti-mace: ustingizdan tushayotgan dushman bo'lsa boshingiz ustiga (u ipga ilinib mace zarbasi bo'lmaydi);
 *  3. Joyida turgan / devorga tiqilgan dushman oyog'iga;
 *  4. Oldingizga yugurib yoki sakrab kelayotgan dushmanning tushadigan joyiga.
 *
 * Qo'yish odamdek, bir necha tickda: cobweb hotbar'dan ko'rinib tanlanadi, kamera o'sha joyga buriladi, pritsel
 * haqiqatan o'sha yuzaga tushgach bosiladi, biroz turib eski slotga qaytadi. Keyin cooldownSec soniya qo'ymaydi.
 */
public class CobwebController {
    private static final Random RNG = new Random();
    /** Shuncha tickda qo'yib ulgurmasa voz kechadi. */
    private static final int GIVE_UP = 30;
    /** Voz kechgandan keyin qayta urinishgacha (slotni tinimsiz almashtirmaslik uchun). */
    private static final int RETRY = 20;
    /** 2-qavat: dushman ipga tushishini shuncha tick kutadi. */
    private static final int FOLLOW_WINDOW = 100;
    /** Yuza ustidagi nishon nuqtalari (markazdan siljish): markazni dushman to'sib tursa chetiga qaraymiz. */
    private static final double[] SPOTS = {0, -0.25, 0.25, -0.42, 0.42};

    private enum Phase { IDLE, AIM, RETURN }

    /** Qo'yiladigan joy: web paydo bo'ladigan blok + pritsel tushishi kerak bo'lgan nuqta. */
    private record Placement(BlockPos pos, Vec3d hit, String why, UUID target) {}

    private final Map<UUID, Vec3d> lastPos = new HashMap<>();
    private final Map<UUID, Vec3d> velocity = new HashMap<>();
    private final Map<UUID, Integer> stillFor = new HashMap<>();
    private final AntiWeb antiWeb = new AntiWeb();

    private long ticks = 0;
    private long lastPlaced = Long.MIN_VALUE / 2;
    private long retryAt = 0;

    private Phase phase = Phase.IDLE;
    private Placement plan = null;
    private int planTicks = 0, lostTicks = 0, heldTicks = 0, holdNeeded = 0, returnIn = 0;
    private int slot = -1, original = -1;
    /** Inventardan vaqtincha olib kelingan: {inventar slot, hotbar slot}; ish tugagach joyiga qaytadi. */
    private int[] borrowed = null;

    /** 2-qavat kutilyapti: birinchi ip, kim uchun va qachongacha. */
    private BlockPos firstWeb = null;
    private UUID firstTarget = null;
    private long firstAt = 0;

    public boolean busy() { return phase != Phase.IDLE || rescueTicks > 0 && antiWeb.busy(); }

    private int rescueTicks = 0;
    private final CobwebConfig rescueCfg = new CobwebConfig();

    /** Auto PvP: o'zimiz ipda qoldik - suv (bo'lmasa pearl) bilan chiqamiz, modul o'chiq bo'lsa ham. */
    public void rescue(int turnSpeed, boolean pearl) {
        if (rescueTicks == 0) antiWeb.fresh();
        rescueTicks = 3;
        rescueCfg.antiWeb = true;
        rescueCfg.antiWebPearl = pearl;
        rescueCfg.selectDelay = 1;
        rescueCfg.returnDelay = 1;
        rescueCfg.turnSpeed = turnSpeed;
    }

    /** O'yinchini ushlab turgan cobweb yoki null. */
    public static BlockPos webOn(ClientWorld w, ClientPlayerEntity p) { return AntiWeb.touchingWeb(w, p); }

    private final CobwebConfig hiredCfg = new CobwebConfig();
    private UUID hired = null;
    private int hiredTicks = 0;

    /** Auto PvP: faqat shu dushmanga bitta cobweb (modul o'chiq bo'lsa ham). */
    public void engage(LivingEntity t, int turnSpeed, boolean inventory) {
        hired = t.getUuid();
        hiredTicks = 20;
        hiredCfg.enabled = true;
        hiredCfg.stillTicks = 2;
        hiredCfg.cooldownSec = 0;
        hiredCfg.selectDelay = 1;
        hiredCfg.hud = false;
        hiredCfg.targetMobs = true;
        hiredCfg.antiMace = false;
        hiredCfg.antiWeb = CobwebConfig.get().enabled && CobwebConfig.get().antiWeb;
        hiredCfg.turnSpeed = turnSpeed;
        hiredCfg.fromInventory = inventory;
    }

    /** Oxirgi cobweb'dan beri necha tick o'tdi. */
    public long sincePlaced() { return ticks - lastPlaced; }

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        ticks++;
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive()) {
            lastPos.clear();
            velocity.clear();
            stillFor.clear();
            phase = Phase.IDLE;
            plan = null;
            firstWeb = null;
            borrowed = null;
            antiWeb.reset();
            return;
        }
        CobwebConfig cfg = CobwebConfig.get();
        while (AutoCobwebClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            CobwebConfig.save();
            p.sendMessage(Text.literal(cfg.enabled ? "§aAuto Cobweb: ON" : "§cAuto Cobweb: OFF"), true);
        }
        trackVelocities(c.world, p);
        antiWeb.cool();
        if (hired != null) {
            if (--hiredTicks <= 0 && phase == Phase.IDLE && firstWeb == null) hired = null;
            else cfg = hiredCfg;
        }

        if (InvHelper.screenOpen(c) || p.isSpectator()) return;
        if (rescueTicks > 0) {
            if (phase != Phase.IDLE) finish(c, p);
            if (antiWeb.tick(c, p, rescueCfg)) rescueTicks = 3;
            else rescueTicks--;
            return;
        }
        if (!cfg.enabled) {
            firstWeb = null;
            finish(c, p);
            antiWeb.cancel(c, p);
            return;
        }
        if (phase == Phase.AIM && inWeb(c.world, p)) abort(c, p);   // o'zimiz ilindik - avval chiqamiz
        switch (phase) {
            case AIM -> aim(c, p, cfg);
            case RETURN -> {
                Placement next = firstWeb != null && p.getInventory().getSelectedSlot() == slot
                        ? choose(c.world, p, cfg, null) : null;
                if (next != null) startAim(next, cfg);   // dushman allaqachon ipda - cobweb qo'lda turganda 2-qavat
                else if (--returnIn <= 0) finish(c, p);
            }
            case IDLE -> {
                if (!cfg.antiWeb) antiWeb.cancel(c, p);
                else if (antiWeb.tick(c, p, cfg)) return;   // ipdan chiqyapmiz
                if (firstWeb != null && !followAlive(c.world)) {
                    firstWeb = null;
                    finish(c, p);   // 2-qavat uchun ushlab turilgan cobweb joyiga
                }
                idle(c, p, cfg);
            }
        }
    }

    // ------------------------------------------------------------ bosqichlar
    private void idle(MinecraftClient c, ClientPlayerEntity p, CobwebConfig cfg) {
        if (ticks < retryAt || c.currentScreen != null || p.isUsingItem() || c.interactionManager.isBreakingBlock()) return;
        if (!hasWeb(p, cfg)) return;
        Placement pl = choose(c.world, p, cfg, null);
        if (pl == null) return;
        if (!cfg.rotate && !(p.raycast(reach(p, cfg), 1.0f, false) instanceof BlockHitResult hit
                && placesAt(c.world, hit, pl.pos))) return;   // pritsel hali u yerda emas - slotni behuda almashtirmaymiz
        original = p.getInventory().getSelectedSlot();
        slot = takeWeb(c, p);
        if (slot < 0) return;
        InvHelper.select(p, slot);
        startAim(pl, cfg);
    }

    private void startAim(Placement pl, CobwebConfig cfg) {
        plan = pl;
        planTicks = lostTicks = heldTicks = 0;
        holdNeeded = Math.max(1, cfg.selectDelay) + RNG.nextInt(3);
        phase = Phase.AIM;
    }

    private void aim(MinecraftClient c, ClientPlayerEntity p, CobwebConfig cfg) {
        if (p.getInventory().getSelectedSlot() != slot) {
            // o'yinchi o'zi boshqa slotga o'tdi - xalaqit bermaymiz
            original = -1;
            abort(c, p);
            return;
        }
        if (++planTicks > GIVE_UP) {
            abort(c, p);
            return;
        }
        if (c.currentScreen != null) return;   // inventar hali ochiq (cobweb olinyapti)
        if (!p.getMainHandStack().isOf(Items.COBWEB)) {
            abort(c, p);
            return;
        }
        heldTicks++;
        // dushman harakatlanyapti: joyni har tick yangilaymiz, lekin nishonni almashtirmaymiz
        Placement now = choose(c.world, p, cfg, plan);
        if (now == null) {
            if (++lostTicks > 4) abort(c, p);
            return;
        }
        lostTicks = 0;
        plan = now;

        // hozirgi qarash serverga oldingi tickda ketgan - pritsel o'sha yerda bo'lsa burilmasdan bosamiz
        if (heldTicks >= holdNeeded
                && p.raycast(reach(p, cfg), 1.0f, false) instanceof BlockHitResult hit
                && placesAt(c.world, hit, plan.pos) && !entityInWay(c.world, p, p.getEyePos(), hit.getPos())) {
            place(c, p, hit, cfg);
            return;
        }
        if (cfg.rotate) {
            Vec3d eye = p.getEyePos();
            Rotations.turn(p, Rotations.yawTo(eye, plan.hit), Rotations.pitchTo(eye, plan.hit), 1.0f,
                    Math.max(1, cfg.turnSpeed));
        }
    }

    private void place(MinecraftClient c, ClientPlayerEntity p, BlockHitResult hit, CobwebConfig cfg) {
        ActionResult r = c.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit);
        if (!r.isAccepted()) {
            abort(c, p);
            return;
        }
        p.swingHand(Hand.MAIN_HAND);
        lastPlaced = ticks;
        boolean second = firstWeb != null;
        firstWeb = null;
        if (!second && plan.target != null && RNG.nextInt(100) < cfg.doubleWebChance) {
            firstWeb = plan.pos;
            firstTarget = plan.target;
            firstAt = ticks;
        }
        if (cfg.messages) p.sendMessage(Text.literal("§7Cobweb: §f" + plan.why), true);
        plan = null;
        returnIn = Math.max(1, cfg.returnDelay) + RNG.nextInt(3);
        phase = Phase.RETURN;
    }

    private void abort(MinecraftClient c, ClientPlayerEntity p) {
        retryAt = ticks + RETRY;
        finish(c, p);
    }

    /** Eski slotga qaytadi; 2-qavat kutilmayotgan bo'lsa inventardan olingan cobweb ham joyiga. */
    private void finish(MinecraftClient c, ClientPlayerEntity p) {
        if (phase != Phase.IDLE && original >= 0 && p.getInventory().getSelectedSlot() == slot) {
            InvHelper.select(p, original);
        }
        phase = Phase.IDLE;
        plan = null;
        original = -1;
        if (firstWeb == null && borrowed != null) {
            if (InvHelper.returnItems()) InvHelper.swap(c, p, borrowed[0], borrowed[1]);
            borrowed = null;
        }
    }

    // ------------------------------------------------------------ joy tanlash
    /** current != null: shu nishon uchun joyni yangilash (boshqa nishonga o'tmaydi). */
    private Placement choose(ClientWorld w, ClientPlayerEntity p, CobwebConfig cfg, Placement current) {
        double reach = reach(p, cfg);

        // 1. 2-qavat: dushman birinchi ipga tushdi
        if (firstWeb != null) {
            if (!isWeb(w, firstWeb)) return null;
            for (LivingEntity e : enemies(w, p, cfg, reach + 3)) {
                if (e.getUuid().equals(firstTarget) && e.getBoundingBox().intersects(new Box(firstWeb))) {
                    return placement(w, p, firstWeb.up(), reach, "2-qavat", firstTarget, current);
                }
            }
            return null;
        }
        if (cooldownLeft(cfg) > 0) return null;

        // 2. Anti-mace: tepada tushayotgan dushman
        if (cfg.antiMace && (current == null || current.target == null)) {
            for (LivingEntity e : enemies(w, p, cfg, 12)) {
                double dy = e.getY() - p.getY();
                double hd = Math.hypot(e.getX() - p.getX(), e.getZ() - p.getZ());
                Vec3d v = velocity.getOrDefault(e.getUuid(), Vec3d.ZERO);
                if (dy > 2.5 && hd < 2.5 && v.y < -0.3) {
                    Placement pl = placement(w, p, p.getBlockPos().up(2), reach, "Anti-mace", null, current);
                    if (pl != null) return pl;
                }
            }
        }

        // 3-4. dushmanlar
        Placement best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : enemies(w, p, cfg, reach + cfg.approachDist + 2)) {
            if (inWeb(w, e) || (current != null && !e.getUuid().equals(current.target))) continue;
            double d = e.distanceTo(p);
            Placement pl = null;
            int still = stillFor.getOrDefault(e.getUuid(), 0);
            if (cfg.trapStill && still >= cfg.stillTicks && e.isOnGround()) {
                pl = placement(w, p, feetOf(e), reach, Lang.t("Turibdi"), e.getUuid(), current);
            }
            if (pl == null && cfg.trapApproach && d <= cfg.approachDist + 1) {
                pl = approach(w, p, e, reach, cfg, current);
            }
            if (pl == null && hired != null && e.isOnGround()) {   // yon tomonga yuryapti: bir ozdan keyin o'tadigan katagiga
                Vec3d to = TargetMotion.predict(w, e, TargetMotion.latency(MinecraftClient.getInstance()) + 3);
                pl = placement(w, p, BlockPos.ofFloored(to.x, e.getY() + 0.2, to.z), reach, Lang.t("Kelyapti"), e.getUuid(), current);
            }
            if (pl != null && d < bestD) {
                bestD = d;
                best = pl;
            }
        }
        return best;
    }

    /** 2-qavat kutish hali ma'noga egami (qo'yilgan ip serverda tasdiqlanishiga biroz vaqt beramiz). */
    private boolean followAlive(ClientWorld w) {
        long age = ticks - firstAt;
        return age <= FOLLOW_WINDOW && (isWeb(w, firstWeb) || age < 10);
    }

    /** Kelayotgan dushman: bir necha tickdan keyin qayerda bo'lishini hisoblab, o'sha yerning yeriga. */
    private Placement approach(ClientWorld w, ClientPlayerEntity p, LivingEntity e, double reach,
                               CobwebConfig cfg, Placement current) {
        Vec3d v = velocity.getOrDefault(e.getUuid(), Vec3d.ZERO);
        Vec3d toMe = p.getEntityPos().subtract(e.getEntityPos());
        Vec3d flat = new Vec3d(toMe.x, 0, toMe.z);
        double hv = Math.hypot(v.x, v.z);
        if (flat.lengthSquared() < 1e-4 || hv < 0.08) return null;
        // tezligi bizga qarab yo'nalganmi
        if (new Vec3d(v.x, 0, v.z).normalize().dotProduct(flat.normalize()) < 0.5) return null;

        Vec3d pos = e.getEntityPos();
        double vy = v.y;
        for (int i = 0; i < Math.max(1, cfg.lookahead); i++) {
            pos = pos.add(v.x, vy, v.z);
            if (!e.isOnGround()) vy = (vy - 0.08) * 0.98;
        }
        // bizdan o'tib ketmasin: kamida 2 blok narida to'xtatamiz
        Vec3d mine = p.getEntityPos();
        Vec3d off = new Vec3d(pos.x - mine.x, 0, pos.z - mine.z);
        if (off.length() < 2.0 || off.dotProduct(flat) > 0) {
            Vec3d dir = flat.normalize().multiply(-1);
            pos = new Vec3d(mine.x + dir.x * 2.2, pos.y, mine.z + dir.z * 2.2);
        }
        BlockPos col = BlockPos.ofFloored(pos.x, Math.max(pos.y, e.getY()) + 0.2, pos.z);
        BlockPos ground = null;
        for (int i = 0; i < 6; i++) {
            BlockPos g = col.down(i + 1);
            if (w.getBlockState(g).isSideSolidFullSquare(w, g, Direction.UP)) { ground = g; break; }
        }
        if (ground == null) return null;
        return placement(w, p, ground.up(), reach, e.isOnGround() ? Lang.t("Kelyapti") : Lang.t("Sakrab kelyapti"),
                e.getUuid(), current);
    }

    /** Shu joyga web qo'yib bo'ladimi va qaysi nuqtaga qarash kerak (faqat haqiqatan ko'rinib turgan nuqta). */
    private Placement placement(ClientWorld w, ClientPlayerEntity p, BlockPos pos, double reach, String why, UUID target,
                                Placement current) {
        BlockState st = w.getBlockState(pos);
        if (!st.isReplaceable() || isWeb(w, pos)) return null;
        if (!st.getFluidState().isEmpty()) return null;   // suvda cobweb qo'yilmaydi / ishlamaydi
        if (nearSelf(p, pos, why.equals("Anti-mace"))) return null;
        // avvalgi nuqta hali yarasa o'shanda qolamiz - kamera titramasin
        if (current != null && current.pos.equals(pos) && clear(w, p, current.hit, pos, reach)) {
            return new Placement(pos, current.hit, why, target);
        }
        for (Direction toBase : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST,
                Direction.EAST, Direction.UP}) {
            BlockPos base = pos.offset(toBase);
            Direction face = toBase.getOpposite();
            BlockState bs = w.getBlockState(base);
            // cobweb qattiq emas, lekin unga ham bosib qo'yish mumkin (2-qavat shunday qo'yiladi)
            if (!bs.isOf(Blocks.COBWEB) && !bs.isSideSolidFullSquare(w, base, face)) continue;
            Vec3d mid = Vec3d.ofCenter(base).add(face.getOffsetX() * 0.5, face.getOffsetY() * 0.5, face.getOffsetZ() * 0.5);
            for (double a : SPOTS) {
                for (double b : SPOTS) {
                    Vec3d hit = switch (face.getAxis()) {
                        case X -> mid.add(0, a, b);
                        case Y -> mid.add(a, 0, b);
                        case Z -> mid.add(a, b, 0);
                    };
                    if (clear(w, p, hit, pos, reach)) return new Placement(pos, hit, why, target);
                }
            }
        }
        return null;
    }

    /** O'zimizni ilintirib qo'ymaylik: turgan joyimiz, yonimiz, tagimiz va yaqin ticklarda o'tadigan yo'limiz. */
    private static boolean nearSelf(ClientPlayerEntity p, BlockPos pos, boolean overhead) {
        BlockPos feet = p.getBlockPos();
        if (pos.equals(feet.down()) || pos.equals(feet) || pos.equals(feet.up())) return true;
        if (overhead) return false;
        Vec3d v = p.getVelocity();
        Box mine = p.getBoundingBox().stretch(v.x * 5, 0, v.z * 5).expand(0.6, 0.5, 0.6).stretch(0, -2, 0);
        return mine.intersects(new Box(pos));
    }

    /** Ko'zdan shu nuqtaga qaralsa, bosish aynan pos'ga qo'yadimi (blok ham, odam ham to'smaydi). */
    private static boolean clear(ClientWorld w, ClientPlayerEntity p, Vec3d point, BlockPos pos, double reach) {
        Vec3d eye = p.getEyePos();
        if (eye.distanceTo(point) > reach - 0.05) return false;
        Vec3d end = point.add(point.subtract(eye).normalize().multiply(0.05));
        BlockHitResult hit = w.raycast(new RaycastContext(eye, end, RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE, p));
        return placesAt(w, hit, pos) && !entityInWay(w, p, eye, hit.getPos());
    }

    /** Shu yuzaga bosilsa cobweb pos'da paydo bo'ladimi (va hech qanday menyu ochilmaydimi). */
    private static boolean placesAt(ClientWorld w, BlockHitResult hit, BlockPos pos) {
        if (hit.getType() != HitResult.Type.BLOCK) return false;
        BlockPos b = hit.getBlockPos();
        BlockState st = w.getBlockState(b);
        if (st.isReplaceable()) return b.equals(pos);   // o't ustiga bosilsa o'rniga qo'yiladi
        return b.offset(hit.getSide()).equals(pos) && st.createScreenHandlerFactory(w, b) == null;
    }

    /** Pritsel yo'lida mavjudot bormi (vanilla'da unda blok emas, u bosilgan bo'lardi). */
    private static boolean entityInWay(ClientWorld w, ClientPlayerEntity p, Vec3d eye, Vec3d to) {
        for (Entity e : w.getOtherEntities(p, new Box(eye, to).expand(1), e -> !e.isSpectator() && e.canHit())) {
            Box box = e.getBoundingBox().expand(e.getTargetingMargin());
            if (box.contains(eye) || box.raycast(eye, to).isPresent()) return true;
        }
        return false;
    }

    private long cooldownLeft(CobwebConfig cfg) {
        return Math.max(0, lastPlaced + Math.max(0, cfg.cooldownSec) * 20L - ticks);
    }

    private static double reach(ClientPlayerEntity p, CobwebConfig cfg) {
        return Math.min(cfg.reachTenths / 10.0, p.getBlockInteractionRange());
    }

    // ------------------------------------------------------------ cobweb'ni topish
    private static boolean hasWeb(ClientPlayerEntity p, CobwebConfig cfg) {
        for (int i = 0; i < (cfg.fromInventory ? 36 : 9); i++) {
            if (p.getInventory().getStack(i).isOf(Items.COBWEB)) return true;
        }
        return false;
    }

    /** Hotbar'dagi cobweb sloti; bo'lmasa inventardan hotbar'ga olib keladi. */
    private int takeWeb(MinecraftClient c, ClientPlayerEntity p) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(Items.COBWEB)) return i;
        for (int i = 9; i < 36; i++) {
            if (!p.getInventory().getStack(i).isOf(Items.COBWEB)) continue;
            int sel = p.getInventory().getSelectedSlot();
            int target = -1;
            for (int h = 0; h < 9; h++) if (h != sel && p.getInventory().getStack(h).isEmpty()) { target = h; break; }
            if (target < 0) target = sel == 8 ? 7 : 8;
            InvHelper.swap(c, p, i, target);
            borrowed = new int[] { i, target };
            return target;
        }
        return -1;
    }

    // ------------------------------------------------------------ yordamchilar
    private void trackVelocities(ClientWorld w, ClientPlayerEntity self) {
        for (PlayerEntity t : w.getPlayers()) track(t);
        if (CobwebConfig.get().targetMobs) {
            for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, self.getBoundingBox().expand(16),
                    e -> e instanceof Monster)) track(e);
        }
    }

    private void track(LivingEntity t) {
        Vec3d cur = t.getEntityPos();
        Vec3d prev = lastPos.get(t.getUuid());
        if (prev != null) {
            Vec3d v = cur.subtract(prev);
            velocity.put(t.getUuid(), v);
            boolean still = Math.hypot(v.x, v.z) < 0.03;
            stillFor.put(t.getUuid(), still ? stillFor.getOrDefault(t.getUuid(), 0) + 1 : 0);
        }
        lastPos.put(t.getUuid(), cur);
    }

    private List<LivingEntity> enemies(ClientWorld w, ClientPlayerEntity self, CobwebConfig cfg, double range) {
        return w.getEntitiesByClass(LivingEntity.class, self.getBoundingBox().expand(range), e -> {
            if (e == self || !e.isAlive() || e.distanceTo(self) > range || hired != null && !e.getUuid().equals(hired)) return false;
            if (e.isTouchingWater()) return false;   // suvda cobweb ishlamaydi
            if (e instanceof PlayerEntity pl) {
                return !pl.isSpectator() && !pl.isCreative() && !Friends.is(pl);
            }
            return cfg.targetMobs && e instanceof Monster;
        });
    }

    private static BlockPos feetOf(LivingEntity e) {
        return BlockPos.ofFloored(e.getX(), e.getY() + 0.2, e.getZ());
    }

    private static boolean isWeb(ClientWorld w, BlockPos pos) {
        return w.getBlockState(pos).isOf(Blocks.COBWEB);
    }

    private static boolean inWeb(ClientWorld w, LivingEntity e) {
        BlockPos f = feetOf(e);
        return isWeb(w, f) || isWeb(w, f.up());
    }

    public String hudLine(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        CobwebConfig cfg = CobwebConfig.get();
        if (p == null || !cfg.enabled || !cfg.hud) return null;
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s.isOf(Items.COBWEB)) n += s.getCount();
        }
        long left = (cooldownLeft(cfg) + 19) / 20;
        return "§fCobweb: " + (n == 0 ? "§c0" : "§f" + n) + (left > 0 ? " §7(" + left + "s)" : "");
    }
}
