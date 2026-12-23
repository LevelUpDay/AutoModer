package uz.autocpvp;

import uz.friends.Friends;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.autopvp.PvpConfig;
import uz.playerchase.PlayerChaseClient;
import uz.spearlunger.Grip;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Lang;
import uz.spearlunger.PearlHelper;
import uz.spearlunger.Rotations;
import uz.spearlunger.SmoothLook;
import uz.spearlunger.Steer;
import uz.spearlunger.TargetMotion;
import uz.spearlunger.UseHelper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Auto CPVP: obsidian qo'yish -> crystal -> portlatish, totem tez ketsa pearl bilan qochish. Har bir narsa avval
 * hotbar'dan ko'rinib tanlanadi, kamera silliq buriladi va faqat pritsel haqiqatan o'sha joyda bo'lsa bosiladi.
 */
public class CpvpController {
    /** Crystal joyi: obsidian bloki, dushmanga va o'zimizga zarar. */
    public record Spot(BlockPos pos, float enemy, float self) {
        double score() { return enemy - self * 0.6; }
    }

    private enum Escape { NONE, PEARL, FLY, EAT }

    /** Dushman urilgach shuncha tick ichida obsidian qo'yiladi. */
    private static final int ARMED = 50;

    private final Grip grip = new Grip();
    private final Random rng = new Random();
    private List<Spot> spots = List.of();
    private PlayerEntity target = null;
    private long ticks = 0;
    private boolean stepping = false;
    private int armed = 0, wait = 0, idle = 0, acting = 0;
    /** Bosilgan, lekin hali natijasi ko'rinmagan joylar: qachongacha tegmaymiz. */
    private final Map<BlockPos, Long> busyPos = new HashMap<>();
    private final Map<Integer, Long> hitCrystals = new HashMap<>();

    private Spot plannedObsidian = null;
    private long plannedAt = 0;

    private final Deque<Long> pops = new ArrayDeque<>();
    private Escape escape = Escape.NONE;
    private int escapeTicks = 0;
    private Vec3d refuge = null;

    // ------------------------------------------------------------ tashqaridan
    public boolean busy() { return acting > 0 || escape == Escape.PEARL || escape == Escape.EAT; }

    List<Spot> shown() {
        CpvpConfig cfg = CpvpConfig.get();
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        if (!cfg.enabled || !cfg.hud || p == null) return List.of();
        if (cfg.onlyHolding && !p.getMainHandStack().isOf(Items.END_CRYSTAL) && !p.getOffHandStack().isOf(Items.END_CRYSTAL)) return List.of();
        return spots.subList(0, Math.min(spots.size(), Math.max(1, cfg.count)));
    }

    String targetName() { return target == null ? null : target.getName().getString(); }

    /** O'yinchi (yoki boshqa modul) dushmanni urdi. */
    void onHit(PlayerEntity t) {
        if (CpvpConfig.get().obsidian == 1 || PvpConfig.get().enabled) armed = ARMED;
    }

    /** Player Chase nishonga yetib keldi. */
    public void onArrive() {
        if (CpvpConfig.get().afterChase) armed = ARMED + 30;
    }

    /** Totem ishladi (EntityStatus 35, o'zimiz). */
    public void onPop() { pops.addLast(ticks); }

    // ------------------------------------------------------------ Auto PvP boshqaruvi
    private long foughtAt = -10;

    /** Bitta umumiy "qo'l": ikkala modul narsalarni bir-biriga xalaqit bermay oladi. */
    public Grip grip() { return grip; }

    /** Crystal jangining bitta ticki. true = shu tick band (slot va kamera bizniki). */
    public boolean fight(MinecraftClient c, ClientPlayerEntity p, PlayerEntity t, CpvpConfig o) {
        if (escape != Escape.NONE || p.isUsingItem() || p.isGliding()) return false;
        stepping = false;   // tugmalarni Auto PvP har tick boshida qo'yib yuboradi
        target = t;
        foughtAt = ticks;
        spots = crystalSpots(c.world, p, o);
        if (!attack(c, p, o)) return false;
        acting = 4;
        return true;
    }

