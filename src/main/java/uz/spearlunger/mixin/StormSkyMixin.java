package uz.spearlunger.mixin;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uz.norender.NoRenderConfig;

/** NoRender: yomg'ir/momaqaldiroqda osmon qoraymaydi. Faqat render oqimida - ichki serverning ob-havosiga tegmaydi. */
@Mixin(targets = "net.minecraft.world.attribute.WeatherAttributes$WeatherAccess$1")
public class StormSkyMixin {
    @Inject(method = {"getRainGradient", "getThunderGradient"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void spearlunger$clear(CallbackInfoReturnable<Float> cir) {
        if (NoRenderConfig.on(NoRenderConfig.get().stormSky) && MinecraftClient.getInstance().isOnThread()) {
            cir.setReturnValue(0.0f);
        }
    }
}
