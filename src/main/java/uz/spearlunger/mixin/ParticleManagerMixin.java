package uz.spearlunger.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.particle.ParticleEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uz.norender.NoRenderClient;

/** NoRender: tanlangan zarrachalar (portlash, suv, lava, tutun...) chizilmaydi. */
@Mixin(ParticleManager.class)
public class ParticleManagerMixin {
    @Inject(method = "addParticle(Lnet/minecraft/particle/ParticleEffect;DDDDDD)Lnet/minecraft/client/particle/Particle;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void spearlunger$hide(ParticleEffect effect, double x, double y, double z, double vx, double vy,
                                       double vz, CallbackInfoReturnable<Particle> cir) {
        if (NoRenderClient.hidden(effect.getType(), x, y, z)) cir.setReturnValue(null);
    }
}
