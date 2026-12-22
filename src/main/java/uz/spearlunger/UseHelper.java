package uz.spearlunger;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** O'ng tugmani haqiqiy qarash bo'yicha, vanilla tartibida bosish (Anti-web, Auto Clutch). */
public final class UseHelper {
    private UseHelper() {}

    /** Hozirgi qarash qaysi blokka tushyapti (paqir ham aynan shunday hisoblaydi); hech qayerga - null. */
    public static BlockHitResult look(ClientWorld w, ClientPlayerEntity p, RaycastContext.FluidHandling fluids) {
        Vec3d eye = p.getEyePos();
        Vec3d end = eye.add(Vec3d.fromPolar(p.getPitch(), p.getYaw()).multiply(p.getBlockInteractionRange()));
        BlockHitResult hit = w.raycast(new RaycastContext(eye, end, RaycastContext.ShapeType.OUTLINE, fluids, p));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    /** Avval blokka bosiladi, u hech narsa qilmasa - qo'ldagi narsa ishlatiladi. true = biror narsa bo'ldi. */
    public static boolean click(MinecraftClient c, ClientPlayerEntity p, BlockHitResult block) {
        if (block != null) {
            BlockState st = c.world.getBlockState(block.getBlockPos());
            if (st.createScreenHandlerFactory(c.world, block.getBlockPos()) == null) {   // sandiq ochilib ketmasin
                ActionResult r = c.interactionManager.interactBlock(p, Hand.MAIN_HAND, block);
                if (r.isAccepted()) {
                    p.swingHand(Hand.MAIN_HAND);
                    return true;
                }
            }
        }
        ActionResult r = c.interactionManager.interactItem(p, Hand.MAIN_HAND);
        if (r.isAccepted()) p.swingHand(Hand.MAIN_HAND);
        return r.isAccepted();
    }

    /** Shu joydagi yoki yonidagi suv manbai. */
    public static BlockPos waterSource(ClientWorld w, BlockPos around) {
        if (isSource(w, around)) return around;
        for (Direction d : Direction.values()) if (isSource(w, around.offset(d))) return around.offset(d);
        return null;
    }

    public static boolean isSource(ClientWorld w, BlockPos pos) {
        FluidState fs = w.getFluidState(pos);
        return fs.isStill() && fs.isOf(Fluids.WATER);
    }
}
