package uz.spearlunger.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.InGameOverlayRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uz.norender.NoRenderConfig;

/** NoRender: past olov, suv ostidagi va blok ichidagi qatlam, totem animatsiyasi. */
@Mixin(InGameOverlayRenderer.class)
public class OverlayRendererMixin {
    /** Olov tekisligida (z = -0.5, qo'l FOV'i 70) ekranning pastki cheti. */
    private static final float SCREEN_BOTTOM = -0.35f;

    /** Olov chizilishidan oldin kichraytiramiz (yoki umuman chizmaymiz)... */
    @Inject(method = "renderFireOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private static void spearlunger$fireHead(MatrixStack matrices, VertexConsumerProvider consumers, Sprite sprite,
                                             CallbackInfo ci) {
        int mode = NoRenderConfig.mode(NoRenderConfig.get().screenFire);
        if (mode == NoRenderConfig.NONE) {
            ci.cancel();
        } else if (mode == NoRenderConfig.SMALL) {
            // Ekranning pastki chetiga "yopishtirib" siqamiz: olov past, lekin yonayotganingiz ko'rinib turadi
            matrices.push();
            matrices.translate(0.0f, SCREEN_BOTTOM, 0.0f);
            matrices.scale(1.0f, NoRenderConfig.fireScale(), 1.0f);
            matrices.translate(0.0f, -SCREEN_BOTTOM, 0.0f);
        }
    }

    /** ...va chizib bo'lgach qaytaramiz. */
    @Inject(method = "renderFireOverlay", at = @At("RETURN"), require = 0)
    private static void spearlunger$fireReturn(MatrixStack matrices, VertexConsumerProvider consumers, Sprite sprite,
                                               CallbackInfo ci) {
        if (NoRenderConfig.mode(NoRenderConfig.get().screenFire) == NoRenderConfig.SMALL) matrices.pop();
    }

    @Inject(method = "renderUnderwaterOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private static void spearlunger$underwater(MinecraftClient client, MatrixStack matrices,
                                               VertexConsumerProvider consumers, CallbackInfo ci) {
        if (NoRenderConfig.on(NoRenderConfig.get().underwaterOverlay)) ci.cancel();
    }

    @Inject(method = "renderInWallOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private static void spearlunger$inWall(Sprite sprite, MatrixStack matrices, VertexConsumerProvider consumers,
                                           CallbackInfo ci) {
        if (NoRenderConfig.on(NoRenderConfig.get().inWall)) ci.cancel();
    }

    @Inject(method = "renderFloatingItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void spearlunger$totem(MatrixStack matrices, float tickProgress, OrderedRenderCommandQueue queue,
                                   CallbackInfo ci) {
        if (NoRenderConfig.on(NoRenderConfig.get().totemAnimation)) ci.cancel();
    }
}
