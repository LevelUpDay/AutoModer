package uz.autotrident;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.autoclutch.AutoClutchClient;
import uz.automace.AutoMaceClient;
import uz.autotnt.AutoTntConfig;
import uz.bowaim.BowAimClient;
import uz.playerchase.PlayerChaseClient;
import uz.spearlunger.Grip;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Lang;
import uz.spearlunger.Rotations;
import uz.spearlunger.SmoothLook;
import uz.spearlunger.SpearLungerClient;
import uz.spearlunger.Steer;
import uz.spearlunger.TargetMotion;
import uz.spearlunger.UseHelper;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * Trident bilan jang.
 * Riptide: suv/yomg'irda (yoki paqirdagi suvni quyib) nishon tepasiga uchadi, uchayotganda trident o'rniga mace olinadi
 * va Auto Mace tushayotganda uradi; mace bo'lmasa to'g'ridan-to'g'ri nishonga uchib riptide zarbasi beradi.
 * Otish: Loyalty tridentni nishon harakatini hisoblab otadi, qaytgach yana otadi.
 */
public class TridentController {
    private enum State { IDLE, WATER, CHARGE, FLY, THROW, BACK }

    /** Server 10 tickdan oldin qo'yib yuborishni rad etadi; ikki tick zaxira. */
    private static final int CHARGE_TICKS = 12;

    private final Grip grip = new Grip();
    private State state = State.IDLE;
    private LivingEntity target = null;
    private boolean slam = false;        // tepadan mace
    private boolean using = false;
    private int ticks = 0, aimed = 0, wait = 0;
    private String status = null;

