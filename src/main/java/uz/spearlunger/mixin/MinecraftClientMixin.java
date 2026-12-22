package uz.spearlunger.mixin;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uz.quickclick.QuickClickClient;

/** Quick Click: bosish vanilla'ga yetmasdan ushlanadi. */
@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {
    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void quickclick$attack(CallbackInfoReturnable<Boolean> cir) {
        if (QuickClickClient.CONTROLLER.onAttack((MinecraftClient) (Object) this)) cir.setReturnValue(false);
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void quickclick$use(CallbackInfo ci) {
        if (QuickClickClient.CONTROLLER.onUse((MinecraftClient) (Object) this)) ci.cancel();
    }

    @Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
    private void quickclick$breaking(boolean breaking, CallbackInfo ci) {
        if (breaking && QuickClickClient.CONTROLLER.onBreaking()) ci.cancel();
    }
}
