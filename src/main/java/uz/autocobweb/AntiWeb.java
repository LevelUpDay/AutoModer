package uz.autocobweb;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import uz.spearlunger.Config;
import uz.spearlunger.InvHelper;
import uz.spearlunger.PearlHelper;
import uz.spearlunger.Rotations;

import java.util.Random;

/**
 * Anti-web: o'zingiz cobweb ichida qolsangiz - suv paqirini tanlab ipga suv quyadi, suv ipni yuvib ketishini (5+ tick)
 * kutib qaytarib oladi va eski slotga qaytadi. Suv bo'lmasa (yoki Nether'da) va sozlamada ruxsat berilgan bo'lsa,
 * qarab turgan tomonga ender pearl otib o'zi ipdan chiqib ketadi (ip hech qachon qilich bilan kesilmaydi, bu juda
 * sekin va shubhali ko'rinadi). Ikkisi ham bo'lmasa hech narsa qilmaydi.
 *
 * Hammasi odamdek: narsa ko'rinib tanlanadi, kamera silliq buriladi, bosish keyingi ticklarda bo'ladi.
 */
class AntiWeb {
    private enum Phase { IDLE, POUR, PICKUP, PEARL, RETURN }

    private static final Random RNG = new Random();
    /** Bitta bosqich shuncha tickdan uzoq cho'zilsa voz kechadi. */
    private static final int GIVE_UP = 40;
    /** Ip yuvilmasa ham suv shuncha tickdan keyin qaytarib olinadi. */
    private static final int WASH_MAX = 30;
    /** Natija bo'lmasa shuncha tick qayta urinmaydi. */
    private static final int RETRY = 60;
    private static final int VIEW_RETURN = 15;

    private Phase phase = Phase.IDLE;
    private BlockPos web = null;
    /** Biz qo'ygan suv manbai. */
    private BlockPos water = null;
    private Vec3d escape = null;
    private int slot = -1, original = -1, ticks = 0, wait = 0, cooldown = 0;
    private int[] borrowed = null;
    private float viewYaw, viewPitch, lastYaw, lastPitch;

    /** true = shu tick band (ipdan chiqyapmiz), boshqa amal qilinmasin. */
    boolean tick(MinecraftClient c, ClientPlayerEntity p, CobwebConfig cfg) {
        if (cooldown > 0) cooldown--;
        if (phase == Phase.IDLE) return start(c, p, cfg);
        ticks++;
        if (phase == Phase.RETURN) {
            back(c, p, cfg);
            return phase != Phase.IDLE;
        }
        if (p.getInventory().getSelectedSlot() != slot) {   // o'yinchi o'zi boshqa slotga o'tdi - xalaqit bermaymiz
            original = -1;
            fail(cfg);
            return true;
        }
        if (c.currentScreen != null) return true;   // inventar hali ochiq (paqir olinyapti)
        switch (phase) {
            case POUR -> pour(c, p, cfg);
            case PICKUP -> pickup(c, p, cfg);
            case PEARL -> pearl(c, p, cfg);
            default -> { }
        }
        return true;
    }

    private boolean start(MinecraftClient c, ClientPlayerEntity p, CobwebConfig cfg) {
        if (cooldown > 0 || c.currentScreen != null || p.isUsingItem()) return false;
        web = touchingWeb(c.world, p);
        if (web == null) return false;
        int current = p.getInventory().getSelectedSlot();
        slot = -1;
        if (c.world.getRegistryKey() != World.NETHER) slot = prepare(c, p, Items.WATER_BUCKET);   // u yerda suv bug'lanadi
        Phase next = Phase.POUR;
        if (slot < 0 && cfg.antiWebPearl) {
            escape = escapePoint(c.world, p);
            if (escape != null && PearlHelper.aimAt(c, p, escape) != null) slot = pearlSlot(p);
            next = Phase.PEARL;
        }
        if (slot < 0) {
            cooldown = 10;
            return false;   // suv ham, pearl ham yo'q - hech narsa qilmaymiz, o'zingiz chiqib ketguningizcha kutamiz
        }
        original = current;
        viewYaw = lastYaw = p.getYaw();
        viewPitch = lastPitch = p.getPitch();
        InvHelper.select(p, slot);
        enter(next, Math.max(1, cfg.selectDelay) + RNG.nextInt(3));
        return true;
    }

