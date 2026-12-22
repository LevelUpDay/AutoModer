package uz.spearlunger.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.component.type.PiercingWeaponComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uz.friends.Friends;
import uz.friends.FriendsConfig;

/** Friends: qaysi modul (yoki o'zimiz) urmasin, do'stga zarba paketi ketmaydi. */
@Mixin(ClientPlayerInteractionManager.class)
public class FriendAttackMixin {
    @Inject(method = "attackEntity", at = @At("HEAD"), cancellable = true)
    private void friends$attack(PlayerEntity player, Entity target, CallbackInfo ci) {
        if (FriendsConfig.get().guard && Friends.is(target)) ci.cancel();
    }

    @Inject(method = "attackWithPiercingWeapon", at = @At("HEAD"), cancellable = true)
    private void friends$pierce(PiercingWeaponComponent weapon, CallbackInfo ci) {
        if (FriendsConfig.get().guard && Friends.onSpear(MinecraftClient.getInstance(), 0) != null) ci.cancel();
    }
}
