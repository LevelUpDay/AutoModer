package uz.spearlunger;

import uz.friends.Friends;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * X - nishonga lunge. Yerga tushib qolsa to'xtamaydi: nishonga qarab yuguradi, nayza cooldown'i to'lishi bilan sakrab
 * lunge qiladi. Yaqinlashgach wind charge bilan ko'tariladi, havoda (cooldown to'lgach) aynan nishon ustiga tushadigan
 * paytda lunge qiladi va mace bilan uradi. Mace yoki wind charge bo'lmasa yugurib borib oddiy uradi.
 */
final class LungeTarget {
    private enum Phase { PREPARE, APPROACH, LAUNCH, RISE, FLIGHT }

    /** Narsa qo'lda shuncha tick turgach ishlatiladi. */
    private static final int HOLD = 2;
    /** Wind charge'ni tayyorlash, u bilan uchish va oddiy sakrash qancha davom etadi (tick, o'lchangan). */
    private static final int LAUNCH_TICKS = 8, FLIGHT_TICKS = 27, HOP_TICKS = 12;

    private final LungeController lunge;
    private final Grip grip;
    private LivingEntity target;
    private Phase phase;
    private int phaseTicks, running, launches;
    private boolean pressed = false;
    private float aimYaw = 0;
    String status = "";

    LungeTarget(LungeController lunge, Grip grip) {
        this.lunge = lunge;
        this.grip = grip;
    }

    LivingEntity target() { return target; }

    void start(ClientPlayerEntity p, LivingEntity t) {
        target = t;
        running = launches = 0;
        set(Phase.PREPARE);
        grip.begin(p);
    }

    private void set(Phase ph) {
        phase = ph;
        phaseTicks = 0;
    }

    /** Mace bilan ustiga tushyapti va urolmay qolsa ham o'lmaydi - Auto Clutch aralashmasin. */
    boolean diving(ClientPlayerEntity p) {
        if (phase != Phase.FLIGHT && phase != Phase.RISE || target == null) return false;
        return p.fallDistance + Math.max(0, p.getY() - target.getY()) - 3 < p.getHealth() - 2;
    }

    void releaseKeys(MinecraftClient c) {
        if (!pressed) return;
        pressed = false;
        for (var k : new net.minecraft.client.option.KeyBinding[] {c.options.forwardKey, c.options.backKey,
                c.options.leftKey, c.options.rightKey, c.options.sprintKey, c.options.jumpKey}) k.setPressed(false);
    }

    /** null = davom etyapti, aks holda tugash xabari. */
    String tick(MinecraftClient c, ClientPlayerEntity p) {
        Config cfg = Config.get();
        phaseTicks++;
        if (target == null || Friends.is(target) || !target.isAlive() || target.isRemoved()) return Lang.t("§eX: nishon yo'qoldi.");
        if (++running > cfg.targetTimeoutTicks) return Lang.t("§eX: vaqt tugadi.");
        return switch (phase) {
            case PREPARE -> prepare(c, p, cfg);
            case APPROACH -> approach(c, p, cfg);
            case LAUNCH -> launch(c, p, cfg);
            case RISE -> rise(c, p, cfg);
            case FLIGHT -> flight(c, p, cfg);
        };
    }

    // ------------------------------------------------------------ narsalar
    static int wind(ItemStack s) { return s.isOf(Items.WIND_CHARGE) ? 1 : 0; }

    /** Wind Burst > Breach > Density > oddiy mace. */
    static int mace(ItemStack s) {
        if (!s.isOf(Items.MACE)) return 0;
        return Grip.enchant(s, "wind_burst") > 0 ? 4 : Grip.enchant(s, "breach") > 0 ? 3 : Grip.enchant(s, "density") > 0 ? 2 : 1;
    }

    private static int melee(ItemStack s) {
        String id = Grip.id(s);
        return id.endsWith("_sword") ? 200 + Grip.quality(s) : id.endsWith("_axe") ? 100 + Grip.quality(s) : mace(s);
    }

    private static boolean has(ClientPlayerEntity p, java.util.function.ToIntFunction<ItemStack> f) {
        return Grip.find(p, f, true) >= 0;
    }

