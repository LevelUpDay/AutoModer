package uz.spearlunger.mixin;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uz.spearlunger.KeyCombo;

import java.util.List;
import java.util.Map;

/** Bir nechta tugmali bog'lashlar (KeyCombo). */
@Mixin(KeyBinding.class)
public abstract class KeyBindingMixin {
    @Shadow @Final private static Map<String, KeyBinding> KEYS_BY_ID;
    @Shadow @Final private static Map<InputUtil.Key, List<KeyBinding>> KEY_TO_BINDINGS;
    @Shadow private int timesPressed;

    @Inject(method = "setKeyPressed", at = @At("HEAD"), cancellable = true)
    private static void combo$set(InputUtil.Key key, boolean pressed, CallbackInfo ci) {
        KeyCombo.track(key, pressed);
        if (!KeyCombo.any()) return;
        if (pressed) {
            for (KeyBinding kb : KeyCombo.fired(key, KEY_TO_BINDINGS.get(key), KEYS_BY_ID.values())) kb.setPressed(true);
            ci.cancel();
        } else {
            // kombinatsiyaning istalgan tugmasi qo'yib yuborilsa - u tugadi
            for (KeyBinding kb : KEYS_BY_ID.values()) if (KeyCombo.extras(kb).contains(key)) kb.setPressed(false);
        }
    }

    @Inject(method = "onKeyPressed", at = @At("HEAD"), cancellable = true)
    private static void combo$press(InputUtil.Key key, CallbackInfo ci) {
        List<KeyBinding> plain = KEY_TO_BINDINGS.get(key);
        List<KeyBinding> list = KeyCombo.any() ? KeyCombo.fired(key, plain, KEYS_BY_ID.values()) : plain;
        if (list != null) {
            for (KeyBinding kb : list) if (!KeyCombo.ignoreRepeat(kb)) ((KeyBindingMixin) (Object) kb).timesPressed++;
        }
        ci.cancel();
    }

    @Inject(method = "unpressAll", at = @At("HEAD"))
    private static void combo$forget(CallbackInfo ci) {
        KeyCombo.forgetHeld();
    }

    @Inject(method = "updatePressedStates", at = @At("TAIL"))
    private static void combo$update(CallbackInfo ci) {
        if (!KeyCombo.any()) return;
        for (KeyBinding kb : KEYS_BY_ID.values()) {
            if (!KeyCombo.extras(kb).isEmpty()) kb.setPressed(KeyCombo.keys(kb).stream().allMatch(KeyCombo::isDown));
        }
    }

    @Inject(method = "getBoundKeyLocalizedText", at = @At("HEAD"), cancellable = true)
    private void combo$name(CallbackInfoReturnable<Text> cir) {
        KeyBinding self = (KeyBinding) (Object) this;
        if (!KeyCombo.extras(self).isEmpty()) cir.setReturnValue(Text.literal(KeyCombo.name(KeyCombo.keys(self))));
    }
}
