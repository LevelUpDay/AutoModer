package uz.pearlboost;

import uz.spearlunger.Lang;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.spearlunger.InvHelper;

/**
 * Pearl Boost (H): qaragan tomonga ender pearl, keyin pearl yo'liga wind charge otadi - pearl havoda wind charge'ga
 * urilib "tushadi" va siz o'sha nuqtaga teleport bo'lasiz.
 *
 * Vanilla 1.21.11 mexanikasi (kodidan):
 *  - wind charge pearl'ga TEGA OLMAYDI (pearl redirectable_projectile emas) - aksincha, pearl o'z tick'ida
 *    [pos, pos + v] kesmasi bo'ylab wind charge'ga (0.3125 blok, +0.3 tolerans) uriladi;
 *  - server'da pearl wind charge'dan OLDIN tick qiladi: k-tickda pearl kesmasi wind charge'ning k*v nuqtasi bilan
 *    solishtiriladi (k = 0 - otilgan tick);
 *  - pearl: v = (v - 0.03) * 0.99, keyin harakat; wind charge: o'zgarmas 1.5 tezlik, (x, ko'z Y, z)dan chiqadi;
 *  - ikkalasi ham otuvchining oxirgi tick harakatini oladi (yerda turganda Y'siz);
 *  - kechikish: bizning paketlar serverga bir xil kechikib boradi, demak wind charge paketi yetganda serverdagi
 *    pearl'ning yoshi = pearl otilgandan beri o'tgan tick. Client'dagi pearl esa butun yo'l (borib-kelish) qadar
 *    yoshroq. Farqi aniq o'lchanadi - o'yinchilar ro'yxatidagi taxminiy ping kerak emas.
 *  - pearl qutining ichida boshlagan tick hisoblanmaydi - u tashqaridan kirishi kerak (evaluate'ga qarang).
 *
 * Odamdek: pearl/wind charge avval hotbar'dan TANLANADI, faqat keyingi tickda ishlatiladi.
 */
public class PearlBoostController {
    private static final double PEARL_GRAVITY = 0.03, DRAG = 0.99;
    private static final double WIND_SPEED = 1.5;
    private static final double WIND_HALF = 0.15625;
    /** Wind charge qutisi pozitsiyasidan 0.15 pastda boshlanadi: markazi deyarli pozitsiyaning o'zi. */
    private static final double WIND_CENTER = WIND_HALF - 0.15;

    private enum Phase { IDLE, PREP_PEARL, WAIT_PEARL, WAIT_HIT }

