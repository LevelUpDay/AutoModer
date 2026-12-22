package uz.waypoints;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class WaypointsClient implements ClientModInitializer {
    public static KeyBinding keyAdd;
    public static KeyBinding keyList;

    @Override
    public void onInitializeClient() {
        WaypointsConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("waypoints", "main"));
        keyAdd = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.waypoints.add", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        keyList = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.waypoints.list", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        ClientTickEvents.END_CLIENT_TICK.register(Waypoints::tick);
        HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR, Identifier.of("waypoints", "marks"), Waypoints::render);
    }
}
