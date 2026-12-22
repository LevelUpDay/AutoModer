package uz.zoom;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class ZoomClient implements ClientModInitializer {
    public static KeyBinding keyZoom;

    @Override
    public void onInitializeClient() {
        ZoomConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("zoom", "main"));
        keyZoom = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.zoom.hold", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_C, cat));
        ClientTickEvents.START_CLIENT_TICK.register(Zoom::tick);
    }
}
