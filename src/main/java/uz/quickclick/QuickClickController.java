package uz.quickclick;

import uz.spearlunger.Lang;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import uz.playerchase.PlayerChaseClient;
import uz.spearlunger.Grip;
import uz.spearlunger.InvHelper;
import uz.spearlunger.SmoothLook;
import uz.spearlunger.SpearLungerClient;
import uz.spearlunger.mixin.MinecraftClientAccessor;

/**
 * Bosish ushlanadi (MinecraftClientMixin) va o'rniga: narsa qo'lga olinadi (inventardan bo'lsa E bilan), bir necha tick
 * turadi, vanilla yo'li bilan ishlatiladi va avvalgi slotga qaytiladi.
 */
public class QuickClickController {
    private enum Step { IDLE, HOLD, EAT, AFTER, RELEASE }

    private final Grip grip = new Grip();
    private Step step = Step.IDLE;
    private Bind.Act act;
    private int ticks = 0, eatCount = 0;
    private float backPitch;
    private boolean turnedDown = false, jumped = false;
    /** Shu bosishning o'zi hali qo'yib yuborilmagan - vanilla takrorlamasin. */
    private boolean latchRight = false, latchLeft = false;
    /** Ishlatishni hozir o'zimiz chaqiryapmiz. */
    private boolean own = false;

    // ------------------------------------------------------------ bosish (mixin)
    /** true = vanilla ishlatishi (o'ng tugma) bekor. */
    public boolean onUse(MinecraftClient c) {
        if (own || step == Step.EAT) return false;
        if (latchRight || step != Step.IDLE) return true;
        return latchRight = trigger(c, true);
    }

    /** true = vanilla zarbasi (chap tugma) bekor. */
    public boolean onAttack(MinecraftClient c) {
        if (own) return false;
        if (step != Step.IDLE) return true;
        return latchLeft = trigger(c, false);
    }

    /** true = blok qazish bekor. */
    public boolean onBreaking() {
        return !own && (latchLeft || step != Step.IDLE);
    }

    private boolean trigger(MinecraftClient c, boolean right) {
        QuickClickConfig cfg = QuickClickConfig.get();
        ClientPlayerEntity p = c.player;
        if (!cfg.enabled || p == null || c.currentScreen != null || p.isSpectator() || p.hasVehicle() || p.isUsingItem()
                || uz.autopvp.PvpConfig.get().enabled || PlayerChaseClient.CONTROLLER.busy() || SpearLungerClient.CONTROLLER.targeting()) return false;
        Bind b = null;
        for (Bind x : Bind.ALL) {   // GLIDING jadval tartibidan qat'i nazar ustun
            if (x.right() == right && cfg.has(x) && x.held().matches(p) && (b == null || x.held() == Bind.Held.GLIDING)) b = x;
        }
        if (b == null || vanillaNeeded(c, p, b)) return false;
        act = b.act();
        if (act.kind == Bind.Kind.LUNGE) {
            SpearLungerClient.CONTROLLER.once();
            return true;
        }
        int slot = Grip.find(p, s -> act.score(p, s), true);
        if (slot < 0) {
            p.sendMessage(Text.literal("§eQuick Click: " + Lang.t(act.title) + Lang.t(" yo'q")), true);
            return false;
        }
        if (p.getItemCooldownManager().isCoolingDown(p.getInventory().getStack(slot))) return true;
        grip.begin(p);
        backPitch = p.getPitch();
        turnedDown = false;
        set(Step.HOLD);
        return true;
    }

    /** Odatdagi bosish kerak bo'lgan joylar: chap - dushman/blok urish, o'ng - sandiq, eshik va h.k. */
    private static boolean vanillaNeeded(MinecraftClient c, ClientPlayerEntity p, Bind b) {
        HitResult h = c.crosshairTarget;
        if (h == null) return false;
        if (!b.right()) return b.held().weapon() && h.getType() != HitResult.Type.MISS || h.getType() == HitResult.Type.ENTITY;
        if (b.held() == Bind.Held.CRYSTAL && h.getType() != HitResult.Type.MISS) return true;
        if (!(h instanceof BlockHitResult bh) || h.getType() != HitResult.Type.BLOCK || p.isSneaking()) return false;
        BlockState s = c.world.getBlockState(bh.getBlockPos());
        return s.hasBlockEntity() || s.createScreenHandlerFactory(c.world, bh.getBlockPos()) != null
                || s.isIn(BlockTags.DOORS) || s.isIn(BlockTags.TRAPDOORS) || s.isIn(BlockTags.FENCE_GATES)
                || s.isIn(BlockTags.BUTTONS) || s.isOf(Blocks.LEVER);
    }

