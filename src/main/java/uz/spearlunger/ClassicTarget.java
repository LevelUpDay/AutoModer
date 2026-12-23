package uz.spearlunger;

import uz.friends.Friends;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

/**
 * X - nishonga lunge, eski (2026-12-20) usul: "Tez almashtirish" ham, "2 nayza bilan" ham o'chiq bo'lsa ishlaydi, aks
 * holda LungeTarget. Yugurmaydi va narsa tayyorlamaydi: yerda bo'lsa darhol wind charge bilan ko'tariladi, havoda
 * ketma-ket lunge qilib uchadi va yetishi bilan mace bilan uradi. Urolmay yerga tushsa - LungeTarget davom ettiradi.
 */
final class ClassicTarget {
    private enum Phase { LAUNCH_AIM, LAUNCH_WAIT, FLY, FINISH }

    /** tick() natijasi: bu usul bilan bo'lmadi, LungeTarget davom ettirsin. */
    static final String HAND_OVER = "";

    private final LungeController lunge;
    private LivingEntity target;
    private Phase phase = Phase.FLY;
    private int running, phaseTicks;

    ClassicTarget(LungeController lunge) {
        this.lunge = lunge;
    }

    LivingEntity target() { return target; }

    /** Hammasi hotbar'da tayyormi (yerda turgan bo'lsa wind charge ham kerak). */
    static boolean ready(ClientPlayerEntity p) {
        Config cfg = Config.get();
        return Grip.find(p, LungeController::lungeScore, false) >= 0 && Grip.find(p, LungeTarget::mace, false) >= 0
                && (!cfg.targetRequireAir || !p.isOnGround() || cfg.windChargeJump && wind(p) >= 0);
    }

    void start(ClientPlayerEntity p, LivingEntity t) {
        target = t;
        phase = Config.get().targetRequireAir && p.isOnGround() ? Phase.LAUNCH_AIM : Phase.FLY;
        running = phaseTicks = 0;
    }

    /** Mace bilan ustiga tushyapti va urolmay qolsa ham o'lmaydi - Auto Clutch aralashmasin. */
    boolean diving(ClientPlayerEntity p) {
        return target != null && !p.isOnGround() && Grip.find(p, LungeTarget::mace, false) >= 0
                && p.fallDistance + Math.max(0, p.getY() - target.getY()) - 3 < p.getHealth() - 2;
    }

    /** null = davom etyapti, aks holda tugash xabari. */
    String tick(MinecraftClient c, ClientPlayerEntity p) {
        Config cfg = Config.get();
        phaseTicks++;
        if (phase == Phase.FINISH) return Lang.t("§aX: tugadi.");
        if (target == null || Friends.is(target) || !target.isAlive() || target.isRemoved()) return Lang.t("§eX: nishon yo'qoldi.");
        if (++running > cfg.targetTimeoutTicks) return Lang.t("§eX: vaqt tugadi.");

        Vec3d eye = p.getEyePos(), center = target.getBoundingBox().getCenter();
        float yaw = Rotations.yawTo(eye, center);

        switch (phase) {
            case LAUNCH_AIM -> {
                // pastga qarash faqat ishlatish paketida (kamera qimirlamaydi)
                int w = wind(p);
                if (w < 0) return HAND_OVER;
                float oldYaw = p.getYaw(), oldPitch = p.getPitch();
                InvHelper.select(p, w);
                p.setYaw(yaw);
                p.setPitch(90f);
                c.interactionManager.interactItem(p, Hand.MAIN_HAND);
                p.swingHand(Hand.MAIN_HAND);
                p.setYaw(oldYaw);
                p.setPitch(oldPitch);
                // Qilichga qaytilmaydi: server cooldown'ni qo'ldagi narsa bo'yicha hisoblab, birinchi lunge'ni rad etardi.
                // Wind charge'dan nayzaga o'tib shu tickda urish o'tadi; "Odamdek hotbar"da bu mumkin emas - nayza
                // hozirdan qo'lda turib cooldown'ini to'ldiradi.
                if (PacketGate.enabled()) InvHelper.select(p, Grip.find(p, LungeController::lungeScore, false));
                set(Phase.LAUNCH_WAIT);
                return null;
            }
            case LAUNCH_WAIT -> {
                Rotations.turn(p, yaw, 0f);
                // Server hamon "pastga qarayapti" deb biladi (client burchak o'zgarmasa qayta yubormaydi) - unda lunge
                // kuchi nolga teng bo'lardi, chunki u qarashning gorizontal qismidan olinadi.
                if (phaseTicks == 1) Rotations.sendLook(p, p.getYaw(), p.getPitch());
                // yerdan uzilishi bilan uchamiz (cho'qqini kutmaymiz)
                if (!p.isOnGround() && phaseTicks >= 2) set(Phase.FLY);
                else if (phaseTicks > 40) return HAND_OVER;
                return null;
            }
            default -> { }
        }

        if (p.isOnGround() && cfg.targetRequireAir) return HAND_OVER;

        if (Rotations.boxDistance(eye, target.getBoundingBox()) <= cfg.maceReach) {
            boolean aimed = Rotations.turn(p, yaw, Rotations.pitchTo(eye, center));
            if (!aimed || cfg.ac().requireLookAt && !looksAt(p, target, cfg.maceReach + 1)) return null;
            int m = Grip.find(p, LungeTarget::mace, false);
            if (m < 0) return HAND_OVER;
            InvHelper.select(p, m);
            // shu tickda uramiz ("Odamdek hotbar" yoqilgan bo'lsa zarba serverga keyingi tickda ketadi)
            hit(c, p);
            return null;
        }

        // Uzoqda: pitch = 0 bo'lsa Lunge impulsi to'liq gorizontal bo'ladi. Nayza faqat jab tickida olinadi.
        boolean aimed = Rotations.turn(p, yaw, cfg.flattenPitch ? 0f : Rotations.pitchTo(eye, center));
        if (Grip.find(p, LungeController::lungeScore, false) < 0) return HAND_OVER;
        if (aimed) lunge.step(c, p, true);
        return null;
    }

    private void set(Phase ph) {
        phase = ph;
        phaseTicks = 0;
    }

    private void hit(MinecraftClient c, ClientPlayerEntity p) {
        c.interactionManager.attackEntity(p, target);
        p.swingHand(Hand.MAIN_HAND);
        set(Phase.FINISH);
    }

    private static int wind(ClientPlayerEntity p) {
        return Grip.find(p, LungeTarget::wind, false);
    }

    private static boolean looksAt(ClientPlayerEntity p, LivingEntity t, double range) {
        Vec3d eye = p.getEyePos();
        return t.getBoundingBox().expand(0.1).raycast(eye, eye.add(p.getRotationVec(1f).multiply(range))).isPresent();
    }
}
