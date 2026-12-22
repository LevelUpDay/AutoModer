package uz.autoclutch;

import uz.friends.Friends;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FluidFillable;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.vehicle.AbstractBoatEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.BoatItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import uz.automace.AutoMaceClient;
import uz.spearlunger.Config;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Lang;
import uz.spearlunger.Rotations;
import uz.spearlunger.UseHelper;

import java.util.List;
import java.util.Random;
import java.util.function.Predicate;

/**
 * Auto Clutch (MLG): baland joydan yiqilayotganda yerga tegishdan oldin tagingizga yiqilish zararini yo'q qiladigan
 * narsani ishlatadi (ustuvorlik - OPTIONS tartibida, avval hotbar'dagilar, keyin inventar). Ishonchsizlari (qayiq;
 * blok chetida wind charge) faqat boshqa hech narsa bo'lmasa.
 *
 * Qo'nish joyi gavda (hitbox) bo'yicha hisoblanadi: markaz bo'shliqda bo'lib, faqat bir chetimiz blok burchagiga
 * tegsa ham o'sha blok topiladi. Hammasi odamdek: oldindan tanlanadi, kamera pastga buriladi, pritsel haqiqatan
 * o'sha yuzaga tushgach bosiladi, qo'ngach suv qaytarib olinadi, slot va qarash joyiga qaytadi.
 */
public class ClutchController {
    private enum Phase { IDLE, PREPARE, RIDE, PICKUP, RETURN }

    private enum Kind { WATER, BLOCK, WIND, BOAT }

    private record Option(String name, Kind kind, Predicate<ItemStack> item, Predicate<ClutchConfig> allowed) {}

    /** support - ustiga qo'nadigan blok, top - uning ustki sathi, ticks - necha tickdan keyin, box - o'shandagi gavda. */
    private record Landing(BlockPos support, double top, int ticks, Box box) {}

    private static final List<Option> OPTIONS = List.of(
            new Option("suv", Kind.WATER, s -> s.isOf(Items.WATER_BUCKET), c -> c.water),
            new Option("powder snow", Kind.BLOCK, s -> s.isOf(Items.POWDER_SNOW_BUCKET), c -> c.powderSnow),
            new Option("slime", Kind.BLOCK, s -> s.isOf(Items.SLIME_BLOCK), c -> c.slime),
            new Option("cobweb", Kind.BLOCK, s -> s.isOf(Items.COBWEB), c -> c.cobweb),
            new Option("wind charge", Kind.WIND, s -> s.isOf(Items.WIND_CHARGE), c -> c.windCharge),
            new Option("twisting vines", Kind.BLOCK, s -> s.isOf(Items.TWISTING_VINES), c -> c.vines),
            new Option("sweet berries", Kind.BLOCK, s -> s.isOf(Items.SWEET_BERRIES), c -> c.berries),
            new Option("scaffolding", Kind.BLOCK, s -> s.isOf(Items.SCAFFOLDING), c -> c.scaffolding),
            new Option("honey", Kind.BLOCK, s -> s.isOf(Items.HONEY_BLOCK), c -> c.honey),
            new Option("pichan", Kind.BLOCK, s -> s.isOf(Items.HAY_BLOCK), c -> c.hay),
            new Option("qayiq", Kind.BOAT, s -> s.getItem() instanceof BoatItem, c -> c.boat));

    private static final Random RNG = new Random();
    /** Yerga shuncha tick qolganda narsani qo'lga olib, pastga qaray boshlaydi. */
    private static final int START_TICKS = 14;
    private static final int PREDICT_TICKS = 80;
    private static final int VIEW_RETURN = 15;
    /** Wind charge portlaganda oyoq yerdan eng ko'pi shuncha baland bo'lsin (blok) - aks holda bizga ta'sir qilmaydi. */
    private static final double WIND_HEIGHT = 1.5;

