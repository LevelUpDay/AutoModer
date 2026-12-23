package uz.autopvp;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import uz.autobridge.BridgeController;
import uz.autocpvp.CpvpController;
import uz.spearlunger.Grip;
import uz.spearlunger.Rotations;
import uz.spearlunger.SmoothLook;
import uz.spearlunger.UseHelper;

/**
 * Auto PvP'ning atrof bilan ishlaydigan qismi: dushman oyog'iga lava quyib qaytarib olish, yonganda o'ziga suv, davolanish
 * oldidan dushman tomonga 2 blokli devor. Bitta ish tugaguncha slot va kamera shuniki; hammasi haqiqiy pritsel bilan.
 */
final class Tactics {
    private enum Job { NONE, POUR, HOLD, SCOOP, WALL }

    private final Grip grip;
    private Job job = Job.NONE;
    private BlockPos spot = null;
    private Item bucket = null;
    private int ticks = 0, keep = 0, walls = 0;

    Tactics(Grip grip) { this.grip = grip; }

    boolean busy() { return job != Job.NONE; }

    boolean walling() { return job == Job.WALL; }

    void clear() { job = Job.NONE; }

    private void set(Job j) {
        job = j;
        ticks = 0;
    }

    static boolean has(ClientPlayerEntity p, PvpConfig cfg, Item it) { return Grip.find(p, s -> s.isOf(it) ? 1 : 0, cfg.inventory) >= 0; }

    // ------------------------------------------------------------ boshlash
    /** Yonyapmiz: oyoq ostiga suv. */
    boolean water(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        BlockPos feet = p.getBlockPos();
        if (c.world.getRegistryKey() == World.NETHER || !p.isOnGround() || !open(c.world, feet) || !has(p, cfg, Items.WATER_BUCKET)) return false;
        start(Items.WATER_BUCKET, feet, 6);
        return true;
    }

    /** Dushman oyog'iga lava (o'zimiz kamida 2.2 blok narida). */
    boolean lava(MinecraftClient c, ClientPlayerEntity p, LivingEntity t, PvpConfig cfg) {
        BlockPos feet = BlockPos.ofFloored(t.getX(), t.getY() + 0.2, t.getZ());
        if (!t.isOnGround() || t.isOnFire() || t.isTouchingWater() || t.hasStatusEffect(StatusEffects.FIRE_RESISTANCE) || !open(c.world, feet)
                || Rotations.boxDistance(p.getEntityPos(), new Box(feet)) < 1.6 || !has(p, cfg, Items.LAVA_BUCKET) || floorPoint(c.world, p, feet) == null) return false;
        start(Items.LAVA_BUCKET, feet, 10);
        return true;
    }

    /** Dushman tomonga devor. */
    boolean wall(MinecraftClient c, ClientPlayerEntity p, LivingEntity t, PvpConfig cfg) {
        if (!p.isOnGround() || Grip.find(p, BridgeController::score, cfg.inventory) < 0) return false;
        Vec3d to = t.getEntityPos().subtract(p.getEntityPos());
        BlockPos b = p.getBlockPos().offset(Direction.getFacing(to.x, 0, to.z));
        if (to.horizontalLength() < 2 || !placeable(c.world, b)) return false;
        spot = b;
        walls = 0;
        set(Job.WALL);
        return true;
    }

    private void start(Item it, BlockPos at, int keepTicks) {
        bucket = it;
        spot = at;
        keep = keepTicks;
        set(Job.POUR);
    }

    private static boolean open(ClientWorld w, BlockPos b) {
        return w.getBlockState(b).isAir() && w.getBlockState(b.down()).isSideSolidFullSquare(w, b.down(), Direction.UP);
    }

    private static boolean placeable(ClientWorld w, BlockPos b) {
        return w.getBlockState(b).isReplaceable() && w.getOtherEntities(null, new Box(b), e -> e.intersectionChecked).isEmpty();
    }

    // ------------------------------------------------------------ davomi
    /** true = shu tick band. */
    boolean tick(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        ticks++;
        switch (job) {
            case POUR -> pour(c, p, cfg);
            case HOLD -> {
                // bo'sh paqir qo'lda, joyga qarab turamiz; suv o'chirgan zahoti yig'iladi
                aim(p, Vec3d.ofCenter(spot), cfg);
                grip.hold(c, p, s -> s.isOf(Items.BUCKET) ? 1 : 0, 0);
                if (ticks >= keep || bucket == Items.WATER_BUCKET && ticks > 2 && !p.isOnFire()) set(Job.SCOOP);
            }
            case SCOOP -> scoop(c, p, cfg);
            case WALL -> build(c, p, cfg);
            default -> { }
        }
        return job != Job.NONE;
    }

