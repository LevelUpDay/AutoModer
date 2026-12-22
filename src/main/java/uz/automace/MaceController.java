package uz.automace;

import uz.spearlunger.Lang;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.KineticWeaponComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.autoclutch.AutoClutchClient;
import uz.autotnt.AutoTntConfig;
import uz.spearlunger.Config;
import uz.playerchase.PlayerChaseClient;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Rotations;
import uz.spearlunger.SmoothLook;

/**
 * Auto Mace: tepadan dushman ustiga tushayotganda (minFall+) kombinatsiya:
 *  1. spear zaryadi (o'ng tugma bosib turiladi) - uzoqdan, tushish tezligi kinetik zararni oshiradi;
 *  2. qilich; nishon qalqon ushlab tursa qilich o'rniga bolta (qalqon o'chadi) - bolta hotbar'da bo'lmasa inventardan;
 *  3. mace - "Eng kuchli" rejimida yerga/nishonga tegishdan oldingi oxirgi tickda (tushish masofasi maksimal).
 * Mace eng muhim zarba: tushish hisoblab boriladi, vaqt yetmasa oldingi bosqichlar tashlab ketiladi.
 * Har bir qurol avval ko'rinib tanlanadi, keyingi tickda uradi.
 */
public class MaceController {
    /** Nishonga shuncha tick qolganda kombo boshlanadi (undan oldin kamera va slotga tegmaymiz). */
    private static final int START_TICKS = 30;
    /** Mace uchun: tanlash + zarba. */
    private static final int MACE_TICKS = 3;
    /** Qurol urishdan oldin kamida shuncha tick qo'lda ko'rinib turadi. */
    private static final int HOLD_TICKS = 2;

    private enum Weapon { SPEAR, SWORD, AXE, MACE }

    /** Tushish hisobi: necha tickdan keyin nishonga yetamiz va qaysi tick oxirgi imkoniyat (-1 = yetmaymiz). */
    private record Fall(int reachIn, int lastIn) {}

    private int cooldown = 0, returnIn = -1, returnSlot = -1;
    private String last = null;
    /** Elytra yechilgach: shu nishonga darhol urish rejimi (min tushish kutilmaydi). */
    private LivingEntity armedTarget = null;
    private int armedTicks = 0;

    // kombo
    private LivingEntity target = null;
    private int original = -1, heldSlot = -1, heldTicks = 0, spearHurt = 0;
    private boolean spearDone = false, swordDone = false, axeDone = false, charging = false, hitDone = false;
    /** Bu yiqilishni Auto Clutch'ga berdik - yerga tushguncha kombo boshlamaymiz. */
    private boolean yielded = false;
    /** Inventardan olingan bolta: {inventar slot, hotbar slot}. */
    private int[] borrowed = null;

    /** Hozir dushman ustiga tushib uryapmiz - boshqa modullar (Auto Clutch) slot va kameraga tegmasin. */
    public boolean busy() {
        return target != null || armedTarget != null;
    }

    /** Auto Elytra elytra'ni yechganda chaqiradi: keyingi ticklarda shu nishonga darhol uramiz. */
    public void arm(LivingEntity target, int ticks) {
        armedTarget = target;
        armedTicks = ticks;
        cooldown = 0;
        heldSlot = -1;
    }

