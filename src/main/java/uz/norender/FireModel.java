package uz.norender;

import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.model.BlockStateModel;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/** Yerdagi olov bloki: sozlamaga qarab past chiziladi yoki umuman chizilmaydi. */
public class FireModel extends WrapperBlockStateModel {
    public FireModel(BlockStateModel wrapped) {
        super(wrapped);
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockRenderView view, BlockPos pos, BlockState state, Random random,
                          Predicate<@Nullable Direction> cullTest) {
        int mode = NoRenderConfig.mode(NoRenderConfig.get().blockFire);
        if (mode == NoRenderConfig.NONE) return;
        if (mode == NoRenderConfig.VANILLA) {
            super.emitQuads(emitter, view, pos, state, random, cullTest);
            return;
        }
        float scale = NoRenderConfig.fireScale();
        emitter.pushTransform(quad -> squash(quad, scale));
        super.emitQuads(emitter, view, pos, state, random, cullTest);
        emitter.popTransform();
    }

    /** Pastki chetiga (shiftdagi olovda - yuqori chetiga) qarab balandligini qisqartiradi. */
    private static boolean squash(MutableQuadView quad, float scale) {
        float min = Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) min = Math.min(min, quad.y(i));
        float anchor = min > 0.5f ? 1.0f : 0.0f;
        for (int i = 0; i < 4; i++) quad.pos(i, quad.x(i), anchor + (quad.y(i) - anchor) * scale, quad.z(i));
        return true;
    }

    /** Sozlama o'zgarishi mumkin - geometriya keshlanmasin. */
    @Override
    @Nullable
    public Object createGeometryKey(BlockRenderView view, BlockPos pos, BlockState state, Random random) {
        return null;
    }
}
