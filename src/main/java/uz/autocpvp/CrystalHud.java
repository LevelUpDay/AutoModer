package uz.autocpvp;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.math.Vec3d;
import uz.autocpvp.CpvpController.Spot;
import uz.spearlunger.Projector;

import java.util.List;

/** Eng ko'p zarar beradigan crystal joylarini ekranda belgilaydi: yashil - eng yaxshisi. */
final class CrystalHud {
    private CrystalHud() {}

    static void render(DrawContext ctx, RenderTickCounter counter) {
        MinecraftClient c = MinecraftClient.getInstance();
        List<Spot> spots = AutoCpvpClient.CONTROLLER.shown();
        if (c.player == null || c.options.hudHidden || spots.isEmpty()) return;
        Projector pr = Projector.create(c, counter.getTickProgress(true), ctx.getScaledWindowWidth(),
                ctx.getScaledWindowHeight());
        for (int i = 0; i < spots.size(); i++) {
            Spot s = spots.get(i);
            int color = i == 0 ? 0xFF33FF66 : 0xC0FFDD33;
            double y = s.pos().getY() + 1.01;
            double x0 = s.pos().getX(), z0 = s.pos().getZ();
            // blokning yuqori yuzasi chegarasi (nuqtalar bilan)
            for (int k = 0; k <= 10; k++) {
                double t = k / 10.0;
                dot(ctx, pr, new Vec3d(x0 + t, y, z0), color);
                dot(ctx, pr, new Vec3d(x0 + t, y, z0 + 1), color);
                dot(ctx, pr, new Vec3d(x0, y, z0 + t), color);
                dot(ctx, pr, new Vec3d(x0 + 1, y, z0 + t), color);
            }
            if (i == 0) {
                for (double a = 0.2; a < 0.85; a += 0.2) {
                    for (double b = 0.2; b < 0.85; b += 0.2) dot(ctx, pr, new Vec3d(x0 + a, y, z0 + b), 0x6033FF66);
                }
            }
            double[] top = pr.project(new Vec3d(x0 + 0.5, y + 0.6, z0 + 0.5));
            if (top == null) continue;
            String label = String.format("§c%.1f §7/ §a%.1f", s.enemy(), s.self());
            int tw = c.textRenderer.getWidth(label);
            ctx.fill((int) top[0] - tw / 2 - 2, (int) top[1] - 10, (int) top[0] + tw / 2 + 2, (int) top[1], 0x90000000);
            ctx.drawTextWithShadow(c.textRenderer, label, (int) top[0] - tw / 2, (int) top[1] - 9, 0xFFFFFFFF);
        }
        String targetName = AutoCpvpClient.CONTROLLER.targetName();
        if (targetName != null) {
            String line = "§dCrystal: §f" + targetName + " §7(§c" + String.format("%.1f", spots.get(0).enemy()) + "§7)";
            ctx.drawTextWithShadow(c.textRenderer, line,
                    ctx.getScaledWindowWidth() / 2 - c.textRenderer.getWidth(line) / 2,
                    ctx.getScaledWindowHeight() / 2 + 14, 0xFFFFFFFF);
        }
    }

    private static void dot(DrawContext ctx, Projector pr, Vec3d v, int color) {
        double[] s = pr.project(v);
        if (s != null) ctx.fill((int) s[0] - 1, (int) s[1] - 1, (int) s[0] + 1, (int) s[1] + 1, color);
    }
}