    private Phase phase = Phase.IDLE;
    private boolean doneThisFall = false;
    private Option option = null;
    private int slot = -1, original = -1, held = 0, ticks = 0, wait = 0;
    private int[] borrowed = null;
    /** Qo'yilgan suv - qo'ngach qaytarib olinadi. */
    private BlockPos waterAt = null;
    private boolean sneaking = false;
    /** Oxirgi wind charge portlagan sath: undan yuqoriga qaytib tushsak server zarar bermaydi. */
    private double windTop = Double.NEGATIVE_INFINITY;
    private float viewYaw, viewPitch, lastYaw, lastPitch;

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive()) {
            if (sneaking) c.options.sneakKey.setPressed(false);
            sneaking = false;
            phase = Phase.IDLE;
            borrowed = null;
            return;
        }
        ClutchConfig cfg = ClutchConfig.get();
        while (AutoClutchClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            ClutchConfig.save();
            p.sendMessage(Text.literal(cfg.enabled ? "§aAuto Clutch: ON" : "§cAuto Clutch: OFF"), true);
        }
        if (InvHelper.screenOpen(c) || p.isSpectator()) return;
        if (!cfg.enabled) {
            if (sneaking) c.options.sneakKey.setPressed(false);
            sneaking = false;
            if (phase != Phase.IDLE) restoreSlot(c, p);
            phase = Phase.IDLE;
            return;
        }
        ticks++;
        if (sneaking) {
            sneaking = !landed(p) && phase != Phase.IDLE;
            c.options.sneakKey.setPressed(sneaking);
            if (sneaking && phase == Phase.RETURN) return;
        }
        if (phase != Phase.IDLE && phase != Phase.RETURN && p.getInventory().getSelectedSlot() != slot) {
            original = -1;   // o'yinchi o'zi boshqa slotga o'tdi - xalaqit bermaymiz
            enter(Phase.RETURN, 0);
        }
        switch (phase) {
            case IDLE -> idle(c, p, cfg);
            case PREPARE -> prepare(c, p, cfg);
            case RIDE -> ride(c, p, cfg);
            case PICKUP -> pickup(c, p);
            case RETURN -> back(c, p);
        }
    }

    private void enter(Phase next, int waitTicks) {
        phase = next;
        ticks = 0;
        wait = waitTicks;
    }

    public boolean busy() {
        return phase != Phase.IDLE;
    }

    /** Hozirgi yiqilishda qutqara oladigan (ishonchli) narsa bormi - Auto Mace xavfli zarbadan voz kechishi uchun. */
    public boolean canSave(ClientWorld w, ClientPlayerEntity p) {
        ClutchConfig cfg = ClutchConfig.get();
        if (!cfg.enabled || doneThisFall) return false;
        Landing l = predict(w, p);
        if (l == null) return false;
        for (Option x : OPTIONS) {
            if (!risky(x, l) && x.allowed.test(cfg) && feasible(w, p, x, l) && find(p, x.item, 0, 9) >= 0) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ boshlash
    private void idle(MinecraftClient c, ClientPlayerEntity p, ClutchConfig cfg) {
        if (landed(p)) {
            doneThisFall = false;
            return;
        }
        if (p.isGliding() || p.getAbilities().flying || p.hasVehicle() || p.getVelocity().y > -0.1) return;
        if (p.hasStatusEffect(StatusEffects.SLOW_FALLING) || p.hasStatusEffect(StatusEffects.LEVITATION)) return;
        if (c.currentScreen != null) return;
        Landing l = predict(c.world, p);
        if (l == null || p.fallDistance + p.getY() - l.top < cfg.minFall) return;
        // wind charge uchirib yuborib, endi undan ham pastga yiqilyapmiz - yana kerak (o'sha joyga qaytib tushish zararsiz)
        if (doneThisFall && !(l.top < windTop - cfg.minFall)) return;
        if (soft(c.world.getBlockState(l.support))) return;
        if (maceDive(c.world, p, l)) return;

        Option o = null;
        int from = -1;
        for (int i = 0; i < 4 && o == null; i++) {
            int pass = i % 2;   // hotbar, inventar; keyin xuddi shu tartibda ishonchsizlari
            if (pass == 1 && !cfg.fromInventory) continue;
            for (Option x : OPTIONS) {
                if (risky(x, l) != (i >= 2) || !x.allowed.test(cfg) || !feasible(c.world, p, x, l)) continue;
                from = find(p, x.item, pass == 0 ? 0 : 9, pass == 0 ? 9 : 36);
                if (from >= 0) {
                    o = x;
                    break;
                }
            }
        }
        if (o == null) return;
        Config.AntiCheat ac = Config.get().ac();
        int lead = START_TICKS + (from >= 9 && ac.openInventory ? Math.max(0, ac.invShowTicks) + 2 : 0);
        if (l.ticks > lead) return;

        option = o;
        int current = p.getInventory().getSelectedSlot();
        slot = from < 9 ? from : borrow(c, p, from);
        original = current;
        viewYaw = lastYaw = p.getYaw();
        viewPitch = lastPitch = p.getPitch();
        held = 0;
        waterAt = null;
        InvHelper.select(p, slot);
        // scaffolding ustiga urilmasdan ichiga tushish uchun shift bosib turiladi (tirmashib to'xtaymiz)
        sneaking = o.item.test(new ItemStack(Items.SCAFFOLDING));
        enter(Phase.PREPARE, 0);
    }

    /** Bu narsa shu joyda va shu vaqtda ish beradimi. */
    private static boolean feasible(ClientWorld w, ClientPlayerEntity p, Option o, Landing l) {
        return switch (o.kind) {
            case WATER -> w.getRegistryKey() != World.NETHER;   // u yerda suv bug'lanadi
            case WIND -> true;
            case BOAT -> pingTicks(p) <= 1;   // qo'yilgan qayiq bizga ko'rinib, minishga ulgurishimiz kerak
            case BLOCK -> {
                BlockPos cell = l.support.up();
                BlockState st = blockOf(o, p);
                // bularga tirmashib to'xtaymiz - gavda markazi aynan shu katakda bo'lishi shart (burchakda ish bermaydi)
                if (climbable(o) && !centered(l)) yield false;
                yield w.getBlockState(cell).isReplaceable() && (st == null || st.canPlaceAt(w, cell));
            }
        };
    }

    private static boolean risky(Option o, Landing l) {
        return o.kind == Kind.BOAT || (o.kind == Kind.WIND && !centered(l));   // chetda portlash bizni yonga uchiradi
    }

    /** Gavda markazi qo'nadigan blokning ustidami. */
    private static boolean centered(Landing l) {
        Vec3d m = l.box.getCenter();
        return MathHelper.floor(m.x) == l.support.getX() && MathHelper.floor(m.z) == l.support.getZ();
    }

    private static boolean climbable(Option o) {
        return o.item.test(new ItemStack(Items.TWISTING_VINES)) || o.item.test(new ItemStack(Items.SCAFFOLDING));
    }

    private static BlockState blockOf(Option o, ClientPlayerEntity p) {
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (o.item.test(s) && s.getItem() instanceof BlockItem b) return b.getBlock().getDefaultState();
        }
        return null;
    }

    /** Mace bilan dushman ustiga tushyapmiz: zarbaning o'zi yiqilishni bekor qiladi, clutch esa uni buzadi. */
    private static boolean maceDive(ClientWorld w, ClientPlayerEntity p, Landing l) {
        if (AutoMaceClient.CONTROLLER.busy() || uz.playerchase.PlayerChaseClient.CONTROLLER.diving(p)
                || uz.spearlunger.SpearLungerClient.CONTROLLER.diving(p)) return true;
        return p.getMainHandStack().isOf(Items.MACE) && !w.getEntitiesByClass(LivingEntity.class, l.box.expand(3),
                e -> e != p && e.isAlive() && !e.isSpectator() && !Friends.is(e)).isEmpty();
    }

    // ------------------------------------------------------------ ishlatish
    private void prepare(MinecraftClient c, ClientPlayerEntity p, ClutchConfig cfg) {
        if (landed(p) || p.isGliding()) {
            enter(Phase.RETURN, 2);
            return;
        }
        if (c.currentScreen != null) return;   // inventar hali ochiq
        held++;
        Landing l = predict(c.world, p);
        if (l == null) return;
        // ko'z ostidagi eng yaqin nuqta (blok chetidan ozgina ichkarida)
        Box top = topOf(c.world, l.support);
        Vec3d eye = p.getEyePos();
        Vec3d at = new Vec3d(inset(eye.x, top.minX, top.maxX), l.top, inset(eye.z, top.minZ, top.maxZ));
        turn(p, option.kind == Kind.WIND ? windAim(p, at) : at);
        if (held < 2 || p.isUsingItem()) return;

        BlockHitResult hit = UseHelper.look(c.world, p, RaycastContext.FluidHandling.NONE);
        if (option.kind == Kind.WIND) {
            if (p.getPitch() < 60 || !windNow(p, l) || !UseHelper.click(c, p, hit)) return;
            used(p, cfg);
            windTop = l.top;
            enter(Phase.RETURN, 3 + RNG.nextInt(3));
            return;
        }
        if (hit == null) return;
        BlockPos cell = cellFor(c.world, hit);
        // qo'yiladigan katak gavdamiz o'tadigan joyda bo'lsin
        if (option.kind != Kind.BOAT && (!l.box.stretch(0, 1, 0).intersects(new Box(cell).expand(-1.0e-3)) || cell.getY() > p.getY())) return;
        if (option.kind == Kind.BLOCK && new Box(cell).intersects(p.getBoundingBox()) && !passable()) return;
        if (!UseHelper.click(c, p, hit)) return;
        used(p, cfg);
        if (option.kind == Kind.WATER && cfg.pickupWater) {
            waterAt = cell;
            enter(Phase.PICKUP, 0);
        } else if (option.kind == Kind.BOAT) {
            enter(Phase.RIDE, 0);
        } else {
            enter(Phase.RETURN, 3 + RNG.nextInt(3));
        }
    }

    private void used(ClientPlayerEntity p, ClutchConfig cfg) {
        doneThisFall = true;
        windTop = Double.NEGATIVE_INFINITY;
        if (cfg.messages) p.sendMessage(Text.literal("§bAuto Clutch: " + Lang.t(option.name)), true);
    }

    /** Ichiga kirib bo'ladigan narsa - o'zimiz turgan katakka ham qo'yiladi. */
    private boolean passable() {
        return option.item.test(new ItemStack(Items.COBWEB)) || option.item.test(new ItemStack(Items.TWISTING_VINES))
                || option.item.test(new ItemStack(Items.SWEET_BERRIES));
    }

    /** Shu bosish natijasida narsa qaysi katakda paydo bo'ladi. */
    private BlockPos cellFor(ClientWorld w, BlockHitResult hit) {
        BlockState st = w.getBlockState(hit.getBlockPos());
        if (option.kind == Kind.WATER ? st.getBlock() instanceof FluidFillable : st.isReplaceable()) return hit.getBlockPos();
        return hit.getBlockPos().offset(hit.getSide());
    }

    /** Zaryad bizning tezligimizni ham oladi: aynan at nuqtasiga borishi uchun qaysi tomonga qarash kerak. */
    private static Vec3d windAim(ClientPlayerEntity p, Vec3d at) {
        Vec3d eye = p.getEyePos(), d = at.subtract(eye), v = p.getVelocity();
        Vec3d dir = new Vec3d(0, -1, 0);
        for (int i = 0; i < 4; i++) {
            double t = d.y / (1.5 * dir.y + v.y);
            double x = (d.x / t - v.x) / 1.5, z = (d.z / t - v.z) / 1.5;
            dir = new Vec3d(x, -Math.sqrt(Math.max(0.1, 1 - x * x - z * z)), z);
        }
        return eye.add(dir);
    }

    /** Wind charge hozir otilsa, portlaganda oyog'imiz yerga yaqin (lekin hali tegmagan) bo'ladimi. */
    private static boolean windNow(ClientPlayerEntity p, Landing l) {
        double v = -p.getVelocity().y, h = p.getY() - l.top;
        int fly = (int) Math.ceil((h + p.getStandingEyeHeight()) / (1.5 + v));   // zaryad bizning tezlikni ham oladi
        double at = h;
        for (int i = 0; i < fly; i++) {
            v = (v + 0.08) * 0.98;
            at -= v;
        }
        return at <= WIND_HEIGHT;
    }

    private void ride(MinecraftClient c, ClientPlayerEntity p, ClutchConfig cfg) {
        if (p.hasVehicle() || landed(p) || ticks > 20) {
            enter(Phase.RETURN, 3);
            return;
        }
        List<AbstractBoatEntity> boats = c.world.getEntitiesByClass(AbstractBoatEntity.class,
                p.getBoundingBox().expand(1.5, 5, 1.5), Entity::isAlive);
        if (boats.isEmpty()) return;
        AbstractBoatEntity boat = boats.getFirst();
        turn(p, boat.getBoundingBox().getCenter());
        Vec3d eye = p.getEyePos();
        Vec3d end = eye.add(p.getRotationVector().multiply(p.getEntityInteractionRange()));
        if (boat.getBoundingBox().raycast(eye, end).isEmpty()) return;
        if (c.interactionManager.interactEntity(p, boat, Hand.MAIN_HAND).isAccepted()) p.swingHand(Hand.MAIN_HAND);
    }

    // ------------------------------------------------------------ qo'ngandan keyin
    /** Qo'ngach suvni paqirga qaytarib olamiz. */
    private void pickup(MinecraftClient c, ClientPlayerEntity p) {
        BlockPos src = UseHelper.waterSource(c.world, waterAt);
        if (ticks > 60 || !p.getMainHandStack().isOf(Items.BUCKET) || (landed(p) && ticks > 15 && src == null)) {
            enter(Phase.RETURN, 2);
            return;
        }
        if (!landed(p) || src == null) return;
        if (wait == 0) wait = ticks + 3 + RNG.nextInt(3);
        BlockHitResult hit = UseHelper.look(c.world, p, RaycastContext.FluidHandling.SOURCE_ONLY);
        if (ticks >= wait && hit != null && UseHelper.isSource(c.world, hit.getBlockPos())) {
            UseHelper.click(c, p, UseHelper.look(c.world, p, RaycastContext.FluidHandling.NONE));
            enter(Phase.RETURN, 3 + RNG.nextInt(3));
            return;
        }
        turn(p, Vec3d.ofCenter(src));
    }

    /** Eski slotga, keyin (Anti-cheat: "Kamerani qaytarish") silliq eski qarashga qaytadi. */
    private void back(MinecraftClient c, ClientPlayerEntity p) {
        if (ticks < wait) return;
        restoreSlot(c, p);
        boolean moved = !Rotations.isAimed(p, lastYaw, lastPitch, 2.0f);   // o'yinchi sichqonchani o'zi qimirlatdi
        if (!Config.get().ac().restoreView || moved || ticks > wait + VIEW_RETURN
                || Rotations.turn(p, viewYaw, viewPitch, 1.0f, 25)) {
            phase = Phase.IDLE;
            return;
        }
        lastYaw = p.getYaw();
        lastPitch = p.getPitch();
    }

    private void restoreSlot(MinecraftClient c, ClientPlayerEntity p) {
        if (original >= 0 && p.getInventory().getSelectedSlot() == slot) InvHelper.select(p, original);
        if (borrowed != null && InvHelper.returnItems()) InvHelper.swap(c, p, borrowed[0], borrowed[1]);
        original = -1;
        borrowed = null;
    }

    // ------------------------------------------------------------ qo'nish hisobi
    /** Butun gavda bilan (vanilla to'qnashuvi) tushish: qayerga va qachon tegamiz. Suvga/yumshoqqa tushsak - null. */
    private static Landing predict(ClientWorld w, ClientPlayerEntity p) {
        Box box = p.getBoundingBox();
        Vec3d v = p.getVelocity();
        for (int i = 1; i <= PREDICT_TICKS && box.minY > w.getBottomY(); i++) {
            Vec3d m = Entity.adjustMovementForCollisions(p, v, box, w, List.of());
            box = box.offset(m);
            for (BlockPos b : BlockPos.iterate(BlockPos.ofFloored(box.minX, box.minY, box.minZ),
                    BlockPos.ofFloored(box.maxX, box.maxY, box.maxZ))) {
                BlockState st = w.getBlockState(b);
                if (!st.getFluidState().isEmpty() || st.isOf(Blocks.COBWEB) || st.isIn(BlockTags.CLIMBABLE)) return null;
            }
            if (v.y < 0 && m.y > v.y + 1.0e-6) {
                BlockPos s = support(w, box);
                return s == null ? null : new Landing(s, box.minY, i, box);
            }
            // devorga urilsak o'sha tomonga harakat to'xtaydi
            v = new Vec3d(Math.abs(m.x - v.x) > 1.0e-6 ? 0 : v.x * 0.91, (v.y - 0.08) * 0.98,
                    Math.abs(m.z - v.z) > 1.0e-6 ? 0 : v.z * 0.91);
        }
        return null;
    }

    /** Gavda ostidagi bloklardan qaysi biriga ko'proq tegib turamiz (burchakda markaz ostida blok bo'lmasligi mumkin). */
    private static BlockPos support(ClientWorld w, Box box) {
        BlockPos best = null;
        double bestArea = 0;
        int y = MathHelper.floor(box.minY - 1.0e-3);
        for (BlockPos b : BlockPos.iterate(MathHelper.floor(box.minX), y - 1, MathHelper.floor(box.minZ),
                MathHelper.floor(box.maxX), y, MathHelper.floor(box.maxZ))) {
            VoxelShape shape = w.getBlockState(b).getCollisionShape(w, b);
            if (shape.isEmpty()) continue;
            Box t = shape.getBoundingBox().offset(b);
            if (Math.abs(t.maxY - box.minY) > 0.01) continue;
            double area = Math.max(0, Math.min(t.maxX, box.maxX) - Math.max(t.minX, box.minX))
                    * Math.max(0, Math.min(t.maxZ, box.maxZ) - Math.max(t.minZ, box.minZ));
            if (area > bestArea) {
                bestArea = area;
                best = b.toImmutable();
            }
        }
        return best;
    }

    private static Box topOf(ClientWorld w, BlockPos b) {
        VoxelShape s = w.getBlockState(b).getCollisionShape(w, b);
        return s.isEmpty() ? new Box(b) : s.getBoundingBox().offset(b);
    }

    private static double inset(double v, double min, double max) {
        double pad = Math.min(0.15, (max - min) / 2);
        return MathHelper.clamp(v, min + pad, max - pad);
    }

    // ------------------------------------------------------------ yordamchilar
    private void turn(ClientPlayerEntity p, Vec3d at) {
        Vec3d eye = p.getEyePos();
        // deyarli to'g'ri pastda bo'lsa yaw ma'nosiz - aylanib ketmaslik uchun o'zgartirmaymiz
        boolean vertical = Math.hypot(at.x - eye.x, at.z - eye.z) < 0.02;
        float yaw = vertical ? p.getYaw() : Rotations.yawTo(eye, at);
        Rotations.turn(p, yaw, vertical ? (at.y < eye.y ? 90.0f : -90.0f) : Rotations.pitchTo(eye, at), 1.0f, 30);
        lastYaw = p.getYaw();
        lastPitch = p.getPitch();
    }

    private static boolean landed(ClientPlayerEntity p) {
        return p.isOnGround() || p.isTouchingWater() || p.isClimbing();
    }

    /** Yiqilish zararini o'zi yo'q qiladigan yer. */
    private static boolean soft(BlockState st) {
        return st.isOf(Blocks.SLIME_BLOCK) || st.isOf(Blocks.POWDER_SNOW);
    }

    private static int find(ClientPlayerEntity p, Predicate<ItemStack> item, int from, int to) {
        for (int i = from; i < to; i++) if (item.test(p.getInventory().getStack(i))) return i;
        return -1;
    }

    /** Inventardan vaqtincha hotbar'ga olib keladi. */
    private int borrow(MinecraftClient c, ClientPlayerEntity p, int from) {
        int sel = p.getInventory().getSelectedSlot();
        int target = sel == 8 ? 7 : 8;
        for (int h = 0; h < 9; h++) if (h != sel && p.getInventory().getStack(h).isEmpty()) { target = h; break; }
        InvHelper.swap(c, p, from, target);
        borrowed = new int[] { from, target };
        return target;
    }

    private static int pingTicks(ClientPlayerEntity p) {
        PlayerListEntry e = p.networkHandler.getPlayerListEntry(p.getUuid());
        return e == null ? 0 : (int) Math.ceil(Math.max(0, e.getLatency()) / 50.0);
    }
}
