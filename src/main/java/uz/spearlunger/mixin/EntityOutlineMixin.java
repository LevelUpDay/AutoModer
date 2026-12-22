package uz.spearlunger.mixin;

import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uz.friends.Friends;

/** Friends: chiziq rangi (jamoa rangi o'rniga oq). */
@Mixin(Entity.class)
public class EntityOutlineMixin {
    @Inject(method = "getTeamColorValue", at = @At("HEAD"), cancellable = true, require = 0)
    private void friends$color(CallbackInfoReturnable<Integer> cir) {
        Entity e = (Entity) (Object) this;
        if (!e.getEntityWorld().isClient()) return;
        int color = Friends.outline(e);
        if (color >= 0) cir.setReturnValue(color);
    }
}