    private Phase phase = Phase.IDLE;
    private int ticks = 0;
    private int originalSlot = -1;
    private int heldTicks = 0;
    private Float launchYaw = null, launchPitch = null;
    private EnderPearlEntity pearl = null;
    private Vec3d thrownFrom = null;
    private int checkTicks = 0;
    /** Pearl otilgandan beri o'tgan tick va shu paytgacha otilgan wind charge'lar. */
    private int sinceThrow = 0, shots = 0;
    private double shotHeight = 0;
    /** Rejalangan otish ticki (sinceThrow bo'yicha, -1 = reja yo'q). */
    private int fireAt = -1;
    private Shot planned = null;
    private int pathAge = 0;
    private final java.util.List<int[]> borrowed = new java.util.ArrayList<>();

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null || c.interactionManager == null) {
            phase = Phase.IDLE;
            borrowed.clear();
            return;
        }
        PearlBoostConfig cfg = PearlBoostConfig.get();
        boolean pressed = false;
        while (PearlBoostClient.keyBoost.wasPressed()) pressed = true;
        sinceThrow++;
        if (InvHelper.screenOpen(c)) return;

        if (pressed) {
            if (phase != Phase.IDLE) {
                finish(c, p, Lang.t("§ePearl Boost: bekor qilindi"));
                return;
            }
            if (cfg.enabled) begin(c, p, null, switch (Math.floorMod(cfg.direction, 3)) {
                case 1 -> -89.9f;
                case 2 -> -60.0f;
                default -> null;
            });
            return;
        }
        switch (phase) {
            case PREP_PEARL -> tickPrep(c, p, cfg);
            case WAIT_PEARL -> tickWait(c, p, cfg);
            case WAIT_HIT -> tickCheckHit(c, p);
            default -> { }
        }
    }

    /** Boshqa modullar uchun: berilgan yo'nalishga pearl + wind charge (teleport). Boshlansa true. */
    public boolean launch(MinecraftClient c, ClientPlayerEntity p, float yaw, float pitch) {
        if (phase != Phase.IDLE) return false;
        begin(c, p, yaw, pitch);
        return phase != Phase.IDLE;
    }

    public boolean busy() {
        return phase != Phase.IDLE;
    }

    // ------------------------------------------------------------ pearl
    private void begin(MinecraftClient c, ClientPlayerEntity p, Float yaw, Float pitch) {
        PearlBoostConfig cfg = PearlBoostConfig.get();
        originalSlot = p.getInventory().getSelectedSlot();
        int pearlSlot = slot(c, p, Items.ENDER_PEARL, cfg);
        if (pearlSlot < 0) { finish(c, p, Lang.t("§cPearl Boost: ender pearl yo'q")); return; }
        int windSlot = slot(c, p, Items.WIND_CHARGE, cfg);
        if (windSlot < 0) { finish(c, p, Lang.t("§cPearl Boost: wind charge yo'q")); return; }
        if (p.getItemCooldownManager().isCoolingDown(p.getInventory().getStack(pearlSlot))) {
            finish(c, p, Lang.t("§ePearl Boost: pearl cooldown'da"));
            return;
        }
        launchYaw = yaw;
        launchPitch = pitch;
        InvHelper.select(p, pearlSlot);
        phase = Phase.PREP_PEARL;
        ticks = 0;
        heldTicks = 0;
    }

    /** Pearl hotbar'da tanlangan - keyingi tickda otamiz. */
    private void tickPrep(MinecraftClient c, ClientPlayerEntity p, PearlBoostConfig cfg) {
        if (++ticks > 20) { finish(c, p, Lang.t("§ePearl Boost: pearl tanlanmadi")); return; }
        if (!p.getMainHandStack().isOf(Items.ENDER_PEARL)) {
            int s = slot(c, p, Items.ENDER_PEARL, cfg);
            if (s < 0) { finish(c, p, Lang.t("§cPearl Boost: ender pearl yo'q")); return; }
            InvHelper.select(p, s);
            return;
        }
        float yaw = launchYaw != null ? launchYaw : p.getYaw();
        float pitch = launchPitch != null ? launchPitch : p.getPitch();
        // qaragan yo'nalishga: turib otgandagi bilan bir xil bo'lishi uchun o'z tezligimizni ayiramiz
        Vec3d want = Vec3d.fromPolar(pitch, yaw).multiply(1.5);
        Vec3d dir = want.subtract(shooterVelocity(p));
        if (dir.lengthSquared() < 1e-4) dir = want;
        use(c, p, dir);
        thrownFrom = p.getEyePos();
        pearl = null;
        phase = Phase.WAIT_PEARL;
        ticks = 0;
        sinceThrow = 0;
        shots = 0;
        fireAt = -1;
        heldTicks = 0;
        say(p, "§dPearl Boost: pearl");
    }

    /** Wind charge'ni tanlab turamiz va pearl kesmasi bilan uchrashadigan tickda otamiz. */
    private void tickWait(MinecraftClient c, ClientPlayerEntity p, PearlBoostConfig cfg) {
        ticks++;
        // wind charge'ni oldindan qo'lga olamiz (odamdek) - otish paytida slot almashtirilmaydi
        if (!p.getMainHandStack().isOf(Items.WIND_CHARGE)) {
            int ws = slot(c, p, Items.WIND_CHARGE, cfg);
            if (ws < 0) { finish(c, p, Lang.t("§cPearl Boost: wind charge yo'q")); return; }
            InvHelper.select(p, ws);
            heldTicks = 0;
        } else {
            heldTicks++;
        }

        if (pearl == null || pearl.isRemoved()) {
            if (pearl != null) { finish(c, p, null); return; }   // allaqachon tushdi
            pearl = findOwnPearl(c.world, p);
            if (pearl == null) {
                if (ticks > 40) finish(c, p, Lang.t("§ePearl Boost: pearl ko'rinmadi"));
                return;
            }
        }
        if (sinceThrow > 200) { finish(c, p, Lang.t("§ePearl Boost: vaqt tugadi")); return; }
        if (heldTicks < 1) return;   // shu tickda tanlandi - otish keyingi tickda
        if (p.getItemCooldownManager().isCoolingDown(p.getMainHandStack())) return;

        // pearl kelajakdagi yo'li (vanilla tartibi: gravitatsiya, drag, keyin harakat)
        int n = 120;
        Vec3d[] path = new Vec3d[n + 1];
        Vec3d pos = pearl.getEntityPos(), v = pearl.getVelocity();
        path[0] = pos;
        pathAge = pearl.age;
        int last = n;
        for (int k = 1; k <= n; k++) {
            v = v.subtract(0, PEARL_GRAVITY, 0).multiply(DRAG);
            Vec3d next = pos.add(v);
            BlockHitResult r = c.world.raycast(new RaycastContext(pos, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, pearl));
            if (r.getType() == HitResult.Type.BLOCK) { last = k - 1; break; }
            path[k] = next;
            pos = next;
        }
        if (last < 2) { finish(c, p, null); return; }

        int lat = latencyTicks(cfg);
        Vec3d start = p.getEyePos(), s = shooterVelocity(p);
        if (fireAt < 0) {   // rejani bir marta tuzamiz: qaysi tickda otish eng foydali
            planned = null;
            fireAt = sinceThrow;
            for (int x = 0; lat + x + 2 <= last; x++) {
                Shot shot = evaluate(c, p, path, last, lat + x, start, s);
                if (shot == null) continue;
                if (planned == null || shot.value(cfg) > planned.value(cfg)) {
                    planned = shot;
                    fireAt = sinceThrow + x;
                }
                if (cfg.timing == 1 && shot.chance >= 0.75) break;   // "Tez": birinchi ishonchlisi
            }
            if (planned == null) { fireAt = -1; return; }             // hali yetolmaydi - keyingi tickda yana
        }
        Shot now = evaluate(c, p, path, last, lat, start, s);
        if (sinceThrow < fireAt && (now == null || now.value(cfg) < planned.value(cfg))) return;
        if (now == null) {   // yurib ketdik yoki yo'l to'sildi - qayta rejalaymiz
            fireAt = -1;
            return;
        }

        use(c, p, now.dir);
        shots++;
        fireAt = -1;
        shotHeight = now.height;
        say(p, String.format(Lang.t("§bPearl Boost: wind charge (+%.0f blok, %.0f%%)"), now.height, now.chance * 100));
        checkTicks = now.k + lat + 3;
        phase = Phase.WAIT_HIT;
    }

    /** chance: tegish ehtimoli, height: o'rtacha necha blok balandda, k: necha tickdan keyin. */
    private record Shot(int k, Vec3d dir, double chance, double height) {
        /** Baland bo'lsin, lekin ishonchlilik muhimroq. */
        double value(PearlBoostConfig cfg) {
            return cfg.timing == 1 ? chance : chance * chance * Math.max(1, height + 3);
        }
    }

    /**
     * Hozir (serverdagi pearl path[from] da) otilsa, eng yaxshi yo'nalish. Vanilla urilishni faqat pearl shu tickdagi
     * harakatida qutiga TASHQARIDAN KIRSA hisoblaydi: wind charge pearl'ning ustiga "sakrab" tushib qolsa tegmaydi.
     * Shuning uchun quti pearl'ning oldiga, yo'lining yarmida kiradigan qilib mo'ljallanadi - pearl qancha tez bo'lsa,
     * shuncha ishonchli (cho'qqida u deyarli to'xtaydi). Ehtimol vanilla sochilishi bilan sinab hisoblanadi.
     */
    private Shot evaluate(MinecraftClient c, ClientPlayerEntity p, Vec3d[] path, int last, int from, Vec3d start, Vec3d s) {
        Shot best = null;
        double bestValue = 0;
        for (int k = 0; k <= 45 && from + k + 1 <= last; k++) {
            Vec3d a = path[from + k], move = path[from + k + 1].subtract(a);
            double v = move.length();
            if (v < 0.05) continue;
            Vec3d u = move.multiply(1 / v);
            double side = half(from + k) / Math.max(Math.abs(u.x), Math.max(Math.abs(u.y), Math.abs(u.z)));
            Vec3d aim = a.add(u.multiply(side + v / 2));
            Vec3d d = aim.subtract(start).subtract(s.multiply(k)).subtract(0, WIND_CENTER, 0);
            if (Math.abs(d.length() - WIND_SPEED * k) > 1.0 || d.lengthSquared() < 1e-6) continue;
            Vec3d dir = d.normalize();
            double hits = 0, height = 0, total = 0;
            for (double[] n : NOISE) {
                Vec3d vel = dir.add(n[0], n[1], n[2]).multiply(WIND_SPEED).add(s);
                total += n[4];
                double y = hitHeight(path, last, from + (int) n[3], k, start, vel);
                if (Double.isNaN(y)) continue;
                hits += n[4];
                height += (y - p.getY()) * n[4];
            }
            if (hits == 0) continue;
            Shot shot = new Shot(k, dir, hits / total, height / hits);
            double value = shot.value(PearlBoostConfig.get());
            if (value <= bestValue) continue;
            BlockHitResult r = c.world.raycast(new RaycastContext(start, aim, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, p));
            if (r.getType() == HitResult.Type.BLOCK) continue;
            best = shot;
            bestValue = value;
        }
        return best;
    }

    /** Server hisobining o'zi: k-tick atrofida pearl wind charge qutisiga kiradimi - balandligi yoki NaN. */
    private double hitHeight(Vec3d[] path, int last, int from, int k, Vec3d start, Vec3d vel) {
        for (int t = Math.max(0, k - 3); t <= k + 4; t++) {
            int j = from + t;
            if (j < 0 || j + 1 > last) continue;
            Vec3d q = start.add(vel.multiply(t)).add(0, WIND_CENTER, 0);
            if (Math.abs(path[j].y - q.y) > 3) continue;
            double h = half(j);
            if (new Box(q, q).expand(h).raycast(path[j], path[j + 1]).isPresent()) return path[j].y;
        }
        return Double.NaN;
    }

    /** Tolerans bilan qutining yarmi; tolerans pearl yoshiga qarab 0 dan 0.3 gacha o'sadi. */
    private double half(int index) {
        return WIND_HALF + Math.max(0, Math.min(0.3, (pathAge + index - 2) / 20.0));
    }

    /** {x, y, z sochilishi, pearl'ning tick xatosi, og'irligi} - vanilla'ning uchburchak taqsimoti. */
    private static final double[][] NOISE = noise();

    private static double[][] noise() {
        java.util.Random r = new java.util.Random(7);
        double[][] n = new double[48][];
        for (int i = 0; i < n.length; i++) {
            int shift = i % 4 == 0 ? (i % 8 == 0 ? 1 : -1) : 0;   // internet notekisligi: ba'zan 1 tick
            n[i] = new double[] { tri(r), tri(r), tri(r), shift, shift == 0 ? 1 : 0.5 };
        }
        return n;
    }

    private static double tri(java.util.Random r) {
        return 0.0172275 * (r.nextDouble() - r.nextDouble());
    }

    /** Wind charge otilgandan keyin: pearl hali ham uchib yursa - tegmadi. */
    private void tickCheckHit(MinecraftClient c, ClientPlayerEntity p) {
        if (pearl == null || pearl.isRemoved()) {
            finish(c, p, checkTicks > -2 ? String.format(Lang.t("§aPearl Boost: tegdi, +%.0f blok"), shotHeight) : null);
            return;
        }
        if (checkTicks-- > 0) return;
        if (shots <= PearlBoostConfig.get().retries) {   // pearl hali havoda - yana bitta
            phase = Phase.WAIT_PEARL;
            return;
        }
        finish(c, p, Lang.t("§cPearl Boost: wind charge tegmadi"));
    }

    // ------------------------------------------------------------ yordamchilar
    /** Qo'ldagi narsani berilgan yo'nalishga ishlatadi (yo'nalish faqat ishlatish paketida, kamera joyida qoladi). */
    private static void use(MinecraftClient c, ClientPlayerEntity p, Vec3d dir) {
        Vec3d d = dir.normalize();
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, d.y))));
        float oy = p.getYaw(), op = p.getPitch();
        p.setYaw(yaw);
        p.setPitch(pitch);
        c.interactionManager.interactItem(p, Hand.MAIN_HAND);
        p.swingHand(Hand.MAIN_HAND);
        p.setYaw(oy);
        p.setPitch(op);
    }

    /** Server snaryadga o'yinchining oxirgi tick harakatini qo'shadi (yerda - Y'siz). */
    private static Vec3d shooterVelocity(ClientPlayerEntity p) {
        Vec3d m = new Vec3d(p.getX() - p.lastX, p.getY() - p.lastY, p.getZ() - p.lastZ);
        return new Vec3d(m.x, p.isOnGround() ? 0 : m.y, m.z);
    }

    /**
     * Wind charge paketi serverga yetganda pearl client'da ko'rinayotganidan necha tick oldinda bo'ladi.
     * Server pearl'i yoshi = sinceThrow, client'niki = age.
     */
    private int latencyTicks(PearlBoostConfig cfg) {
        return Math.max(0, sinceThrow - pearl.age + cfg.latencyOffset);
    }

    private EnderPearlEntity findOwnPearl(ClientWorld w, ClientPlayerEntity p) {
        EnderPearlEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (EnderPearlEntity e : w.getEntitiesByClass(EnderPearlEntity.class, p.getBoundingBox().expand(16), x -> true)) {
            if (e.getOwner() != null && e.getOwner() != p) continue;
            double d = e.getEntityPos().distanceTo(thrownFrom);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    /** Hotbar sloti; inventarda bo'lsa vaqtincha hotbar'ga olib keladi (keyin qaytariladi). */
    private int slot(MinecraftClient c, ClientPlayerEntity p, Item item, PearlBoostConfig cfg) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        if (!cfg.fromInventory) return -1;
        for (int i = 9; i < 36; i++) {
            if (!p.getInventory().getStack(i).isOf(item)) continue;
            int sel = p.getInventory().getSelectedSlot();
            int target = -1;
            for (int h = 8; h >= 0; h--) {
                if (h == sel || !p.getInventory().getStack(h).isEmpty()) continue;
                boolean used = false;
                for (int[] b : borrowed) if (b[1] == h) used = true;
                if (!used) { target = h; break; }
            }
            if (target < 0) target = sel == 8 ? 7 : 8;
            InvHelper.swap(c, p, i, target);
            borrowed.add(new int[] { i, target });
            return target;
        }
        return -1;
    }

    private void restore(MinecraftClient c, ClientPlayerEntity p) {
        if (InvHelper.returnItems()) {
            for (int i = borrowed.size() - 1; i >= 0; i--) InvHelper.swap(c, p, borrowed.get(i)[0], borrowed.get(i)[1]);
        }
        borrowed.clear();
    }

    private void finish(MinecraftClient c, ClientPlayerEntity p, String msg) {
        phase = Phase.IDLE;
        pearl = null;
        launchYaw = null;
        launchPitch = null;
        if (originalSlot >= 0) InvHelper.select(p, originalSlot);
        originalSlot = -1;
        restore(c, p);
        if (msg != null) say(p, msg);
    }

    private static void say(ClientPlayerEntity p, String msg) {
        if (PearlBoostConfig.get().messages) p.sendMessage(Text.literal(msg), true);
    }
}