    /** Hammasi bitta inventar ochishda olinadi. */
    private String prepare(MinecraftClient c, ClientPlayerEntity p, Config cfg) {
        status = Lang.t("tayyorlanish");
        if (grip.take(c, p, LungeController::lungeScore) || grip.take(c, p, LungeTarget::mace)) return null;
        if (cfg.windChargeJump && has(p, LungeTarget::mace) && grip.take(c, p, LungeTarget::wind)) return null;
        if (c.currentScreen == null) set(highAbove(p) ? Phase.FLIGHT : Phase.APPROACH);
        return null;
    }

    private boolean highAbove(ClientPlayerEntity p) {
        return !p.isOnGround() && p.getY() - target.getY() > 4 && has(p, LungeTarget::mace);
    }

    // ------------------------------------------------------------ yerda
    private String approach(MinecraftClient c, ClientPlayerEntity p, Config cfg) {
        if (highAbove(p)) {
            set(Phase.FLIGHT);
            return null;
        }
        double d = p.distanceTo(target), hd = horizontal(p.getEntityPos(), target.getEntityPos());
        boolean canLaunch = cfg.windChargeJump && launches < 3 && has(p, LungeTarget::mace) && has(p, LungeTarget::wind)
                && Math.abs(p.getY() - target.getY()) < 6;
        if (hd < 3.4 && !(canLaunch && hd > 2.5 && launches == 0)) return strike(c, p, cfg);
        status = String.format(Lang.t("yaqinlashish %.0f m"), d);
        run(c, p, hd);
        // wind charge: tayyorlanish (~8 tick) va uchish (~28 tick) davomida shu tezlik bilan nishonga yetamizmi
        if (canLaunch && phaseTicks > 2 && travel(speedTo(p), LAUNCH_TICKS + FLIGHT_TICKS, true) > needAt(c, p, LAUNCH_TICKS + FLIGHT_TICKS) - 2.5) {
            set(Phase.LAUNCH);
            return null;
        }
        // lunge kuchi qarash burchagi bilan o'lchanadi: yaqin nishondan o'tib ketmaslik uchun pastroqqa qaraladi
        double gap = needAt(c, p, HOP_TICKS) - travel(speedTo(p), HOP_TICKS, true);
        double power = (canLaunch ? gap : gap - 1.5) / travel(0.458 * Math.max(1, lunge.lungeLevel(p)), HOP_TICKS, false);
        // bizdek tez qochayotganga yugurib yetib bo'lmaydi - yaqin bo'lsa ham kuchsizroq lunge kerak
        if (hd > 4 && speedTo(p) < 0.6 && TargetMotion.velocity(target, 8).horizontalLength() > 0.2) power = Math.max(power, 0.4);
        if (power < 0.3) {   // o'zi yetib boradi - qilichni oldindan olamiz (uning ham cooldown'i bor)
            aim(c, p, cfg, Math.min(12, hd / 0.7), 0);
            if (!canLaunch && hd < 7) grip.hold(c, p, LungeTarget::melee, HOLD);
            else lunge.step(c, p, false);
            return null;
        }
        float pitch = (float) Math.toDegrees(Math.acos(Math.min(1, power)));
        aim(c, p, cfg, Math.min(12, hd / 0.7), pitch);
        lunge.step(c, p, facing(aimYaw, p, 6, pitch) && !p.isOnGround() && p.getVelocity().y > 0);
        return null;
    }

    /** Nishon t tickdan keyin bizdan (gorizontal) qancha uzoqda bo'ladi. */
    private double needAt(MinecraftClient c, ClientPlayerEntity p, int t) {
        return horizontal(p.getEntityPos(), TargetMotion.predict(c.world, target, t + TargetMotion.latency(c) / 2));
    }

    /** Hozirgi tezligimizning nishon tomonga yo'nalgan qismi. */
    private double speedTo(ClientPlayerEntity p) {
        Vec3d v = p.getVelocity(), d = target.getEntityPos().subtract(p.getEntityPos());
        double len = Math.max(0.01, d.horizontalLength());
        return (v.x * d.x + v.z * d.z) / len;
    }

    private String strike(MinecraftClient c, ClientPlayerEntity p, Config cfg) {
        if (!has(p, LungeTarget::melee)) return "§aX: " + target.getName().getString() + Lang.t(" ga yetib keldi.");
        status = Lang.t("zarba");
        lookAtBody(p, cfg);
        run(c, p, horizontal(p.getEntityPos(), target.getEntityPos()));
        if (grip.hold(c, p, LungeTarget::melee, HOLD) && p.getAttackCooldownProgress(0.5f) > 0.92f && onTarget(p, 3.0)) return hit(c, p);
        return null;
    }

