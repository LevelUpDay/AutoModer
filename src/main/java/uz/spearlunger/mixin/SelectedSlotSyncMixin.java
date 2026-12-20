package uz.spearlunger.mixin;

import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.UpdateSelectedSlotS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uz.spearlunger.PacketGate;

/** Server slotni o'zi o'zgartirsa PacketGate bilsin (takroriy slot paketini filtrlash uchun). */
@Mixin(ClientPlayNetworkHandler.class)
public class SelectedSlotSyncMixin {
    @Inject(method = "onUpdateSelectedSlot", at = @At("TAIL"))
    private void spearlunger$onSlot(UpdateSelectedSlotS2CPacket packet, CallbackInfo ci) {
        PacketGate.onServerSlot(packet.slot());
    }
}
