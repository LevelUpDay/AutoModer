package uz.autopvp;

import uz.friends.Friends;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.component.type.ChargedProjectilesComponent;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;
import uz.aimassist.AimAssistClient;
import uz.aimassist.AimAssistConfig;
import uz.autobridge.AutoBridgeClient;
import uz.autobridge.BridgeController;
import uz.autoclutch.AutoClutchClient;
import uz.autocobweb.AutoCobwebClient;
import uz.autocpvp.AutoCpvpClient;
import uz.autocpvp.CpvpConfig;
import uz.autocpvp.CpvpController;
import uz.automace.AutoMaceClient;
import uz.autocobweb.CobwebController;
import uz.autotnt.AutoTntClient;
import uz.autototem.AutoTotemClient;
import uz.autotrident.AutoTridentClient;
import uz.bowaim.BowAimClient;
import uz.pearlboost.PearlBoostClient;
import uz.playerchase.PlayerChaseClient;
import uz.playerchase.PlayerChaseController;
import uz.spearlunger.ElytraHelper;
import uz.spearlunger.Grip;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Lang;
import uz.spearlunger.LungeController;
import uz.spearlunger.Rotations;
import uz.spearlunger.SmoothLook;
import uz.spearlunger.SpearLungerClient;
import uz.spearlunger.Steer;
import uz.spearlunger.TargetMotion;

import java.util.List;
import java.util.Random;

/**
 * Auto PvP - jangning "miyasi". Har tickda narsalar, masofa, jon va atrofga qarab bitta ishni tanlaydi va uni shu ish
 * uchun sinalgan modulga topshiradi: yaqin jang - Aim Assist, crystal va qochish - Auto CPVP, uchish/pearl - Player
 * Chase, lunge va wind charge + mace - Spear Lunger. Shu sabab hamma joyda bir xil: narsa avval ko'rinib tanlanadi,
 * kamera silliq buriladi. O'zi: otish, qalqon, ovqat/eliksir, yurish (jarga tushmasdan) va nishon tanlash.
 */
public class PvpController {
    private enum Phase { FIGHT, FLEE, CONSUME, SPLASH, SHOOT, BLOCK, LAUNCH, RISE, BRIDGE }

    private final Random rng = new Random();
    private final AimAssistConfig melee = new AimAssistConfig();
    private Phase phase = Phase.FIGHT;
    private final Tactics tactics = new Tactics(grip());
    /** Yaqindagi (10 blok) hamma dushmanlar, nishon ham ichida. */
    private List<LivingEntity> near = List.of();
    private int trapCd = 0, waterCd = 0, wallCd = 0, bridgeCd = 0;
    private LivingEntity target = null;
    private int phaseTicks = 0, idle = 0;
    private int fleeCd = 0, healCd = 0, smashCd = 0, flyCd = 0, pearlCd = 0, shotCd = 0, blockCd = 0, buffCd = 0, swapCd = 0;
    /** Yemoqchi/ichmoqchi bo'lgan narsa va boshlangandagi soni. */
    private Item consuming = null;
    private int consumeCount = 0;
    private java.util.function.ToIntFunction<ItemStack> consumeWhat = s -> 0;
    private int prepCd = 0, armorCd = 0, tntCd = 0, webTicks = 0;
    private boolean digging = false;
    private boolean started = false, usingKey = false, moving = false, wasEnabled = false;
    private int side = 1, sideLeft = 0, blocked = 0;
    private String status = "";

    private static Grip grip() { return AutoCpvpClient.CONTROLLER.grip(); }

