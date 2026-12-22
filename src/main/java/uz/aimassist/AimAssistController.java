package uz.aimassist;

import uz.spearlunger.Lang;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PiercingWeaponComponent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.autoclutch.AutoClutchClient;
import uz.automace.AutoMaceClient;
import uz.autotnt.AutoTntConfig;
import uz.spearlunger.InvHelper;
import uz.playerchase.PlayerChaseClient;
import uz.spearlunger.Rotations;

import java.util.Optional;
import java.util.Random;
import java.util.function.Predicate;

/**
 * Aim Assist - o'yinchi faqat yuradi, qolgan ikki ishni modul qiladi:
 *  1) pritselga eng yaqin nishon ortidan pritselni olib boradi. Nishonning (va o'zimizning) harakati oldindan qo'shiladi -
 *     yonga yugurganda orqada qolmaydi; burilish tickda bir marta emas, haqiqiy sichqonchadek har kadrda qo'llanadi;
 *  2) cooldown'ni kutib, o'zi sakrab, faqat tushayotganda uradi. Yugurib (sprint) turganda vanilla crit bermaydi, shuning
 *     uchun tushishdan oldin sprint to'xtatiladi, zarbadan keyin davom etadi.
 * Shubha uyg'otmaslik: notekis tezlik, silliq titrash, suzuvchi nuqta, reaksiya kechikishi va zarbalar ORASIDA qisqa
 * chalg'ish. O'yinchi sichqonchani o'zi bursa, modul bo'shashadi va kerak bo'lsa nishonni almashtiradi.
 */
public class AimAssistController {
    private static final Random RNG = new Random();
    /** Yerdan sakrab, tusha boshlaguncha (crit mumkin bo'lguncha) ketadigan tick. */
    private static final int JUMP_TO_FALL = 7;

    private LivingEntity target = null;
    private int reactionLeft = 0;

    // burilish: shu tick davomida kadrlarga bo'lib qo'llanadigan burchak
    private float turnYaw = 0, turnPitch = 0, doneYaw = 0, donePitch = 0;
    private float markYaw = 0, markPitch = 0;
    private boolean marked = false;
    /** O'yinchi sichqonchani o'zi burayotganda (tick) - tortish susayadi, nishon erkin tanlanadi. */
    private int yieldLeft = 0;

    // odamga o'xshash og'ishlar
    private int distractLeft = 0;
    private float distractYaw = 0, distractPitch = 0;
    private float shakeYaw = 0, shakePitch = 0;
    private double wanderX = 0, wanderY = 0, wanderZ = 0;
    private double wanderVX = 0, wanderVY = 0, wanderVZ = 0;

    // urish
    private int attackDelay = -1;
    private boolean delayed = false;
    private int jumpLead = JUMP_TO_FALL;
    private boolean pressJump = false, noSprint = false;
    private int sprintOff = 0, resumeSprint = 0;
    private boolean wasSprinting = false;

    // slot (qalqonga bolta / qurol olish)
    private int axeSlot = -1, backSlot = -1, slotTimer = 0;
    private int lastSlot = -1, slotAge = 0;

    /** Auto PvP yaqin jangni shu modulga topshiradi: nishon va sozlamani o'zi beradi (faqat shu tick uchun). */
    private LivingEntity hired = null;
    private AimAssistConfig hiredCfg = null;

    public void hire(LivingEntity t, AimAssistConfig cfg) {
        hired = t;
        hiredCfg = cfg;
    }

    /** Qalqonni sindirish uchun bolta qo'lda - qurolni almashtirmang. */
    public boolean swapping() { return axeSlot >= 0; }

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        AimAssistConfig cfg = AimAssistConfig.get();
        if (p == null || c.world == null || c.interactionManager == null) {
            reset(null);
            marked = false;
            return;
        }
        while (AimAssistClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            AimAssistConfig.save();
            p.sendMessage(Text.literal(cfg.enabled ? "§aAim Assist: ON" : "§cAim Assist: OFF"), true);
        }
        LivingEntity boss = hired;
        hired = null;
        if (boss != null) cfg = hiredCfg;
        pressJump = false;
        noSprint = false;
        if (resumeSprint > 0) resumeSprint--;
        apply(p, 1f);   // o'tgan tickdan qolgani
        float userYaw = marked ? MathHelper.wrapDegrees(p.getYaw() - markYaw - doneYaw) : 0;
        float userPitch = marked ? p.getPitch() - markPitch - donePitch : 0;
        float lastYaw = turnYaw, lastPitch = turnPitch;
        setTurn(p, 0, 0);
        int slot = p.getInventory().getSelectedSlot();
        slotAge = slot == lastSlot ? slotAge + 1 : 0;
        lastSlot = slot;

