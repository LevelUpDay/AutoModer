package uz.aimassist;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PiercingWeaponComponent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.autotnt.AutoTntConfig;
import uz.spearlunger.InvHelper;

import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Aim Assist: pritselni tanlangan o'yinchi ortidan olib boradi + (ixtiyoriy) cooldown tugashi bilan o'zi uradi.
 * Anti-cheat uchun "odamga o'xshash" xatti-harakat:
 *  - burilish to'g'ridan-to'g'ri emas, qolgan burchakning bir qismi (ease-out) + tasodifiy tezlik;
 *  - mayda qo'l titrashi, hitbox ichida suzib yuradigan nishon nuqtasi;
 *  - vaqti-vaqti bilan "chalg'ish": bir necha tick nishondan chetga qochib, keyin qaytib keladi;
 *  - yangi nishonga reaksiya kechikishi, urishdan oldin tasodifiy kechikish, GCD (sichqoncha qadami)ga moslash.
 * Foydalanuvchi pritselni baribir o'zi ham qimirlata oladi - biz faqat har tick biroz tortamiz.
 */
public class AimAssistController {
    private static final Random RNG = new Random();

    private LivingEntity target = null;
    private int reactionLeft = 0;

    // chalg'ish
    private int distractLeft = 0;
    private float distractYaw = 0, distractPitch = 0;

    // nishon nuqtasi suzishi (-1..1 hitbox ulushida)
    private double wanderX = 0, wanderY = 0, wanderZ = 0;
    private double wanderVX = 0, wanderVY = 0, wanderVZ = 0;

    // urish
    private int readyTicks = 0;
    private int attackDelay = -1;
    private int jumpWait = 0;
    private boolean jumped = false;
    private int jumpAge = 0;

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        AimAssistConfig cfg = AimAssistConfig.get();
        if (p == null || c.world == null || c.interactionManager == null) {
            reset();
            return;
        }
        while (AimAssistClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            AimAssistConfig.save();
            p.sendMessage(Text.literal(cfg.enabled ? "§aAim Assist: ON" : "§cAim Assist: OFF"), true);
        }
        if (!cfg.enabled || InvHelper.screenOpen(c) || p.isSpectator() || p.isUsingItem()) {
            reset();
            return;
        }
        if (cfg.weaponOnly && !isWeapon(p.getMainHandStack())) {
            reset();
            return;
        }

        LivingEntity t = pickTarget(c, p, cfg);
        if (t != target) {
            target = t;
            reactionLeft = cfg.reactionTicks > 0 ? RNG.nextInt(cfg.reactionTicks + 1) : 0;
            distractLeft = 0;
            readyTicks = 0;
            attackDelay = -1;
            jumpWait = 0;
            jumped = false;
        }
        if (target == null) return;

