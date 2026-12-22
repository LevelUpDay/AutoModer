package uz.autocpvp;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class AutoCpvpClient implements ClientModInitializer {
    public static KeyBinding keyToggle;
    public static final CpvpController CONTROLLER = new CpvpController();

    @Override
    public void onInitializeClient() {
        CpvpConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("autocpvp", "main"));
        keyToggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.autocpvp.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        ClientTickEvents.START_CLIENT_TICK.register(CONTROLLER::tick);
        AttackEntityCallback.EVENT.register((p, w, hand, e, hit) -> {
            if (w.isClient() && e instanceof PlayerEntity t) CONTROLLER.onHit(t);
            return ActionResult.PASS;
        });
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of("autocpvp", "spots"), CrystalHud::render);
    }
}