    /** Pearl bilan qochishni boshlaydi. false = pearl yoki xavfsiz joy yo'q. */
    public boolean flee(MinecraftClient c, ClientPlayerEntity p, PlayerEntity t, CpvpConfig o) {
        if (escape != Escape.NONE) return true;
        if (!have(p, Items.ENDER_PEARL, o) || p.getItemCooldownManager().isCoolingDown(new ItemStack(Items.ENDER_PEARL))) return false;
        target = t;
        refuge = refuge(c, p, o);
        if (refuge == null) return false;
        set(Escape.PEARL);
        pops.clear();
        return true;
    }

    /** true = hali qochyapmiz. */
    public boolean fleeing(MinecraftClient c, ClientPlayerEntity p, CpvpConfig o) {
        if (escape != Escape.NONE) escape(c, p, o);
        return escape != Escape.NONE;
    }

    public int recentPops() { return pops.size(); }

    // ------------------------------------------------------------ tick
    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        CpvpConfig cfg = CpvpConfig.get();
        while (AutoCpvpClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            CpvpConfig.save();
            if (p != null) p.sendMessage(Text.literal(cfg.enabled ? "§aAuto CPVP: ON" : "§cAuto CPVP: OFF"), true);
        }
        ticks++;
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive() || p.isSpectator()) {
            reset(c);
            return;
        }
        if (!PvpConfig.get().enabled) stopStepping();   // aks holda fight/fleeing o'zi to'xtatadi (shu tickdagi qadam yo'qolmasin)
        grip.tick();
        if (armed > 0) armed--;
        if (acting > 0) acting--;
        if (wait > 0) wait--;
        busyPos.values().removeIf(t -> t <= ticks);
        hitCrystals.values().removeIf(t -> t <= ticks);
        while (!pops.isEmpty() && ticks - pops.peekFirst() > cfg.escapeWindow) pops.pollFirst();

        if (PvpConfig.get().enabled) {   // Auto PvP o'zi chaqiradi (fight / flee)
            if (ticks - foughtAt > 2) spots = List.of();
            return;
        }
        if (!cfg.enabled) {
            spots = List.of();
            target = null;
            if (escape == Escape.EAT) c.options.useKey.setPressed(false);
            escape = Escape.NONE;
            if (grip.active() && !InvHelper.screenOpen(c)) grip.release(c, p);
            return;
        }
        target = pickTarget(c, p, cfg);
        spots = target == null ? List.of() : crystalSpots(c.world, p, cfg);
        if (InvHelper.screenOpen(c)) return;

        if (escape != Escape.NONE || shouldEscape(c, p, cfg)) {
            escape(c, p, cfg);
            return;
        }
        // boshqa to'liq avtomatik modul boshqaryapti yoki o'yinchi o'zi biror narsa ishlatyapti (olma, qalqon)
        boolean pause = PvpConfig.get().enabled || PlayerChaseClient.CONTROLLER.busy() || p.isUsingItem() || p.isGliding();
        if (target == null || pause || !attack(c, p, cfg)) {
            if (++idle >= 6 && grip.active() && !pause && grip.release(c, p)) idle = 0;
        } else {
            idle = 0;
            acting = 4;
        }
    }

    private void reset(MinecraftClient c) {
        if (escape == Escape.EAT) c.options.useKey.setPressed(false);
        escape = Escape.NONE;
        spots = List.of();
        target = null;
        grip.clear();
        pops.clear();
        armed = acting = 0;
    }

    private static PlayerEntity pickTarget(MinecraftClient c, ClientPlayerEntity p, CpvpConfig cfg) {
        PlayerEntity best = null;
        double d = cfg.range;
        for (PlayerEntity e : c.world.getPlayers()) {
            if (enemy(p, e, cfg) && e.distanceTo(p) < d) {
                d = e.distanceTo(p);
                best = e;
            }
        }
        return best;
    }

    private static boolean enemy(ClientPlayerEntity p, PlayerEntity e, CpvpConfig cfg) {
        if (e == p || !e.isAlive() || e.isSpectator() || e.isCreative()) return false;
        return !Friends.is(e);
    }

    // ------------------------------------------------------------ hujum
    /** Navbatdagi ish: portlatish > crystal > obsidian. false = qiladigan ish yo'q. */
    private boolean attack(MinecraftClient c, ClientPlayerEntity p, CpvpConfig cfg) {
        if (cfg.breakCrystal) {
            EndCrystalEntity best = null;
            double bestScore = 0;
            for (EndCrystalEntity e : c.world.getEntitiesByClass(EndCrystalEntity.class, p.getBoundingBox().expand(6), Entity::isAlive)) {
                if (hitCrystals.containsKey(e.getId()) || Rotations.boxDistance(p.getEyePos(), e.getBoundingBox()) > p.getEntityInteractionRange() - 0.1) continue;
                Spot s = judge(c.world, p, cfg, e.getBlockPos().down(), e.getEntityPos());
                if (s != null && s.score() > bestScore && point(p, e) != null) {
                    bestScore = s.score();
                    best = e;
                }
            }
            if (best != null) {
                explode(c, p, cfg, best);
                return true;
            }
        }
        if (cfg.placeCrystal && !busyWaiting() && have(p, Items.END_CRYSTAL, cfg)) {
            for (Spot s : spots) {
                if (busyPos.containsKey(s.pos)) continue;
                Vec3d at = visible(c.world, p, s.pos, null);
                if (at == null || !reachable(p, s.pos)) continue;
                if (use(c, p, cfg, Items.END_CRYSTAL, at, s.pos, null)) busyPos.put(s.pos, ticks + settle(c));
                return true;
            }
        }
        if (cfg.placeCrystal && !busyWaiting() && (cfg.obsidian == 2 || armed > 0) && have(p, Items.END_CRYSTAL, cfg)
                && have(p, Items.OBSIDIAN, cfg)) {
            if (plannedObsidian == null || ticks - plannedAt > 3) {
                plannedObsidian = obsidianSpot(c.world, p, cfg);
                plannedAt = ticks;
            }
            if (plannedObsidian != null) {
                BlockPos pos = plannedObsidian.pos;
                Vec3d[] at = support(c.world, p, pos);
                if (at == null) {
                    plannedObsidian = null;
                    return true;
                }
                if (use(c, p, cfg, Items.OBSIDIAN, at[0], pos.offset(Direction.getFacing(at[1]).getOpposite()), Direction.getFacing(at[1]))) {
                    busyPos.put(pos, ticks + 2);
                    plannedObsidian = null;
                }
                return true;
            }
        }
        if (busyWaiting()) return true;
        return armed > 0 && have(p, Items.END_CRYSTAL, cfg) && have(p, Items.OBSIDIAN, cfg) && stepBack(c, p, cfg);
    }

    /** Dushmanga juda yaqinmiz - portlash o'zimizga ham tegadi: unga qarab turib 2-3 blok orqaga yuramiz. */
    private boolean stepBack(MinecraftClient c, ClientPlayerEntity p, CpvpConfig cfg) {
        double d = p.distanceTo(target);
        if (!cfg.stepBack || d > 3.2 || !p.isOnGround()) return false;
        Vec3d away = p.getEntityPos().subtract(target.getEntityPos()).multiply(1, 0, 1);
        away = away.length() < 0.1 ? Vec3d.fromPolar(0, p.getYaw() + 180) : away.normalize();
        BlockPos next = BlockPos.ofFloored(p.getEntityPos().add(away).add(0, -0.5, 0));
        // orqada jar yoki devor bo'lsa chekinmaymiz
        if (c.world.getBlockState(next).getCollisionShape(c.world, next).isEmpty()
                || !c.world.getBlockState(next.up()).getCollisionShape(c.world, next.up()).isEmpty()) return false;
        look(p, target.getEntityPos().add(0, 0.6, 0), cfg);
        Steer.press(c, (float) Math.toDegrees(Math.atan2(-away.x, away.z)), false, false, false);
        stepping = true;
        return true;
    }

    private void stopStepping() {
        if (stepping) KeyBinding.updatePressedStates();   // tugmalar yana o'yinchining haqiqiy bosishiga qaytadi
        stepping = false;
    }

    /** Oldingi bosishning natijasi serverdan kelishini kutyapmiz. */
    private boolean busyWaiting() { return !busyPos.isEmpty(); }

    private static int settle(MinecraftClient c) { return (int) Math.ceil(TargetMotion.ping(c)) + 6; }

    private boolean have(ClientPlayerEntity p, Item it, CpvpConfig cfg) {
        return Grip.find(p, s -> s.isOf(it) ? 1 : 0, cfg.fromInventory) >= 0;
    }

    private void explode(MinecraftClient c, ClientPlayerEntity p, CpvpConfig cfg, EndCrystalEntity e) {
        Vec3d at = point(p, e);
        look(p, at, cfg);
        if (wait > 0) return;
        // zarbadan keyin 10 tick himoya: hozir portlatsak zarar behuda ketadi (serverga yetguncha ping o'tadi)
        if (cfg.waitHurt && target != null && target.hurtTime > Math.round(TargetMotion.ping(c)) + 1) return;
        Vec3d eye = p.getEyePos(), end = eye.add(Vec3d.fromPolar(p.getPitch(), p.getYaw()).multiply(p.getEntityInteractionRange()));
        if (e.getBoundingBox().raycast(eye, end).isEmpty() || !clear(p, e.getBoundingBox().raycast(eye, end).get(), e)) return;
        if (!uz.spearlunger.Guard.canHit(c, p, e)) return;
        if (!grip.active()) grip.begin(p);
        c.interactionManager.attackEntity(p, e);
        p.swingHand(Hand.MAIN_HAND);
        hitCrystals.put(e.getId(), ticks + settle(c));
        pauseClicks(cfg);
    }

    /** Narsani qo'lga olib, at nuqtaga qarab, pritsel aynan block'da bo'lsa bosadi. true = bosildi. */
    private boolean use(MinecraftClient c, ClientPlayerEntity p, CpvpConfig cfg, Item item, Vec3d at, BlockPos block, Direction side) {
        if (!grip.active()) grip.begin(p);
        look(p, at, cfg);
        boolean ready = grip.hold(c, p, s -> s.isOf(item) ? 1 : 0, cfg.holdTicks);
        if (!ready || wait > 0) return false;
        BlockHitResult hit = UseHelper.look(c.world, p, RaycastContext.FluidHandling.NONE);
        if (hit == null || !hit.getBlockPos().equals(block) || side != null && hit.getSide() != side
                || !clear(p, hit.getPos(), null)) return false;
        if (!uz.spearlunger.Guard.canPlace(c, p, hit)) return false;
        if (!c.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit).isAccepted()) return false;
        p.swingHand(Hand.MAIN_HAND);
        pauseClicks(cfg);
        return true;
    }

    private void pauseClicks(CpvpConfig cfg) {
        wait = Math.max(1, cfg.delay) + rng.nextInt(Math.max(0, cfg.randomDelay) + 1);
    }

    private static void look(ClientPlayerEntity p, Vec3d at, CpvpConfig cfg) {
        Vec3d eye = p.getEyePos().add(p.getVelocity().x, 0, p.getVelocity().z);
        SmoothLook.exact(p, Rotations.yawTo(eye, at), Rotations.pitchTo(eye, at), cfg.turnSpeed);
    }

    // ------------------------------------------------------------ joylarni baholash
    /** Do'stga bundan ko'p zarar beradigan portlash qilinmaydi. */
    private static final float FRIEND_MAX = 2;

    private Spot judge(ClientWorld w, ClientPlayerEntity p, CpvpConfig cfg, BlockPos ground, Vec3d boom) {
        if (target == null || Blast.upperBound(w, boom, target) < cfg.minDamage) return null;
        float self = Blast.damage(w, boom, p, ground);
        // totem borligiga ishonmaymiz: o'zimizni o'ldiradigan portlash hech qachon kerak emas
        if (self > cfg.maxSelf || self >= p.getHealth() + p.getAbsorptionAmount() - 1) return null;
        for (PlayerEntity f : w.getPlayers()) {   // yonimizdagi do'st ham portlab ketmasin
            if (f != p && Friends.is(f) && Blast.damage(w, boom, f, ground) > FRIEND_MAX) return null;
        }
        float enemy = Blast.damage(w, boom, target, ground);
        return enemy < cfg.minDamage || enemy <= self * (enemy < 4 ? 1.2f : 0.8f) ? null : new Spot(ground, enemy, self);
    }

    private static Vec3d boom(BlockPos ground) {
        return new Vec3d(ground.getX() + 0.5, ground.getY() + 1, ground.getZ() + 0.5);
    }

    private static boolean freeAbove(ClientWorld w, BlockPos ground) {
        BlockPos up = ground.up();
        return w.getBlockState(up).isAir() && w.getOtherEntities(null, new Box(up.getX(), up.getY(), up.getZ(),
                up.getX() + 1, up.getY() + 2, up.getZ() + 1)).isEmpty();
    }

    /** Qo'yilgan crystal'ni ura olamizmi. */
    private static boolean reachable(ClientPlayerEntity p, BlockPos ground) {
        Vec3d b = boom(ground);
        return Rotations.boxDistance(p.getEyePos(), new Box(b.x - 1, b.y, b.z - 1, b.x + 1, b.y + 2, b.z + 1)) < p.getEntityInteractionRange() - 0.15;
    }

    private List<Spot> crystalSpots(ClientWorld w, ClientPlayerEntity p, CpvpConfig cfg) {
        double reach = p.getBlockInteractionRange();
        int r = MathHelper.ceil(reach);
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos b : BlockPos.iterateOutwards(BlockPos.ofFloored(p.getEyePos()), r, r, r)) {
            BlockState st = w.getBlockState(b);
            if (!st.isOf(Blocks.OBSIDIAN) && !st.isOf(Blocks.BEDROCK)) continue;
            if (Rotations.boxDistance(p.getEyePos(), new Box(b)) > reach || !freeAbove(w, b)) continue;
            found.add(b.toImmutable());
        }
        return best(w, p, cfg, found, 20);
    }

    /** Dushman atrofidagi obsidian qo'ysa bo'ladigan eng foydali joy. */
    private Spot obsidianSpot(ClientWorld w, ClientPlayerEntity p, CpvpConfig cfg) {
        Vec3d at = TargetMotion.predict(w, target, TargetMotion.ping(MinecraftClient.getInstance()) + 3);
        BlockPos feet = BlockPos.ofFloored(at.add(0, 0.2, 0));
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos b : BlockPos.iterate(feet.add(-3, -2, -3), feet.add(3, 1, 3))) {
            if (busyPos.containsKey(b) || !w.getBlockState(b).isReplaceable() || !w.getFluidState(b).isEmpty()) continue;
            if (Rotations.boxDistance(p.getEyePos(), new Box(b)) > p.getBlockInteractionRange() || !freeAbove(w, b) || !reachable(p, b)) continue;
            if (!w.getOtherEntities(null, new Box(b), Entity::isAlive).isEmpty()) continue;
            if (support(w, p, b) != null) found.add(b.toImmutable());
        }
        List<Spot> l = best(w, p, cfg, found, 12);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Aniq hisob (nurlar) qimmat - avval tez taxmin bo'yicha saralanib, faqat eng yaxshilari hisoblanadi. */
    private List<Spot> best(ClientWorld w, ClientPlayerEntity p, CpvpConfig cfg, List<BlockPos> found, int limit) {
        found.sort(Comparator.comparingDouble(b -> target.squaredDistanceTo(boom(b)) - 0.5 * p.squaredDistanceTo(boom(b))));
        List<Spot> l = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, found.size()); i++) {
            Spot s = judge(w, p, cfg, found.get(i), boom(found.get(i)));
            if (s != null) l.add(s);
        }
        l.sort(Comparator.comparingDouble(s -> -s.score()));
        return l;
    }

    // ------------------------------------------------------------ ko'rinish (pritsel qayerga)
    /** pos yonidagi qattiq blokning ko'rinib turgan yuzasi: {nuqta, yuza yo'nalishi}. */
    public static Vec3d[] support(ClientWorld w, ClientPlayerEntity p, BlockPos pos) {
        for (Direction d : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos n = pos.offset(d);
            BlockState st = w.getBlockState(n);
            if (st.isReplaceable() || st.createScreenHandlerFactory(w, n) != null || st.isOf(Blocks.RESPAWN_ANCHOR)) continue;
            Vec3d at = visible(w, p, n, d.getOpposite());
            if (at != null) return new Vec3d[] {at, Vec3d.of(d.getOpposite().getVector())};
        }
        return null;
    }

    /** Blokning (berilgan yoki istalgan) yuzasida ko'zdan to'siqsiz ko'rinadigan, eng kam burilish kerak nuqta. */
    private static Vec3d visible(ClientWorld w, ClientPlayerEntity p, BlockPos b, Direction side) {
        Vec3d eye = p.getEyePos(), best = null, dir = p.getRotationVec(1f);
        double bestDot = -2;
        for (Direction d : Direction.values()) {
            if (side != null && d != side) continue;
            Vec3d n = Vec3d.of(d.getVector()), face = Vec3d.ofCenter(b).add(n.multiply(0.5));
            if (eye.subtract(face).dotProduct(n) <= 0.01) continue;
            for (int i = 0; i < 9; i++) {
                double u = (i % 3 - 1) * 0.33, v = (i / 3 - 1) * 0.33;
                Vec3d at = d.getAxis() == Direction.Axis.Y ? face.add(u, 0, v) : d.getAxis() == Direction.Axis.X ? face.add(0, u, v) : face.add(u, v, 0);
                if (eye.distanceTo(at) > p.getBlockInteractionRange() - 0.05) continue;
                double dot = dir.dotProduct(at.subtract(eye).normalize());
                if (dot <= bestDot) continue;
                BlockHitResult hit = w.raycast(new RaycastContext(eye, at.subtract(n.multiply(0.05)), RaycastContext.ShapeType.OUTLINE,
                        RaycastContext.FluidHandling.NONE, p));
                if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(b) || hit.getSide() != d || !clear(p, at, null)) continue;
                bestDot = dot;
                best = at;
            }
        }
        return best;
    }

    /** Crystal'ning ko'rinadigan nuqtasi. */
    private static Vec3d point(ClientPlayerEntity p, Entity e) {
        Box b = e.getBoundingBox();
        Vec3d eye = p.getEyePos();
        for (double h : new double[] {0.5, 0.75, 0.25}) {
            for (double s : new double[] {0, 0.3, -0.3}) {
                Vec3d side = new Vec3d(-(b.getCenter().z - eye.z), 0, b.getCenter().x - eye.x).normalize().multiply(s * b.getLengthX());
                Vec3d at = new Vec3d(b.getCenter().x, b.minY + h * b.getLengthY(), b.getCenter().z).add(side);
                var in = b.contains(eye) ? java.util.Optional.of(at) : b.raycast(eye, at);
                if (in.isEmpty() || eye.distanceTo(in.get()) > p.getEntityInteractionRange() - 0.05) continue;
                if (clear(p, in.get(), e)) return at;
            }
        }
        return null;
    }

    /** Ko'zdan nuqtagacha boshqa mavjudot (yoki blok) to'sib turmaydimi. */
    private static boolean clear(ClientPlayerEntity p, Vec3d at, Entity except) {
        Vec3d eye = p.getEyePos();
        for (Entity e : p.getEntityWorld().getOtherEntities(p, new Box(eye, at).expand(1), x -> x.canHit() && x != except)) {
            if (e.getBoundingBox().expand(e.getTargetingMargin()).raycast(eye, at).isPresent()) return false;
        }
        return except == null || p.getEntityWorld().raycast(new RaycastContext(eye, at, RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE, p)).getType() == HitResult.Type.MISS;
    }

    // ------------------------------------------------------------ qochish
    private boolean shouldEscape(MinecraftClient c, ClientPlayerEntity p, CpvpConfig cfg) {
        if (!cfg.escape || PvpConfig.get().enabled || !have(p, Items.ENDER_PEARL, cfg)
                || p.getItemCooldownManager().isCoolingDown(new ItemStack(Items.ENDER_PEARL))) return false;
        boolean many = pops.size() >= Math.max(1, cfg.escapePops);
        boolean last = target != null && cfg.escapeHealth > 0 && !pops.isEmpty() && p.getHealth() + p.getAbsorptionAmount() <= cfg.escapeHealth
                && !have(p, Items.TOTEM_OF_UNDYING, cfg) && !p.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING);
        if (!many && !last) return false;
        refuge = refuge(c, p, cfg);
        if (refuge == null) return false;
        escape = Escape.PEARL;
        escapeTicks = 0;
        pops.clear();
        p.sendMessage(Text.literal(Lang.t("§eAuto CPVP: totem tez ketyapti - qochamiz")), true);
        return true;
    }

    private void escape(MinecraftClient c, ClientPlayerEntity p, CpvpConfig cfg) {
        escapeTicks++;
        switch (escape) {
            case PEARL -> {
                float[] aim = PearlHelper.plan(c, p, refuge, 3);
                if (aim == null || escapeTicks > 40) {
                    refuge = refuge(c, p, cfg);
                    if (refuge == null || escapeTicks > 40) set(Escape.NONE);
                    return;
                }
                if (!grip.active()) grip.begin(p);
                SmoothLook.exact(p, aim[0], aim[1], cfg.turnSpeed);
                boolean ready = grip.hold(c, p, s -> s.isOf(Items.ENDER_PEARL) ? 1 : 0, cfg.holdTicks);
                if (!ready || Math.abs(MathHelper.wrapDegrees(aim[0] - p.getYaw())) > 2 || Math.abs(aim[1] - p.getPitch()) > 2) return;
                c.interactionManager.interactItem(p, Hand.MAIN_HAND);
                p.swingHand(Hand.MAIN_HAND);
                refuge = p.getEntityPos();
                set(Escape.FLY);
            }
            case FLY -> {
                boolean landed = p.getEntityPos().distanceTo(refuge) > 8;
                if (!landed && escapeTicks < 80) return;
                set(landed && cfg.eatAfter && apple(p, cfg) ? Escape.EAT : Escape.NONE);
            }
            case EAT -> {
                boolean near = target != null && target.distanceTo(p) < 5;
                boolean done = escapeTicks > 10 && !p.isUsingItem() && p.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.ABSORPTION);
                if (near || done || escapeTicks > 70 || !apple(p, cfg)) {
                    c.options.useKey.setPressed(false);
                    set(Escape.NONE);
                    return;
                }
                if (!grip.active()) grip.begin(p);
                if (p.isUsingItem() || grip.hold(c, p, CpvpController::appleScore, 1)) c.options.useKey.setPressed(true);
            }
            default -> { }
        }
    }

    private void set(Escape e) {
        escape = e;
        escapeTicks = 0;
        idle = 0;
    }

    private static int appleScore(ItemStack s) {
        return s.isOf(Items.ENCHANTED_GOLDEN_APPLE) ? 2 : s.isOf(Items.GOLDEN_APPLE) ? 1 : 0;
    }

    private static boolean apple(ClientPlayerEntity p, CpvpConfig cfg) {
        return Grip.find(p, CpvpController::appleScore, cfg.fromInventory) >= 0;
    }

    /** Dushmanlardan uzoq, xavfsiz (yer bor, lava/suv/bo'shliq yo'q), iloji bo'lsa ko'rinmaydigan joy. */
    private static Vec3d refuge(MinecraftClient c, ClientPlayerEntity p, CpvpConfig cfg) {
        ClientWorld w = c.world;
        List<PlayerEntity> foes = new ArrayList<>();
        for (PlayerEntity e : w.getPlayers()) if (enemy(p, e, cfg) && e.distanceTo(p) < 64) foes.add(e);
        Map<Vec3d, Double> found = new HashMap<>();
        for (int a = 0; a < 360; a += 15) {
            Vec3d dir = Vec3d.fromPolar(0, a);
            for (int d : new int[] {40, 32, 25, 18, 12}) {
                Vec3d at = stand(w, p, p.getX() + dir.x * d, p.getZ() + dir.z * d);
                if (at == null) continue;
                double score = 40;
                for (PlayerEntity e : foes) score = Math.min(score, e.getEntityPos().distanceTo(at));
                if (score < 10) continue;
                if (!foes.isEmpty() && w.raycast(new RaycastContext(foes.get(0).getEyePos(), at.add(0, 1.5, 0), RaycastContext.ShapeType.COLLIDER,
                        RaycastContext.FluidHandling.NONE, p)).getType() == HitResult.Type.BLOCK) score += 12;
                found.put(at, score - Math.abs(at.y - p.getY()) * 0.3);
            }
        }
        List<Vec3d> order = new ArrayList<>(found.keySet());
        order.sort(Comparator.comparingDouble(v -> -found.get(v)));
        for (int i = 0; i < Math.min(14, order.size()); i++) if (PearlHelper.plan(c, p, order.get(i), 2) != null) return order.get(i);
        return null;
    }

    private static Vec3d stand(ClientWorld w, ClientPlayerEntity p, double x, double z) {
        for (int y = p.getBlockY() + 8; y > p.getBlockY() - 14; y--) {
            BlockPos b = BlockPos.ofFloored(x, y, z);
            BlockState st = w.getBlockState(b);
            if (st.getCollisionShape(w, b).isEmpty()) {
                if (!w.getFluidState(b).isEmpty()) return null;
                continue;
            }
            if (st.isOf(Blocks.MAGMA_BLOCK) || st.isOf(Blocks.CACTUS)) return null;
            for (int i = 1; i <= 2; i++) if (!w.getBlockState(b.up(i)).getCollisionShape(w, b.up(i)).isEmpty() || w.getBlockState(b.up(i)).isOf(Blocks.FIRE)) return null;
            return new Vec3d(b.getX() + 0.5, y + 1, b.getZ() + 0.5);
        }
        return null;
    }
}
