package uz.spearlunger.mixin;

import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.fog.AtmosphericFogModifier;
import net.minecraft.client.render.fog.FogData;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uz.norender.NoRenderClient;
import uz.norender.NoRenderConfig;

/** NoRender: havodagi tuman (Nether, boss, uzoq) - tuman ko'rish masofasigacha uzoqlashtiriladi. */
@Mixin(AtmosphericFogModifier.class)
public class AirFogMixin {
    @Inject(method = "applyStartEndModifier", at = @At("TAIL"), require = 0)
    private void spearlunger$clear(FogData data, Camera camera, ClientWorld world, float viewDistance,
                                   RenderTickCounter tickCounter, CallbackInfo ci) {
        if (NoRenderConfig.on(NoRenderConfig.get().airFog)) {
            NoRenderClient.clearFog(data, viewDistance);
        }
    }

    /** Yomg'irda tuman yaqinlashib, rangi kulrang bo'ladi - "qoraygan osmon" bandi buni ham bekor qiladi. */
    @Redirect(method = {"getFogColor", "method_76304"}, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/world/ClientWorld;getRainGradient(F)F"))
    private float spearlunger$noRainFog(ClientWorld world, float tickProgress) {
        return NoRenderConfig.on(NoRenderConfig.get().stormSky) ? 0.0f : world.getRainGradient(tickProgress);
    }

    @Redirect(method = "getFogColor", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/world/ClientWorld;getThunderGradient(F)F"))
    private float spearlunger$noThunderFog(ClientWorld world, float tickProgress) {
        return NoRenderConfig.on(NoRenderConfig.get().stormSky) ? 0.0f : world.getThunderGradient(tickProgress);
    }
}
