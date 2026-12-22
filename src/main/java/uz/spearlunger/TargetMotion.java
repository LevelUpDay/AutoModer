package uz.spearlunger;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.HashMap;
import java.util.Map;

/**
 * Nishon t tickdan keyin qayerda bo'ladi. Ekrandagi o'yinchi serverdagidan orqada (silliqlash 3 tick + ping), shuning
 * uchun serverdan kelgan oxirgi haqiqiy joylar eslab qolinadi va tezlik bir necha tick bo'yicha o'rtacha olinadi.
 */
public final class TargetMotion {
    private static final int SIZE = 256;

    private static final class Track {
        final Vec3d[] pos = new Vec3d[SIZE];
        int count = 0;
        long seen = 0;

        void add(Vec3d v) { pos[count++ % SIZE] = v; }

        Vec3d back(int n) { return pos[Math.floorMod(count - 1 - n, SIZE)]; }

        int size() { return Math.min(count, SIZE); }
    }

    private static final Map<Integer, Track> tracks = new HashMap<>();
    private static ClientWorld world = null;
    private static long now = 0;

    private TargetMotion() {}

    /** START_CLIENT_TICK. */
    public static void tick(MinecraftClient c) {
        if (c.world == null || c.player == null || c.world != world) {
            tracks.clear();
            world = c.world;
        }
        if (c.world == null || c.player == null || c.isPaused()) return;
        now++;
        for (Entity e : c.world.getEntities()) {
            if (e == c.player || !(e instanceof PlayerEntity || e instanceof Monster)) continue;
            Track t = tracks.computeIfAbsent(e.getId(), k -> new Track());
            Vec3d v = serverPos(e);
            if (t.count > 0 && t.back(0).distanceTo(v) > 8) t.count = 0;   // teleport - eski tezlik yaramaydi
            t.add(v);
            t.seen = now;
        }
        if (now % 100 == 0) tracks.values().removeIf(t -> now - t.seen > 100);
    }

    /** Serverdan kelgan oxirgi joy (ekrandagi silliqlangani emas). */
    public static Vec3d serverPos(Entity e) {
        return e.getInterpolator() != null ? e.getInterpolator().getLerpedPos() : e.getEntityPos();
    }

    /** Oxirgi "window" tickdagi o'rtacha tezlik (blok/tick). */
    public static Vec3d velocity(Entity e, int window) {
        Track t = tracks.get(e.getId());
        if (t == null || t.size() < 3) return Vec3d.ZERO;
        int n = Math.min(window, t.size() - 1);
        return t.back(0).subtract(t.back(n)).multiply(1.0 / n);
    }

    /**
     * Ko'rib turganimiz necha tick eski bo'lib qoladi, amalimiz serverga yetganda: ping (borib-kelish) + 2 tick -
     * server o'yinchi joyini 2 tickda bir yuboradi, paketlar ikkala tomonda ham keyingi tickni kutadi (o'lchangan).
     */
    public static double latency(MinecraftClient c) {
        return ping(c) + 2;
    }

    /** Ping (borib-kelish) tickda. */
    public static double ping(MinecraftClient c) {
        PlayerListEntry en = c.player == null || c.getNetworkHandler() == null ? null
                : c.getNetworkHandler().getPlayerListEntry(c.player.getUuid());
        return en == null ? 0 : Math.max(0, Math.min(500, en.getLatency())) / 50.0;
    }

    /** Oyoq joyi t tickdan keyin: devor va yer hisobga olinadi. */
    public static Vec3d predict(ClientWorld w, LivingEntity e, double t) {
        Vec3d base = serverPos(e);
        // uzoq vaqtga - uzunroq o'rtacha: chapga-o'ngga qochayotgan odam o'rtada qoladi
        int window = (int) Math.max(4, Math.min(12, t * 0.6)) / 2 * 2;
        Vec3d v = velocity(e, window);
        if (e.isGliding()) return base.add(v.multiply(t));
        double[] beat = rhythm(e);
        Vec3d flat = beat != null ? swing(beat, t) : dodging(e) ? middle(e, t) : new Vec3d(v.x * t, 0, v.z * t);
        Vec3d from = base.add(0, 1.1, 0);   // bir blokli zinadan chiqib ketadi
        if (flat.lengthSquared() > 1e-4) {
            BlockHitResult wall = ray(w, e, from, from.add(flat));
            if (wall.getType() == HitResult.Type.BLOCK) {
                double d = Math.max(0, wall.getPos().distanceTo(from) - 0.3);
                flat = flat.normalize().multiply(d);
            }
        }
        double y = base.y;
        if (!e.isOnGround() && !e.isTouchingWater() && !e.isClimbing()) {
            double vy = velocity(e, 2).y;
            for (int i = 0; i < (int) t; i++) {
                vy = (vy - 0.08) * 0.98;
                y += vy;
            }
        } else if (e.isOnGround()) {
            y = base.y - 5;   // yerda: quyida shu joyning yeriga "qo'yiladi"
        }
        Vec3d top = new Vec3d(base.x + flat.x, base.y + 1.1, base.z + flat.z);
        BlockHitResult floor = ray(w, e, top, top.add(0, -40, 0));
        if (floor.getType() == HitResult.Type.BLOCK) {
            y = Math.max(y, floor.getPos().y);
            y = Math.max(y, floor.getPos().y + hop(e, t));
        }
        return new Vec3d(top.x, y, top.z);
    }