    private void pour(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        Vec3d at = floorPoint(c.world, p, spot);
        if (ticks > 16 || at == null) {
            set(Job.NONE);
            return;
        }
        aim(p, at, cfg);
        boolean ready = grip.hold(c, p, s -> s.isOf(bucket) ? 1 : 0, 1);
        BlockHitResult hit = UseHelper.look(c.world, p, RaycastContext.FluidHandling.NONE);
        if (!ready || hit == null || !hit.getBlockPos().offset(hit.getSide()).equals(spot) || covered(p, hit.getPos())) return;
        if (c.interactionManager.interactItem(p, Hand.MAIN_HAND).isAccepted()) {
            p.swingHand(Hand.MAIN_HAND);
            set(Job.HOLD);
        }
    }

    private void scoop(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        FluidState f = c.world.getFluidState(spot);
        if (ticks > 40 || !f.isStill()) {   // yig'ildi (yoki yetib bo'lmadi)
            if (ticks > 3 || !f.isStill() && ticks > 2) set(Job.NONE);
            return;
        }
        aim(p, Vec3d.ofCenter(spot).add(0, 0.2, 0), cfg);
        boolean ready = grip.hold(c, p, s -> s.isOf(Items.BUCKET) ? 1 : 0, 1);
        BlockHitResult hit = UseHelper.look(c.world, p, RaycastContext.FluidHandling.SOURCE_ONLY);
        if (!ready || hit == null || !hit.getBlockPos().equals(spot)) return;
        if (c.interactionManager.interactItem(p, Hand.MAIN_HAND).isAccepted()) p.swingHand(Hand.MAIN_HAND);
        set(Job.NONE);
    }

    private void build(MinecraftClient c, ClientPlayerEntity p, PvpConfig cfg) {
        if (walls >= 2 || ticks > 24) {
            set(Job.NONE);
            return;
        }
        BlockPos b = walls == 0 ? spot : spot.up();
        if (!c.world.getBlockState(b).isReplaceable()) {
            walls++;
            return;
        }
        Vec3d[] at = placeable(c.world, b) ? CpvpController.support(c.world, p, b) : null;
        if (at == null) {
            if (ticks > 6) set(Job.NONE);
            return;
        }
        aim(p, at[0], cfg);
        boolean ready = grip.hold(c, p, BridgeController::score, 1);
        BlockHitResult hit = UseHelper.look(c.world, p, RaycastContext.FluidHandling.NONE);
        if (!ready || hit == null || !hit.getBlockPos().offset(hit.getSide()).equals(b) || covered(p, hit.getPos())) return;
        if (!uz.spearlunger.Guard.canPlace(c, p, hit)) return;
        if (c.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit).isAccepted()) {
            p.swingHand(Hand.MAIN_HAND);
            walls++;
        }
    }

    // ------------------------------------------------------------ pritsel
    private static void aim(ClientPlayerEntity p, Vec3d at, PvpConfig cfg) {
        Vec3d eye = p.getEyePos();
        SmoothLook.exact(p, Rotations.yawTo(eye, at), Math.hypot(at.x - eye.x, at.z - eye.z) < 0.35 ? 89 : Rotations.pitchTo(eye, at), cfg.turnSpeed);
    }

    /** Shu katak polining ko'rinib turgan (dushman gavdasi to'smagan) nuqtasi. */
    private static Vec3d floorPoint(ClientWorld w, ClientPlayerEntity p, BlockPos b) {
        Vec3d eye = p.getEyePos(), best = null;
        double near = 1e9;
        for (int i = 0; i < 25; i++) {
            Vec3d at = new Vec3d(b.getX() + 0.1 + i % 5 * 0.2, b.getY(), b.getZ() + 0.1 + i / 5 * 0.2);
            double d = at.squaredDistanceTo(Vec3d.ofBottomCenter(b));
            if (d >= near || eye.distanceTo(at) > p.getBlockInteractionRange() - 0.1 || covered(p, at)) continue;
            BlockHitResult hit = w.raycast(new RaycastContext(eye, at.add(0, -0.02, 0), RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, p));
            if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(b.down()) || hit.getSide() != Direction.UP) continue;
            near = d;
            best = at;
        }
        return best;
    }

    private static boolean covered(ClientPlayerEntity p, Vec3d at) {
        Vec3d eye = p.getEyePos();
        for (Entity e : p.getEntityWorld().getOtherEntities(p, new Box(eye, at).expand(1), Entity::canHit)) {
            if (e.getBoundingBox().raycast(eye, at).isPresent()) return true;
        }
        return false;
    }
}
