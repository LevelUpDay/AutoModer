package uz.spearlunger.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uz.friends.Friends;
import uz.quickclick.QuickClickClient;

/** Quick Click: bosish vanilla'ga yetmasdan ushlanadi. */
@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {
    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void quickclick$attack(CallbackInfoReturnable<Boolean> cir) {
        if (Friends.blocksAttack((MinecraftClient) (Object) this)) {
            cir.setReturnValue(false);
            return;
        }
        if (QuickClickClient.CONTROLLER.onAttack((MinecraftClient) (Object) this)) cir.setReturnValue(false);
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void quickclick$use(CallbackInfo ci) {
        if (QuickClickClient.CONTROLLER.onUse((MinecraftClient) (Object) this)
                || Friends.blocksCharge((MinecraftClient) (Object) this)) ci.cancel();
    }

    /** Friends: yangi do'st atrofidagi chiziq. */
    @Inject(method = "hasOutline", at = @At("HEAD"), cancellable = true, require = 0)
    private void friends$outline(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (Friends.outline(entity) >= 0) cir.setReturnValue(true);
    }

    @Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
    private void quickclick$breaking(boolean breaking, CallbackInfo ci) {
        if (breaking && QuickClickClient.CONTROLLER.onBreaking()) ci.cancel();
    }
}
