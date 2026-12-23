package uz.fastplace;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import org.lwjgl.glfw.GLFW;
import uz.spearlunger.mixin.MinecraftClientAccessor;
import uz.spearlunger.InvHelper;

/**
 * Fast Place: o'ng tugmani bosib turganda bloklar vanilla'dagi 4 tick o'rniga har 1..4 tickda qo'yiladi,
 * xohlasangiz bir tickda bir nechta (wind charge bilan tepaga ko'tarilish, bedwars ko'prik).
 */
public class FastPlaceClient implements ClientModInitializer {
    /** Vanilla doItemUse() dan keyin qo'yadigan kechikish. */
    private static final int VANILLA_COOLDOWN = 4;
    public static KeyBinding keyToggle;
    private static boolean wasEnabled = false;
    private static final ItemStack WIND = new ItemStack(Items.WIND_CHARGE);
    /** Oxirgi wind charge ishlatilgan payt (o'yinchi yoshi, tick). */
    private static int windAt = -1000;
    private static boolean windCooling = false;

    @Override
    public void onInitializeClient() {
        FastPlaceConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("fastplace", "main"));
        keyToggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.fastplace.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        // vanilla shu tickda ishlatib bo'lgach (handleInputEvents) ishlaymiz
        ClientTickEvents.END_CLIENT_TICK.register(FastPlaceClient::tick);
    }

    private static void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null || c.interactionManager == null) return;
        if (p.getItemCooldownManager().isCoolingDown(WIND)) {   // wind charge hozirgina otildi
            if (!windCooling) windAt = p.age;
            windCooling = true;
        } else windCooling = false;
        FastPlaceConfig cfg = FastPlaceConfig.get();
        while (keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            FastPlaceConfig.save();
            p.sendMessage(Text.literal(cfg.enabled ? "§aFast Place: ON" : "§cFast Place: OFF"), true);
        }
        if (wasEnabled && !cfg.enabled) {
            // o'chirilgan zahoti: pasaytirib qo'ygan cooldown qolib ketmasin (bo'lmasa o'chirgandan keyin ham
            // bitta-ikki qo'yish hali ham tez chiqib ketadi - ClickGUI'dan ham, tugmadan ham o'chirilganda ishlaydi)
            MinecraftClientAccessor acc0 = (MinecraftClientAccessor) c;
            if (acc0.fastplace$getItemUseCooldown() < VANILLA_COOLDOWN) acc0.fastplace$setItemUseCooldown(VANILLA_COOLDOWN);
        }
        wasEnabled = cfg.enabled;
        if (!cfg.enabled || InvHelper.screenOpen(c) || !c.options.useKey.isPressed() || p.isUsingItem()) return;
        Hand hand = blockHand(p, cfg);
        if (hand == null || !allowed(p, cfg) || opens(c, p)) return;

        MinecraftClientAccessor acc = (MinecraftClientAccessor) c;
        // vanilla aynan shu tickda ishlatdi (kechikishni 4 ga qo'ydi)
        if (acc.fastplace$getItemUseCooldown() != VANILLA_COOLDOWN) return;

        boolean risky = !uz.spearlunger.Config.get().ac().blockRisky;   // Anti-cheat: bir tickda bitta, orasi kamida 2 tick
        for (int i = 1; i < (risky ? Math.max(1, cfg.perTick) : 1); i++) {
            HitResult hr = p.raycast(p.getBlockInteractionRange(), 1.0f, false);
            if (hr.getType() != HitResult.Type.BLOCK || !fast(p.getStackInHand(hand), cfg)) break;
            ActionResult r = c.interactionManager.interactBlock(p, hand, (BlockHitResult) hr);
            if (!r.isAccepted()) break;
            p.swingHand(hand);
        }
        acc.fastplace$setItemUseCooldown(Math.max(risky ? 1 : 2, Math.min(VANILLA_COOLDOWN, cfg.delay)));
    }

    /** Blokmi va ro'yxatda o'chirilmaganmi. */
    private static boolean fast(ItemStack s, FastPlaceConfig cfg) {
        return s.getItem() instanceof BlockItem && !cfg.off.contains(Registries.ITEM.getId(s.getItem()).toString());
    }

    private static Hand blockHand(ClientPlayerEntity p, FastPlaceConfig cfg) {
        ItemStack main = p.getMainHandStack();
        if (main.getItem() instanceof BlockItem) return fast(main, cfg) ? Hand.MAIN_HAND : null;
        // o'ng qo'ldagi narsaning o'zi ishlatilsa (wind charge, pearl, paqir...) u tezlashmasin
        boolean idle = main.isEmpty() || main.contains(DataComponentTypes.WEAPON) || main.contains(DataComponentTypes.TOOL);
        return idle && fast(p.getOffHandStack(), cfg) ? Hand.OFF_HAND : null;
    }

    private static boolean allowed(ClientPlayerEntity p, FastPlaceConfig cfg) {
        return switch (cfg.when) {
            case 1 -> !p.isOnGround();
            case 2 -> p.age - windAt >= 0 && p.age - windAt < 100;
            default -> true;
        };
    }

    /** Eshik, tugma, sandiq kabi bosiladigan blokka qaralyapti - tez-tez ochib-yopib yubormaymiz. */
    private static boolean opens(MinecraftClient c, ClientPlayerEntity p) {
        if (p.isSneaking() || !(c.crosshairTarget instanceof BlockHitResult h) || h.getType() != HitResult.Type.BLOCK) return false;
        BlockState s = c.world.getBlockState(h.getBlockPos());
        return s.createScreenHandlerFactory(c.world, h.getBlockPos()) != null || s.isIn(BlockTags.DOORS) || s.isIn(BlockTags.TRAPDOORS)
                || s.isIn(BlockTags.FENCE_GATES) || s.isIn(BlockTags.BUTTONS) || s.isOf(Blocks.LEVER);
    }
}