        if (!cfg.enabled || boss == null && uz.autopvp.PvpConfig.get().enabled || c.currentScreen != null || p.isSpectator() || !p.isAlive() || p.isGliding() || aimingItem(p)
                || boss == null && (PlayerChaseClient.CONTROLLER.busy() || uz.autotrident.AutoTridentClient.CONTROLLER.busy() || uz.autocpvp.AutoCpvpClient.CONTROLLER.busy() || uz.spearlunger.SpearLungerClient.CONTROLLER.targeting()
                || AutoMaceClient.CONTROLLER.busy() || AutoClutchClient.CONTROLLER.busy())
                || (cfg.weaponOnly && !isWeapon(p.getMainHandStack()) && axeSlot < 0)) {
            reset(p);
            return;
        }

        if (yieldLeft > 0) yieldLeft--;
        if (target != null && Math.hypot(userYaw, userPitch) > 3) {
            // nishondan uzoqlashtiryaptimi?
            Vec3d eye = p.getEyePos(), at = target.getBoundingBox().getCenter();
            float ey = MathHelper.wrapDegrees(Rotations.yawTo(eye, at) - p.getYaw()), ep = Rotations.pitchTo(eye, at) - p.getPitch();
            if (ey * userYaw + ep * userPitch < 0) yieldLeft = 5;
        }

        LivingEntity t = boss != null ? boss : pickTarget(c, p, cfg);
        if (t != target) {
            target = t;
            reactionLeft = cfg.reactionTicks > 0 ? RNG.nextInt(cfg.reactionTicks + 1) : 0;
            distractLeft = 0;
            attackDelay = -1;
        }
        if (target == null) {
            restoreSlot(p);
            return;
        }
        double reach = p.getEntityInteractionRange();
        double dist = p.getEyePos().distanceTo(closest(target.getBoundingBox(), p.getEyePos()));
        float left = ticksToReady(p);

