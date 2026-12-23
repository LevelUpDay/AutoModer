package uz.autotnt;

import uz.spearlunger.Lang;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.text.Text;

import java.util.function.Predicate;

public class TntHud {
    public static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient c = MinecraftClient.getInstance();
        ClientPlayerEntity p = c.player;
        AutoTntConfig cfg = AutoTntConfig.get();
        if (p == null || c.options.hudHidden || !cfg.hud || !cfg.enabled) return;
        int rails = count(p, s -> s.isIn(ItemTags.RAILS)), carts = count(p, s -> s.isOf(Items.TNT_MINECART));
        if (rails + carts == 0) return;   // TNT to'plami yo'q - ekran band bo'lmasin
        int x = 6, y = 6;
        String fire = AutoTntClient.CONTROLLER.ready(p);
        line(ctx, c, Lang.t("§6Auto TNT §7| Profil ") + (cfg.active + 1) + " §7| " + num(rails) + " rail §7| " + num(carts) + " cart", x, y);
        y += 10;
        line(ctx, c, Lang.t("§7Yoqish: ") + (fire == null ? Lang.t("§cyo'q") : "§a" + Lang.t(fire)), x, y);
        String pv = AutoTntClient.CONTROLLER.preview(c);
        if (pv != null) {
            y += 10;
            line(ctx, c, pv, x, y);
        }
    }

    private static void line(DrawContext ctx, MinecraftClient c, String s, int x, int y) {
        ctx.drawTextWithShadow(c.textRenderer, Text.literal(s), x, y, 0xFFFFFFFF);
    }

    private static String num(int n) { return (n > 0 ? "§a" : "§c") + n; }

    private static int count(ClientPlayerEntity p, Predicate<ItemStack> item) {
        int n = 0;
        for (int i = 0; i < 36; i++) if (item.test(p.getInventory().getStack(i))) n += p.getInventory().getStack(i).getCount();
        return n;
    }
}
