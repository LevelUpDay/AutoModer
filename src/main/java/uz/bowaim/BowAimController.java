package uz.bowaim;

import uz.spearlunger.Lang;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ChargedProjectilesComponent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.autotnt.AutoTntClient;
import uz.autotrident.AutoTridentClient;
import uz.autotnt.AutoTntConfig;
import uz.playerchase.PlayerChaseClient;
import uz.spearlunger.SmoothLook;
import uz.spearlunger.TargetMotion;
import uz.spearlunger.Rotations;


/**
 * Kamon/arbalet/trident bilan pritselga eng yaqin nishonni o'zi oladi.
 * Faqat nishon pritselga yaqin bo'lganda ishlaydi. O'q tushishi, ping, nishon qayerga yurayotgani / sakrayotgani va
 * o'zingizning tezligingiz hisobga olinadi. Xohlasangiz o'zi otadi.
 */
public class BowAimController {
    /** Snaryad fizikasi: tezlik, gravitatsiya, havo qarshiligi. */
    private record Ballistics(double speed, double gravity, double drag) {}

    private LivingEntity target = null;
    private double targetDist = 0;
    private int crossCooldown = 0;
    /** Pritsel hisoblangan nuqtada - hozir qo'yib yuborsa tegadi. */
    private boolean ready = false;
    /** Foydalanuvchi sichqonchani boshqa tomonga burdi - kamonni qo'yib yuborguncha aralashmaymiz. */
    private boolean released = false;

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null || c.interactionManager == null) {
            target = null;
            return;
        }
        BowAimConfig cfg = BowAimConfig.get();
        while (BowAimClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            BowAimConfig.save();
            p.sendMessage(Text.literal(cfg.enabled ? "§aBow Aim: ON" : "§cBow Aim: OFF"), true);
        }
        if (crossCooldown > 0) crossCooldown--;

        ready = false;
        if (!p.isUsingItem() && !(p.getMainHandStack().isOf(Items.CROSSBOW))) released = false;
        if (!cfg.enabled || c.currentScreen != null || p.isSpectator() || othersBusy(c)) {
            target = null;
            return;
        }

        // qaysi qurol va qanday snaryad
        Ballistics b = null;
        Hand crossHand = null;
        boolean bow = false, tridentUse = false;
        if (p.isUsingItem() && p.getActiveItem().isOf(Items.BOW)) {
            float pull = BowItem.getPullProgress(p.getItemUseTime());
            if (pull * 100 < cfg.startCharge) {
                target = null;
                return;
            }
            // to'liq tortilgandagi kuchga mo'ljallanadi: aks holda boshida kamera osmonga ko'tarilib, keyin tushardi
            b = new Ballistics(3.0, 0.05, 0.99);
            bow = true;
        } else if (cfg.trident && p.isUsingItem() && p.getActiveItem().isOf(Items.TRIDENT)) {
            b = new Ballistics(2.5, 0.05, 0.99);
            tridentUse = true;
        } else {
            for (Hand h : Hand.values()) {
                ItemStack s = p.getStackInHand(h);
                if (!s.isOf(Items.CROSSBOW)) continue;
                ChargedProjectilesComponent cp = s.get(DataComponentTypes.CHARGED_PROJECTILES);
                if (cp == null || cp.isEmpty()) continue;
                boolean firework = !cp.getProjectiles().isEmpty() && cp.getProjectiles().get(0).isOf(Items.FIREWORK_ROCKET);
                b = firework ? new Ballistics(1.6, 0.0, 1.0) : new Ballistics(3.15, 0.05, 0.99);
                crossHand = h;
                break;
            }
        }
        if (b == null) {
            target = null;
            return;
        }

        Vec3d eye = p.getEyePos();
        target = released ? null : pickTarget(c.world, p, eye, cfg);
        if (target == null) return;
        targetDist = target.distanceTo(p);

        float[] aim = solve(c, p, target, eye, b, cfg);
        if (aim == null) return;
        if (SmoothLook.userPullsAway(p, aim[0], aim[1], 4f)) {
            released = true;
            target = null;
            return;
        }
        SmoothLook.towards(p, aim[0], aim[1], cfg.turnSpeed);
        // nishon qancha uzoq bo'lsa, shuncha aniq turishi kerak
        float tolerance = (float) Math.max(0.25, Math.toDegrees(Math.atan(0.22 / Math.max(1, targetDist))));
        boolean aimed = Rotations.isAimed(p, aim[0], aim[1], tolerance);
        ready = aimed && (!bow || BowItem.getPullProgress(p.getItemUseTime()) >= 0.95f)
                && (!tridentUse || p.getItemUseTime() >= 10);
        if (!cfg.autoShoot || !aimed) return;

        if (bow && BowItem.getPullProgress(p.getItemUseTime()) >= cfg.shootCharge / 100.0f - 1e-3) {
            if (cfg.predict && p.getItemUseTime() < 60 && !TargetMotion.steady(target)) return;   // endigina burildi - bir oz kutamiz
            // o'ng tugmani bosib tursangiz vanilla keyingi tickda yana tortishni boshlaydi
            c.interactionManager.stopUsingItem(p);
        } else if (tridentUse && p.getItemUseTime() >= 10) {
            c.interactionManager.stopUsingItem(p);
        } else if (crossHand != null && cfg.crossbowShoot && crossCooldown == 0 && !p.isUsingItem()) {
            c.interactionManager.interactItem(p, crossHand);
            crossCooldown = 5;
        }
    }

    /** Rail/minecart ishlari yoki boshqa modul kamerani boshqaryapti - aralashmaymiz. */
    private static boolean othersBusy(MinecraftClient c) {
        if (uz.autopvp.PvpConfig.get().enabled || AutoTntClient.CONTROLLER.busy() || PlayerChaseClient.CONTROLLER.busy() || AutoTridentClient.CONTROLLER.busy() || uz.autocpvp.AutoCpvpClient.CONTROLLER.busy() || uz.spearlunger.SpearLungerClient.CONTROLLER.targeting()) return true;
        HitResult h = c.crosshairTarget;
        if (h instanceof EntityHitResult e) return e.getEntity() instanceof AbstractMinecartEntity;
        return h instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && c.world.getBlockState(b.getBlockPos()).isIn(BlockTags.RAILS);
    }

    // ------------------------------------------------------------ nishon
    private LivingEntity pickTarget(ClientWorld w, ClientPlayerEntity p, Vec3d eye, BowAimConfig cfg) {
        Vec3d look = p.getRotationVec(1.0f);
        if (cfg.stickyTarget && target != null && valid(w, p, target, eye, cfg)
                && angleTo(look, eye, aimPoint(target, cfg)) <= cfg.fov * 1.5 + 4) {
            return target;
        }
        LivingEntity best = null;
        double bestAngle = cfg.fov;
        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(cfg.range),
                e -> e != p && valid(w, p, e, eye, cfg))) {
            double a = angleTo(look, eye, aimPoint(e, cfg));
            if (a <= bestAngle) {
                bestAngle = a;
                best = e;
            }
        }
        return best;
    }

    private boolean valid(ClientWorld w, ClientPlayerEntity p, LivingEntity e, Vec3d eye, BowAimConfig cfg) {
        if (!e.isAlive() || e.isRemoved() || e.distanceTo(p) > cfg.range) return false;
        if (e instanceof PlayerEntity pl) {
            if (!cfg.players || pl.isSpectator() || pl.isCreative()) return false;
            if (cfg.ignoreFriends && isFriend(pl)) return false;
        } else if (!(cfg.mobs && e instanceof Monster)) {
            return false;
        }
        if (cfg.visibleOnly) {
            Vec3d to = aimPoint(e, cfg);
            HitResult r = w.raycast(new RaycastContext(eye, to, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, p));
            if (r.getType() == HitResult.Type.BLOCK && r.getPos().distanceTo(eye) < eye.distanceTo(to) - 0.5) {
                // gavdasi ko'rinmasa boshini tekshiramiz
                Vec3d head = e.getEyePos();
                HitResult r2 = w.raycast(new RaycastContext(eye, head, RaycastContext.ShapeType.COLLIDER,
                        RaycastContext.FluidHandling.NONE, p));
                if (r2.getType() == HitResult.Type.BLOCK && r2.getPos().distanceTo(eye) < eye.distanceTo(head) - 0.5) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Vec3d aimPoint(LivingEntity e, BowAimConfig cfg) {
        return switch (Math.floorMod(cfg.aimPoint, 3)) {
            case 1 -> e.getEyePos().add(0, -0.1, 0);
            case 2 -> e.getEntityPos().add(0, 0.3, 0);
            default -> e.getBoundingBox().getCenter();
        };
    }

    private static double angleTo(Vec3d look, Vec3d eye, Vec3d point) {
        Vec3d to = point.subtract(eye).normalize();
        return Math.toDegrees(Math.acos(MathHelper.clamp(look.dotProduct(to), -1.0, 1.0)));
    }

    // ------------------------------------------------------------ ballistika
    /** Auto Trident uchun: hozir otilsa nishonga tegadigan {yaw, pitch} yoki null. */
    public float[] tridentAim(MinecraftClient c, ClientPlayerEntity p, LivingEntity e) {
        return solve(c, p, e, p.getEyePos(), new Ballistics(2.5, 0.05, 0.99), BowAimConfig.get());
    }

    /** Auto PvP uchun: to'liq tortilgan kamon / arbalet / qor to'pi bilan {yaw, pitch} yoki null. */
    public float[] shotAim(MinecraftClient c, ClientPlayerEntity p, LivingEntity e, net.minecraft.item.ItemStack s) {
        Ballistics b = s.isOf(Items.BOW) ? new Ballistics(3.0, 0.05, 0.99) : s.isOf(Items.CROSSBOW) ? new Ballistics(3.15, 0.05, 0.99)
                : s.isOf(Items.TRIDENT) ? new Ballistics(2.5, 0.05, 0.99) : new Ballistics(1.5, 0.03, 0.99);
        return solve(c, p, e, p.getEyePos(), b, BowAimConfig.get());
    }

    /** {yaw, pitch}: nishon o'q yetib borguncha qayerda bo'lishini bir necha marta aniqlashtiradi. */
    private float[] solve(MinecraftClient c, ClientPlayerEntity p, LivingEntity e, Vec3d eye, Ballistics b, BowAimConfig cfg) {
        Vec3d start = eye.add(0, -0.1, 0);
        Vec3d offset = aimPoint(e, cfg).subtract(e.getEntityPos());
        Vec3d self = p.getVelocity();
        Vec3d selfAdd = cfg.selfVelocity ? new Vec3d(self.x, p.isOnGround() ? 0 : self.y, self.z) : Vec3d.ZERO;
        double lat = TargetMotion.latency(c) + 1;   // server qo'yib yuborishda oldingi tickdagi qarashni ishlatadi
        double ticks = e.getEntityPos().distanceTo(start) / b.speed;
        float[] res = null;
        Vec3d pred = null;
        for (int iter = 0; iter < 5; iter++) {
            double t = Math.min(ticks, 80);
            // o'q uchguncha + ping: ekrandagi nishon eski, otish paketi ham serverga kech yetadi
            pred = (cfg.predict ? TargetMotion.predict(c.world, e, t + lat) : TargetMotion.serverPos(e)).add(offset);
            // o'q bizning tezligimizni ham oladi, u ham havo qarshiligi bilan so'nadi
            double decay = b.drag >= 1.0 ? t : (1 - Math.pow(b.drag, t)) / (1 - b.drag);
            pred = pred.subtract(selfAdd.multiply(decay));
            res = pitchFor(start, pred, b);
            if (res == null) return null;
            if (Math.abs(res[1] - ticks) < 0.05) break;
            ticks = res[1];
        }
        return new float[] { Rotations.yawTo(eye, pred), res[0] };
    }

    /** {pitch, ticks} yoki null (yetib bormaydi). Har doim past (tez) yoy - osmonga qarab otilmaydi. */
    private static float[] pitchFor(Vec3d start, Vec3d target, Ballistics b) {
        double dist = Math.hypot(target.x - start.x, target.z - start.z), dy = target.y - start.y;
        double straight = -Math.toDegrees(Math.atan2(dy, dist));
        if (b.gravity == 0 || dist < 0.5) return new float[] { (float) straight, (float) (Math.hypot(dist, dy) / b.speed) };
        // tepaga ko'targan sari balandlik oshadi: birinchi yetgan burchak va undan oldingisi orasini ikkiga bo'lamiz
        double low = straight, high = Double.NaN;
        for (double a = straight; a >= Math.max(-89, straight - 50); a -= 1) {
            double[] h = heightAt(a, dist, b);
            if (h != null && h[0] >= dy) {
                high = a;
                break;
            }
            low = a;
        }
        if (Double.isNaN(high)) return null;
        for (int i = 0; i < 12; i++) {
            double mid = (low + high) / 2;
            double[] h = heightAt(mid, dist, b);
            if (h != null && h[0] >= dy) high = mid;
            else low = mid;
        }
        double[] h = heightAt(high, dist, b);
        return h == null ? null : new float[] { (float) high, (float) h[1] };
    }

    /** Shu burchakda otilgan o'q dist masofaga yetganda {balandlik, tick}; yetmasa null. */
    private static double[] heightAt(double pitch, double dist, Ballistics b) {
        double rad = Math.toRadians(pitch), vh = Math.cos(rad) * b.speed, vy = -Math.sin(rad) * b.speed, x = 0, y = 0;
        for (int i = 0; i < 120 && vh > 1e-3; i++) {
            if (x + vh >= dist) {
                double k = (dist - x) / vh;
                return new double[] { y + vy * k, i + k };
            }
            x += vh;
            y += vy;
            vh *= b.drag;
            vy = vy * b.drag - b.gravity;
        }
        return null;
    }

    // ------------------------------------------------------------ yordamchilar
    private static boolean isFriend(PlayerEntity t) {
        String name = t.getName().getString();
        for (String f : AutoTntConfig.get().friends) if (f.equalsIgnoreCase(name)) return true;
        return false;
    }

    public String hudLine(MinecraftClient c) {
        BowAimConfig cfg = BowAimConfig.get();
        if (c.player == null || !cfg.enabled || !cfg.hud || target == null) return null;
        return String.format((ready ? Lang.t("§a● OTING: ") : "§cAim: ") + "§f%s §7(%.1f m)", target.getName().getString(), targetDist);
    }
}