    /**
     * Bir maromda u yoqdan-bu yoqqa yurayotganmi (A-D): {o'q x, o'q z, tezlik (ishorali), davr, oxirgi burilishdan beri};
     * marom bo'lmasa null. Shunda o'q yetguncha qayerda burilishi ham hisoblanadi.
     */
    private static double[] rhythm(Entity e) {
        Track t = tracks.get(e.getId());
        if (t == null || t.size() < 40) return null;
        int n = t.size() - 3;
        double xx = 0, zz = 0, xz = 0;
        for (int i = 0; i < n; i++) {
            Vec3d d = t.back(i).subtract(t.back(i + 2));
            xx += d.x * d.x;
            zz += d.z * d.z;
            xz += d.x * d.z;
        }
        double a = 0.5 * Math.atan2(2 * xz, xx - zz), ux = Math.cos(a), uz = Math.sin(a);
        double main = xx * ux * ux + 2 * xz * ux * uz + zz * uz * uz;
        if (main < 0.01 || xx + zz - main > main * 0.15) return null;   // bitta chiziqda emas
        int[] turns = new int[5];
        int count = 0, sign = 0, now = 0;
        double sum = 0;
        int moving = 0;
        for (int i = 0; i < n && count < turns.length; i++) {
            Vec3d d = t.back(i).subtract(t.back(i + 2));
            double s = (d.x * ux + d.z * uz) / 2;
            if (Math.abs(s) < 0.04) continue;
            int k = s > 0 ? 1 : -1;
            if (sign != 0 && k != sign) turns[count++] = i;
            else if (sign == 0) now = k;
            sign = k;
            sum += Math.abs(s);
            moving++;
        }
        if (count < 3) return null;
        double period = (turns[count - 1] - turns[0]) / (double) (count - 1);
        for (int i = 1; i < count; i++) if (Math.abs(turns[i] - turns[i - 1] - period) > Math.max(2, period * 0.2)) return null;
        if (period < 5 || turns[0] > period * 1.2 + 2) return null;
        return new double[] {ux, uz, now * sum / moving, period, turns[0]};
    }

    private static Vec3d swing(double[] b, double t) {
        double left = Math.max(0, b[3] - b[4]), v = b[2], at = 0;
        while (t > 0) {
            double step = Math.min(t, left);
            at += v * step;
            t -= step;
            left = b[3];
            v = -v;
        }
        return new Vec3d(b[0] * at, 0, b[1] * at);
    }

    /** Hozir otsa bo'ladimi: nishon bir tekis yuryapti (yoki maromi ma'lum), endigina burilgan emas. */
    public static boolean steady(Entity e) {
        return rhythm(e) != null || velocity(e, 3).subtract(velocity(e, 9)).horizontalLength() < 0.07;
    }

    /** Oxirgi 30 tickda kamida ikki marta orqaga burilgan - chapga-o'ngga qochyapti, tezligiga ishonib bo'lmaydi. */
    private static boolean dodging(Entity e) {
        Track t = tracks.get(e.getId());
        if (t == null || t.size() < 20) return false;
        int turns = 0;
        Vec3d last = null;
        for (int i = 0; i + 4 < Math.min(t.size(), 32); i += 4) {
            Vec3d d = t.back(i).subtract(t.back(i + 4));
            d = new Vec3d(d.x, 0, d.z);
            if (d.length() < 0.3) continue;
            if (last != null && last.dotProduct(d) < 0) turns++;
            last = d;
        }
        return turns >= 2;
    }

    /** To'xtovsiz sakrab yurgan bo'lsa: t tickdan keyin yerdan qancha balandda (sakrash davri takrorlanadi). */
    private static double hop(Entity e, double ticks) {
        Track t = tracks.get(e.getId());
        if (t == null || t.size() < 30) return 0;
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (int i = 0; i < 30; i++) {
            low = Math.min(low, t.back(i).y);
            high = Math.max(high, t.back(i).y);
        }
        if (high - low < 0.9 || high - low > 1.45) return 0;
        int first = -1, second = -1;   // oxirgi ikki marta yerdan uzilgan payt (necha tick oldin)
        for (int i = 0; i < 29 && second < 0; i++) {
            if (t.back(i).y > low + 0.25 && t.back(i + 1).y <= low + 0.25) {
                if (first < 0) first = i;
                else second = i;
            }
        }
        int period = second - first;
        if (second < 0 || period < 8 || period > 16) return 0;
        int back = Math.floorMod(-(int) Math.round(ticks), period);
        return Math.max(0, t.back(back).y - low);
    }

    /** Qochayotgan odam aylanib turgan joyning o'rtasi (hozirgi joyidan siljish sifatida). */
    private static Vec3d middle(Entity e, double ticks) {
        Track t = tracks.get(e.getId());
        int n = Math.min(t.size(), 32);
        double x = 0, z = 0;
        for (int i = 0; i < n; i++) {
            x += t.back(i).x / n;
            z += t.back(i).z / n;
        }
        Vec3d drift = t.back(0).subtract(t.back(n - 1)).multiply((ticks + n / 2.0) / (n - 1));
        return new Vec3d(x + drift.x * 0.5 - t.back(0).x, 0, z + drift.z * 0.5 - t.back(0).z);
    }

    private static BlockHitResult ray(ClientWorld w, Entity e, Vec3d a, Vec3d b) {
        return w.raycast(new RaycastContext(a, b, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, e));
    }
}
