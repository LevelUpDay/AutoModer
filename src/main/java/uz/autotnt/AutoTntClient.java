package uz.autotnt;

import uz.friends.FriendsConfig;
import uz.friends.Friends;
import uz.spearlunger.Lang;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class AutoTntClient implements ClientModInitializer {
    public static KeyBinding keySettings;  // P - sozlamalar
    public static KeyBinding keyProfile;   // V - profilni almashtirish
    public static KeyBinding keyToggle;    // modulni yoqish/o'chirish (tugma berilmagan)
    public static KeyBinding keyTarget;    // yaqindagi o'yinchi oyog'iga TNT minecart (tugma berilmagan)
    public static final TntController CONTROLLER = new TntController();

    @Override
    public void onInitializeClient() {
        AutoTntConfig.load();
        FriendsConfig.load(AutoTntConfig.get().friends);
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("autotnt", "main"));
        keySettings = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.autotnt.settings", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_P, cat));
        keyProfile = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.autotnt.profile", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, cat));
        keyToggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.autotnt.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));

        keyTarget = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.autotnt.target", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));

        ClientTickEvents.START_CLIENT_TICK.register(CONTROLLER::tick);
        UseBlockCallback.EVENT.register(CONTROLLER::onUseBlock);

        HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS,
                Identifier.of("autotnt", "status"), TntHud::render);

        // /tntfriend add|remove|list
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommandManager.literal("tntfriend")
                        .then(ClientCommandManager.literal("add")
                                .then(ClientCommandManager.argument("name", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String n = StringArgumentType.getString(ctx, "name");
                                            Friends.add(n);
                                            ctx.getSource().sendFeedback(Text.literal(Lang.t("§aDo'st qo'shildi: ") + n));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("remove")
                                .then(ClientCommandManager.argument("name", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String n = StringArgumentType.getString(ctx, "name");
                                            Friends.remove(n);
                                            ctx.getSource().sendFeedback(Text.literal(Lang.t("§eDo'st o'chirildi: ") + n));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("list")
                                .executes(ctx -> {
                                    ctx.getSource().sendFeedback(Text.literal(Lang.t("§7Do'stlar: ")
                                            + (FriendsConfig.get().names.isEmpty() ? Lang.t("(yo'q)") : String.join(", ", FriendsConfig.get().names))));
                                    return 1;
                                }))));
    }
}
