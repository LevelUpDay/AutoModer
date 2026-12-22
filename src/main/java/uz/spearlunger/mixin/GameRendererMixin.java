package uz.spearlunger.mixin;

import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.render.Camera;
import uz.norender.NoRenderConfig;
import uz.zoom.Zoom;

/** NoRender: zarba yeganda kamera silkinmaydi. Zoom: ko'rish burchagi. */
@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "tiltViewWhenHurt", at = @At("HEAD"), cancellable = true, require = 0)
    private void spearlunger$hurtCam(MatrixStack matrices, float tickProgress, CallbackInfo ci) {
        if (NoRenderConfig.on(NoRenderConfig.get().hurtCam)) ci.cancel();
    }

    /** changingFov = false - qo'ldagi narsa uchun, unga tegmaymiz. */
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true, require = 0)
    private void spearlunger$zoom(Camera camera, float tickProgress, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        if (changingFov) cir.setReturnValue(Zoom.fov(cir.getReturnValueF()));
    }
}
