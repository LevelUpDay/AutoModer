package uz.spearlunger.mixin;

import net.minecraft.block.vault.VaultSharedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Set;
import java.util.UUID;

/** Vault'ga ulangan (yaqinda turgan va uni hali ochmagan) o'yinchilar - Auto Vault uchun. */
@Mixin(VaultSharedData.class)
public interface VaultSharedDataAccessor {
    @Accessor("connectedPlayers")
    Set<UUID> autovault$getConnectedPlayers();
}
