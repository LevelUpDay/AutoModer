package uz.waypoints;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Matrix3x2fStack;
import uz.spearlunger.Lang;
import uz.spearlunger.Projector;
import uz.waypoints.WaypointsConfig.Point;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Waypoints: saqlangan joylar ekranda nomi va masofasi bilan; o'lgan joy o'zi belgilanadi. */
public final class Waypoints {
    public static final int[] COLORS = {0xFF55FF55, 0xFF55AAFF, 0xFFFFD020, 0xFFFF5555, 0xFFFF70FF, 0xFFFFFFFF, 0xFFFF9030, 0xFF40E0D0};
    public static final int DEATH = 3;

    private static boolean dead = false;

    private Waypoints() {}

    /** Hozirgi server yoki dunyo. */
    public static String world(MinecraftClient c) {
        if (c.getServer() != null) return "sp:" + c.getServer().getSaveProperties().getLevelName();
        return c.getCurrentServerEntry() == null ? "?" : c.getCurrentServerEntry().address.toLowerCase(java.util.Locale.ROOT);
    }

    public static String dim(MinecraftClient c) { return c.world.getRegistryKey().getValue().toString(); }

    /** Shu serverdagi hamma belgilar: shu o'lchamdagilar oldin, keyin yaqinligi bo'yicha. */
    public static List<Point> here(MinecraftClient c) {
        String w = world(c), d = dim(c);
        List<Point> l = new ArrayList<>();
        for (Point q : WaypointsConfig.get().points) if (q.world.equals(w)) l.add(q);
        l.sort(Comparator.comparing((Point q) -> !q.dim.equals(d)).thenComparingDouble(q -> c.player.squaredDistanceTo(q.x + 0.5, q.y, q.z + 0.5)));
        return l;
    }

    public static Point create(MinecraftClient c) {
        Point q = new Point();
        int n = here(c).size();
        q.name = Lang.t("Joy ") + (n + 1);
        q.x = c.player.getBlockX();
        q.y = c.player.getBlockY();
        q.z = c.player.getBlockZ();
        q.dim = dim(c);
        q.world = world(c);
        q.color = n % COLORS.length;
        return q;
    }

    static void tick(MinecraftClient c) {
        WaypointsConfig cfg = WaypointsConfig.get();
        boolean add = false, list = false;
        while (WaypointsClient.keyAdd.wasPressed()) add = true;
        while (WaypointsClient.keyList.wasPressed()) list = true;
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null) return;   // o'lim holati qayta tirilguncha saqlanadi
        if (add && c.currentScreen == null) c.setScreen(new WaypointEditScreen(create(c), true, null));
        else if (list && c.currentScreen == null) c.setScreen(new WaypointsScreen(null));

        boolean now = p.isDead();
        if (now && !dead && cfg.enabled && cfg.death) {
            String w = world(c);
            cfg.points.removeIf(q -> q.death && q.world.equals(w));
            Point q = create(c);
            q.name = Lang.t("O'lgan joy");
            q.color = DEATH;
            q.death = true;
            cfg.points.add(q);
            WaypointsConfig.save();
        }
        dead = now;
        if (!now && cfg.enabled && cfg.deathClear) {
            String w = world(c), d = dim(c);
            if (cfg.points.removeIf(q -> q.death && q.world.equals(w) && q.dim.equals(d) && p.squaredDistanceTo(q.x + 0.5, q.y, q.z + 0.5) < 16)) {
                WaypointsConfig.save();
                p.sendMessage(Text.literal("§a" + Lang.t("O'lgan joyingizga yetib keldingiz")), true);
            }
        }
    }

    /** Belgining shu o'lchamdagi joyi; bu yerda ko'rinmasa null. */
    private static Vec3d at(Point q, String dim, WaypointsConfig cfg) {
        if (q.dim.equals(dim)) return new Vec3d(q.x + 0.5, q.y + 1.2, q.z + 0.5);
        if (!cfg.nether) return null;
        String over = World.OVERWORLD.getValue().toString(), hell = World.NETHER.getValue().toString();
        double k = q.dim.equals(over) && dim.equals(hell) ? 1 / 8.0 : q.dim.equals(hell) && dim.equals(over) ? 8 : 0;
        return k == 0 ? null : new Vec3d((q.x + 0.5) * k, q.y + 1.2, (q.z + 0.5) * k);
    }

    static void render(DrawContext ctx, RenderTickCounter counter) {
        MinecraftClient c = MinecraftClient.getInstance();
        WaypointsConfig cfg = WaypointsConfig.get();
        if (!cfg.enabled || c.player == null || c.world == null || c.options.hudHidden || cfg.points.isEmpty()) return;
        int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        Projector pr = Projector.create(c, counter.getTickProgress(true), w, h);
        String dim = dim(c);
        List<Point> l = here(c);
        for (int i = l.size() - 1; i >= 0; i--) {   // yaqini ustida
            Point q = l.get(i);
            Vec3d at = q.visible ? at(q, dim, cfg) : null;
            if (at == null) continue;
            double d = at.distanceTo(c.player.getEyePos());
            if (cfg.maxDistance > 0 && d > cfg.maxDistance || d < 2) continue;
            double[] s = pr.project(at);
            if (s == null || s[0] < -60 || s[0] > w + 60 || s[1] < -20 || s[1] > h + 20) continue;
            mark(ctx, c, cfg, q, s, d, Math.hypot(s[0] - w / 2.0, s[1] - h / 2.0) < 24);
        }
    }

    /** Uzoqdan faqat belgi va masofa; pritsel ustiga kelganda nomi to'q ko'rinadi. */
    private static void mark(DrawContext ctx, MinecraftClient c, WaypointsConfig cfg, Point q, double[] s, double d, boolean aimed) {
        int color = COLORS[Math.floorMod(q.color, COLORS.length)];
        float k = MathHelper.clamp(cfg.scale, 50, 300) / 100f * (aimed ? 1f : 0.8f);
        String dist = d < 1000 ? Math.round(d) + " m" : String.format("%.1f km", d / 1000);
        String t = q.name + " §7" + dist;
        int tw = c.textRenderer.getWidth(t);
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.translate((float) s[0], (float) s[1]);
        m.scale(k, k);
        for (int i = 0; i < 5; i++) ctx.fill(-i, -4 + i, i + 1, -3 + i, color);     // romb
        for (int i = 0; i < 4; i++) ctx.fill(i - 3, 1 + i, 4 - i, 2 + i, color);
        ctx.fill(-tw / 2 - 3, 8, tw / 2 + 3, 19, aimed ? 0xC0101014 : 0x60101014);
        ctx.drawTextWithShadow(c.textRenderer, t, -tw / 2, 10, color);
        m.popMatrix();
    }
}