    // ------------------------------------------------------------ tick
    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        PvpConfig cfg = PvpConfig.get();
        while (AutoPvpClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            PvpConfig.save();
            if (p != null) p.sendMessage(Text.literal(cfg.enabled ? "§aAuto PvP: ON" : "§cAuto PvP: OFF"), true);
        }
        // qutqarish (Auto Clutch) cheklanmaydi - kechiksa o'lamiz
        SmoothLook.limit = cfg.enabled && !AutoClutchClient.CONTROLLER.busy() ? cfg.turnSpeed : 180;
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive()) {
            letGo(c);
            phase = Phase.FIGHT;
            target = null;
            tactics.clear();
            grip().clear();
            return;
        }
        if (!cfg.enabled) {
            if (wasEnabled) {
                letGo(c);
                SpearLungerClient.CONTROLLER.dismiss(c, p);
                PlayerChaseClient.CONTROLLER.dismiss();
                AutoBridgeClient.CONTROLLER.dismiss();
                AutoTntClient.CONTROLLER.dismiss();
                tactics.clear();
                phase = Phase.FIGHT;
                target = null;
            }
            wasEnabled = false;
            status = "";
            return;   // slotni Auto CPVP joyiga qaytaradi (grip umumiy)
        }
        wasEnabled = true;
        stopMoving();
        if (InvHelper.screenOpen(c) || p.isSpectator()) {
            stopUse(c);
            return;
        }
        cooldowns();
        phaseTicks++;
        target = pick(c, p, cfg);
        near = c.world.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(10), x -> valid(c, p, x, cfg, 1));

        if (AutoBridgeClient.CONTROLLER.hired() && AutoBridgeClient.CONTROLLER.busy()) {
            bridging(c, p, cfg);
            return;
        }
        needTotem(p, cfg);
        // o'zimiz cobweb'da qoldik: hamma ishdan oldin chiqamiz
        if (!tactics.busy() && SpearLungerClient.CONTROLLER.idle() && PlayerChaseClient.CONTROLLER.idle() && !AutoClutchClient.CONTROLLER.busy()
                && !AutoTntClient.CONTROLLER.busy() && unweb(c, p, cfg)) return;
        // ishni topshirganmiz (yoki boshqa modul qutqaryapti) - tugaguncha aralashmaymiz
        if (!SpearLungerClient.CONTROLLER.idle() || !PlayerChaseClient.CONTROLLER.idle()) {
            status = SpearLungerClient.CONTROLLER.idle() ? Lang.t("uchish/pearl") : "mace/lunge";
            return;
        }
        if (AutoClutchClient.CONTROLLER.busy() || AutoMaceClient.CONTROLLER.busy() || PearlBoostClient.CONTROLLER.busy()
                || AutoCobwebClient.CONTROLLER.busy() || AutoBridgeClient.CONTROLLER.busy() || AutoTridentClient.CONTROLLER.busy()
                || AutoTntClient.CONTROLLER.busy()) {
            if (AutoTntClient.CONTROLLER.busy()) status = "TNT";   // kamonni u tortyapti - tugmaga tegmaymiz
            else stopUse(c);
            if (AutoMaceClient.CONTROLLER.busy() && target != null && !p.isOnGround()) steerTo(c, p, target.getEntityPos());
            return;
        }
        offhand(c, p, cfg);
        if (c.currentScreen != null) return;   // o'zimiz ochgan inventar hali yopilmagan

        if (tactics.busy()) {
            status = tactics.walling() ? Lang.t("devor") : Lang.t("lava/suv");
            stopUse(c);
            if (tactics.tick(c, p, cfg)) {
                if (target != null && !tactics.walling()) approach(c, p, cfg, target, 3.2);
                return;
            }
            if (consuming != null && phase == Phase.CONSUME) phaseTicks = 0;
        }
        switch (phase) {
            case FLEE -> {
                status = Lang.t("qochish");
                if (!AutoCpvpClient.CONTROLLER.fleeing(c, p, crystal(cfg, false))) {
                    set(Phase.FIGHT);
                    startHeal(p, cfg, true);
                }
                return;
            }
            case CONSUME -> {
                consume(c, p, cfg);
                return;
            }
            case SPLASH -> {
                splash(c, p, cfg);
                return;
            }
            default -> { }
        }
        if (survive(c, p, cfg)) return;
        if (target == null) {
            if (phase != Phase.FIGHT) stopUse(c);
            set(Phase.FIGHT);
            status = Lang.t("nishon yo'q");
            if (armor(c, p, cfg)) return;
            if (++idle > 40 && grip().active()) grip().release(c, p);
            return;
        }
        idle = 0;
        if (!grip().active()) grip().begin(p);
        if (phase == Phase.FIGHT && !p.isUsingItem() && (armor(c, p, cfg) || prepare(c, p, cfg))) {
            status = Lang.t("tayyorgarlik");
            return;
        }
        fight(c, p, cfg);
    }

    /** Bir narsani hotbar'ga oldindan tayyorlash: ruxsat, ball va necha marta yaxshi bo'lsa almashtirilishi. */
    private record Need(boolean on, java.util.function.ToIntFunction<ItemStack> score, double k) {}

    /**
     * Inventar ham hotbar kabi: dushman hali uzoqda ekan kerakli narsalar hotbar'ga olib qo'yiladi (jang o'rtasida inventar
     * ochib o'tirmaslik uchun); yaqinda faqat eng zaruri - kuchliroq qurol, olma, suv. true = hozir olinyapti.
     */
    private boolean prepare(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        if (!cfg.inventory || prepCd > 0 || !p.isOnGround() || AimAssistClient.CONTROLLER.swapping() && p.distanceTo(target) < 4) return false;
        boolean far = p.distanceTo(target) > 8;
        java.util.function.Function<Item, java.util.function.ToIntFunction<ItemStack>> is = it -> s -> s.isOf(it) ? 1 : 0;
        boolean crystals = cfg.crystal && has(p, cfg, is.apply(Items.END_CRYSTAL));
        boolean smash = cfg.mace && has(p, cfg, PvpController::mace);
        Need[] needs = {
            new Need(cfg.melee, s -> weapon(p, s), 1.08),
            new Need(cfg.food, s -> apple(s) ? s.isOf(Items.ENCHANTED_GOLDEN_APPLE) ? 2 : 1 : 0, 9),
            new Need(cfg.water, is.apply(Items.WATER_BUCKET), 9),
            new Need(far && crystals, is.apply(Items.END_CRYSTAL), 9),
            new Need(far && crystals && cfg.obsidian, is.apply(Items.OBSIDIAN), 9),
            new Need(far && smash, PvpController::mace, 1.5),
            new Need(far && smash, is.apply(Items.WIND_CHARGE), 9),
            new Need(far && (cfg.pearl || cfg.retreatPearl), is.apply(Items.ENDER_PEARL), 9),
            new Need(far && cfg.lunge, LungeController::lungeScore, 9),
            new Need(far && cfg.potions, s -> healing(s) ? 1 : 0, 9),
            new Need(far && cfg.ranged, s -> ranged(p, s) >= 40 ? ranged(p, s) : 0, 2),
            new Need(far && cfg.traps, is.apply(Items.COBWEB), 9),
        };
        for (Need n : needs) {
            if (!n.on || !grip().stock(c, p, n.score, n.k)) continue;
            stopUse(c);
            return true;
        }
        prepCd = 30;
        return false;
    }

    /** Yechilib yoki sinib qolgan zirh o'rniga inventardagisini kiyadi (shift + bosish). */
    private boolean armor(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        if (!cfg.inventory || armorCd > 0 || target != null && p.distanceTo(target) < 5 || !p.isOnGround()) return false;
        armorCd = 20;
        for (EquipmentSlot es : new EquipmentSlot[] {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD, EquipmentSlot.FEET}) {
            if (!p.getEquippedStack(es).isEmpty()) continue;
            int best = -1, most = 0;
            for (int i = 0; i < 36; i++) {
                ItemStack s = p.getInventory().getStack(i);
                var eq = s.get(DataComponentTypes.EQUIPPABLE);
                if (eq == null || eq.slot() != es || !s.isDamageable() || s.willBreakNextUse() || s.isOf(Items.ELYTRA)) continue;
                int q = Grip.quality(s);
                if (q > most) {
                    most = q;
                    best = i;
                }
            }
            if (best < 0) continue;
            InvHelper.quickMove(c, p, best < 9 ? 36 + best : best);
            armorCd = 4;
            return true;
        }
        return false;
    }

    /**
     * O'zimiz cobweb ichidamiz: suv bilan yuvib, suvni qaytarib olamiz; suv bo'lmasa pearl; u ham bo'lmasa qilich yoki
     * qaychi bilan kesamiz (qilich cobweb'ni yarim soniyada kesadi).
     */
    private boolean unweb(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        BlockPos web = CobwebController.webOn(c.world, p);
        if (AutoCobwebClient.CONTROLLER.busy() && web == null) return false;   // suvini yig'ib olyapti - pastda kutiladi
        if (web == null) {
            webTicks = 0;
            if (digging) c.options.attackKey.setPressed(false);
            digging = false;
            return false;
        }
        status = Lang.t("cobweb'dan chiqish");
        stopUse(c);
        webTicks++;
        boolean water = cfg.water && c.world.getRegistryKey() != net.minecraft.world.World.NETHER && has(p, cfg, s -> s.isOf(Items.WATER_BUCKET) ? 1 : 0);
        boolean pearl = cfg.pearl && has(p, cfg, s -> s.isOf(Items.ENDER_PEARL) ? 1 : 0)
                && !p.getItemCooldownManager().isCoolingDown(new ItemStack(Items.ENDER_PEARL));
        // boshlangan bo'lsa oxirigacha: suv quyilgach paqir bo'sh, lekin uni hali qaytarib olish kerak
        if (AutoCobwebClient.CONTROLLER.busy() || !digging && (water || pearl) && webTicks < 12) {
            AutoCobwebClient.CONTROLLER.rescue(cfg.turnSpeed, pearl);
            return true;
        }
        if (!has(p, cfg, PvpController::cutter)) return false;   // chiqolmaymiz - joyida jang qilamiz
        Vec3d eye = p.getEyePos();
        boolean head = web.equals(BlockPos.ofFloored(eye));
        SmoothLook.towards(p, p.getYaw(), head ? 60 : 88, cfg.turnSpeed);
        boolean ready = hold(c, p, cfg, PvpController::cutter, 1);
        digging = ready && c.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult hit && hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK
                && c.world.getBlockState(hit.getBlockPos()).isOf(Blocks.COBWEB) || digging && ready;
        c.options.attackKey.setPressed(digging);
        return true;
    }

    private static int cutter(ItemStack s) {
        return s.isOf(Items.SHEARS) ? 2 : s.isIn(net.minecraft.registry.tag.ItemTags.SWORDS) && !s.willBreakNextUse() ? 1 : 0;
    }

    private void cooldowns() {
        prepCd = Math.max(0, prepCd - 1);
        armorCd = Math.max(0, armorCd - 1);
        tntCd = Math.max(0, tntCd - 1);
        fleeCd = Math.max(0, fleeCd - 1);
        healCd = Math.max(0, healCd - 1);
        smashCd = Math.max(0, smashCd - 1);
        flyCd = Math.max(0, flyCd - 1);
        pearlCd = Math.max(0, pearlCd - 1);
        shotCd = Math.max(0, shotCd - 1);
        blockCd = Math.max(0, blockCd - 1);
        buffCd = Math.max(0, buffCd - 1);
        swapCd = Math.max(0, swapCd - 1);
        trapCd = Math.max(0, trapCd - 1);
        waterCd = Math.max(0, waterCd - 1);
        wallCd = Math.max(0, wallCd - 1);
        bridgeCd = Math.max(0, bridgeCd - 1);
        if (--sideLeft <= 0) {
            sideLeft = 12 + rng.nextInt(28);
            side = rng.nextBoolean() ? 1 : -1;
        }
    }

    private void set(Phase ph) {
        phase = ph;
        phaseTicks = 0;
    }

    private void letGo(MinecraftClient c) {
        if (digging) c.options.attackKey.setPressed(false);
        digging = false;
        webTicks = prepCd = armorCd = tntCd = 0;
        stopUse(c);
        stopMoving();
    }

    /** O'ng tugmani biz bosgan bo'lsak qo'yib yuboramiz. */
    private void stopUse(MinecraftClient c) {
        if (usingKey) c.options.useKey.setPressed(false);
        usingKey = false;
        if (phase == Phase.SHOOT || phase == Phase.BLOCK) set(Phase.FIGHT);
    }

    private void use(MinecraftClient c) {
        c.options.useKey.setPressed(true);
        usingKey = true;
    }

    private static boolean has(ClientPlayerEntity p, PvpConfig cfg, java.util.function.ToIntFunction<ItemStack> f) {
        return Grip.find(p, f, cfg.inventory) >= 0;
    }

    /** Inventarga ruxsat bo'lmasa Grip'ga faqat hotbar'dagi narsa ko'rsatiladi (has() avval tekshiriladi). */
    private static boolean hold(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg, java.util.function.ToIntFunction<ItemStack> f, int ticks) {
        return has(p, cfg, f) && grip().hold(c, p, f, ticks);
    }

    // ------------------------------------------------------------ jang: qaysi usul
    private void fight(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        LivingEntity t = target;
        double d = p.distanceTo(t), gap = Rotations.boxDistance(p.getEyePos(), t.getBoundingBox());
        double reach = p.getEntityInteractionRange();
        boolean sees = p.canSee(t);
        boolean mace = cfg.mace && has(p, cfg, PvpController::mace);

        // o'zimiz balanddan tushyapmiz: mace
        if (mace && !p.isOnGround() && p.fallDistance > 1.5 && p.getVelocity().y < 0 && p.getY() > t.getY() + 0.5
                && Math.hypot(p.getX() - t.getX(), p.getZ() - t.getZ()) < 6 && Grip.find(p, PvpController::mace, false) >= 0) {
            stopUse(c);
            AutoMaceClient.CONTROLLER.arm(t, 60);
            status = "mace";
            return;
        }
        if (phase != Phase.RISE && threatened(c, p, cfg, t, d)) return;
        if (phase == Phase.LAUNCH || phase == Phase.RISE) {
            launch(c, p, cfg, t);
            return;
        }
        if (phase == Phase.SHOOT) {
            if (gap > reach + 1.5 && sees && phaseTicks < 120) {
                shoot(c, p, cfg, t, d);
                return;
            }
            stopUse(c);
        }
        // yerda elytra bilan jang qilmaymiz
        if (cfg.elytra && d < 10 && p.isOnGround() && ElytraHelper.wearingElytra(p) && ElytraHelper.chestplateSlot(p) >= 0) {
            if (hold(c, p, cfg, s -> Grip.id(s).endsWith("_chestplate") ? Grip.quality(s) : 0, 1)) {
                c.interactionManager.interactItem(p, Hand.MAIN_HAND);
                p.swingHand(Hand.MAIN_HAND);
            }
            status = Lang.t("nagrudnik");
            return;
        }
        if (cfg.crystal && t instanceof PlayerEntity pl && gap < 7 && has(p, cfg, s -> s.isOf(Items.END_CRYSTAL) ? 1 : 0)) {
            // zarbalar orasida; urib bo'lmaydigan masofada esa darhol
            boolean always = gap > reach || !cfg.melee;
            if (gap > reach - 0.5) approach(c, p, cfg, t, 3.4);
            if (!AimAssistClient.CONTROLLER.swapping() && AutoCpvpClient.CONTROLLER.fight(c, p, pl, crystal(cfg, always))) {
                moving = true;   // orqaga qadam bosgan bo'lishi mumkin
                status = "crystal";
                return;
            }
        }
        if (cfg.tnt && tntCd == 0 && gap > 1.6 && gap < 4.2 && sees && p.isOnGround() && !AimAssistClient.CONTROLLER.swapping()) {
            tntCd = 15;
            if (AutoTntClient.CONTROLLER.engage(c, p, t, cfg.maxSelf, cfg.inventory)) {
                tntCd = 60 + rng.nextInt(40);
                stopUse(c);
                status = "TNT";
                return;
            }
        }
        if (cfg.traps && trapCd == 0 && gap < 4 && d > 2 && sees && p.isOnGround() && t.isOnGround() && !AimAssistClient.CONTROLLER.swapping()
                && !c.world.getBlockState(t.getBlockPos()).isOf(Blocks.COBWEB)) {
            if (has(p, cfg, s -> s.isOf(Items.COBWEB) ? 1 : 0)) {
                // qulay payt kelguncha har tick so'raymiz; qo'yilgach dam
                if (AutoCobwebClient.CONTROLLER.sincePlaced() < 30) trapCd = 90 + rng.nextInt(60);
                else AutoCobwebClient.CONTROLLER.engage(t, cfg.turnSpeed, cfg.inventory);
            } else {
                trapCd = 12;   // hozir pol ko'rinmasa birozdan keyin yana qaraymiz
                if (tactics.lava(c, p, t, cfg)) {
                    trapCd = 140 + rng.nextInt(60);
                    stopUse(c);
                    return;
                }
            }
        }
        // wind charge + mace: yaqin jangda ham vaqti-vaqti bilan
        if (mace && smashCd == 0 && p.isOnGround() && d < 9 && has(p, cfg, s -> s.isOf(Items.WIND_CHARGE) ? 1 : 0) && openAbove(c.world, p)) {
            smashCd = 90 + rng.nextInt(60);
            stopUse(c);
            set(Phase.LAUNCH);
            launch(c, p, cfg, t);
            return;
        }
        if (cfg.melee && gap <= reach + 1.2 && sees) {
            strike(c, p, cfg, t, d);
            return;
        }
        far(c, p, cfg, t, d, gap, sees);
    }

    /** Oyoq ostiga wind charge + sakrash, ko'tarilayotganda mace qo'lga olinadi; tushishda fight() Auto Mace'ga beradi. */
    private void launch(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg, LivingEntity t) {
        status = "mace";
        if (phase == Phase.LAUNCH) {
            SmoothLook.towards(p, Rotations.yawTo(p.getEntityPos(), t.getEntityPos()), 89f, cfg.turnSpeed);
            boolean ready = hold(c, p, cfg, s -> s.isOf(Items.WIND_CHARGE) ? 1 : 0, 1);
            if (phaseTicks > 30) set(Phase.FIGHT);
            if (!ready || p.getPitch() < 80 || !p.isOnGround()) return;
            c.options.jumpKey.setPressed(true);
            moving = true;
            c.interactionManager.interactItem(p, Hand.MAIN_HAND);
            p.swingHand(Hand.MAIN_HAND);
            set(Phase.RISE);
            return;
        }
        if (p.isOnGround() && phaseTicks > 5 || phaseTicks > 60) {
            set(Phase.FIGHT);
            return;
        }
        if (phaseTicks > 1) hold(c, p, cfg, PvpController::mace, 0);   // cooldown yuqorida to'ladi
        lookAt(p, cfg, t);
        steerTo(c, p, t.getEntityPos());
    }

    /** Ishni boshqa modulga topshirishdan oldin o'z tugmalarimizni bo'shatamiz. */
    private void hand(MinecraftClient c, Runnable r) {
        letGo(c);
        r.run();
    }

    private void far(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg, LivingEntity t, double d, double gap, boolean sees) {
        // davolanadigan narsa bor ekan, yarim jon bilan qaytib bormaymiz
        boolean strong = p.getHealth() > (cfg.food && has(p, cfg, s -> food(p, s)) ? Math.max(cfg.eatHealth, 15) : 4);
        if (cfg.elytra && strong && flyCd == 0 && d > cfg.flyDist && p.isOnGround() && t instanceof PlayerEntity pl
                && PlayerChaseController.flightReady(c, p)) {
            flyCd = 200;
            hand(c, () -> PlayerChaseClient.CONTROLLER.engage(pl, true, cfg.pearl));
            return;
        }
        if (cfg.lunge && smashCd == 0 && d > 6 && d < 40 && sees && p.isOnGround() && p.getHungerManager().getFoodLevel() > 6
                && has(p, cfg, LungeController::lungeScore) && !gapAhead(c.world, p, cfg, t)) {
            smashCd = 60;
            hand(c, () -> SpearLungerClient.CONTROLLER.engage(p, t));
            return;
        }
        // yo'l yopiq (jar, devor) bo'lsa yaqinroqda ham pearl
        if (cfg.pearl && strong && pearlCd == 0 && (d > cfg.pearlDist || blocked > 25 && d > 5) && p.isOnGround() && t instanceof PlayerEntity pl
                && p.getInventory().count(Items.ENDER_PEARL) > cfg.keepPearls
                && !p.getItemCooldownManager().isCoolingDown(new ItemStack(Items.ENDER_PEARL)) && has(p, cfg, s -> s.isOf(Items.ENDER_PEARL) ? 1 : 0)
                && uz.spearlunger.PearlHelper.plan(c, p, t.getEntityPos(), 3) != null) {
            pearlCd = 120;
            blocked = 0;
            hand(c, () -> PlayerChaseClient.CONTROLLER.engage(pl, false, true));
            return;
        }
        if (cfg.blocks && cfg.walk && bridgeCd == 0 && blocked > 25 && p.isOnGround() && d < 40 && Math.abs(t.getY() - p.getY()) < 4 && !userMoving(c)
                && Grip.find(p, BridgeController::score, cfg.inventory) >= 0) {
            float yaw = Rotations.yawTo(p.getEntityPos(), t.getEntityPos());
            if (gapAhead(c.world, p, cfg, t)) {
                bridgeCd = 40;
                blocked = 0;
                hand(c, () -> {
                    grip().release(c, p);
                    AutoBridgeClient.CONTROLLER.engage(yaw);
                });
                set(Phase.BRIDGE);
                return;
            }
        }
        if (buff(p, cfg, d)) return;
        if (cfg.ranged && shotCd == 0 && sees && gap > (closes(p, cfg) ? 9 : 5) && d < 45 && has(p, cfg, s -> ranged(p, s))) {
            stopUse(c);
            set(Phase.SHOOT);
            started = false;
            shoot(c, p, cfg, t, d);
            return;
        }
        status = String.format(Lang.t("yaqinlashish %.0f m"), d);
        if (gap < 8 && cfg.melee) hold(c, p, cfg, s -> weapon(p, s), 0);   // cooldown yo'lda to'ladi
        lookAt(p, cfg, t);
        approach(c, p, cfg, t, 2.6);
    }

    /** Ko'prik quryapmiz: narigi tomonga yetsak, dushman yaqinlashsa yoki yo'nalish o'zgarsa - to'xtatamiz. */
    private void bridging(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        BridgeController b = AutoBridgeClient.CONTROLLER;
        status = String.format(Lang.t("ko'prik %d"), b.placed());
        if (phase == Phase.BRIDGE) set(Phase.FIGHT);
        if (target == null) {
            b.dismiss();
            return;
        }
        float to = Rotations.yawTo(p.getEntityPos(), target.getEntityPos());
        boolean over = b.placed() > 0 && safe(c.world, p, to, Math.min(3.5, Math.max(1.5, p.distanceTo(target) - 1.5)));
        if (over || p.distanceTo(target) < 3.6 || Math.abs(MathHelper.wrapDegrees(to - b.yaw())) > 40 || p.hurtTime > 0 && p.distanceTo(target) < 6) b.dismiss();
    }

    // ------------------------------------------------------------ yaqin jang
    private void strike(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg, LivingEntity t, double d) {
        stopUse(c);
        status = Lang.t("jang");
        if (!AimAssistClient.CONTROLLER.swapping() && has(p, cfg, s -> weapon(p, s))) hold(c, p, cfg, s -> weapon(p, s), 1);
        melee.enabled = true;
        melee.jumpCrit = cfg.crit;
        melee.maxSpeed = cfg.turnSpeed;
        melee.strength = 55;
        melee.reactionTicks = 1;
        melee.distractChance = 8;
        melee.autoWeapon = false;
        melee.weaponOnly = false;
        AimAssistClient.CONTROLLER.hire(t, melee);
        approach(c, p, cfg, t, 2.6);
    }

    /**
     * Qurolning kuchi: zarar * hujum tezligi (cooldown'siz serverda faqat zarar). Bo'sh qo'ldan zo'r bo'lmagan narsa -
     * 0: "hech nima yo'q" bo'lsa mushtning o'zi bilan uradi.
     */
    private static int weapon(ClientPlayerEntity p, ItemStack s) {
        if (s.isDamageable() && s.willBreakNextUse()) return 0;
        double damage = 1, speed = 4;
        AttributeModifiersComponent mods = s.getOrDefault(DataComponentTypes.ATTRIBUTE_MODIFIERS, AttributeModifiersComponent.DEFAULT);
        for (AttributeModifiersComponent.Entry e : mods.modifiers()) {
            if (e.attribute().equals(EntityAttributes.ATTACK_DAMAGE)) damage += e.modifier().value();
            else if (e.attribute().equals(EntityAttributes.ATTACK_SPEED)) speed += e.modifier().value();
        }
        int sharp = Grip.enchant(s, "sharpness");
        if (sharp > 0) damage += 0.5 * sharp + 0.5;
        boolean noCooldown = p.getAttributeBaseValue(EntityAttributes.ATTACK_SPEED) > 10;
        double power = noCooldown ? damage : damage * Math.max(0.1, Math.min(speed, 2));   // himoya vaqti (0.5 s) tez urishni foydasiz qiladi
        return power <= (noCooldown ? 1 : 2) + 0.2 ? 0 : (int) (power * 100) + Grip.enchant(s, "fire_aspect") * 40 + Grip.enchant(s, "knockback");
    }

    private static int mace(ItemStack s) {
        return s.isOf(Items.MACE) && !s.willBreakNextUse() ? 1 + Grip.enchant(s, "density") + Grip.enchant(s, "breach") : 0;
    }

    private static CpvpConfig crystal(PvpConfig cfg, boolean always) {
        CpvpConfig base = CpvpConfig.get(), o = new CpvpConfig();
        o.obsidian = !cfg.obsidian ? 0 : always ? 2 : 1;
        o.maxSelf = cfg.maxSelf;
        o.minDamage = 1;   // foydasi o'zimizga zarardan ko'p bo'lsa bas (kuchli zirhda qilich ham ~1 beradi)
        o.turnSpeed = cfg.turnSpeed;
        o.fromInventory = cfg.inventory;
        o.holdTicks = base.holdTicks;
        o.delay = base.delay;
        o.randomDelay = base.randomDelay;
        o.stepBack = cfg.walk;
        o.waitHurt = base.waitHurt;
        o.eatAfter = false;   // ovqatni o'zimiz tanlaymiz
        if (!cfg.obsidian) o.stepBack = false;
        return o;
    }

    // ------------------------------------------------------------ otish
    private static int ranged(ClientPlayerEntity p, ItemStack s) {
        if (s.isDamageable() && s.willBreakNextUse()) return 0;
        if (s.isOf(Items.BOW)) return arrows(p) ? 50 + Grip.enchant(s, "power") : 0;
        if (s.isOf(Items.CROSSBOW)) return charged(s) ? 80 : arrows(p) ? 45 + Grip.enchant(s, "quick_charge") * 4 : 0;
        if (s.isOf(Items.TRIDENT)) return Grip.enchant(s, "riptide") == 0 && Grip.enchant(s, "loyalty") > 0 ? 40 : 0;
        return s.isOf(Items.SNOWBALL) || s.isOf(Items.EGG) || s.isOf(Items.BLUE_EGG) || s.isOf(Items.BROWN_EGG) ? 5 : 0;
    }

    /** Yaqin jang quroli bor - otib turib ham yaqinlashaveradi. */
    private static boolean closes(ClientPlayerEntity p, PvpConfig cfg) { return cfg.melee && has(p, cfg, s -> weapon(p, s)); }

    private static boolean arrows(ClientPlayerEntity p) {
        if (p.getAbilities().creativeMode || p.getOffHandStack().isIn(ItemTags.ARROWS)) return true;
        for (int i = 0; i < 36; i++) if (p.getInventory().getStack(i).isIn(ItemTags.ARROWS)) return true;
        return false;
    }

    private static boolean charged(ItemStack s) {
        ChargedProjectilesComponent cp = s.get(DataComponentTypes.CHARGED_PROJECTILES);
        return cp != null && !cp.isEmpty();
    }

    private void shoot(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg, LivingEntity t, double d) {
        status = String.format(Lang.t("otish %.0f m"), d);
        approach(c, p, cfg, t, closes(p, cfg) ? 2.6 : 7);
        boolean using = p.isUsingItem();
        // tortilayotganda qurol almashtirilmaydi
        boolean ready = using || hold(c, p, cfg, s -> ranged(p, s), 1);
        ItemStack s = p.getMainHandStack();
        float[] aim = ranged(p, s) > 0 ? BowAimClient.CONTROLLER.shotAim(c, p, t, s) : null;
        if (aim == null) {
            lookAt(p, cfg, t);
            if (ready) endShot(c, 20);
            return;
        }
        SmoothLook.towards(p, aim[0], aim[1], cfg.turnSpeed);
        if (!ready) return;
        boolean aimed = Rotations.isAimed(p, aim[0], aim[1], (float) Math.max(0.4, Math.toDegrees(Math.atan(0.25 / Math.max(1, d)))));
        if (s.isOf(Items.CROSSBOW) && charged(s) || ranged(p, s) < 40) {   // darhol otiladiganlar
            if (using) return;
            if (aimed && (TargetMotion.steady(t) || phaseTicks > 30)) {
                c.interactionManager.interactItem(p, Hand.MAIN_HAND);
                p.swingHand(Hand.MAIN_HAND);
                endShot(c, 4 + rng.nextInt(3));
            }
            return;
        }
        if (!using) {
            if (started && phaseTicks > 3) {   // otildi yoki bekor bo'ldi
                endShot(c, 3);
                return;
            }
            c.interactionManager.interactItem(p, Hand.MAIN_HAND);
            use(c);
            started = true;
            phaseTicks = 0;
            return;
        }
        use(c);
        int need = s.isOf(Items.BOW) ? 21 : s.isOf(Items.TRIDENT) ? 11 : CrossbowItem.getPullTime(s, p) + 1;
        if (p.getItemUseTime() < need || !s.isOf(Items.CROSSBOW) && phaseTicks < 60 && (!aimed || !TargetMotion.steady(t))) return;
        c.options.useKey.setPressed(false);
        usingKey = false;
        c.interactionManager.stopUsingItem(p);
        if (s.isOf(Items.CROSSBOW)) {   // o'qlandi - endi shu fazaning o'zida otamiz
            started = false;
            phaseTicks = 0;
        } else endShot(c, 3 + rng.nextInt(4));
    }

    private void endShot(MinecraftClient c, int cd) {
        shotCd = cd;
        started = false;
        stopUse(c);
    }

    // ------------------------------------------------------------ qalqon
    /** Kamon tortilgan, o'q kelyapti yoki tepadan mace bilan tushishyapti - qalqonni ko'taramiz. */
    private boolean threatened(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg, LivingEntity t, double d) {
        if (!cfg.shield || !p.getOffHandStack().isOf(Items.SHIELD) || p.getItemCooldownManager().isCoolingDown(p.getOffHandStack())) {
            if (phase == Phase.BLOCK) stopUse(c);
            return false;
        }
        boolean drawing = t.isUsingItem() && (t.getActiveItem().isOf(Items.BOW) || t.getActiveItem().isOf(Items.TRIDENT)) && t.getItemUseTime() > 8 && d > 4
                || t.getMainHandStack().isOf(Items.CROSSBOW) && charged(t.getMainHandStack()) && d > 4;
        boolean smash = t.getMainHandStack().isOf(Items.MACE) && t.getVelocity().y < -0.3 && t.getY() > p.getY() + 1.2 && d < 9;
        boolean arrow = !c.world.getEntitiesByClass(PersistentProjectileEntity.class, p.getBoundingBox().expand(9), a -> a.getOwner() != p
                && a.getVelocity().lengthSquared() > 0.3 && p.getBoundingBox().expand(0.6).raycast(a.getEntityPos(), a.getEntityPos().add(a.getVelocity().multiply(8))).isPresent()).isEmpty();
        boolean danger = smash || arrow || drawing && blockCd == 0;
        if (phase == Phase.BLOCK && (!danger && phaseTicks > 6 || phaseTicks > 40)) {
            blockCd = 15;
            stopUse(c);
            return false;
        }
        if (phase != Phase.BLOCK && !danger) return false;
        if (phase == Phase.SHOOT) stopUse(c);
        status = Lang.t("qalqon");
        lookAt(p, cfg, t);
        // o'ng qo'lda blok yoki crystal bo'lsa o'ng tugma uni ishlatib yuborardi
        if (!p.isUsingItem() && has(p, cfg, s -> weapon(p, s)) && !hold(c, p, cfg, s -> weapon(p, s), 0)) return true;
        if (phase != Phase.BLOCK) set(Phase.BLOCK);
        if (!p.isUsingItem()) c.interactionManager.interactItem(p, Hand.OFF_HAND);
        use(c);
        approach(c, p, cfg, t, 2.6);
        return true;
    }

    // ------------------------------------------------------------ omon qolish
    /** Totem umuman bo'lmasa chap qo'lda qalqon bo'lsin. */
    private void needTotem(ClientPlayerEntity p, PvpConfig cfg) {
        if (!cfg.totem || p.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) return;
        if (!cfg.inventory && Grip.find(p, s -> s.isOf(Items.TOTEM_OF_UNDYING) ? 1 : 0, false) < 0) return;
        boolean low = p.getHealth() + p.getAbsorptionAmount() <= cfg.totemHealth;
        boolean danger = target != null && (AutoCpvpClient.CONTROLLER.busy() || target.getMainHandStack().isOf(Items.END_CRYSTAL)
                || target.getMainHandStack().isOf(Items.MACE) || target.getMainHandStack().isOf(Items.TNT_MINECART));
        // totemni har doim Auto Totem oladi: E, sichqoncha, F
        if (low || danger) AutoTotemClient.CONTROLLER.request();
    }

    private void offhand(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        if (swapCd > 0 || c.currentScreen != null || p.isUsingItem()) return;
        ItemStack off = p.getOffHandStack();
        int totem = Grip.find(p, s -> s.isOf(Items.TOTEM_OF_UNDYING) ? 1 : 0, true);
        int from = -1;
        if (cfg.shield && totem < 0 && off.isEmpty() && target != null) from = Grip.find(p, s -> s.isOf(Items.SHIELD) ? 1 : 0, cfg.inventory);
        if (from < 0 || from >= 9 && !cfg.inventory) return;
        InvHelper.swap(c, p, from < 9 ? 36 + from : from, 40);
        swapCd = 8;
    }

    private static boolean healing(ItemStack s) { return s.isOf(Items.SPLASH_POTION) && hasEffect(s, StatusEffects.INSTANT_HEALTH); }

    private static boolean hasEffect(ItemStack s, RegistryEntry<StatusEffect> e) {
        PotionContentsComponent pc = s.get(DataComponentTypes.POTION_CONTENTS);
        if (pc == null) return false;
        for (StatusEffectInstance i : pc.getEffects()) if (i.getEffectType().equals(e)) return true;
        return false;
    }

    /** true = davolanish/qochish boshlandi. */
    private boolean survive(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        float hp = p.getHealth();
        double d = target == null ? 99 : p.distanceTo(target);
        if (cfg.water && waterCd == 0 && p.isOnFire() && !p.isInLava() && !p.hasStatusEffect(StatusEffects.FIRE_RESISTANCE) && tactics.water(c, p, cfg)) {
            waterCd = 60;
            stopUse(c);
            return true;
        }
        int limit = healAt(cfg);
        boolean many = AutoCpvpClient.CONTROLLER.recentPops() >= 2;
        if (cfg.potions && hp <= limit + 2 && healCd == 0 && has(p, cfg, s -> healing(s) ? 1 : 0)) {
            stopUse(c);
            set(Phase.SPLASH);
            splash(c, p, cfg);
            return true;
        }
        boolean food = cfg.food && has(p, cfg, s -> food(p, s));
        // absorption bor ekan jang davom etadi - har urilganda qochib yurmaymiz
        boolean weak = hp <= limit && p.getAbsorptionAmount() < 2;
        if ((many || weak && (food || hp <= 6)) && d < 9 && cfg.retreatPearl && fleeCd == 0
                && AutoCpvpClient.CONTROLLER.flee(c, p, target instanceof PlayerEntity pl ? pl : null, crystal(cfg, false))) {
            stopUse(c);
            fleeCd = 160;
            set(Phase.FLEE);
            say(p, Lang.t("§eAuto PvP: chekinib davolanamiz"));
            return true;
        }
        // olma ham, splash ham yo'q: healing/regeneration eliksirini ichamiz
        java.util.function.ToIntFunction<ItemStack> drink = s -> s.isOf(Items.POTION)
                ? hasEffect(s, StatusEffects.INSTANT_HEALTH) ? 2 : hasEffect(s, StatusEffects.REGENERATION) && !p.hasStatusEffect(StatusEffects.REGENERATION) ? 1 : 0 : 0;
        if (cfg.potions && weak && healCd == 0 && !p.isUsingItem() && !has(p, cfg, s -> apple(s) ? 1 : 0) && has(p, cfg, drink)) {
            stopUse(c);
            begin(p, Items.POTION, drink);
            return true;
        }
        if (!food || healCd > 0 || p.isUsingItem()) return false;
        boolean quiet = d > 12 || target == null;
        quiet |= d > 7 && hp < 15;   // endigina qochib keldik
        if (weak && !quiet && cfg.blocks && wallCd == 0 && near.size() < 2 && tactics.wall(c, p, target, cfg)) {
            wallCd = 200;
            stopUse(c);
            startHeal(p, cfg, false);
            return true;
        }
        if (weak || quiet && hp < p.getMaxHealth() - 5 || quiet && p.getHungerManager().getFoodLevel() <= 14) return startHeal(p, cfg, quiet);
        return false;
    }

    /** Bir nechta dushman bo'lsa ertaroq davolanamiz. */
    private int healAt(PvpConfig cfg) { return Math.min(16, cfg.eatHealth + (cfg.crowd ? Math.max(0, Math.min(3, near.size()) - 1) * 2 : 0)); }

    /** quiet = dushman uzoqda: oddiy ovqat ham bo'ladi; yaqinda faqat oltin olma foyda beradi. */
    private boolean startHeal(ClientPlayerEntity p, PvpConfig cfg, boolean quiet) {
        if (!cfg.food || p.getHealth() >= p.getMaxHealth() - 1 && p.getHungerManager().getFoodLevel() > 14) return false;
        int slot = Grip.find(p, s -> food(p, s), cfg.inventory);
        if (slot < 0) return false;
        ItemStack s = p.getInventory().getStack(slot);
        if (!quiet && !apple(s)) return false;
        Item it = s.getItem();
        begin(p, it, x -> x.isOf(it) ? 1 : 0);
        return true;
    }

    private void begin(ClientPlayerEntity p, Item it, java.util.function.ToIntFunction<ItemStack> what) {
        consuming = it;
        consumeWhat = what;
        consumeCount = p.getInventory().count(it);
        started = false;
        set(Phase.CONSUME);
    }

    private static boolean apple(ItemStack s) { return s.isOf(Items.GOLDEN_APPLE) || s.isOf(Items.ENCHANTED_GOLDEN_APPLE); }

    private static int food(ClientPlayerEntity p, ItemStack s) {
        FoodComponent f = s.get(DataComponentTypes.FOOD);
        if (f == null || !f.canAlwaysEat() && !p.getHungerManager().isNotFull()) return 0;
        String id = Grip.id(s);
        if (id.contains("rotten") || id.contains("spider_eye") || id.contains("pufferfish") || id.contains("chorus") || id.contains("suspicious")
                || id.contains("poisonous") || id.equals("chicken")) return 0;
        boolean hurt = p.getHealth() < p.getMaxHealth() - 4;
        if (apple(s)) return hurt ? s.isOf(Items.ENCHANTED_GOLDEN_APPLE) ? 1000 : 500 : 1;   // shunchaki ochlik uchun olma isrof bo'lmasin
        return f.nutrition() * 10 + (int) f.saturation();
    }

    /** Ovqat yoki eliksir: qo'lga oladi, tugaguncha o'ng tugmani bosib turadi, yo'l-yo'lakay nishondan uzoqlashadi. */
    private void consume(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        status = Lang.t("davolanish");
        boolean eaten = p.getInventory().count(consuming) < consumeCount;
        if (eaten || phaseTicks > 70 || started && !p.isUsingItem() && phaseTicks > 12 || !p.isUsingItem() && !has(p, cfg, consumeWhat)) {
            healCd = eaten ? 5 : 20;
            stopUse(c);
            set(Phase.FIGHT);
            return;
        }
        if (target != null) {
            lookAt(p, cfg, target);
            approach(c, p, cfg, target, 14);
        }
        if (!p.isUsingItem()) {
            if (started || !hold(c, p, cfg, consumeWhat, 1)) return;
            c.interactionManager.interactItem(p, Hand.MAIN_HAND);
            started = true;
            phaseTicks = 0;
        }
        use(c);
    }

    /** Splash eliksirni oyoq ostiga. */
    private void splash(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        status = Lang.t("eliksir");
        if (phaseTicks > 30) {
            healCd = 20;
            set(Phase.FIGHT);
            return;
        }
        SmoothLook.towards(p, p.getYaw(), 88f, cfg.turnSpeed);
        boolean ready = hold(c, p, cfg, s -> healing(s) ? 2 : s.isOf(Items.SPLASH_POTION) && useful(p, s) && p.getHealth() > cfg.eatHealth + 2 ? 1 : 0, 1);
        if (!ready || p.getPitch() < 75) return;
        c.interactionManager.interactItem(p, Hand.MAIN_HAND);
        p.swingHand(Hand.MAIN_HAND);
        healCd = 12;
        set(Phase.FIGHT);
    }

    private static final java.util.List<RegistryEntry<StatusEffect>> BUFFS = java.util.List.of(StatusEffects.STRENGTH, StatusEffects.SPEED,
            StatusEffects.REGENERATION, StatusEffects.FIRE_RESISTANCE);

    private static boolean useful(ClientPlayerEntity p, ItemStack s) {
        for (RegistryEntry<StatusEffect> e : BUFFS) if (hasEffect(s, e) && !p.hasStatusEffect(e)) return true;
        return false;
    }

    /** Dushman kelguncha kuch/tezlik eliksirini ichib olamiz. */
    private boolean buff(ClientPlayerEntity p, PvpConfig cfg, double d) {
        if (!cfg.potions || buffCd > 0 || d < 8 || d > 30 || !p.isOnGround()) return false;
        int slot = Grip.find(p, s -> (s.isOf(Items.POTION) || s.isOf(Items.SPLASH_POTION)) && useful(p, s) ? 1 : 0, cfg.inventory);
        if (slot < 0) return false;
        buffCd = 60;
        if (p.getInventory().getStack(slot).isOf(Items.SPLASH_POTION)) set(Phase.SPLASH);
        else if (d > 12) {
            begin(p, Items.POTION, s -> s.isOf(Items.POTION) && useful(p, s) ? 1 : 0);
        } else return false;
        return true;
    }

    // ------------------------------------------------------------ qarash va yurish
    private static void lookAt(ClientPlayerEntity p, PvpConfig cfg, LivingEntity t) {
        Vec3d eye = p.getEyePos(), at = t.getBoundingBox().getCenter().add(0, t.getHeight() * 0.15, 0);
        SmoothLook.towards(p, Rotations.yawTo(eye, at), Rotations.pitchTo(eye, at), cfg.turnSpeed);
    }

    private void stopMoving() {
        if (moving) KeyBinding.updatePressedStates();   // tugmalar yana o'yinchining haqiqiy bosishiga qaytadi
        moving = false;
    }

    /** Havoda mace bilan tushayotganda nishon ustiga to'g'rilanish. */
    private void steerTo(MinecraftClient c, ClientPlayerEntity p, Vec3d at) {
        // inersiya hisobga olinadi: nishon ustidan o'tib ketmaylik
        Vec3d v = p.getVelocity(), from = p.getEntityPos().add(v.x * 9, 0, v.z * 9);
        if (!PvpConfig.get().walk || userMoving(c) || Math.hypot(from.x - at.x, from.z - at.z) < 0.7) return;
        Steer.press(c, Rotations.yawTo(from, at), false, false, false);
        moving = true;
    }

    /** Nishondan taxminan ideal blok masofada turadi: uzoqda yaqinlashadi, yaqinda yonga yuradi, juda yaqin bo'lsa chekinadi. */
    private void approach(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg, LivingEntity t, double ideal) {
        if (!cfg.walk || userMoving(c)) return;
        double d = Math.hypot(p.getX() - t.getX(), p.getZ() - t.getZ());
        float to = Rotations.yawTo(p.getEntityPos(), t.getEntityPos());
        boolean go = d > ideal + 0.5;
        float want;
        if (go) want = cfg.strafe && d < ideal + 3 ? side * 25 : 0;
        else if (d < ideal - 0.9) want = cfg.strafe ? side * 135 : 180;
        else if (cfg.strafe) want = side * 85;
        else return;
        // bir nechta dushman: boshqalardan uzoqlashtiradigan tomon - ular nishon orqasida, bir chiziqda qolsin
        if (cfg.crowd && near.size() > 1 && !go) {
            side = danger(p, to + 85) <= danger(p, to - 85) ? 1 : -1;
            want = side * (near.size() > 2 ? 125 : 100);
        }
        Float dir = null;
        for (float o : new float[] {want, -want, want * 0.5f, want > 90 || want < -90 ? side * 100 : side * 50, -side * 50, side * 90, -side * 90}) {
            if (!cfg.edgeSafe || safe(c.world, p, to + o, go && d > ideal + 2 ? 2.4 : 1.4)) {
                dir = to + o;
                break;
            }
        }
        if (dir == null) {
            blocked++;
            Steer.press(c, null, false, false, false);
            moving = true;
            return;
        }
        if (go && Math.abs(MathHelper.wrapDegrees(dir - to)) > 60) blocked++;
        else if (p.horizontalCollision) blocked++;
        else blocked = Math.max(0, blocked - 1);
        if (dir != to + want && sideLeft > 6) side = -side;
        boolean run = go && d > 3.6 && p.getHungerManager().getFoodLevel() > 6 && !p.isUsingItem();
        boolean hop = p.isTouchingWater() || p.isOnGround() && (p.horizontalCollision && go
                || run && d > 6 && p.isSprinting() && (!cfg.edgeSafe || safe(c.world, p, dir, 4.5)));
        Steer.press(c, dir, false, hop, run);
        moving = true;
    }

    /** Shu tomonga 2 blok yurilsa nishondan boshqa dushmanlarga qanchalik yaqin bo'lamiz. */
    private double danger(ClientPlayerEntity p, float yaw) {
        Vec3d at = p.getEntityPos().add(Vec3d.fromPolar(0, yaw).multiply(2));
        double sum = 0;
        for (LivingEntity e : near) if (e != target) sum += 1 / Math.max(0.5, e.getEntityPos().distanceTo(at));
        return sum;
    }

    private static boolean openAbove(ClientWorld w, ClientPlayerEntity p) {
        return w.isSpaceEmpty(p, p.getBoundingBox().stretch(0, 6, 0));
    }

    /** Nishongacha yerda bo'shliq bormi (lunge bilan jarga uchib ketmaslik uchun). */
    private static boolean gapAhead(ClientWorld w, ClientPlayerEntity p, PvpConfig cfg, LivingEntity t) {
        if (!cfg.edgeSafe) return false;
        double d = Math.hypot(p.getX() - t.getX(), p.getZ() - t.getZ());
        Vec3d dir = Vec3d.fromPolar(0, Rotations.yawTo(p.getEntityPos(), t.getEntityPos()));
        for (double s = 1; s < d + 4; s++) if (floor(w, p.getX() + dir.x * s, Math.max(p.getY(), t.getY()) + 1, p.getZ() + dir.z * s, 7) == null) return true;
        return false;
    }

    /** Shu tomonga dist blok yurish xavfsizmi: devor, jar (3 blokdan chuqur), lava, olov, kaktus yo'q. */
    private static boolean safe(ClientWorld w, ClientPlayerEntity p, float yaw, double dist) {
        Vec3d dir = Vec3d.fromPolar(0, yaw);
        double y = p.isOnGround() ? p.getY() : Math.max(p.getY() - 1.3, w.getBottomY());
        for (double s = 0.7; s <= dist + 0.01; s += 0.7) {
            double x = p.getX() + dir.x * s, z = p.getZ() + dir.z * s;
            Double f = floor(w, x, y + 1.3, z, 5);
            if (f == null || f > y + 1.05) return false;
            y = Math.min(y + 1, Math.max(f, y - 3));
        }
        return true;
    }

    /** (x, z) ustunida fromY dan pastga birinchi yer balandligi; depth ichida bo'lmasa yoki xavfli bo'lsa null. */
    private static Double floor(ClientWorld w, double x, double fromY, double z, int depth) {
        BlockPos.Mutable b = new BlockPos.Mutable();
        int top = MathHelper.floor(fromY);
        for (int y = top; y > top - depth; y--) {
            b.set(MathHelper.floor(x), y, MathHelper.floor(z));
            BlockState st = w.getBlockState(b);
            if (st.getFluidState().isOf(Fluids.LAVA) || st.getFluidState().isOf(Fluids.FLOWING_LAVA) || st.isIn(BlockTags.FIRE) || st.isOf(Blocks.CACTUS)
                    || st.isOf(Blocks.SWEET_BERRY_BUSH) || st.isOf(Blocks.POWDER_SNOW) || st.isOf(Blocks.COBWEB)) return null;
            if (!st.getFluidState().isEmpty()) return (double) y;
            var shape = st.getCollisionShape(w, b);
            if (!shape.isEmpty()) return y + shape.getMax(net.minecraft.util.math.Direction.Axis.Y);
        }
        return null;
    }

    // ------------------------------------------------------------ nishon
    private LivingEntity pick(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        LivingEntity best = target != null && valid(c, p, target, cfg, 1.3) ? target : null;
        LivingEntity old = best;
        double score = best == null ? Double.MAX_VALUE : score(p, best) - 4;   // ikkitasi orasida titramasin
        for (LivingEntity e : c.world.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(cfg.range), x -> valid(c, p, x, cfg, 1))) {
            double s = score(p, e);
            if (s < score) {
                score = s;
                best = e;
            }
        }
        if (best != null && best != old) say(p, "§cAuto PvP: " + best.getName().getString());
        return best;
    }

    /** Yaqin va joni kam - afzal; ko'rinmaydigani keyin. */
    private static double score(ClientPlayerEntity p, LivingEntity e) {
        double reach = Rotations.boxDistance(p.getEyePos(), e.getBoundingBox());
        // qo'l yetadigan dushman turganda orqadagisining ortidan yugurmaymiz; bittasini oxirigacha
        return p.distanceTo(e) + (reach > 3 ? 4 : 0) + Math.min(40, e.getHealth() + e.getAbsorptionAmount()) * 0.15 + (p.canSee(e) ? 0 : 8);
    }

    private static boolean valid(MinecraftClient c, ClientPlayerEntity p, LivingEntity e, PvpConfig cfg, double k) {
        if (e == p || !e.isAlive() || e.isRemoved() || e.distanceTo(p) > cfg.range * k) return false;
        if (!(e instanceof PlayerEntity pl)) return cfg.mobs && e instanceof Monster;
        if (!cfg.players || pl.isSpectator() || pl.isCreative()) return false;
        if (cfg.ignoreNpc && c.getNetworkHandler() != null && c.getNetworkHandler().getPlayerListEntry(pl.getUuid()) == null) return false;
        if (cfg.ignoreTeam && p.isTeammate(pl)) return false;
        return !Friends.is(pl);
    }

    // ------------------------------------------------------------ o'yinchining o'zi yursa - aralashmaymiz
    private static boolean held(MinecraftClient c, KeyBinding kb) {
        InputUtil.Key k = KeyBindingHelper.getBoundKeyOf(kb);
        if (k.getCode() < 0) return false;
        if (k.getCategory() == InputUtil.Type.KEYSYM) return InputUtil.isKeyPressed(c.getWindow(), k.getCode());
        return k.getCategory() == InputUtil.Type.MOUSE && GLFW.glfwGetMouseButton(c.getWindow().getHandle(), k.getCode()) == GLFW.GLFW_PRESS;
    }

    private static boolean userMoving(MinecraftClient c) {
        GameOptions o = c.options;
        return held(c, o.forwardKey) || held(c, o.backKey) || held(c, o.leftKey) || held(c, o.rightKey) || held(c, o.jumpKey);
    }

    private static void say(ClientPlayerEntity p, String msg) {
        if (PvpConfig.get().messages) p.sendMessage(Text.literal(msg), true);
    }

    public String hudLine(MinecraftClient c) {
        PvpConfig cfg = PvpConfig.get();
        if (c.player == null || !cfg.enabled || !cfg.hud) return null;
        return "§cAuto PvP: " + (target == null ? "§7-" : "§f" + target.getName().getString()) + " §7" + status;
    }
}