    private void enter(Phase next, int waitTicks) {
        phase = next;
        ticks = 0;
        wait = waitTicks;
    }

    // ------------------------------------------------------------ bosqichlar
    /** Suv quyish: pritsel ipning ustki yuzasida bo'lishi kerak - suv uning ustiga tushib, pastga oqib yuvadi. */
    private void pour(MinecraftClient c, ClientPlayerEntity p, CobwebConfig cfg) {
        web = touchingWeb(c.world, p);
        if (web == null || ticks > GIVE_UP || !p.getMainHandStack().isOf(Items.WATER_BUCKET)) {
            fail(cfg);
            return;
        }
        if (ticks >= wait && look(c.world, p, RaycastContext.FluidHandling.NONE) instanceof BlockHitResult hit
                && isWeb(c.world, hit.getBlockPos()) && hit.getSide() == Direction.UP) {
            water = hit.getBlockPos().up();
            click(c, p, hit);
            say(p, "§bAnti-web: suv");
            enter(Phase.PICKUP, 0);
            return;
        }
        BlockPos feet = p.getBlockPos();
        double y = web.getY() > feet.getY() ? web.getY() : web.getY() + 1;   // boshdagi ipning osti = oyoqdagining usti
        turn(p, new Vec3d(web.getX() + 0.5, y, web.getZ() + 0.5), cfg);
    }

    private void pickup(MinecraftClient c, ClientPlayerEntity p, CobwebConfig cfg) {
        ClientWorld w = c.world;
        BlockPos src = isSource(w, water) ? water : waterSource(w, water);
        if (ticks > WASH_MAX + GIVE_UP || (ticks > 10 && src == null) || !p.getMainHandStack().isOf(Items.BUCKET)) {
            fail(cfg);
            return;
        }
        // ip yuvilib ketgach yana bir oz kutamiz
        if (wait == 0) {
            if (isWeb(w, web) && ticks < WASH_MAX) return;
            wait = ticks + 2 + RNG.nextInt(3);
        }
        if (src == null) return;
        if (ticks >= wait && look(w, p, RaycastContext.FluidHandling.SOURCE_ONLY) instanceof BlockHitResult hit
                && isSource(w, hit.getBlockPos())) {
            click(c, p, look(w, p, RaycastContext.FluidHandling.NONE));
            if (isWeb(w, web)) cooldown = RETRY;
            enter(Phase.RETURN, Math.max(1, cfg.returnDelay) + RNG.nextInt(3));
            return;
        }
        turn(p, Vec3d.ofCenter(src), cfg);
    }

    private void pearl(MinecraftClient c, ClientPlayerEntity p, CobwebConfig cfg) {
        float[] aim = PearlHelper.aimAt(c, p, escape);
        if (aim == null || ticks > GIVE_UP || !p.getMainHandStack().isOf(Items.ENDER_PEARL)
                || touchingWeb(c.world, p) == null) {
            fail(cfg);
            return;
        }
        if (ticks >= wait && Rotations.isAimed(p, aim[0], aim[1], 2.0f)) {
            c.interactionManager.interactItem(p, Hand.MAIN_HAND);
            p.swingHand(Hand.MAIN_HAND);
            say(p, "§bAnti-web: pearl");
            cooldown = RETRY;
            enter(Phase.RETURN, Math.max(1, cfg.returnDelay) + RNG.nextInt(3));
            return;
        }
        Rotations.turn(p, aim[0], aim[1], 1.0f, Math.max(1, cfg.turnSpeed));
        remember(p);
    }