    public boolean busy() {
        return state != State.IDLE;
    }

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        TridentConfig cfg = TridentConfig.get();
        while (AutoTridentClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            TridentConfig.save();
            if (p != null) p.sendMessage(Text.literal(cfg.enabled ? "§aAuto Trident: ON" : "§cAuto Trident: OFF"), true);
        }
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive()) {
            stopUse(c, false);
            state = State.IDLE;
            grip.clear();
            return;
        }
        grip.tick();
        if (wait > 0) wait--;
        if (InvHelper.screenOpen(c)) {
            stopUse(c, false);
            return;
        }
        boolean pressed = false;
        while (AutoTridentClient.keyRiptide.wasPressed()) pressed = true;
        if (!cfg.enabled) {
            if (state != State.IDLE && state != State.BACK) finish(c);
        } else if (state == State.IDLE && !p.isSpectator() && !othersBusy()) {
            if (pressed) startRiptide(c, p, cfg);
            else if (wait == 0 && (AutoTridentClient.keyThrow.isPressed() || cfg.autoThrow && !p.isUsingItem())) startThrow(c, p, cfg);
        }
        ticks++;
        switch (state) {
            case WATER -> water(c, p, cfg);
            case CHARGE -> charge(c, p, cfg);
            case FLY -> fly(c, p, cfg);
            case THROW -> throwIt(c, p, cfg);
            case BACK -> {
                if (grip.release(c, p)) {
                    state = State.IDLE;
                    status = null;
                }
            }
            default -> { }
        }
    }

    private static boolean othersBusy() {
        return uz.autopvp.PvpConfig.get().enabled || PlayerChaseClient.CONTROLLER.busy() || SpearLungerClient.CONTROLLER.targeting()
                || AutoMaceClient.CONTROLLER.busy() || AutoClutchClient.CONTROLLER.busy();
    }

    private void set(State s) {
        state = s;
        ticks = aimed = 0;
    }

    private void finish(MinecraftClient c) {
        stopUse(c, false);
        target = null;
        set(State.BACK);
    }

    private void fail(MinecraftClient c, ClientPlayerEntity p, String msg) {
        if (TridentConfig.get().messages) p.sendMessage(Text.literal("§cAuto Trident: " + msg), true);
        finish(c);
    }

    // ------------------------------------------------------------ riptide
    private void startRiptide(MinecraftClient c, ClientPlayerEntity p, TridentConfig cfg) {
        if (Grip.find(p, TridentController::riptide, cfg.fromInventory) < 0) {
            fail(c, p, Lang.t("Riptide'li trident yo'q"));
            return;
        }
        boolean wet = p.isTouchingWaterOrRain();
        if (!wet && (!cfg.water || !p.isOnGround() || Grip.find(p, TridentController::waterBucket, cfg.fromInventory) < 0)) {
            fail(c, p, Lang.t("suv yoki yomg'ir kerak (yoki suvli paqir)"));
            return;
        }
        target = pick(c.world, p, cfg, 0, cfg.range, false);
        boolean mace = Grip.find(p, s -> s.isOf(Items.MACE) ? 1 : 0, false) >= 0;
        slam = target != null && mace && Math.floorMod(cfg.attack, 3) != 2;
        grip.begin(p);
        set(wet ? State.CHARGE : State.WATER);
    }

    /** Oyoq ostiga suv quyadi. */
    private void water(MinecraftClient c, ClientPlayerEntity p, TridentConfig cfg) {
        status = Lang.t("suv quyilyapti");
        if (p.isTouchingWaterOrRain()) {
            set(State.CHARGE);
            return;
        }
        if (ticks > 60 || !p.isOnGround() && ticks > 20) {
            fail(c, p, Lang.t("suv quyib bo'lmadi"));
            return;
        }
        SmoothLook.towards(p, p.getYaw(), 89f, 40f);
        if (aimed > 0) {   // quyildi, server javobini kutamiz
            if (++aimed > 15) fail(c, p, Lang.t("suv quyib bo'lmadi"));
            return;
        }
        if (!grip.hold(c, p, TridentController::waterBucket, 1) || p.getPitch() < 80) return;
        if (UseHelper.look(c.world, p, RaycastContext.FluidHandling.NONE) == null) return;
        c.interactionManager.interactItem(p, Hand.MAIN_HAND);
        p.swingHand(Hand.MAIN_HAND);
        aimed = 1;
    }

    private void charge(MinecraftClient c, ClientPlayerEntity p, TridentConfig cfg) {
        status = target == null ? Lang.t("riptide") : Lang.t("riptide: ") + target.getName().getString();
        if (target != null && (!target.isAlive() || target.isRemoved())) target = null;
        if (ticks > 80) {
            fail(c, p, Lang.t("uchib bo'lmadi"));
            return;
        }
        if (!hold(c, p, TridentController::riptide)) return;
        if (!p.isTouchingWaterOrRain()) {
            fail(c, p, Lang.t("suv yoki yomg'ir tugadi"));
            return;
        }
        boolean ok = true;
        if (target != null) {
            float[] aim = launch(c, p, cfg);
            SmoothLook.towards(p, aim[0], aim[1], 30f);
            ok = Rotations.isAimed(p, aim[0], aim[1], 2.5f);
        }
        aimed = ok ? aimed + 1 : 0;
        // server bir tick oldingi qarashni ishlatadi - pritsel ikki tick joyida turishi kerak
        if (p.getItemUseTime() < CHARGE_TICKS || aimed < 2 && ticks < 40) return;
        stopUse(c, true);
        if (target == null) finish(c);
        else set(State.FLY);
    }

    private void fly(MinecraftClient c, ClientPlayerEntity p, TridentConfig cfg) {
        status = slam ? Lang.t("uchish -> mace") : Lang.t("uchish");
        // trident joyiga, eski slot qo'lga; mace'ni Auto Mace oladi
        // (to'g'ridan zarbada trident qo'lda qoladi: slot almashsa zarba kuchi kamayib ketardi)
        boolean free = slam && grip.release(c, p);
        LivingEntity t = target;
        if (t == null || !t.isAlive() || ticks > 160 || ticks > 5 && p.isOnGround() || ticks > 25 && p.isTouchingWater()
                || !slam && ticks > 20) {
            Steer.press(c, null, false, false, false);
            finish(c);
            return;
        }
        if (!slam) return;
        Vec3d v = p.getVelocity();
        Vec3d[] land = landing(c.world, p.getEntityPos(), v, t, c, false);
        Vec3d diff = land[1].subtract(land[0]);
        double off = diff.horizontalLength();
        if (cfg.steer) {
            Vec3d at = t.getBoundingBox().getCenter(), eye = p.getEyePos();
            if (ticks > 6) SmoothLook.towards(p, Rotations.yawTo(eye, at), Rotations.pitchTo(eye, at), 12f);
            Steer.press(c, off > 0.4 ? (float) Math.toDegrees(Math.atan2(-diff.x, diff.z)) : null, false, false, off > 1.5);
        }
        if (free && v.y < 0 && off < 3.5 && land[2].x < 16) {
            Steer.press(c, null, false, false, false);
            AutoMaceClient.CONTROLLER.arm(t, 40);
            finish(c);
        }
    }

    /**
     * Uchish: {yaw, pitch}. Mace uchun - nishonga eng yaqin tushadigan yoylar ichidan (chegaradan oshmaydigan) eng balandi;
     * to'g'ridan bo'lsa - nishon ustidan o'tadigan eng tekis yo'l.
     */
    private float[] launch(MinecraftClient c, ClientPlayerEntity p, TridentConfig cfg) {
        double power = 1.5 + 0.75 * (Grip.enchant(p.getMainHandStack(), "riptide") - 1);
        Vec3d from = p.getEntityPos().add(0, p.isOnGround() ? 1.2 : 0, 0), self = p.getVelocity();
        Vec3d to = TargetMotion.predict(c.world, target, TargetMotion.latency(c) + 10);
        float yaw = Rotations.yawTo(from, to);
        Map<Integer, Vec3d> cache = new HashMap<>();
        double[] best = {-Double.MAX_VALUE, yaw, -45};   // {ball, yaw, pitch}
        for (float pitch = -88; pitch <= 60; pitch += 3) tryPitch(c, cfg, from, self, power, yaw, pitch, cache, best);
        float around = (float) best[2];
        for (float d = -2.25f; d <= 2.25f; d += 0.75f) tryPitch(c, cfg, from, self, power, yaw, around + d, cache, best);
        return new float[] {(float) best[1], MathHelper.clamp((float) best[2], -90, 90)};
    }

    private void tryPitch(MinecraftClient c, TridentConfig cfg, Vec3d from, Vec3d self, double power, float yaw, float pitch,
                          Map<Integer, Vec3d> cache, double[] best) {
        Vec3d v = self.add(Vec3d.fromPolar(pitch, yaw).multiply(power));
        double score;
        float y = yaw;
        if (slam) {
            // nishon biz tushguncha boshqa joyga boradi: avval o'sha tomonni topamiz, keyin shu tomonga hisoblaymiz
            Vec3d[] l = landing(c.world, from, v, target, c, false);
            y = Rotations.yawTo(from, l[1]);
            l = landing(c.world, from, self.add(Vec3d.fromPolar(pitch, y).multiply(power)), target, c, true);
            if (l == null) return;
            double miss = l[0].subtract(l[1]).horizontalLength(), high = l[2].y - l[1].y;
            // havoda ~3 blokgacha to'g'rilab olamiz
            score = -Math.max(0, miss - 1) * 6 + Math.min(high, cfg.maxHeight) - Math.max(0, high - cfg.maxHeight) * 0.7;
        } else {
            double near = 99;
            Vec3d pos = from;
            for (int i = 1; i <= 18; i++) {
                pos = pos.add(v);
                v = new Vec3d(v.x * 0.91, (v.y - 0.08) * 0.98, v.z * 0.91);
                Vec3d e = cache.computeIfAbsent(i, k -> TargetMotion.predict(c.world, target, k + TargetMotion.latency(c)));
                double d = pos.distanceTo(e) + i * 0.02;
                if (d < near) {
                    near = d;
                    y = Rotations.yawTo(from, e);
                }
            }
            score = -near;
        }
        if (score > best[0]) {
            best[0] = score;
            best[1] = y;
            best[2] = pitch;
        }
    }

    /** {bizning tushish joyimiz, nishon o'shanda qayerda, (necha tick, eng baland y, 0)}; strict: devorga urilsa null. */
    private static Vec3d[] landing(ClientWorld w, Vec3d pos, Vec3d v, LivingEntity t, MinecraftClient c, boolean strict) {
        double floor = TargetMotion.serverPos(t).y + 1.8, high = pos.y;
        int i = 0;
        for (; i < 160; i++) {
            if (v.y < 0 && pos.y + v.y <= floor) break;
            Vec3d next = pos.add(v);
            if (strict && w.raycast(new RaycastContext(pos, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, c.player)).getType() != HitResult.Type.MISS) return null;
            pos = next;
            high = Math.max(high, pos.y);
            v = new Vec3d(v.x * 0.91, (v.y - 0.08) * 0.98, v.z * 0.91);
        }
        return new Vec3d[] {pos, TargetMotion.predict(w, t, i + TargetMotion.latency(c)), new Vec3d(i, high, 0)};
    }

    // ------------------------------------------------------------ otish
    private void startThrow(MinecraftClient c, ClientPlayerEntity p, TridentConfig cfg) {
        boolean asked = AutoTridentClient.keyThrow.isPressed();
        if (Grip.find(p, s -> throwable(c, s, cfg), cfg.fromInventory && asked) < 0) return;
        target = pick(c.world, p, cfg, cfg.throwMin, cfg.throwRange, true);
        if (target == null) return;
        grip.begin(p);
        set(State.THROW);
    }

    private void throwIt(MinecraftClient c, ClientPlayerEntity p, TridentConfig cfg) {
        status = Lang.t("otish: ") + target.getName().getString();
        if (!valid(p, target, cfg) || ticks > 100 || !visible(c.world, p, target)) {
            finish(c);
            return;
        }
        if (!hold(c, p, s -> throwable(c, s, cfg))) return;
        float[] aim = BowAimClient.CONTROLLER.tridentAim(c, p, target);
        if (aim == null) {
            finish(c);
            return;
        }
        SmoothLook.exact(p, aim[0], aim[1], 20f);
        float tolerance = (float) Math.max(0.4, Math.toDegrees(Math.atan(0.25 / Math.max(1, p.distanceTo(target)))));
        tolerance *= 1 + ticks / 25f;   // chapga-o'ngga qochayotgan nishonni cheksiz kutmaymiz
        aimed = Rotations.isAimed(p, aim[0], aim[1], tolerance) ? aimed + 1 : 0;
        if (p.getItemUseTime() < CHARGE_TICKS || aimed < 2) return;
        stopUse(c, true);
        wait = 8;
        finish(c);
    }

    // ------------------------------------------------------------ yordamchilar
    /** Tridentni qo'lga olib, o'ng tugmani bosib turadi. true = tortilyapti. */
    private boolean hold(MinecraftClient c, ClientPlayerEntity p, ToIntFunction<ItemStack> score) {
        if (!p.isUsingItem()) {
            using = false;
            if (!grip.hold(c, p, score, 2)) return false;
            c.interactionManager.interactItem(p, Hand.MAIN_HAND);
            using = p.isUsingItem();
        }
        if (using) c.options.useKey.setPressed(true);   // bosib turmasak vanilla darhol qo'yib yuboradi
        return using;
    }

    /** fire=false: otmasdan bekor qiladi (slot almashsa server ham bekor qiladi). */
    private void stopUse(MinecraftClient c, boolean fire) {
        if (!using) return;
        using = false;
        c.options.useKey.setPressed(false);
        if (c.player == null || !c.player.isUsingItem()) return;
        if (fire) c.interactionManager.stopUsingItem(c.player);
        else {
            c.player.clearActiveItem();
            InvHelper.select(c.player, (c.player.getInventory().getSelectedSlot() + 1) % 9);
        }
    }

    private static int riptide(ItemStack s) {
        return s.isOf(Items.TRIDENT) && !s.willBreakNextUse() ? Grip.enchant(s, "riptide") : 0;
    }

    private static int waterBucket(ItemStack s) {
        return s.isOf(Items.WATER_BUCKET) ? 1 : 0;
    }

    private static int throwable(MinecraftClient c, ItemStack s, TridentConfig cfg) {
        if (!s.isOf(Items.TRIDENT) || s.willBreakNextUse() || riptide(s) > 0) return 0;
        int loyalty = Grip.enchant(s, "loyalty");
        if (loyalty == 0 && !cfg.throwWithoutLoyalty) return 0;
        int storm = cfg.channeling && c.world.isThundering() ? Grip.enchant(s, "channeling") * 20 : 0;
        return 1 + loyalty * 2 + Grip.enchant(s, "impaling") + storm;
    }

    private LivingEntity pick(ClientWorld w, ClientPlayerEntity p, TridentConfig cfg, double min, double range, boolean see) {
        Vec3d eye = p.getEyePos(), look = p.getRotationVec(1f);
        LivingEntity best = null;
        double bestA = cfg.fov;
        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(range), x -> valid(p, x, cfg))) {
            double d = e.distanceTo(p);
            if (d > range || d < min || see && !visible(w, p, e)) continue;
            double a = Math.toDegrees(Math.acos(MathHelper.clamp(
                    look.dotProduct(e.getBoundingBox().getCenter().subtract(eye).normalize()), -1, 1)));
            if (a < bestA) {
                bestA = a;
                best = e;
            }
        }
        return best;
    }

    private static boolean valid(ClientPlayerEntity p, LivingEntity e, TridentConfig cfg) {
        if (e == p || !e.isAlive() || e.isRemoved()) return false;
        if (!(e instanceof PlayerEntity pl)) return cfg.mobs && e instanceof Monster;
        if (!cfg.players || pl.isSpectator() || pl.isCreative()) return false;
        String name = pl.getName().getString();
        return !cfg.ignoreFriends || AutoTntConfig.get().friends.stream().noneMatch(f -> f.equalsIgnoreCase(name));
    }

    private static boolean visible(ClientWorld w, ClientPlayerEntity p, LivingEntity e) {
        for (Vec3d at : new Vec3d[] {e.getBoundingBox().getCenter(), e.getEyePos()}) {
            if (w.raycast(new RaycastContext(p.getEyePos(), at, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, p)).getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    public String hudLine(MinecraftClient c) {
        TridentConfig cfg = TridentConfig.get();
        if (!cfg.enabled || !cfg.hud || status == null || state == State.IDLE || c.player == null) return null;
        return "§3Trident: §f" + status;
    }
}
