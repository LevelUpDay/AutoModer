package uz.spearlunger.mixin;

import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uz.aimassist.AimAssistClient;
import uz.spearlunger.SmoothLook;
import uz.zoom.Zoom;

/** Aim Assist burilishi haqiqiy sichqonchadek har kadrda (tickda bir marta emas) qo'llanadi. */
@Mixin(Mouse.class)
public class MouseMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void spearlunger$aimFrame(CallbackInfo ci) {
        AimAssistClient.CONTROLLER.frame();
        SmoothLook.frame();
    }

    @ModifyArg(method = "updateMouse", index = 0, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;changeLookDirection(DD)V"))
    private double spearlunger$zoomX(double dx) { return dx * Zoom.mouse(); }

    @ModifyArg(method = "updateMouse", index = 1, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;changeLookDirection(DD)V"))
    private double spearlunger$zoomY(double dy) { return dy * Zoom.mouse(); }

    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true, require = 0)
    private void spearlunger$zoomScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (vertical != 0 && Zoom.scroll(vertical)) ci.cancel();
    }
}
