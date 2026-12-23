package uz.spearlunger.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uz.spearlunger.Guard;

/** Server o'yinchini joyidan ko'chirdi - Guard "orqaga tortish"larni sanaydi. */
@Mixin(ClientPlayNetworkHandler.class)
public class SetbackMixin {
    @Unique
    private Vec3d spearlunger$before = null;

    @Inject(method = "onPlayerPositionLook", at = @At("HEAD"), require = 0)
    private void spearlunger$head(PlayerPositionLookS2CPacket packet, CallbackInfo ci) {
        MinecraftClient c = MinecraftClient.getInstance();
        // HEAD tarmoq oqimida ham bir marta chaqiriladi - u yerda tegmaymiz
        if (c.isOnThread()) spearlunger$before = c.player == null ? null : c.player.getEntityPos();
    }

    @Inject(method = "onPlayerPositionLook", at = @At("TAIL"), require = 0)
    private void spearlunger$tail(PlayerPositionLookS2CPacket packet, CallbackInfo ci) {
        MinecraftClient c = MinecraftClient.getInstance();
        if (spearlunger$before != null && c.player != null) Guard.moved(c.player, spearlunger$before);
        spearlunger$before = null;
    }
}