    /** Eski slotga, keyin (Anti-cheat: "Kamerani qaytarish") silliq eski qarashga qaytadi. */
    private void back(MinecraftClient c, ClientPlayerEntity p, CobwebConfig cfg) {
        if (ticks < wait) return;
        restoreSlot(c, p);
        boolean moved = !Rotations.isAimed(p, lastYaw, lastPitch, 2.0f);   // o'yinchi sichqonchani o'zi qimirlatdi
        if (!Config.get().ac().restoreView || moved || ticks > wait + VIEW_RETURN
                || Rotations.turn(p, viewYaw, viewPitch, 1.0f, Math.max(1, cfg.turnSpeed))) {
            phase = Phase.IDLE;
            return;
        }
        remember(p);
    }

    private void fail(CobwebConfig cfg) {
        cooldown = RETRY;
        enter(Phase.RETURN, Math.max(1, cfg.returnDelay));
    }

    /** Modul o'chirildi - o'sha zahoti slotni qaytaramiz. */
    void cancel(MinecraftClient c, ClientPlayerEntity p) {
        if (phase != Phase.IDLE) restoreSlot(c, p);
        phase = Phase.IDLE;
    }

    /** Boshqa dunyo yoki o'lim - inventar boshqa, hech narsani qaytarmaymiz. */
    void reset() {
        phase = Phase.IDLE;
        original = -1;
        borrowed = null;
    }

    private void restoreSlot(MinecraftClient c, ClientPlayerEntity p) {
        if (original >= 0 && p.getInventory().getSelectedSlot() == slot) InvHelper.select(p, original);
        if (borrowed != null && InvHelper.returnItems()) InvHelper.swap(c, p, borrowed[0], borrowed[1]);
        original = -1;
        borrowed = null;
    }

    // ------------------------------------------------------------ qarash va bosish
    private void turn(ClientPlayerEntity p, Vec3d at, CobwebConfig cfg) {
        Vec3d eye = p.getEyePos();
        // deyarli to'g'ri tepada/pastda bo'lsa yaw ma'nosiz - aylanib ketmaslik uchun o'zgartirmaymiz
        boolean vertical = Math.hypot(at.x - eye.x, at.z - eye.z) < 0.3;
        float yaw = vertical ? p.getYaw() : Rotations.yawTo(eye, at);
        float pitch = vertical ? (at.y < eye.y ? 90.0f : -90.0f) : Rotations.pitchTo(eye, at);
        Rotations.turn(p, yaw, pitch, 1.0f, Math.max(1, cfg.turnSpeed));
        remember(p);
    }

    private void remember(ClientPlayerEntity p) {
        lastYaw = p.getYaw();
        lastPitch = p.getPitch();
    }

