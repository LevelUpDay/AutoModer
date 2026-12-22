package uz.spearlunger.mixin;

import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.client.render.fog.DarknessEffectFogModifier;
import net.minecraft.client.render.fog.StatusEffectFogModifier;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uz.norender.NoRenderConfig;

/** NoRender: Warden qorayishi va ko'rlik tumani (rangi ham) umuman qo'llanmaydi. */
@Mixin(StatusEffectFogModifier.class)
public class EffectFogMixin {
    @Inject(method = "shouldApply", at = @At("HEAD"), cancellable = true, require = 0)
    private void spearlunger$skip(CameraSubmersionType type, Entity entity, CallbackInfoReturnable<Boolean> cir) {
        NoRenderConfig cfg = NoRenderConfig.get();
        boolean dark = (Object) this instanceof DarknessEffectFogModifier;
        if (NoRenderConfig.on(dark ? cfg.darkness : cfg.blindness)) cir.setReturnValue(false);
    }
}
