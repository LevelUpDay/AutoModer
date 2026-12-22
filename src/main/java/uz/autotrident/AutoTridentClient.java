package uz.autotrident;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class AutoTridentClient implements ClientModInitializer {
    public static KeyBinding keyToggle, keyRiptide, keyThrow;
    public static final TridentController CONTROLLER = new TridentController();

    @Override
    public void onInitializeClient() {
        TridentConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("autotrident", "main"));
        keyToggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.autotrident.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        keyRiptide = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.autotrident.riptide", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, cat));
        keyThrow = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.autotrident.throw", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_N, cat));

        ClientTickEvents.START_CLIENT_TICK.register(CONTROLLER::tick);
        HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS,
                Identifier.of("autotrident", "status"), AutoTridentClient::renderHud);
    }

    private static void renderHud(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient c = MinecraftClient.getInstance();
        if (c.player == null || c.options.hudHidden) return;
        String line = CONTROLLER.hudLine(c);
        if (line == null) return;
        int x = ctx.getScaledWindowWidth() - c.textRenderer.getWidth(line) - 6;
        ctx.drawTextWithShadow(c.textRenderer, Text.literal(line), x, 162, 0xFFFFFFFF);
    }
}
