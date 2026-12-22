package uz.spearlunger.mixin;

import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uz.nametags.NametagsClient;

/** Nametags+ o'z tegini chizgan o'yinchida vanilla niki takrorlanmasin. */
@Mixin(LivingEntityRenderer.class)
public class LivingEntityRendererMixin {
    @Inject(method = "hasLabel(Lnet/minecraft/entity/LivingEntity;D)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void spearlunger$hideLabel(LivingEntity entity, double distance, CallbackInfoReturnable<Boolean> cir) {
        if (NametagsClient.replacesLabel(entity)) cir.setReturnValue(false);
    }
}