    private String hit(MinecraftClient c, ClientPlayerEntity p) {
        if (!Guard.canHit(c, p, target)) return null;
        c.interactionManager.attackEntity(p, target);
        p.swingHand(Hand.MAIN_HAND);
        return "§aX: " + target.getName().getString() + Lang.t(" ga yetib urdi.");
    }

    // ------------------------------------------------------------ wind charge bilan ko'tarilish
    private String launch(MinecraftClient c, ClientPlayerEntity p, Config cfg) {
        status = "wind charge";
        if (phaseTicks > 30) {
            launches++;
            set(Phase.APPROACH);
            return null;
        }
        float yaw = Rotations.yawTo(p.getEntityPos(), target.getEntityPos());
        SmoothLook.towards(p, yaw, 89f, Math.max(28, cfg.targetTurnSpeed));
        press(c, true, false, false, false, true, false);
        boolean ready = grip.hold(c, p, LungeTarget::wind, HOLD);
        if (!ready || p.getPitch() < 80 || !p.isOnGround()) return null;
        c.options.jumpKey.setPressed(true);
        c.interactionManager.interactItem(p, Hand.MAIN_HAND);
        p.swingHand(Hand.MAIN_HAND);
        launches++;
        set(Phase.RISE);
        return null;
    }

    private String rise(MinecraftClient c, ClientPlayerEntity p, Config cfg) {
        status = Lang.t("ko'tarilish");
        c.options.jumpKey.setPressed(false);
        aim(c, p, cfg, 10, 0);
        if (phaseTicks > 1) lunge.step(c, p, false);   // nayza darhol qo'lga - cooldown to'lib borsin
        if (p.getVelocity().y > 0.5 || highAbove(p)) set(Phase.FLIGHT);
        else if (phaseTicks > 14) set(Phase.APPROACH);
        return null;
    }

    // ------------------------------------------------------------ havoda
    private String flight(MinecraftClient c, ClientPlayerEntity p, Config cfg) {
        if ((p.isOnGround() && phaseTicks > 3) || p.isTouchingWater() || phaseTicks > 120) {
            set(Phase.APPROACH);
            return null;
        }
        Vec3d v = p.getVelocity();
        int t = fallTicks(p, target.getY() + 1.6);
        // zarba ekrandagi nishonga beriladi - u serverdagidan ~2 tick orqada
        Vec3d there = TargetMotion.predict(c.world, target, Math.max(0, t - 2));
        Vec3d pos = p.getEntityPos(), to = new Vec3d(there.x - pos.x, 0, there.z - pos.z);
        double need = to.length();
        Vec3d dir = need < 0.01 ? Vec3d.ZERO : to.multiply(1 / need);
        double along = v.x * dir.x + v.z * dir.z;
        double glide = travel(along, t, true);
        int lvl = lunge.lungeLevel(p);
        int lat = (int) Math.round(TargetMotion.latency(c));
        double boost = travel(0.458 * lvl, Math.max(0, t - lat), false);
        // nayza tayyor bo'lib, keyin mace'ni olishga ham ulguradimi
        boolean wantLunge = lvl > 0 && glide < need - 1.5 && t > 5 + lat + lunge.chargeTicks(p);
        status = String.format(Lang.t("uchish %.0f m"), need);

        if (wantLunge) {
            float yaw = Rotations.yawTo(pos, there);
            double power = (need - glide) / Math.max(0.1, boost);
            float pitch = (float) Math.toDegrees(Math.acos(MathHelper.clamp(power, 0.3, 1)));
            SmoothLook.towards(p, yaw, pitch, cfg.targetTurnSpeed);
            press(c, true, false, false, false, true, false);
            lunge.step(c, p, facing(yaw, p, 6, pitch));
            return null;
        }
        lookAtBody(p, cfg);
        Vec3d rest = to.subtract(new Vec3d(v.x, 0, v.z).multiply(travel(1, t, false)));
        double rad = Math.toRadians(p.getYaw());
        double fwd = -Math.sin(rad) * rest.x + Math.cos(rad) * rest.z, left = Math.cos(rad) * rest.x + Math.sin(rad) * rest.z;
        press(c, fwd > 0.3, fwd < -0.3, left > 0.3, left < -0.3, fwd > 0.3, false);
        if (!has(p, LungeTarget::mace)) return null;
        boolean ready = grip.hold(c, p, LungeTarget::mace, HOLD);
        if (!ready || p.fallDistance < 1.6) return null;
        Vec3d eye = p.getEyePos();
        double gap = eye.distanceTo(closest(target.getBoundingBox(), eye));
        if (gap > cfg.maceReach || !onTarget(p, cfg.maceReach)) return null;
        // hali yaqinlashyapmiz - ko'proq tushib uramiz (mace zarbasi tushish balandligiga qarab kuchayadi)
        Vec3d next = eye.add(v);
        if (next.distanceTo(closest(target.getBoundingBox(), next)) < gap && p.getY() + v.y > target.getY() + 1.2) return null;
        return hit(c, p);
    }

