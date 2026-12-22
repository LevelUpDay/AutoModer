package uz.spearlunger.mixin;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.registry.entry.RegistryEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import uz.norender.NoRenderConfig;

/** NoRender: Warden qorayishi yorug'likni ham pasaytiradi - shuni bekor qilamiz (bu yerda faqat Darkness so'raladi). */
@Mixin(LightmapTextureManager.class)
public class LightmapMixin {
    @Redirect(method = "update", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;getEffectFadeFactor(Lnet/minecraft/registry/entry/RegistryEntry;F)F"))
    private float spearlunger$noDarkness(ClientPlayerEntity player, RegistryEntry<StatusEffect> effect, float tickProgress) {
        return NoRenderConfig.on(NoRenderConfig.get().darkness) ? 0.0f : player.getEffectFadeFactor(effect, tickProgress);
    }
}
