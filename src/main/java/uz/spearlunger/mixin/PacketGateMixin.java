package uz.spearlunger.mixin;

import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uz.spearlunger.PacketGate;

/** "Odamdek hotbar": slot almashtirish va ishlatish bir tickda serverga ketmasin (PacketGate). */
@Mixin(ClientCommonNetworkHandler.class)
public class PacketGateMixin {
    @Inject(method = "sendPacket", at = @At("HEAD"), cancellable = true)
    private void spearlunger$gate(Packet<?> packet, CallbackInfo ci) {
        if ((Object) this instanceof ClientPlayNetworkHandler h && PacketGate.onSend(h, packet)) ci.cancel();
    }
}
