package uz.spearlunger.mixin;

import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uz.aimassist.AimAssistClient;
import uz.spearlunger.SmoothLook;

/** Aim Assist burilishi haqiqiy sichqonchadek har kadrda (tickda bir marta emas) qo'llanadi. */
@Mixin(Mouse.class)
public class MouseMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void spearlunger$aimFrame(CallbackInfo ci) {
        AimAssistClient.CONTROLLER.frame();
        SmoothLook.frame();
    }
}
