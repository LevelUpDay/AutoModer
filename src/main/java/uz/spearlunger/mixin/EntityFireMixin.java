package uz.spearlunger.mixin;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.command.FireCommandRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.texture.AtlasManager;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uz.norender.NoRenderConfig;

/** NoRender: yonayotgan o'yinchi/mob ustidagi olov past yoki yo'q. */
@Mixin(FireCommandRenderer.class)
public class EntityFireMixin {
    @Inject(method = "render(Lnet/minecraft/client/util/math/MatrixStack$Entry;Lnet/minecraft/client/render/VertexConsumerProvider;Lnet/minecraft/client/render/entity/state/EntityRenderState;Lorg/joml/Quaternionf;Lnet/minecraft/client/texture/AtlasManager;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void spearlunger$small(MatrixStack.Entry entry, VertexConsumerProvider consumers, EntityRenderState state,
                                   Quaternionf rotation, AtlasManager atlas, CallbackInfo ci) {
        int mode = NoRenderConfig.mode(NoRenderConfig.get().entityFire);
        if (mode == NoRenderConfig.NONE) ci.cancel();
        else if (mode == NoRenderConfig.SMALL) entry.scale(1.0f, NoRenderConfig.fireScale(), 1.0f);   // oyoqdan boshlab past
    }
}
