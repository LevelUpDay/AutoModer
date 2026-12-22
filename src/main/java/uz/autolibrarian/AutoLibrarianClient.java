package uz.autolibrarian;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class AutoLibrarianClient implements ClientModInitializer {
    public static KeyBinding keyToggle;
    public static final LibrarianController CONTROLLER = new LibrarianController();

    @Override
    public void onInitializeClient() {
        LibrarianConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("autolibrarian", "main"));
        keyToggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.autolibrarian.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        ClientTickEvents.START_CLIENT_TICK.register(CONTROLLER::tick);
        HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, Identifier.of("autolibrarian", "status"), (ctx, t) -> {
            MinecraftClient c = MinecraftClient.getInstance();
            String line = c.player == null || c.options.hudHidden ? null : CONTROLLER.hudLine();
            if (line == null) return;
            ctx.drawTextWithShadow(c.textRenderer, Text.literal(line),
                    (ctx.getScaledWindowWidth() - c.textRenderer.getWidth(line)) / 2, ctx.getScaledWindowHeight() / 2 + 26, 0xFFFFFFFF);
        });
    }
}
