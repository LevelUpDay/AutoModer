package uz.autoorder;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import uz.spearlunger.KeyCombo;

public class AutoOrderClient implements ClientModInitializer {
    /** Profil raqami bo'yicha tugmalar. */
    public static final KeyBinding[] KEYS = new KeyBinding[OrderConfig.MAX_PROFILES];
    public static final OrderController CONTROLLER = new OrderController();

    @Override
    public void onInitializeClient() {
        OrderConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("autoorder", "main"));
        for (int i = 0; i < KEYS.length; i++) {
            KEYS[i] = KeyBindingHelper.registerKeyBinding(
                    new KeyBinding("key.autoorder.profile" + (i + 1), InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
            KeyCombo.own(KEYS[i]);
        }
        ClientTickEvents.START_CLIENT_TICK.register(CONTROLLER::tick);
    }

    /** Profil o'chirilganda keyingilarining tugmalari ham bittaga siljiydi. */
    static void deleteProfile(int n) {
        OrderConfig.get().profiles.remove(n);
        for (int i = n; i < KEYS.length; i++) {
            KeyCombo.bind(KEYS[i], i + 1 < KEYS.length ? KeyCombo.keys(KEYS[i + 1]) : java.util.List.of());
        }
        OrderConfig.save();
    }
}
