package uz.norender;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.fog.FogData;
import net.minecraft.client.util.InputUtil;
import net.minecraft.particle.ParticleType;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.Set;

public class NoRenderClient implements ClientModInitializer {
    public static KeyBinding keyToggle;

    @Override
    public void onInitializeClient() {
        NoRenderConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("norender", "main"));
        keyToggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.norender.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        ModelLoadingPlugin.register(ctx -> ctx.modifyBlockModelAfterBake().register((model, context) ->
                context.state().getBlock() instanceof AbstractFireBlock ? new FireModel(model) : model));
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            refreshFire(c);
            while (keyToggle.wasPressed()) {
                NoRenderConfig cfg = NoRenderConfig.get();
                cfg.enabled = !cfg.enabled;
                NoRenderConfig.save();
                if (c.player != null) c.player.sendMessage(Text.literal(cfg.enabled ? "§aNoRender: ON" : "§cNoRender: OFF"), true);
            }
        });
    }

    private static int builtFire = -1, wantedFire = -1, stableTicks = 0;

    /** Yerdagi olov chunk ichida "qotirilgan" - sozlama o'zgarsa chunk'lar qayta yig'iladi (surish tugagach, bir marta). */
    private static void refreshFire(MinecraftClient c) {
        int mode = NoRenderConfig.mode(NoRenderConfig.get().blockFire);
        int now = mode * 1000 + (mode == NoRenderConfig.SMALL ? NoRenderConfig.get().fireSize : 0);
        if (c.world == null) {
            builtFire = wantedFire = now;
            return;
        }
        stableTicks = now == wantedFire ? stableTicks + 1 : 0;
        wantedFire = now;
        if (now == builtFire || stableTicks < 8) return;
        builtFire = now;
        c.worldRenderer.reload();
    }

    /** Tumanni ko'rinmas qiladi: muhit tumani ko'rish masofasidan tashqariga suriladi. */
    public static void clearFog(FogData data, float viewDistance) {
        data.environmentalStart = viewDistance * 4;
        data.environmentalEnd = viewDistance * 5;
        data.skyEnd = Math.max(data.skyEnd, viewDistance);
        data.cloudEnd = Math.max(data.cloudEnd, viewDistance * 4);
    }

    private static final Set<ParticleType<?>> WATER = Set.of(ParticleTypes.BUBBLE, ParticleTypes.BUBBLE_POP,
            ParticleTypes.BUBBLE_COLUMN_UP, ParticleTypes.CURRENT_DOWN, ParticleTypes.UNDERWATER, ParticleTypes.SPLASH,
            ParticleTypes.DRIPPING_WATER, ParticleTypes.FALLING_WATER, ParticleTypes.DRIPPING_DRIPSTONE_WATER,
            ParticleTypes.FALLING_DRIPSTONE_WATER);
    private static final Set<ParticleType<?>> LAVA = Set.of(ParticleTypes.LAVA, ParticleTypes.DRIPPING_LAVA,
            ParticleTypes.FALLING_LAVA, ParticleTypes.LANDING_LAVA, ParticleTypes.DRIPPING_DRIPSTONE_LAVA,
            ParticleTypes.FALLING_DRIPSTONE_LAVA);
    private static final Set<ParticleType<?>> EXPLOSION = Set.of(ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER,
            ParticleTypes.POOF);
    private static final Set<ParticleType<?>> SMOKE = Set.of(ParticleTypes.SMOKE, ParticleTypes.LARGE_SMOKE,
            ParticleTypes.WHITE_SMOKE, ParticleTypes.CAMPFIRE_COSY_SMOKE, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE);
    private static final Set<ParticleType<?>> WIND = Set.of(ParticleTypes.GUST, ParticleTypes.SMALL_GUST,
            ParticleTypes.GUST_EMITTER_LARGE, ParticleTypes.GUST_EMITTER_SMALL);
    private static final Set<ParticleType<?>> FIREWORK = Set.of(ParticleTypes.FIREWORK, ParticleTypes.FLASH);
    private static final Set<ParticleType<?>> POTION = Set.of(ParticleTypes.ENTITY_EFFECT, ParticleTypes.EFFECT,
            ParticleTypes.INSTANT_EFFECT);

    /** Shu zarracha chizilmasinmi? */
    public static boolean hidden(ParticleType<?> type, double x, double y, double z) {
        NoRenderConfig cfg = NoRenderConfig.get();
        if (!cfg.enabled) return false;
        if (cfg.waterParticles && WATER.contains(type)) return true;
        if (cfg.lavaParticles && LAVA.contains(type)) return true;
        if (cfg.explosions && EXPLOSION.contains(type)) return true;
        if (cfg.smoke && SMOKE.contains(type)) return true;
        if (cfg.wind && WIND.contains(type)) return true;
        if (cfg.fireworks && FIREWORK.contains(type)) return true;
        if (cfg.weather && type == ParticleTypes.RAIN) return true;
        if (cfg.totemParticles && type == ParticleTypes.TOTEM_OF_UNDYING) return true;
        if (cfg.elderGuardian && type == ParticleTypes.ELDER_GUARDIAN) return true;
        int potion = NoRenderConfig.mode(cfg.potionParticles);
        if (potion == 0 || !POTION.contains(type)) return false;
        if (potion == 2) return true;
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        return p != null && p.getBoundingBox().expand(0.5).contains(x, y, z);
    }
}