    /** Zarba buyurilgan (elytra yechilgan yoki Riptide'dan keyin): mace'ni oldin qo'lga oladi, keyin nishonga qarab uradi. */
    private void armedHit(MinecraftClient c, ClientPlayerEntity p, MaceConfig cfg) {
        LivingEntity t = armedTarget;
        int slot = mace(p, t, cfg);
        boolean passed = p.getY() < t.getY() - 1.5;
        if (--armedTicks < 0 || p.isOnGround() || p.isTouchingWater() || !t.isAlive() || t.isRemoved() || slot < 0 || passed) {
            armedTarget = null;
            if (heldSlot >= 0 && p.getInventory().getSelectedSlot() == heldSlot && heldSlot != original) {
                returnSlot = original;
                returnIn = Math.max(1, cfg.returnDelay);
            }
            heldSlot = -1;
            return;
        }
        if (c.currentScreen != null) return;
        if (slot != heldSlot || p.getInventory().getSelectedSlot() != slot) {
            if (heldSlot < 0) original = p.getInventory().getSelectedSlot();
            InvHelper.select(p, slot);
            heldSlot = slot;
            heldTicks = 0;
        } else heldTicks++;
        aimAt(p, t);
        double reach = cfg.reachTenths / 10.0;
        if (heldTicks < HOLD_TICKS || cooldown > 0 || p.isUsingItem() || !lookingAt(p, t, reach)
                || p.getEyePos().distanceTo(closest(t, p.getEyePos())) > reach
                || p.isGliding() || cfg.timing == 0 && p.getVelocity().horizontalLength() < 0.3 && !lastChance(c.world, p, t, reach)) return;
        c.interactionManager.attackEntity(p, t);
        p.swingHand(Hand.MAIN_HAND);
        last = String.format(Lang.t("%s %.1f blok"), t.getName().getString(), p.fallDistance);
        cooldown = Math.max(1, cfg.delay);
        armedTicks = 0;   // keyingi tickda eski slotga qaytish boshlanadi
    }

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive()) {
            releaseUse(c);
            target = null;
            armedTarget = null;
            borrowed = null;
            returnIn = returnSlot = -1;
            return;
        }
        MaceConfig cfg = MaceConfig.get();
        while (AutoMaceClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            MaceConfig.save();
            p.sendMessage(Text.literal(cfg.enabled ? "§aAuto Mace: ON" : "§cAuto Mace: OFF"), true);
        }
        if (InvHelper.screenOpen(c) || PlayerChaseClient.CONTROLLER.busy() || uz.spearlunger.SpearLungerClient.CONTROLLER.targeting()) {   // Player Chase mace'ni o'zi uradi
            releaseUse(c);
            return;
        }
        // eski slotga (va inventardan olingan boltani joyiga) qaytish
        if (yielded && !falling(p)) yielded = false;
        // (yiqilishdan Auto Clutch qutqarayotgan bo'lsa - u tugaguncha kutamiz)
        if (target == null && !yielded && !AutoClutchClient.CONTROLLER.busy() && returnIn >= 0 && returnIn-- == 0) {
            if (returnSlot >= 0) InvHelper.select(p, returnSlot);
            returnSlot = -1;
            if (borrowed != null && InvHelper.returnItems()) InvHelper.swap(c, p, borrowed[0], borrowed[1]);
            borrowed = null;
        }
        if (cooldown > 0) cooldown--;
        if (armedTarget != null && !p.isSpectator()) {   // boshqa modul buyurgan - Auto Mace o'chiq bo'lsa ham
            armedHit(c, p, cfg);
            return;
        }
        if (!cfg.enabled || p.isSpectator()) {
            if (target != null) finish(c, p, cfg);
            return;
        }
        if (target == null) {
            if (cooldown == 0 && canStart(p, cfg)) start(c, p, cfg);
            if (target == null) return;
        }
        combo(c, p, cfg);
    }

    // ------------------------------------------------------------ kombo
    private static boolean falling(ClientPlayerEntity p) {
        return !p.isOnGround() && !p.isTouchingWater() && !p.isGliding() && !p.hasVehicle() && !p.isClimbing();
    }

    private boolean canStart(ClientPlayerEntity p, MaceConfig cfg) {
        return !yielded && falling(p) && p.getVelocity().y < -0.1 && borrowed == null && !p.isUsingItem();
    }

    private void start(MinecraftClient c, ClientPlayerEntity p, MaceConfig cfg) {
        LivingEntity t = pick(c, p, cfg);
        if (t == null) return;
        // yolg'iz mace ham, qilich/spear ham bo'lmasa kameraga tegmaymiz
        if (mace(p, t, cfg) < 0 && (!cfg.autoSwitch || (sword(p) < 0 && spear(p) < 0))) return;
        target = t;
        original = returnSlot >= 0 ? returnSlot : p.getInventory().getSelectedSlot();
        returnIn = returnSlot = -1;
        heldSlot = -1;
        heldTicks = 0;
        spearDone = swordDone = axeDone = hitDone = false;
        spearHurt = t.hurtTime;
    }

    private void combo(MinecraftClient c, ClientPlayerEntity p, MaceConfig cfg) {
        if (!falling(p) || !target.isAlive() || target.isRemoved()) {
            finish(c, p, cfg);
            return;
        }
        double reach = cfg.reachTenths / 10.0;
        Fall f = simulate(c.world, p, target, reach);
        if (f.reachIn < 0) {
            if (closestLater(p, target) > reach + 2) finish(c, p, cfg);   // yonidan o'tib ketyapmiz
            else if (!cfg.requireCrosshair) aim(p);
            return;
        }
        boolean blocking = target.isBlocking();
        if (blocking && !axeDone && !hitDone && f.reachIn >= 5 && f.reachIn <= 12 && f.reachIn + MACE_TICKS > f.lastIn
                && lethal(p, target) && AutoClutchClient.CONTROLLER.canSave(c.world, p)) {
            // qalqon turibdi: bolta + mace'ga vaqt yetmaydi, faqat bolta esa yiqilishdan o'ldiradi - clutch qilamiz
            boolean ours = heldSlot >= 0 && p.getInventory().getSelectedSlot() == heldSlot;
            finish(c, p, cfg);
            if (ours) InvHelper.select(p, original);
            returnSlot = -1;
            yielded = true;
            last = Lang.t("qalqon - clutch");
            return;
        }
        if (cfg.autoSwitch && blocking && cfg.axeShield && !axeDone && axe(p) < 0 && cfg.axeFromInventory
                && borrowed == null && !charging) fetchAxe(c, p, f);
        if (c.currentScreen != null) return;   // inventar ochiq (bolta olinyapti)
        if (!cfg.requireCrosshair) aim(p);

        Weapon w = choose(p, cfg, f, blocking);
        if (w == null) {
            releaseUse(c);
            if (hitDone) finish(c, p, cfg);
            return;
        }
        if (w != Weapon.SPEAR) releaseUse(c);
        int slot = slot(p, w, cfg);
        if (slot != heldSlot || p.getInventory().getSelectedSlot() != slot) {
            InvHelper.select(p, slot);
            heldSlot = slot;
            heldTicks = 0;
            return;
        }
        heldTicks++;
        if (w == Weapon.SPEAR) {
            charge(c, p);
            return;
        }
        if (heldTicks < HOLD_TICKS || f.reachIn > 0 || p.isUsingItem()) return;
        if (w == Weapon.MACE && cfg.timing == 0 && !lastChance(c.world, p, target, reach)) return;
        if (!lookingAt(p, target, reach)) return;
        c.interactionManager.attackEntity(p, target);
        p.swingHand(Hand.MAIN_HAND);
        hitDone = true;
        last = switch (w) {
            case AXE -> Lang.t("bolta (qalqon)");
            case SWORD -> Lang.t("qilich");
            default -> String.format(Lang.t("%s %.1f blok"), target.getName().getString(), p.fallDistance);
        };
        if (cfg.messages) p.sendMessage(Text.literal("§6Auto Mace: " + last), true);
        if (w == Weapon.AXE) axeDone = true;
        else if (w == Weapon.SWORD) swordDone = true;
        else {
            cooldown = Math.max(1, cfg.delay);
            finish(c, p, cfg);
        }
    }

    /** Shu tickda qaysi qurol qo'lda bo'lishi kerak. */
    private Weapon choose(ClientPlayerEntity p, MaceConfig cfg, Fall f, boolean blocking) {
        boolean hasMace = p.fallDistance + 0.5 >= cfg.minFall && mace(p, target, cfg) >= 0;
        if (!cfg.autoSwitch) return hasMace ? Weapon.MACE : null;
        // qalqon turganda mace zarar bermaydi - boltaga vaqt kam bo'lsa ham avval bolta
        if (blocking && cfg.axeShield && !axeDone && axe(p) >= 0) return Weapon.AXE;
        if (cfg.useSpear && !spearDone && !axeDone && !swordDone) {
            int s = spear(p);
            if (s < 0) spearDone = true;
            else {
                KineticWeaponComponent k = p.getInventory().getStack(s).get(DataComponentTypes.KINETIC_WEAPON);
                int delay = k == null ? 0 : k.delayTicks();
                if (target.hurtTime > spearHurt && charging) spearDone = true;   // spear tegdi
                spearHurt = target.hurtTime;
                // boshlash: zaryadga vaqt bo'lsin; tugatish: qilich/mace tanlashga ulguraylik
                if (!charging && f.reachIn < delay + 3) spearDone = true;
                if (charging && f.reachIn <= 1) spearDone = true;
                if (!spearDone) return Weapon.SPEAR;
            }
        }
        if (cfg.useSword && !swordDone && !axeDone && sword(p) >= 0) {
            boolean held = heldSlot == sword(p) && p.getInventory().getSelectedSlot() == heldSlot;
            int hitAt = Math.max(f.reachIn, held ? Math.max(0, HOLD_TICKS - heldTicks - 1) : HOLD_TICKS);
            if (!hasMace ? hitAt <= f.lastIn : hitAt + MACE_TICKS <= f.lastIn) return Weapon.SWORD;
        }
        return hasMace ? Weapon.MACE : null;
    }

    private void charge(MinecraftClient c, ClientPlayerEntity p) {
        if (!charging) {
            charging = true;
            c.interactionManager.interactItem(p, Hand.MAIN_HAND);
        }
        c.options.useKey.setPressed(true);   // bosib turmasak vanilla zaryadni darhol to'xtatadi
    }

    private void releaseUse(MinecraftClient c) {
        if (!charging) return;
        charging = false;
        spearDone = true;
        c.options.useKey.setPressed(false);
        if (c.player != null && c.interactionManager != null && c.player.isUsingItem()) {
            c.interactionManager.stopUsingItem(c.player);
        }
    }

    /** Boltani inventardan (E bilan) olib kelish - faqat inventar yopilib, urishga ulgursa. */
    private void fetchAxe(MinecraftClient c, ClientPlayerEntity p, Fall f) {
        Config.AntiCheat ac = Config.get().ac();
        int need = (ac.openInventory ? Math.max(0, ac.invShowTicks) : 0) + 2;
        if (f.lastIn < need) return;
        int from = -1, bestRank = -1;
        for (int i = 9; i < 36; i++) {
            int r = rank(p.getInventory().getStack(i), "_axe");
            if (r > bestRank) {
                bestRank = r;
                from = i;
            }
        }
        if (from < 0) return;
        int to = -1;
        for (int h = 0; h < 9 && to < 0; h++) {
            if (h != original && p.getInventory().getStack(h).isEmpty()) to = h;
        }
        for (int h = 8; h >= 0 && to < 0; h--) {   // bo'sh joy yo'q: komboga kerak bo'lmagan slot
            if (h != original && h != sword(p) && h != spear(p) && !p.getInventory().getStack(h).isOf(Items.MACE)) to = h;
        }
        if (to < 0) return;
        InvHelper.swap(c, p, from, to);
        borrowed = new int[] {from, to};
    }

    private void finish(MinecraftClient c, ClientPlayerEntity p, MaceConfig cfg) {
        releaseUse(c);
        target = null;
        // komboda hech narsa tanlamagan bo'lsak slotga tegmaymiz
        boolean ours = heldSlot >= 0 && p.getInventory().getSelectedSlot() == heldSlot;
        if (ours && heldSlot != original && (cfg.after == 1 || !hitDone || borrowed != null)) returnSlot = original;
        if (returnSlot >= 0 || borrowed != null) returnIn = Math.max(1, cfg.returnDelay);
        if (cooldown == 0) cooldown = 5;
    }

    /** Mace zarbasisiz yerga tushsak o'lamizmi (zirhni hisobga olmaymiz - yiqilish zararini faqat enchant kamaytiradi). */
    private static boolean lethal(ClientPlayerEntity p, LivingEntity t) {
        return p.fallDistance + p.getY() - t.getY() - 3 >= p.getHealth() + p.getAbsorptionAmount() - 1;
    }

    private void aim(ClientPlayerEntity p) {
        aimAt(p, target);
    }

    private static void aimAt(ClientPlayerEntity p, LivingEntity t) {
        // keyingi tickda kim qayerda bo'ladi: tez o'tib ketayotganda kamera orqada qolmasin
        Vec3d eye = p.getEyePos().add(p.getVelocity());
        Vec3d center = t.getBoundingBox().getCenter().add(t.getX() - t.lastX, t.getY() - t.lastY, t.getZ() - t.lastZ);
        SmoothLook.exact(p, Rotations.yawTo(eye, center), Rotations.pitchTo(eye, center), 60f);
    }

    private static boolean lookingAt(ClientPlayerEntity p, LivingEntity t, double reach) {
        Vec3d eye = p.getEyePos();
        Box b = t.getBoundingBox().expand(t.getTargetingMargin());
        return b.contains(eye) || b.raycast(eye, eye.add(p.getRotationVector().multiply(reach + 0.5))).isPresent();
    }

    // ------------------------------------------------------------ tushish hisobi
    private static Fall simulate(ClientWorld w, ClientPlayerEntity p, LivingEntity t, double reach) {
        Vec3d v = p.getVelocity(), feet = p.getEntityPos();
        double eyeH = p.getStandingEyeHeight();
        int first = -1, lastIn = -1;
        for (int i = 0; i <= START_TICKS; i++) {
            Vec3d eye = feet.add(0, eyeH, 0);
            boolean in = eye.distanceTo(closest(t, eye)) <= reach;
            if (in) {
                if (first < 0) first = i;
                lastIn = i;
            } else if (first >= 0) break;
            Vec3d next = feet.add(v);
            if (w.raycast(new RaycastContext(feet, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.ANY, p)).getType() != HitResult.Type.MISS) break;   // yerga tushdik
            feet = next;
            v = new Vec3d(v.x * 0.91, (v.y - 0.08) * 0.98, v.z * 0.91);
        }
        return new Fall(first, lastIn);
    }

    /** Nishon balandligiga tushganimizda gorizontal qancha uzoq bo'lamiz. */
    private static double closestLater(ClientPlayerEntity p, LivingEntity t) {
        if (p.getY() < t.getY() - 0.5) return Double.MAX_VALUE;
        return Math.hypot(p.getX() - t.getX(), p.getZ() - t.getZ());
    }

    /** Keyingi tickda nishon masofadan chiqadimi yoki yerga tegamizmi - unda hozir uramiz (eng ko'p tushish). */
    private static boolean lastChance(ClientWorld w, ClientPlayerEntity p, LivingEntity t, double reach) {
        Vec3d v = p.getVelocity();
        Vec3d nextEye = p.getEyePos().add(v.x, (v.y - 0.08) * 0.98, v.z);
        double nextD = nextEye.distanceTo(closest(t, nextEye));
        if (nextD > reach) return true;
        // oyog'imiz keyingi tickda nishon tepasidan yoki yerdan o'tib ketadimi
        double nextFeet = p.getY() + (v.y - 0.08) * 0.98;
        if (nextFeet <= t.getBoundingBox().maxY + 0.1) return true;
        Vec3d feet = p.getEntityPos();
        return w.raycast(new RaycastContext(feet, feet.add(0, (v.y - 0.08) * 0.98 - 0.1, 0),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.ANY, p)).getType() != HitResult.Type.MISS;
    }

    /** Tushishimizda haqiqatan yetadigan nishon (gorizontal eng yaqini). */
    private LivingEntity pick(MinecraftClient c, ClientPlayerEntity p, MaceConfig cfg) {
        double reach = cfg.reachTenths / 10.0;
        if (cfg.requireCrosshair) {
            LivingEntity le = c.crosshairTarget instanceof EntityHitResult ehr
                    && ehr.getEntity() instanceof LivingEntity e && valid(p, e, cfg) ? e : null;
            return le != null && engage(c.world, p, le, reach, cfg) ? le : null;
        }
        double range = cfg.rangeTenths / 10.0;
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : c.world.getEntitiesByClass(LivingEntity.class,
                p.getBoundingBox().expand(range, 4, range).stretch(0, -40, 0), x -> valid(p, x, cfg))) {
            double d = Math.hypot(e.getX() - p.getX(), e.getZ() - p.getZ());
            if (d > range || d >= bestD || !engage(c.world, p, e, reach, cfg)) continue;
            bestD = d;
            best = e;
        }
        return best;
    }

    /** Yetamizmi va yetganda tushish masofasi minFall'dan ko'p bo'ladimi. */
    private static boolean engage(ClientWorld w, ClientPlayerEntity p, LivingEntity e, double reach, MaceConfig cfg) {
        Fall f = simulate(w, p, e, reach);
        return f.reachIn >= 0 && p.fallDistance + Math.max(0, p.getY() - e.getBoundingBox().maxY) >= cfg.minFall;
    }

    private static boolean valid(ClientPlayerEntity p, Entity e, MaceConfig cfg) {
        if (e == p || !e.isAlive() || e.isRemoved()) return false;
        if (e instanceof PlayerEntity pl) {
            if (!cfg.players || pl.isSpectator() || pl.isCreative()) return false;
            return !(cfg.ignoreFriends && isFriend(pl));
        }
        return cfg.mobs && e instanceof Monster;
    }

    /** prefer: 0 avto (zirhliga Breach), 1 Density, 2 Breach, 3 Wind Burst. */
    private static int mace(ClientPlayerEntity p, LivingEntity target, MaceConfig cfg) {
        if (!cfg.autoSwitch) return p.getMainHandStack().isOf(Items.MACE) ? p.getInventory().getSelectedSlot() : -1;
        String want = switch (Math.floorMod(cfg.prefer, 4)) {
            case 1 -> "density";
            case 2 -> "breach";
            case 3 -> "wind_burst";
            default -> target.getArmor() >= 12 ? "breach" : "density";
        };
        int best = -1, bestScore = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (!s.isOf(Items.MACE)) continue;
            int score = 1 + level(s, want) * 10 + level(s, "density") + level(s, "breach") + level(s, "wind_burst");
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    // ------------------------------------------------------------ qurollar (hotbar)
    private int slot(ClientPlayerEntity p, Weapon w, MaceConfig cfg) {
        return switch (w) {
            case SPEAR -> spear(p);
            case SWORD -> sword(p);
            case AXE -> axe(p);
            case MACE -> mace(p, target, cfg);
        };
    }

    private static int spear(ClientPlayerEntity p) { return best(p, "_spear"); }

    private static int sword(ClientPlayerEntity p) { return best(p, "_sword"); }

    private static int axe(ClientPlayerEntity p) { return best(p, "_axe"); }

    private static int best(ClientPlayerEntity p, String suffix) {
        int best = -1, bestRank = -1;
        for (int i = 0; i < 9; i++) {
            int r = rank(p.getInventory().getStack(i), suffix);
            if (r > bestRank) {
                bestRank = r;
                best = i;
            }
        }
        return best;
    }

    /** Material bo'yicha daraja; bu turdagi qurol bo'lmasa (yoki sinay deb qolgan bo'lsa) -1. */
    private static int rank(ItemStack s, String suffix) {
        if (s.isEmpty() || (s.isDamageable() && s.willBreakNextUse())) return -1;
        String path = Registries.ITEM.getId(s.getItem()).getPath();
        if (!path.endsWith(suffix)) return -1;
        if (path.startsWith("netherite")) return 6;
        if (path.startsWith("diamond")) return 5;
        if (path.startsWith("iron")) return 4;
        if (path.startsWith("copper")) return 3;
        if (path.startsWith("stone")) return 2;
        if (path.startsWith("golden")) return 1;
        return 0;
    }

    private static int level(ItemStack s, String name) {
        for (RegistryEntry<Enchantment> e : s.getEnchantments().getEnchantments()) {
            if (e.getKey().map(k -> k.getValue().getPath().equals(name)).orElse(false)) {
                return s.getEnchantments().getLevel(e);
            }
        }
        return 0;
    }

    private static Vec3d closest(LivingEntity t, Vec3d from) {
        var b = t.getBoundingBox();
        return new Vec3d(MathHelper.clamp(from.x, b.minX, b.maxX), MathHelper.clamp(from.y, b.minY, b.maxY),
                MathHelper.clamp(from.z, b.minZ, b.maxZ));
    }

    private static boolean isFriend(PlayerEntity t) {
        String name = t.getName().getString();
        for (String f : AutoTntConfig.get().friends) if (f.equalsIgnoreCase(name)) return true;
        return false;
    }

    public String hudLine(MinecraftClient c) {
        MaceConfig cfg = MaceConfig.get();
        ClientPlayerEntity p = c.player;
        if (p == null || !cfg.enabled || !cfg.hud) return null;
        if (!p.isOnGround() && p.fallDistance >= cfg.minFall) {
            return String.format(Lang.t("§6Mace: §f%.1f blok tushish"), p.fallDistance);
        }
        return last == null ? null : Lang.t("§6Mace: §7oxirgi - ") + last;
    }
}
