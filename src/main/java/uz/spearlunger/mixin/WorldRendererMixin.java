package uz.spearlunger.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.memory.ObjectAllocator;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uz.norender.NoRenderConfig;
import uz.spearlunger.Projector;

/** Projector uchun dunyo aynan qaysi matritsa bilan chizilganini saqlab qoladi. */
@Mixin(WorldRenderer.class)
public class WorldRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), require = 0)
    private void spearlunger$capture(ObjectAllocator allocator, RenderTickCounter counter, boolean outline, Camera camera,
                                     Matrix4f position, Matrix4f projection, Matrix4f cullProjection,
                                     GpuBufferSlice fog, Vector4f fogColor, boolean sky, CallbackInfo ci) {
        Projector.capture(projection, position, camera.getCameraPos());
    }

    /** NoRender: ko'rlik/Warden qorayishida osmon ham chizilaversin. */
    @Inject(method = "hasBlindnessOrDarkness", at = @At("HEAD"), cancellable = true, require = 0)
    private void spearlunger$sky(Camera camera, CallbackInfoReturnable<Boolean> cir) {
        NoRenderConfig cfg = NoRenderConfig.get();
        if (!cfg.enabled || !(camera.getFocusedEntity() instanceof LivingEntity e)) return;
        cir.setReturnValue(!cfg.blindness && e.hasStatusEffect(StatusEffects.BLINDNESS)
                || !cfg.darkness && e.hasStatusEffect(StatusEffects.DARKNESS));
    }
}
