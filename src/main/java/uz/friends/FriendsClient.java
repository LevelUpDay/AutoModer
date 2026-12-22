package uz.friends;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class FriendsClient implements ClientModInitializer {
    public static KeyBinding keyAdd;

    @Override
    public void onInitializeClient() {
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("friends", "main"));
        keyAdd = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.friends.add", InputUtil.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_MIDDLE, cat));
        ClientTickEvents.START_CLIENT_TICK.register(Friends::tick);
        // zaryadlangan nayza yo'liga do'st kirib qolsa - qo'yib yuboramiz
        ClientTickEvents.START_CLIENT_TICK.register(c -> {
            if (c.player != null && c.player.isUsingItem() && c.interactionManager != null && Friends.blocksCharge(c)) {
                c.interactionManager.stopUsingItem(c.player);
            }
        });
    }
}