        if (!cfg.onlyWhileClicking || c.options.attackKey.isPressed()) {
            if (reactionLeft > 0) reactionLeft--;
            else aim(c, p, cfg, lastYaw, lastPitch, left, dist > reach + 1);
        }
        if (cfg.autoAttack && !p.isUsingItem() && !c.interactionManager.isBreakingBlock()) {
            if (!weapons(c, p, cfg, dist, reach)) attack(c, p, cfg, dist, reach, left);
        }
    }

    private void reset(ClientPlayerEntity p) {
        target = null;
        distractLeft = 0;
        attackDelay = -1;
        yieldLeft = 0;
        if (p != null) restoreSlot(p);
        else axeSlot = backSlot = -1;
    }

    // ------------------------------------------------------------ 1. pritsel
    private void aim(MinecraftClient c, ClientPlayerEntity p, AimAssistConfig cfg, float lastYaw, float lastPitch, float left,
                     boolean far) {
        updateDistraction(cfg, left, far);
        Vec3d eye = p.getEyePos();
        Vec3d point = aimPoint(p, target, cfg);
        float yawNow = Rotations.yawTo(eye, point), pitchNow = Rotations.pitchTo(eye, point);
        // keyingi tickda ikkalamiz qayerda bo'lamiz - shu farq to'liq qo'shiladi, aks holda pritsel doim orqada qoladi
        Vec3d eyeNext = eye.add(p.getVelocity());
        Vec3d pointNext = point.add(target.getX() - target.lastX, target.getY() - target.lastY, target.getZ() - target.lastZ);
        float leadYaw = MathHelper.wrapDegrees(Rotations.yawTo(eyeNext, pointNext) - yawNow);
        float leadPitch = Rotations.pitchTo(eyeNext, pointNext) - pitchNow;

        shakeYaw = shakeYaw * 0.85f + (float) RNG.nextGaussian() * cfg.shake / 10f * 0.35f;
        shakePitch = shakePitch * 0.85f + (float) RNG.nextGaussian() * cfg.shake / 10f * 0.2f;
        float offYaw = shakeYaw + (distractLeft > 0 ? distractYaw : 0);
        float offPitch = shakePitch + (distractLeft > 0 ? distractPitch : 0);

        float rnd = 1f + (RNG.nextFloat() * 2f - 1f) * cfg.speedRandom / 100f;
        float k = MathHelper.clamp(cfg.strength / 100f * rnd, 0.05f, 1f);
        if (distractLeft == 0 && lookingAt(c, p, target, cfg.range + 2)) k *= 0.6f;   // allaqachon ustida - shoshilmaymiz
        float leadK = 0.95f;
        if (yieldLeft > 0) {
            k *= 0.15f;
            leadK = 0.3f;
        }
        float dy = MathHelper.wrapDegrees(yawNow + offYaw - p.getYaw()) * k + leadYaw * leadK;
        float dp = cfg.vertical ? (MathHelper.clamp(pitchNow + offPitch, -90f, 90f) - p.getPitch()) * k + leadPitch * leadK : 0f;
        // tezlik birdan o'zgarmasin (qo'l inersiyasi)
        dy = lastYaw * 0.25f + dy * 0.75f;
        dp = lastPitch * 0.25f + dp * 0.75f;
        float max = Math.max(2f, cfg.maxSpeed * rnd), len = (float) Math.hypot(dy, dp);
        if (len > max) {
            dy *= max / len;
            dp *= max / len;
        }
        setTurn(p, dy, dp);
    }

    private void setTurn(ClientPlayerEntity p, float dy, float dp) {
        turnYaw = dy;
        turnPitch = dp;
        doneYaw = donePitch = 0;
        markYaw = p.getYaw();
        markPitch = p.getPitch();
        marked = true;
    }

    /** Har kadr (MouseMixin): shu tick burilishining vaqtga mos ulushi. */
    public void frame() {
        MinecraftClient c = MinecraftClient.getInstance();
        if (c.player == null || c.currentScreen != null || !marked || (turnYaw == 0 && turnPitch == 0)) return;
        apply(c.player, MathHelper.clamp(c.getRenderTickCounter().getTickProgress(false), 0f, 1f));
    }

    private void apply(ClientPlayerEntity p, float progress) {
        if (!marked) return;
        // butun sonli sichqoncha qadamlari (GCD) - qoldig'i keyingi kadrga o'tadi
        float g = gcd();
        float dy = (int) ((turnYaw * progress - doneYaw) / g) * g;
        float dp = (int) ((turnPitch * progress - donePitch) / g) * g;
        float part = uz.spearlunger.SmoothLook.allowed(p, dy, dp);
        if (part < 1) {
            dy = (int) (dy * part / g) * g;
            dp = (int) (dp * part / g) * g;
        }
        if (dy == 0 && dp == 0) return;
        float before = p.getPitch();
        p.changeLookDirection(dy / 0.15, dp / 0.15);   // vanilla sichqoncha yo'li (kamera silliq)
        doneYaw += dy;
        donePitch += dp;
        if (p.getPitch() - before != dp) markPitch += p.getPitch() - before - dp;   // ±90 da tiralib qoldi
    }

    private void updateDistraction(AimAssistConfig cfg, float left, boolean far) {
        if (distractLeft > 0) {
            distractLeft--;
            return;
        }
        // faqat zarbalar orasida: urish vaqtiga qaytib ulguramiz
        int free = far ? cfg.distractTicks : (int) left - 4;
        if (cfg.distractChance <= 0 || yieldLeft > 0 || free < 3) return;
        if (RNG.nextFloat() * 100f * (far ? 20f : 6f) >= cfg.distractChance) return;
        distractLeft = 2 + RNG.nextInt(Math.max(1, Math.min(free, cfg.distractTicks) - 1));
        double a = RNG.nextDouble() * Math.PI * 2;
        float mag = cfg.distractAngle * (0.4f + RNG.nextFloat() * 0.6f);
        distractYaw = (float) Math.cos(a) * mag;
        distractPitch = (float) Math.sin(a) * mag * 0.5f;
    }

    private Vec3d aimPoint(ClientPlayerEntity p, LivingEntity t, AimAssistConfig cfg) {
        Box b = t.getBoundingBox();
        Vec3d c = b.getCenter();
        double hx = b.getLengthX() / 2, hy = b.getLengthY() / 2, hz = b.getLengthZ() / 2;
        Vec3d base = switch (Math.floorMod(cfg.aimPoint, 3)) {
            case 1 -> new Vec3d(c.x, t.getEyeY(), c.z);
            case 2 -> closest(b.contract(hx * 0.4, hy * 0.15, hz * 0.4), p.getEyePos());
            default -> new Vec3d(c.x, c.y + hy * 0.3, c.z);
        };
        // hitbox ichida sekin suzib yuradi
        wanderVX = (wanderVX + (RNG.nextDouble() - 0.5) * 0.08) * 0.9 - wanderX * 0.02;
        wanderVY = (wanderVY + (RNG.nextDouble() - 0.5) * 0.08) * 0.9 - wanderY * 0.02;
        wanderVZ = (wanderVZ + (RNG.nextDouble() - 0.5) * 0.08) * 0.9 - wanderZ * 0.02;
        wanderX = MathHelper.clamp(wanderX + wanderVX, -0.5, 0.5);
        wanderY = MathHelper.clamp(wanderY + wanderVY, -0.5, 0.5);
        wanderZ = MathHelper.clamp(wanderZ + wanderVZ, -0.5, 0.5);
        return base.add(wanderX * hx, wanderY * hy * 0.5, wanderZ * hz);
    }

    // ------------------------------------------------------------ 2. urish
    /** Cooldown to'lishiga necha tick qoldi. */
    private static float ticksToReady(ClientPlayerEntity p) {
        return (1f - p.getAttackCooldownProgress(0f)) * p.getAttackCooldownProgressPerTick();
    }

    private void attack(MinecraftClient c, ClientPlayerEntity p, AimAssistConfig cfg, double dist, double reach, float left) {
        PiercingWeaponComponent piercing = p.getMainHandStack().get(DataComponentTypes.PIERCING_WEAPON);
        // 1.8 uslubidagi serverlarda cooldown yo'q: sakrab kutish foydasiz, sekundiga ~8-10 marta uramiz
        boolean fast = p.getAttackCooldownProgressPerTick() < 3;
        boolean crit = cfg.jumpCrit && piercing == null && !fast && canCrit(c, p);

        if (crit && p.isOnGround()) {
            sprintOff = 0;
            // tushayotgan paytimiz cooldown to'lgan paytga to'g'ri kelsin; nishon yetib boradigan joyda bo'lsin
            double closing = target.getBoundingBox().getCenter().distanceTo(p.getBoundingBox().getCenter())
                    - target.getBoundingBox().getCenter().add(target.getX() - target.lastX, 0, target.getZ() - target.lastZ)
                    .distanceTo(p.getBoundingBox().getCenter().add(p.getVelocity().x, 0, p.getVelocity().z));
            double then = dist - MathHelper.clamp(closing, -0.3, 0.3) * JUMP_TO_FALL;
            if (left <= jumpLead && then <= reach - 0.05 && dist <= reach + 1.5 && angleTo(p, target) < 45
                    && yieldLeft == 0) {
                wasSprinting = p.isSprinting();
                pressJump = true;
                jumpLead = JUMP_TO_FALL - 1 + RNG.nextInt(2);
            }
            return;   // yerda turib urmaymiz
        }
        if (crit) {
            // sprint bilan crit bo'lmaydi: tushishdan sal oldin to'xtatamiz (server keyingi tickda biladi)
            if (p.getVelocity().y < 0.17 && dist <= reach + 1 && left <= 4) {
                if (p.isSprinting()) {
                    wasSprinting = true;
                    p.setSprinting(false);
                    sprintOff = 0;
                }
                noSprint = true;
                sprintOff++;
            } else {
                sprintOff = 0;
            }
            if (p.fallDistance <= 0 || p.getVelocity().y >= 0 || sprintOff < 2) return;
        }

        if (p.getAttackCooldownProgress(0.5f) < 1f || distractLeft > 0) return;
        // tushish vaqti qisqa - kechikish undan oshib ketmasin
        if (attackDelay < 0) attackDelay = cfg.attackRandomDelay > 0 ? RNG.nextInt(cfg.attackRandomDelay + 1) : 0;
        if (fast && !delayed) {
            attackDelay = 1 + RNG.nextInt(2);
            delayed = true;
        }
        if (attackDelay > 0 && !(crit && landsSoon(c, p))) {
            attackDelay--;
            return;
        }
        if (!lookingAt(c, p, target, reach)) return;
        if (piercing != null) {
            if (p.isBelowMinimumAttackCharge(p.getMainHandStack(), 0)) return;
            c.interactionManager.attackWithPiercingWeapon(piercing);
            p.swingHand(Hand.MAIN_HAND);
        } else {
            hit(c, p);
        }
        attackDelay = -1;
        delayed = false;
        noSprint = false;
        if (wasSprinting) resumeSprint = 4;
        wasSprinting = false;
    }

    private void hit(MinecraftClient c, ClientPlayerEntity p) {
        c.interactionManager.attackEntity(p, target);
        p.swingHand(Hand.MAIN_HAND);
    }

    /** Vanilla shu holatda umuman crit bera oladimi (suv, zina, ko'rlik, ship tagida - yo'q, oddiy uramiz). */
    private static boolean canCrit(MinecraftClient c, ClientPlayerEntity p) {
        return !p.isTouchingWater() && !p.isInLava() && !p.isClimbing() && !p.hasVehicle() && !p.getAbilities().flying
                && !p.hasStatusEffect(StatusEffects.BLINDNESS) && !p.hasStatusEffect(StatusEffects.LEVITATION)
                && !p.hasStatusEffect(StatusEffects.SLOW_FALLING)
                && (!p.isOnGround() || c.world.isSpaceEmpty(p, p.getBoundingBox().stretch(0, 0.3, 0)));
    }

    private static boolean landsSoon(MinecraftClient c, ClientPlayerEntity p) {
        return !c.world.isSpaceEmpty(p, p.getBoundingBox().stretch(0, p.getVelocity().y * 2 - 0.1, 0));
    }

    /** KeyboardInputMixin: o'yinchi tugmalariga qo'shimcha - sakrash bosildi / sprint qo'yib yuborildi / davom etdi. */
    public PlayerInput input(PlayerInput in) {
        if (!pressJump && !noSprint && resumeSprint == 0) return in;
        boolean sprint = !noSprint && (in.sprint() || (resumeSprint > 0 && in.forward()));
        return new PlayerInput(in.forward(), in.backward(), in.left(), in.right(), in.jump() || pressJump, in.sneak(), sprint);
    }

    // ------------------------------------------------------------ qurol
    /** Qalqonga bolta va qurol tanlash. true = shu tick slot bilan bandmiz, oddiy zarba yo'q. */
    private boolean weapons(MinecraftClient c, ClientPlayerEntity p, AimAssistConfig cfg, double dist, double reach) {
        if (axeSlot >= 0) {
            slotTimer++;
            if (p.getInventory().getSelectedSlot() != axeSlot || slotTimer > 25) {   // o'yinchi o'zi almashtirdi / ulgurmadik
                restoreSlot(p);
            } else if (backSlot < 0) {
                axeSlot = -1;
            } else if (!target.isBlocking()) {
                if (slotTimer >= 5) restoreSlot(p);
            } else if (slotTimer >= 3 && slotTimer <= 20 && lookingAt(c, p, target, reach)) {
                hit(c, p);
                slotTimer = 21;   // yana ~4 tick ushlab turib qaytamiz
            }
            return axeSlot >= 0;
        }
        ItemStack hand = p.getMainHandStack();
        if (cfg.axeShield && dist <= reach && !hand.isIn(ItemTags.AXES) && target.isBlocking() && facing(target, p)) {
            int s = find(p, st -> st.isIn(ItemTags.AXES));
            if (s >= 0) {
                backSlot = p.getInventory().getSelectedSlot();
                axeSlot = s;
                slotTimer = 0;
                InvHelper.select(p, s);
                return true;
            }
        }
        if (cfg.autoWeapon && !isWeapon(hand) && dist <= reach + 1 && slotAge > 25 && !p.isUsingItem()) {
            int s = find(p, st -> st.isIn(ItemTags.SWORDS));
            if (s < 0) s = find(p, st -> st.isIn(ItemTags.AXES));
            if (s >= 0) {
                InvHelper.select(p, s);
                return true;
            }
        }
        return false;
    }

    private void restoreSlot(ClientPlayerEntity p) {
        if (axeSlot >= 0 && backSlot >= 0 && p.getInventory().getSelectedSlot() == axeSlot) InvHelper.select(p, backSlot);
        axeSlot = backSlot = -1;
    }

    private static int find(ClientPlayerEntity p, Predicate<ItemStack> f) {
        for (int i = 0; i < 9; i++) if (f.test(p.getInventory().getStack(i))) return i;
        return -1;
    }

    /** Qalqon faqat old tomondan to'sadi. */
    private static boolean facing(LivingEntity t, ClientPlayerEntity p) {
        Vec3d to = p.getEntityPos().subtract(t.getEntityPos());
        return new Vec3d(to.x, 0, to.z).dotProduct(Vec3d.fromPolar(0, t.getHeadYaw())) > 0;
    }

    /** Kamon/arbalet/trident tortilyapti - pritselni ularga (Bow Aim) qoldiramiz. */
    private static boolean aimingItem(ClientPlayerEntity p) {
        ItemStack s = p.getActiveItem();
        return p.isUsingItem() && (s.isOf(Items.BOW) || s.isOf(Items.CROSSBOW) || s.isOf(Items.TRIDENT)
                || s.contains(DataComponentTypes.KINETIC_WEAPON));
    }

    private static boolean isWeapon(ItemStack s) {
        return s.isIn(ItemTags.SWORDS) || s.isIn(ItemTags.AXES) || s.isOf(Items.MACE) || s.isOf(Items.TRIDENT)
                || s.contains(DataComponentTypes.PIERCING_WEAPON);
    }

    // ------------------------------------------------------------ nishon
    private LivingEntity pickTarget(MinecraftClient c, ClientPlayerEntity p, AimAssistConfig cfg) {
        boolean keep = target != null && valid(c, p, target, cfg, 1.5);
        if (cfg.stickyTarget && keep && yieldLeft == 0) return target;
        LivingEntity best = keep ? target : null;
        double bestScore = keep ? angleTo(p, target) - 4 : Double.MAX_VALUE;   // ikkitasi orasida titramasin
        for (LivingEntity e : c.world.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(cfg.range),
                e -> valid(c, p, e, cfg, 0))) {
            double score = angleTo(p, e) + p.distanceTo(e) * 0.01;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private static boolean valid(MinecraftClient c, ClientPlayerEntity p, LivingEntity e, AimAssistConfig cfg, double extra) {
        if (e == p || !e.isAlive() || e.isRemoved() || e.isSpectator() || e.isInvisible()) return false;
        if (e instanceof PlayerEntity pl) {
            if (!cfg.players || pl.isCreative()) return false;
            if (cfg.ignoreFriends && isFriend(pl)) return false;
        } else if (!(cfg.mobs && e instanceof Monster)) {
            return false;
        }
        if (p.getEyePos().distanceTo(closest(e.getBoundingBox(), p.getEyePos())) > cfg.range + extra) return false;
        // tanlangan nishon yonidan o'tib ketsak ham (extra > 0) orqaga burilib ergashamiz
        if (extra == 0 && angleTo(p, e) > cfg.fov / 2.0) return false;
        return !cfg.visibleOnly || p.canSee(e);
    }

    /** Pritseldan nishon gavdasining eng yaqin joyigacha burchak (0 = ustida). */
    private static double angleTo(ClientPlayerEntity p, LivingEntity e) {
        Vec3d eye = p.getEyePos(), look = p.getRotationVec(1f);
        Box b = e.getBoundingBox();
        if (b.contains(eye) || b.raycast(eye, eye.add(look.multiply(64))).isPresent()) return 0;
        Vec3d near = closest(b, eye.add(look.multiply(eye.distanceTo(b.getCenter()))));
        return Math.toDegrees(Math.acos(MathHelper.clamp(near.subtract(eye).normalize().dotProduct(look), -1, 1)));
    }

    private static boolean lookingAt(MinecraftClient c, ClientPlayerEntity p, LivingEntity t, double reach) {
        Vec3d eye = p.getEyePos();
        Vec3d end = eye.add(p.getRotationVec(1f).multiply(reach));
        Box box = t.getBoundingBox();
        Optional<Vec3d> hit = box.contains(eye) ? Optional.of(eye) : box.raycast(eye, end);
        if (hit.isEmpty()) return false;
        HitResult block = c.world.raycast(new RaycastContext(eye, hit.get(), RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE, p));
        return block.getType() == HitResult.Type.MISS;
    }

    private static boolean isFriend(PlayerEntity t) {
        String name = t.getName().getString();
        for (String f : AutoTntConfig.get().friends) if (f.equalsIgnoreCase(name)) return true;
        return false;
    }

    private static Vec3d closest(Box b, Vec3d from) {
        return new Vec3d(MathHelper.clamp(from.x, b.minX, b.maxX), MathHelper.clamp(from.y, b.minY, b.maxY),
                MathHelper.clamp(from.z, b.minZ, b.maxZ));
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
        if (target == null) return Lang.t("§bAim §7| nishon yo'q");
        String s = String.format("§bAim §7| §c%s §7%.1fm", target.getName().getString(), c.player.distanceTo(target));
        if (distractLeft > 0) s += " §e~";
        if (cfg.autoAttack) s += cfg.jumpCrit ? " §7| §acrit" : Lang.t(" §7| §aurish");
        return s;
    }
}