    // ------------------------------------------------------------ tick
    private void set(Step s) {
        step = s;
        ticks = 0;
    }

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        QuickClickConfig cfg = QuickClickConfig.get();
        if (p == null || c.interactionManager == null || !p.isAlive()) {
            if (step == Step.EAT) c.options.useKey.setPressed(false);
            step = Step.IDLE;
            grip.clear();
            latchLeft = latchRight = false;
            return;
        }
        while (QuickClickClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            QuickClickConfig.save();
            p.sendMessage(Text.literal(cfg.enabled ? "§aQuick Click: ON" : "§cQuick Click: OFF"), true);
        }
        if (jumped) {
            c.options.jumpKey.setPressed(false);
            jumped = false;
        }
        grip.tick();
        ticks++;
        if (step == Step.IDLE || step == Step.RELEASE) {
            if (c.currentScreen == null && !c.options.useKey.isPressed()) latchRight = false;
            if (c.currentScreen == null && !c.options.attackKey.isPressed()) latchLeft = false;
        }
        if (InvHelper.screenOpen(c)) return;
        switch (step) {
            case HOLD -> hold(c, p, cfg);
            case EAT -> eat(c, p);
            case AFTER -> {
                boolean back = !turnedDown || lookBack(p);
                if (ticks >= cfg.returnDelay && (back || ticks > 15)) set(Step.RELEASE);
            }
            case RELEASE -> {
                if (grip.release(c, p)) set(Step.IDLE);
            }
            default -> { }
        }
    }

    private void hold(MinecraftClient c, ClientPlayerEntity p, QuickClickConfig cfg) {
        if (ticks > 40) {   // topilmadi / inventar ochilmadi
            set(Step.RELEASE);
            return;
        }
        boolean ready = grip.hold(c, p, s -> act.score(p, s), Math.max(1, cfg.useDelay));
        if (act.kind == Bind.Kind.FEET) {
            turnedDown = true;
            SmoothLook.towards(p, p.getYaw(), 89f, 45f);
            if (p.getPitch() < 80) return;
        }
        if (!ready) return;
        MinecraftClientAccessor acc = (MinecraftClientAccessor) c;
        own = true;
        try {
            switch (act.kind) {
                case USE -> acc.quickclick$doItemUse();
                case FEET -> {
                    if (act == Bind.Act.WIND_JUMP && p.isOnGround()) {
                        c.options.jumpKey.setPressed(true);
                        jumped = true;
                    }
                    acc.quickclick$doItemUse();
                }
                case HIT -> acc.quickclick$doAttack();
                case OFFHAND -> p.networkHandler.sendPacket(new PlayerActionC2SPacket(
                        PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ORIGIN, Direction.DOWN));
                case EAT -> {
                    eatCount = p.getMainHandStack().getCount();
                    c.options.useKey.setPressed(true);
                    set(Step.EAT);
                    return;
                }
                default -> { }
            }
        } finally {
            own = false;
        }
        set(Step.AFTER);
    }

    /** Bitta yeyilguncha o'ng tugma bosib turiladi. */
    private void eat(MinecraftClient c, ClientPlayerEntity p) {
        ItemStack s = p.getMainHandStack();
        boolean done = act.score(p, s) == 0 || s.getCount() < eatCount || ticks > 60 || (ticks > 8 && !p.isUsingItem());
        c.options.useKey.setPressed(!done);
        if (!done) return;
        latchRight = true;
        set(Step.AFTER);
    }

    private boolean lookBack(ClientPlayerEntity p) {
        if (Math.abs(p.getPitch() - backPitch) < 2) return true;
        SmoothLook.towards(p, p.getYaw(), backPitch, 40f);
        return false;
    }
}
