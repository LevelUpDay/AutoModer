package uz.armorhud;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class ArmorHudClient implements ClientModInitializer {
    public static KeyBinding keyToggle;

    @Override
    public void onInitializeClient() {
        ArmorHudConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("armorhud", "main"));
        keyToggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.armorhud.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        ClientTickEvents.END_CLIENT_TICK.register(ArmorHud::tick);
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of("armorhud", "slots"), ArmorHud::render);
    }
}