    /** Hozirgi qarash (serverga oldingi tickda ketgan) qayerga tushyapti - paqir ham aynan shunday hisoblaydi. */
    private static BlockHitResult look(ClientWorld w, ClientPlayerEntity p, RaycastContext.FluidHandling fluids) {
        Vec3d eye = p.getEyePos();
        Vec3d end = eye.add(Vec3d.fromPolar(p.getPitch(), p.getYaw()).multiply(p.getBlockInteractionRange()));
        BlockHitResult hit = w.raycast(new RaycastContext(eye, end, RaycastContext.ShapeType.OUTLINE, fluids, p));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    /** O'ng tugma vanilla tartibida: avval blokka, u hech narsa qilmasa - qo'ldagi narsa ishlatiladi. */
    private static void click(MinecraftClient c, ClientPlayerEntity p, BlockHitResult block) {
        if (block != null) {
            BlockState st = c.world.getBlockState(block.getBlockPos());
            if (st.createScreenHandlerFactory(c.world, block.getBlockPos()) == null
                    && c.interactionManager.interactBlock(p, Hand.MAIN_HAND, block).isAccepted()) return;
        }
        ActionResult r = c.interactionManager.interactItem(p, Hand.MAIN_HAND);
        if (r.isAccepted()) p.swingHand(Hand.MAIN_HAND);
    }

    // ------------------------------------------------------------ topish
    /** Bizni ushlab turgan ip: avval gavdadagi, keyin oyoqdagi, keyin yondan tegib turgani. */
    private static BlockPos touchingWeb(ClientWorld w, ClientPlayerEntity p) {
        BlockPos feet = p.getBlockPos();
        if (isWeb(w, feet.up())) return feet.up();   // ko'z shu ichida: pastdagi ko'rinmaydi, avval shu yuviladi
        if (isWeb(w, feet)) return feet;
        Box b = p.getBoundingBox().contract(0.001);
        for (BlockPos pos : BlockPos.iterate(BlockPos.ofFloored(b.minX, b.minY, b.minZ),
                BlockPos.ofFloored(b.maxX, b.maxY, b.maxZ))) {
            if (isWeb(w, pos)) return pos.toImmutable();
        }
        return null;
    }

    private static int pearlSlot(ClientPlayerEntity p) {
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getStack(i).isOf(Items.ENDER_PEARL)
                    && !p.getItemCooldownManager().isCoolingDown(p.getInventory().getStack(i))) return i;
        }
        return -1;
    }

    /** Hotbar sloti; inventarda bo'lsa vaqtincha hotbar'ga olib keladi. */
    private int prepare(MinecraftClient c, ClientPlayerEntity p, Item item) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        for (int i = 9; i < 36; i++) {
            if (!p.getInventory().getStack(i).isOf(item)) continue;
            int sel = p.getInventory().getSelectedSlot();
            int target = sel == 8 ? 7 : 8;
            for (int h = 0; h < 9; h++) if (h != sel && p.getInventory().getStack(h).isEmpty()) { target = h; break; }
            InvHelper.swap(c, p, i, target);
            borrowed = new int[] { i, target };
            return target;
        }
        return -1;
    }

    /** Qarab turgan tomondan, devordan/bo'shliqdan bir oz narida, yerga tortib pearl tushadigan nuqta. */
    private static Vec3d escapePoint(ClientWorld w, ClientPlayerEntity p) {
        Vec3d eye = p.getEyePos();
        float pitch = Math.max(-30f, Math.min(30f, p.getPitch()));
        Vec3d dir = Vec3d.fromPolar(pitch, p.getYaw());
        Vec3d far = eye.add(dir.multiply(6));
        BlockHitResult hit = w.raycast(new RaycastContext(eye, far, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, p));
        Vec3d end = hit.getType() == HitResult.Type.BLOCK ? hit.getPos().subtract(dir.multiply(0.6)) : far;
        BlockPos col = BlockPos.ofFloored(end.x, eye.y, end.z);
        for (int dy = 2; dy >= -4; dy--) {
            BlockPos ground = col.add(0, dy - 1, 0);
            BlockPos feet = ground.up();
            if (!w.getBlockState(ground).isSideSolidFullSquare(w, ground, Direction.UP)) continue;
            if (isWeb(w, feet) || isWeb(w, feet.up())) continue;
            if (!w.getBlockState(feet).getCollisionShape(w, feet).isEmpty()) continue;
            if (!w.getFluidState(feet).isEmpty()) continue;   // lavaga/suvga tushmasin
            return Vec3d.ofCenter(feet);
        }
        return null;
    }

    private static BlockPos waterSource(ClientWorld w, BlockPos around) {
        if (isSource(w, around)) return around;
        for (Direction d : Direction.values()) {
            if (isSource(w, around.offset(d))) return around.offset(d);
        }
        return null;
    }

    private static boolean isSource(ClientWorld w, BlockPos pos) {
        FluidState fs = w.getFluidState(pos);
        return fs.isStill() && fs.isOf(Fluids.WATER);
    }

    private static boolean isWeb(ClientWorld w, BlockPos pos) {
        return w.getBlockState(pos).isOf(Blocks.COBWEB);
    }

    private static void say(ClientPlayerEntity p, String msg) {
        if (CobwebConfig.get().messages) p.sendMessage(Text.literal(msg), true);
    }
}
