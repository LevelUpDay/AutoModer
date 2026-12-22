package uz.armorhud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix3x2fStack;
import uz.spearlunger.Lang;

/** Armor HUD: ekran burchagida 4 ta slot - kiyilgan zirh va u necha foiz qolgani. */
public final class ArmorHud {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Identifier[] EMPTY = {Identifier.ofVanilla("container/slot/helmet"), Identifier.ofVanilla("container/slot/chestplate"),
            Identifier.ofVanilla("container/slot/leggings"), Identifier.ofVanilla("container/slot/boots")};
    private static final int CELL = 20, LABEL = 7;
    /** Shu zirh haqida ogohlantirilganmi. */
    private static final boolean[] warned = new boolean[4];

    private ArmorHud() {}

    static int percent(ItemStack s) {
        return s.isDamageable() ? MathHelper.clamp((int) Math.ceil((s.getMaxDamage() - s.getDamage()) * 100.0 / s.getMaxDamage()), 0, 100) : 100;
    }

    static void tick(MinecraftClient c) {
        ArmorHudConfig cfg = ArmorHudConfig.get();
        while (ArmorHudClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            ArmorHudConfig.save();
        }
        if (c.player == null) return;
        for (int i = 0; i < 4; i++) {
            ItemStack s = c.player.getEquippedStack(SLOTS[i]);
            boolean low = cfg.enabled && cfg.warnAt > 0 && !s.isEmpty() && percent(s) <= cfg.warnAt;
            if (low && !warned[i]) {
                c.player.sendMessage(Text.literal("§c" + s.getName().getString() + ": §f" + percent(s) + "% " + Lang.t("qoldi")), true);
                if (cfg.sound) c.player.playSound(SoundEvents.BLOCK_ANVIL_LAND, 0.4f, 1.6f);
            }
            warned[i] = low;
        }
    }

    static void render(DrawContext ctx, RenderTickCounter counter) {
        MinecraftClient c = MinecraftClient.getInstance();
        ArmorHudConfig cfg = ArmorHudConfig.get();
        if (!cfg.enabled || c.player == null || c.options.hudHidden || c.player.isSpectator()) return;
        float scale = MathHelper.clamp(cfg.scale, 50, 300) / 100f;
        int cell = CELL + (cfg.vertical && cfg.percent ? LABEL : 0);
        int w = cfg.vertical ? CELL : CELL * 4, h = (cfg.vertical ? cell * 4 : CELL + (cfg.percent ? LABEL : 0));
        boolean right = cfg.position >= 2, top = (cfg.position & 1) == 1;
        // yuqori chapda Auto TNT yozuvi, yuqori o'ngda Spear Lunger holati; pastda - ochiq chatning yozish qatori
        int up = 28, down = c.currentScreen instanceof ChatScreen ? 17 : 3;
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(right ? ctx.getScaledWindowWidth() - 3 - w * scale : 3, top ? up : ctx.getScaledWindowHeight() - down - h * scale);
        m.scale(scale, scale);
        for (int i = 0; i < 4; i++) {
            slot(ctx, c, cfg, c.player.getEquippedStack(SLOTS[i]), i, cfg.vertical ? 0 : i * CELL, cfg.vertical ? i * cell : 0);
        }
        m.popMatrix();
    }

    private static void slot(DrawContext ctx, MinecraftClient c, ArmorHudConfig cfg, ItemStack s, int i, int x, int y) {
        int label = cfg.percent ? LABEL : 0;
        int pc = s.isEmpty() ? 0 : percent(s);
        boolean low = !s.isEmpty() && pc <= cfg.warnAt;
        int color = MathHelper.hsvToRgb(pc / 300f, 0.85f, 1f) | 0xFF000000;   // qizil -> sariq -> yashil
        int back = low && System.currentTimeMillis() / 400 % 2 == 0 ? 0xA0B01818 : 0x90101014;
        ctx.fill(x, y + label, x + CELL - 1, y + label + CELL - 1, back);
        ctx.drawStrokedRectangle(x, y + label, CELL - 1, CELL - 1, s.isEmpty() ? 0x60FFFFFF : color);
        if (s.isEmpty()) {
            ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, EMPTY[i], x + 2, y + label + 2, 16, 16, 0.6f);
            return;
        }
        ctx.drawItem(s, x + 1, y + label + 1);
        ctx.drawStackOverlay(c.textRenderer, s, x + 1, y + label + 1);
        if (!cfg.percent || !s.isDamageable()) return;
        String t = pc + "%";
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(x + (CELL - 1) / 2f, y + 1);
        m.scale(0.65f, 0.65f);
        ctx.drawTextWithShadow(c.textRenderer, t, -c.textRenderer.getWidth(t) / 2, 0, color);
        m.popMatrix();
    }
}
