package uz.spearlunger.mixin;

import net.minecraft.client.input.Input;
import net.minecraft.client.input.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uz.aimassist.AimAssistClient;

/** Aim Assist: sakrash va sprintni to'xtatish xuddi tugma bosilgandek (server ham shu input'ni ko'radi). */
@Mixin(KeyboardInput.class)
public class KeyboardInputMixin extends Input {
    @Inject(method = "tick", at = @At("TAIL"))
    private void spearlunger$aimInput(CallbackInfo ci) {
        playerInput = AimAssistClient.CONTROLLER.input(playerInput);
    }
}