        boolean aimNow = !cfg.onlyWhileClicking || c.options.attackKey.isPressed();
        if (aimNow) {
            if (reactionLeft > 0) reactionLeft--;
            else aim(p, cfg);
        }
        if (cfg.autoAttack) autoAttack(c, p, cfg);
    }

    private void reset() {
        target = null;
        distractLeft = 0;
        readyTicks = 0;
        attackDelay = -1;
        jumpWait = 0;
        jumped = false;
    }

    // ------------------------------------------------------------ burilish
    private void aim(ClientPlayerEntity p, AimAssistConfig cfg) {
        updateDistraction(cfg);
        Vec3d eye = p.getEyePos();
        Vec3d point = aimPoint(p, target, cfg);
        float yaw = yawTo(eye, point);
        float pitch = pitchTo(eye, point);
        if (distractLeft > 0) {
            yaw += distractYaw;
            pitch += distractPitch;
        }

        float dy = MathHelper.wrapDegrees(yaw - p.getYaw());
        float dp = cfg.vertical ? MathHelper.clamp(pitch, -90f, 90f) - p.getPitch() : 0f;

        // ease-out: qolgan burchakning bir qismi, tezlik tasodifiy
        float rnd = 1f + (cfg.speedRandom > 0 ? (RNG.nextFloat() * 2f - 1f) * cfg.speedRandom / 100f : 0f);
        float k = MathHelper.clamp(cfg.strength / 100f * rnd, 0.02f, 1f);
        dy *= k;
        dp *= k;
        float max = Math.max(1f, cfg.maxSpeed * rnd);
        float len = (float) Math.sqrt(dy * dy + dp * dp);
        if (len > max) {
            dy *= max / len;
            dp *= max / len;
        }
        // mayda titrash
        if (cfg.shake > 0) {
            float s = cfg.shake / 10f;
            dy += (RNG.nextFloat() * 2f - 1f) * s;
            dp += (RNG.nextFloat() * 2f - 1f) * s * 0.6f;
        }
        if (cfg.gcdFix) {
            float g = gcd();
            dy = Math.round(dy / g) * g;
            dp = Math.round(dp / g) * g;
        }
        p.setYaw(p.getYaw() + dy);
        p.setPitch(MathHelper.clamp(p.getPitch() + dp, -90f, 90f));
    }

    private void updateDistraction(AimAssistConfig cfg) {
        if (distractLeft > 0) {
            distractLeft--;
            return;
        }
        if (cfg.distractChance <= 0 || cfg.distractAngle <= 0) return;
        // distractChance - soniyasiga ehtimol => har tick ~ /20
        if (RNG.nextFloat() * 100f * 20f < cfg.distractChance) {
            distractLeft = 3 + RNG.nextInt(Math.max(1, cfg.distractTicks - 2));
            double a = RNG.nextDouble() * Math.PI * 2;
            float mag = cfg.distractAngle * (0.5f + RNG.nextFloat() * 0.5f);
            distractYaw = (float) Math.cos(a) * mag;
            distractPitch = (float) Math.sin(a) * mag * 0.5f;
        }
    }

    private Vec3d aimPoint(ClientPlayerEntity p, LivingEntity t, AimAssistConfig cfg) {
        Box b = t.getBoundingBox();
        Vec3d c = b.getCenter();
        double hx = b.getLengthX() / 2, hy = b.getLengthY() / 2, hz = b.getLengthZ() / 2;
        Vec3d base = switch (Math.floorMod(cfg.aimPoint, 3)) {
            case 1 -> new Vec3d(c.x, t.getEyeY(), c.z);
            case 2 -> {
                Vec3d e = p.getEyePos();
                yield new Vec3d(MathHelper.clamp(e.x, b.minX, b.maxX), MathHelper.clamp(e.y, b.minY, b.maxY),
                        MathHelper.clamp(e.z, b.minZ, b.maxZ));
            }
            default -> new Vec3d(c.x, c.y + hy * 0.25, c.z);
        };
        if (!cfg.wanderPoint) return base;
        // sekin tasodifiy harakat (o'ziga qaytuvchi random walk)
        wanderVX = (wanderVX + (RNG.nextDouble() - 0.5) * 0.08) * 0.9 - wanderX * 0.02;
        wanderVY = (wanderVY + (RNG.nextDouble() - 0.5) * 0.08) * 0.9 - wanderY * 0.02;
        wanderVZ = (wanderVZ + (RNG.nextDouble() - 0.5) * 0.08) * 0.9 - wanderZ * 0.02;
        wanderX = MathHelper.clamp(wanderX + wanderVX, -0.6, 0.6);
        wanderY = MathHelper.clamp(wanderY + wanderVY, -0.5, 0.5);
        wanderZ = MathHelper.clamp(wanderZ + wanderVZ, -0.6, 0.6);
        return base.add(wanderX * hx, wanderY * hy * 0.6, wanderZ * hz);
    }

    // ------------------------------------------------------------ o'zi urish
    private void autoAttack(MinecraftClient c, ClientPlayerEntity p, AimAssistConfig cfg) {
        if (cfg.noHitWhileDistracted && distractLeft > 0) return;
        if (c.interactionManager.isBreakingBlock()) return;

        jumpAge++;
        if (jumped && p.isOnGround() && jumpAge > 4) jumped = false;   // qo'ndi - keyingi sakrashga tayyor
        float charge = p.getAttackCooldownProgress(0.5f);
        double reach = p.getEntityInteractionRange();
        double dist = p.getEyePos().distanceTo(closest(target.getBoundingBox(), p.getEyePos()));

        // sakrab urish: cooldown tugay deganda sakraymiz (crit = tushayotganda urish)
        if (cfg.jumpCrit && p.isOnGround() && !jumped && charge >= Math.min(0.85f, cfg.attackCharge / 100f)
                && dist <= reach + 1.5 && !p.isTouchingWater() && !p.isClimbing()) {
            p.jump();
            jumped = true;
            jumpWait = 0;
            jumpAge = 0;
        }

        if (charge < cfg.attackCharge / 100f) {
            readyTicks = 0;
            attackDelay = -1;
            return;
        }
        if (attackDelay < 0) attackDelay = cfg.attackRandomDelay > 0 ? RNG.nextInt(cfg.attackRandomDelay + 1) : 0;
        if (readyTicks++ < attackDelay) return;

        if (cfg.jumpCrit && jumped) {
            jumpWait++;
            boolean falling = !p.isOnGround() && p.getVelocity().y < -0.05 && p.fallDistance > 0;
            if (!falling && jumpWait < cfg.critWaitTicks && !p.isOnGround()) return;
            if (p.isOnGround() && jumpAge < 2) return;
        }
        if (!lookingAt(c, p, target, reach)) return;

        ItemStack stack = p.getMainHandStack();
        PiercingWeaponComponent piercing = stack.get(DataComponentTypes.PIERCING_WEAPON);
        if (piercing != null) {
            if (p.isBelowMinimumAttackCharge(stack, 0)) return;
            c.interactionManager.attackWithPiercingWeapon(piercing);
        } else {
            c.interactionManager.attackEntity(p, target);
        }
        p.swingHand(Hand.MAIN_HAND);
        readyTicks = 0;
        attackDelay = -1;
        jumped = false;
        jumpWait = 0;
    }

    private static boolean lookingAt(MinecraftClient c, ClientPlayerEntity p, LivingEntity t, double reach) {
        Vec3d eye = p.getEyePos();
        Vec3d end = eye.add(p.getRotationVec(1f).multiply(reach));
        Optional<Vec3d> hit = t.getBoundingBox().expand(t.getTargetingMargin()).raycast(eye, end);
        if (hit.isEmpty()) return false;
        HitResult block = c.world.raycast(new RaycastContext(eye, hit.get(), RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, p));
        return block.getType() == HitResult.Type.MISS;
    }

    // ------------------------------------------------------------ nishon
    private LivingEntity pickTarget(MinecraftClient c, ClientPlayerEntity p, AimAssistConfig cfg) {
        if (cfg.stickyTarget && target != null && valid(c, p, target, cfg)) return target;
        Box box = p.getBoundingBox().expand(cfg.range);
        List<LivingEntity> list = c.world.getEntitiesByClass(LivingEntity.class, box, e -> valid(c, p, e, cfg));
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : list) {
            double score = angleTo(p, e) + p.distanceTo(e) * 2.0;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private boolean valid(MinecraftClient c, ClientPlayerEntity p, LivingEntity e, AimAssistConfig cfg) {
        if (e == p || !e.isAlive() || e.isRemoved() || e.isSpectator() || e.isInvisible()) return false;
        if (e instanceof PlayerEntity pl) {
            if (!cfg.players || pl.isCreative()) return false;
            if (cfg.ignoreFriends && isFriend(pl)) return false;
        } else if (!(cfg.mobs && e instanceof Monster)) {
            return false;
        }
        if (p.getEyePos().distanceTo(closest(e.getBoundingBox(), p.getEyePos())) > cfg.range) return false;
        if (angleTo(p, e) > cfg.fov / 2.0) return false;
        return !cfg.visibleOnly || p.canSee(e);
    }

    private static double angleTo(ClientPlayerEntity p, LivingEntity e) {
        Vec3d eye = p.getEyePos();
        Vec3d to = e.getBoundingBox().getCenter().subtract(eye).normalize();
        double cos = MathHelper.clamp(to.dotProduct(p.getRotationVec(1f)), -1, 1);
        return Math.toDegrees(Math.acos(cos));
    }

    private static boolean isFriend(PlayerEntity t) {
        String name = t.getName().getString();
        for (String f : AutoTntConfig.get().friends) if (f.equalsIgnoreCase(name)) return true;
        return false;
    }

    private static boolean isWeapon(ItemStack s) {
        return s.isIn(ItemTags.SWORDS) || s.isIn(ItemTags.AXES) || s.isOf(Items.MACE) || s.isOf(Items.TRIDENT)
                || s.contains(DataComponentTypes.PIERCING_WEAPON);
    }

    private static Vec3d closest(Box b, Vec3d from) {
        return new Vec3d(MathHelper.clamp(from.x, b.minX, b.maxX), MathHelper.clamp(from.y, b.minY, b.maxY),
                MathHelper.clamp(from.z, b.minZ, b.maxZ));
    }

    private static float yawTo(Vec3d from, Vec3d to) {
        return (float) (MathHelper.atan2(to.z - from.z, to.x - from.x) * 180.0 / Math.PI) - 90.0f;
    }

    private static float pitchTo(Vec3d from, Vec3d to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        return (float) -(MathHelper.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 180.0 / Math.PI);
    }

    /** Vanilla sichqoncha harakatining eng kichik qadami (Mouse.updateMouse formulasi). */
    private static float gcd() {
        double s = MinecraftClient.getInstance().options.getMouseSensitivity().getValue();
        double f = s * 0.6 + 0.2;
        return (float) Math.max(f * f * f * 8.0 * 0.15, 0.01);
    }

    // ------------------------------------------------------------ HUD
    public String hudLine(MinecraftClient c) {
        AimAssistConfig cfg = AimAssistConfig.get();
        if (!cfg.enabled || !cfg.hud || c.player == null) return null;
        if (target == null) return "§bAim §7| nishon yo'q";
        String s = String.format("§bAim §7| §c%s §7%.1fm", target.getName().getString(), c.player.distanceTo(target));
        if (distractLeft > 0) s += " §e~";
        if (cfg.autoAttack) s += " §7| §aurish" + (cfg.jumpCrit ? "+crit" : "");
        return s;
    }
}