    private static int fallTicks(ClientPlayerEntity p, double y) {
        double py = p.getY(), vy = p.getVelocity().y;
        int t = 0;
        for (; t < 100 && (vy > 0 || py > y); t++) {
            py += vy;
            vy = (vy - 0.08) * 0.98;
        }
        return t;
    }

    /** Havoda t tickda gorizontal yo'l (accelerate - W bosilgan). */
    private static double travel(double v, double t, boolean accelerate) {
        double x = 0;
        for (int i = 0; i < t; i++) {
            if (accelerate) v += 0.0255;
            x += v;
            v *= 0.91;
        }
        return x;
    }

    // ------------------------------------------------------------ qarash va yurish
    private void aim(MinecraftClient c, ClientPlayerEntity p, Config cfg, double ahead, float pitch) {
        Vec3d at = TargetMotion.predict(c.world, target, ahead);
        aimYaw = Rotations.yawTo(p.getEntityPos(), at);
        SmoothLook.towards(p, aimYaw, pitch, cfg.targetTurnSpeed);
    }

    private void lookAtBody(ClientPlayerEntity p, Config cfg) {
        Vec3d eye = p.getEyePos(), at = target.getBoundingBox().getCenter();
        SmoothLook.towards(p, Rotations.yawTo(eye, at), Rotations.pitchTo(eye, at), Math.max(cfg.targetTurnSpeed, 25));
    }

    /** Lunge kuchi qarashning gorizontal qismi bo'yicha, shuning uchun burchak ham aniq bo'lishi kerak. */
    private static boolean facing(float yaw, ClientPlayerEntity p, float tolerance, float pitch) {
        return Math.abs(MathHelper.wrapDegrees(yaw - p.getYaw())) < tolerance && Math.abs(p.getPitch() - pitch) < tolerance;
    }

    private void run(MinecraftClient c, ClientPlayerEntity p, double hd) {
        float off = Math.abs(MathHelper.wrapDegrees(Rotations.yawTo(p.getEntityPos(), target.getEntityPos()) - p.getYaw()));
        press(c, off < 50 && hd > 1.5, false, false, false, off < 30 && hd > 4, p.isTouchingWater()
                || p.isOnGround() && (p.horizontalCollision || (hd > 3.9 && p.isSprinting() && off < 20)));
    }

    private void press(MinecraftClient c, boolean f, boolean b, boolean l, boolean r, boolean sprint, boolean jump) {
        pressed = true;
        c.options.forwardKey.setPressed(f);
        c.options.backKey.setPressed(b);
        c.options.leftKey.setPressed(l);
        c.options.rightKey.setPressed(r);
        c.options.sprintKey.setPressed(sprint);
        c.options.jumpKey.setPressed(jump);
    }

    private boolean onTarget(ClientPlayerEntity p, double reach) {
        Vec3d eye = p.getEyePos();
        Box b = target.getBoundingBox();
        return b.contains(eye) || b.raycast(eye, eye.add(p.getRotationVec(1f).multiply(reach))).isPresent();
    }

    private static Vec3d closest(Box b, Vec3d e) {
        return new Vec3d(MathHelper.clamp(e.x, b.minX, b.maxX), MathHelper.clamp(e.y, b.minY, b.maxY),
                MathHelper.clamp(e.z, b.minZ, b.maxZ));
    }

    private static double horizontal(Vec3d a, Vec3d b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }
}
