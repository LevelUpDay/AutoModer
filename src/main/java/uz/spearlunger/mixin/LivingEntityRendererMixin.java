package uz.spearlunger.mixin;

import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uz.nametags.NametagsClient;
import uz.norender.NoRenderConfig;

/** Nametags+ o'z tegini chizgan o'yinchida vanilla niki takrorlanmasin. */
@Mixin(LivingEntityRenderer.class)
public class LivingEntityRendererMixin {
    @Inject(method = "hasLabel(Lnet/minecraft/entity/LivingEntity;D)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void spearlunger$hideLabel(LivingEntity entity, double distance, CallbackInfoReturnable<Boolean> cir) {
        if (NametagsClient.replacesLabel(entity)) cir.setReturnValue(false);
    }

    /** NoRender: ko'rinmas o'yinchi "jamoadoshdek" yarim shaffof chiziladi. */
    @Inject(method = "updateRenderState(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"), require = 0)
    private void spearlunger$invisible(LivingEntity entity, LivingEntityRenderState state, float tickProgress, CallbackInfo ci) {
        if (entity instanceof PlayerEntity && NoRenderConfig.on(NoRenderConfig.get().showInvisible)) {
            state.invisibleToPlayer = false;
        }
    }

    /** Vanilla'da bunday o'yinchi 15% quyuqlikda - deyarli ko'rinmaydi, sozlamadagisini ishlatamiz. */
    @ModifyConstant(method = "render(Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V",
            constant = @Constant(intValue = 654311423), require = 0)
    private int spearlunger$alpha(int color) {
        NoRenderConfig cfg = NoRenderConfig.get();
        if (!NoRenderConfig.on(cfg.showInvisible)) return color;
        return Math.max(15, Math.min(100, cfg.invisibleAlpha)) * 255 / 100 << 24 | 0xFFFFFF;
    }
}
