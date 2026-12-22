package uz.quickclick;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/** Quick Click: qo'ldagi narsaga qarab o'ng/chap tugma boshqa narsani ishlatadi (qilich + o'ng = pearl). */
public class QuickClickClient implements ClientModInitializer {
    public static KeyBinding keyToggle;
    public static final QuickClickController CONTROLLER = new QuickClickController();

    @Override
    public void onInitializeClient() {
        QuickClickConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("quickclick", "main"));
        keyToggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.quickclick.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        ClientTickEvents.START_CLIENT_TICK.register(CONTROLLER::tick);
    }
}
