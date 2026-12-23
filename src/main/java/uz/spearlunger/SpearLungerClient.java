package uz.spearlunger;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import uz.spearlunger.gui.ArrayListHud;

public class SpearLungerClient implements ClientModInitializer {
    public static KeyBinding keyHold;      // R - auto lunge (bosib turish yoki yoqish/o'chirish)
    public static KeyBinding keyTarget;    // X - eng yaqin o'yinchiga lunge + mace
    public static KeyBinding keySettings;  // O - ClickGUI menyusi
    public static KeyBinding keyToggle;    // modulni yoqish/o'chirish (tugma berilmagan)
    /** Anti-cheat: hamma modulni birdan to'xtatish / qaytarish. */
    public static KeyBinding keyStop;
    public static KeyBinding keyNextProfile;
    public static final KeyBinding[] keyProfiles = new KeyBinding[6];
    public static final LungeController CONTROLLER = new LungeController();

    @Override
    public void onInitializeClient() {
        Config.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("spearlunger", "main"));
        keyHold = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.spearlunger.hold", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, cat));
        keyTarget = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.spearlunger.target", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_X, cat));
        keySettings = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.spearlunger.settings", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_O, cat));
        keyToggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.spearlunger.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        keyNextProfile = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.spearlunger.nextprofile", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        for (int i = 0; i < keyProfiles.length; i++) {
            keyProfiles[i] = KeyBindingHelper.registerKeyBinding(
                    new KeyBinding("key.spearlunger.profile" + (i + 1), InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
            KeyCombo.own(keyProfiles[i]);
        }
        keyStop = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.spearlunger.stop", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        // birinchi bo'lib: oldingi tickda surilgan paketlarni yuboradi (boshqa modullardan oldin)
        ClientTickEvents.START_CLIENT_TICK.register(PacketGate::tick);
        ClientTickEvents.START_CLIENT_TICK.register(Guard::tick);
        ClientTickEvents.START_CLIENT_TICK.register(SmoothLook::tick);
        ClientTickEvents.START_CLIENT_TICK.register(TargetMotion::tick);
        ClientTickEvents.START_CLIENT_TICK.register(CONTROLLER::tick);
        ClientTickEvents.START_CLIENT_TICK.register(uz.spearlunger.gui.Modules::profileKeys);
        ClientTickEvents.END_CLIENT_TICK.register(InvHelper::tick);
        ClientTickEvents.END_CLIENT_TICK.register(SmoothLook::sent);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(
                c -> uz.spearlunger.gui.Modules.all());
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(Guard::quit);
        HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS,
                Identifier.of("spearlunger", "status"), SpearHud::render);
        HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS,
                Identifier.of("spearlunger", "arraylist"), ArrayListHud::render);
    }
}
