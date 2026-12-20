package uz.pearlboost;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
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
 *  - client'dagi pearl serverdagidan ping qadar orqada, bizning paketimiz ham ping/2 da yetadi - shuni tuzatamiz.
 * "Eng balandda" rejimida pearl kesmasi aynan cho'qqi atrofida wind charge bilan uchrashadigan tickni kutamiz.
 *
 * Odamdek: pearl/wind charge avval hotbar'dan TANLANADI, faqat keyingi tickda ishlatiladi.
 */
public class PearlBoostController {
    private static final double PEARL_GRAVITY = 0.03, DRAG = 0.99;
    private static final double WIND_SPEED = 1.5;
    /** Wind charge hitbox markazi uning pozitsiyasidan shuncha yuqorida (0.3125 / 2). */
    private static final double WIND_HALF = 0.15625;

    private enum Phase { IDLE, PREP_PEARL, WAIT_PEARL, WAIT_HIT }

    private Phase phase = Phase.IDLE;
    private int ticks = 0;
    private int originalSlot = -1;
    private int heldTicks = 0;
    private Float launchYaw = null, launchPitch = null;
    private EnderPearlEntity pearl = null;
    private Vec3d thrownFrom = null;
    private int checkTicks = 0;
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
        if (InvHelper.screenOpen(c)) return;

        if (pressed) {
            if (phase != Phase.IDLE) {
                finish(c, p, "§ePearl Boost: bekor qilindi");
                return;
            }
            if (cfg.enabled) begin(c, p, null, null);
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
        if (pearlSlot < 0) { finish(c, p, "§cPearl Boost: ender pearl yo'q"); return; }
        int windSlot = slot(c, p, Items.WIND_CHARGE, cfg);
        if (windSlot < 0) { finish(c, p, "§cPearl Boost: wind charge yo'q"); return; }
        if (p.getItemCooldownManager().isCoolingDown(p.getInventory().getStack(pearlSlot))) {
            finish(c, p, "§ePearl Boost: pearl cooldown'da");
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
        if (++ticks > 20) { finish(c, p, "§ePearl Boost: pearl tanlanmadi"); return; }
        if (!p.getMainHandStack().isOf(Items.ENDER_PEARL)) {
            int s = slot(c, p, Items.ENDER_PEARL, cfg);
            if (s < 0) { finish(c, p, "§cPearl Boost: ender pearl yo'q"); return; }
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
        heldTicks = 0;
        say(p, "§dPearl Boost: pearl");
    }

    /** Wind charge'ni tanlab turamiz va pearl kesmasi bilan uchrashadigan tickda otamiz. */
    private void tickWait(MinecraftClient c, ClientPlayerEntity p, PearlBoostConfig cfg) {
        ticks++;
        // wind charge'ni oldindan qo'lga olamiz (odamdek) - otish paytida slot almashtirilmaydi
        if (!p.getMainHandStack().isOf(Items.WIND_CHARGE)) {
            int ws = slot(c, p, Items.WIND_CHARGE, cfg);
            if (ws < 0) { finish(c, p, "§cPearl Boost: wind charge yo'q"); return; }
            InvHelper.select(p, ws);
            heldTicks = 0;
        } else {
            heldTicks++;
        }

        if (pearl == null || pearl.isRemoved()) {
            if (pearl != null) { finish(c, p, null); return; }   // allaqachon tushdi
            pearl = findOwnPearl(c.world, p);
            if (pearl == null) {
                if (ticks > 8) finish(c, p, "§ePearl Boost: pearl ko'rinmadi");
                return;
            }
        }
        if (ticks > 100) { finish(c, p, "§ePearl Boost: vaqt tugadi"); return; }
        if (heldTicks < 1) return;   // shu tickda tanlandi - otish keyingi tickda

        // pearl kelajakdagi yo'li (vanilla tartibi: gravitatsiya, drag, keyin harakat)
        int n = 120;
        Vec3d[] path = new Vec3d[n + 1];
        Vec3d pos = pearl.getEntityPos(), v = pearl.getVelocity();
        path[0] = pos;
        int last = n, apex = -1;
        for (int k = 1; k <= n; k++) {
            v = v.subtract(0, PEARL_GRAVITY, 0).multiply(DRAG);
            Vec3d next = pos.add(v);
            BlockHitResult r = c.world.raycast(new RaycastContext(pos, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, pearl));
            if (r.getType() == HitResult.Type.BLOCK) { last = k - 1; break; }
            if (apex < 0 && next.y <= pos.y) apex = k - 1;
            path[k] = next;
            pos = next;
        }
        if (last < 2) { finish(c, p, null); return; }

        int lat = latencyTicks(p, cfg);
        Vec3d start = p.getEyePos();
        Vec3d s = shooterVelocity(p);
        boolean wantApex = cfg.timing == 0 && apex > lat + 1;

        java.util.List<Candidate> cands = new java.util.ArrayList<>();
        for (int k = 1; k <= 60; k++) {
            int j = lat + k;
            if (j + 2 > last) break;
            Candidate cand = solve(c, p, path, j, start, s, k);
            if (cand == null) continue;
            cands.add(cand);
            if (!wantApex) break;                           // "Tez" (yoki cho'qqi o'tib ketgan) - eng birinchisi
        }
        if (cands.isEmpty()) return;   // hali yetolmaydi - kutamiz
        Candidate best;
        if (!wantApex) {
            best = cands.get(0);
        } else {
            double apexY = path[apex].y;
            Candidate hi = null, near = null;
            boolean lastChance = false;
            for (Candidate cd : cands) {
                if (hi == null || cd.point.y > hi.point.y) hi = cd;
                if (cd.point.y < apexY - 2.0) continue;
                if (cd.j >= apex - 1) lastChance = true;
                if (near == null || cd.score > near.score || (cd.score == near.score && cd.point.y > near.point.y)) near = cd;
            }
            if (near == null) {
                // cho'qqiga yetib bo'lmaydi: keyin faqat pastroq bo'ladi - eng balandini hozir otamiz
                if (hi.j < apex - 1) return;
                best = hi;
            } else {
                // cho'qqi atrofida: ping ±1 tick xatoga chidamlisini kutamiz (oxirgi imkoniyatda - borini)
                if (near.score < 3 && !lastChance) return;
                best = near;
            }
        }

        use(c, p, best.dir);
        say(p, String.format("§bPearl Boost: wind charge (%.0f blok balandda)", best.point.y - p.getY()));
        checkTicks = best.k + lat + 3;
        phase = Phase.WAIT_HIT;
    }

    /** score: ping ±1 tick xato bo'lsa ham tegadigan holatlar soni (0..3). */
    private record Candidate(int k, int j, Vec3d point, Vec3d dir, int score) {}

    /**
     * k tickdan keyin wind charge markazi pearl'ning [path[j], path[j+1]] kesmasida bo'ladigan nuqtani topadi:
     * wind charge k tickda aniq 1.5k (o'z tezligimizsiz) yo'l bosadi, shuning uchun kesmada |Q - o| = 1.5k bo'lgan Q.
     */
    private static Candidate solve(MinecraftClient c, ClientPlayerEntity p, Vec3d[] path, int j, Vec3d start, Vec3d s,
                                   int k) {
        Vec3d a = path[j], b = path[j + 1];
        Vec3d o = start.add(s.multiply(k)).add(0, WIND_HALF, 0);
        double r = WIND_SPEED * k;
        double bestT = -1;
        int steps = 20;
        double prevF = Double.NaN;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double f = a.lerp(b, t).subtract(o).length() - r;
            if (!Double.isNaN(prevF) && Math.signum(f) != Math.signum(prevF)) {
                double lo = (double) (i - 1) / steps, hi = t, flo = prevF;
                for (int it = 0; it < 25; it++) {
                    double mid = (lo + hi) / 2;
                    double fm = a.lerp(b, mid).subtract(o).length() - r;
                    if (Math.signum(fm) == Math.signum(flo)) { lo = mid; flo = fm; } else hi = mid;
                }
                double root = (lo + hi) / 2;
                if (bestT < 0 || Math.abs(root - 0.5) < Math.abs(bestT - 0.5)) bestT = root;
            }
            prevF = f;
        }
        if (bestT < 0) return null;
        Vec3d q = a.lerp(b, bestT);
        Vec3d windPos = q.subtract(0, WIND_HALF, 0);
        Vec3d travel = windPos.subtract(start).subtract(s.multiply(k));
        if (travel.lengthSquared() < 1e-6) return null;
        // yo'lda blok bo'lmasin
        BlockHitResult hit = c.world.raycast(new RaycastContext(start, windPos, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, p));
        if (hit.getType() == HitResult.Type.BLOCK) return null;
        // chidamlilik: pearl 1 tick oldin/keyin bo'lsa ham wind charge qutisidan o'tadimi (sochilish uchun zaxira bilan)
        Box box = new Box(q, q).expand(WIND_HALF + 0.3 - 0.12);
        int score = 0;
        for (int e = -1; e <= 1; e++) {
            if (j + e < 0 || path[j + e + 1] == null) continue;
            if (box.raycast(path[j + e], path[j + e + 1]).isPresent() || box.contains(path[j + e])) score++;
        }
        return new Candidate(k, j, q, travel.normalize(), score);
    }

    /** Wind charge otilgandan keyin: pearl hali ham uchib yursa - tegmadi. */
    private void tickCheckHit(MinecraftClient c, ClientPlayerEntity p) {
        if (pearl == null || pearl.isRemoved()) { finish(c, p, null); return; }
        if (checkTicks-- > 0) return;
        finish(c, p, "§cPearl Boost: wind charge tegmadi (ping tuzatishni o'zgartirib ko'ring)");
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

    /** Client pearl'i server'nikidan orqada + bizning paket yetib borguncha: tick hisobida. */
    private static int latencyTicks(ClientPlayerEntity p, PearlBoostConfig cfg) {
        int ping = 0;
        if (cfg.autoPing) {
            PlayerListEntry e = p.networkHandler.getPlayerListEntry(p.getUuid());
            if (e != null) ping = e.getLatency();
        }
        return Math.max(0, Math.round(ping / 50.0f) + 1 + cfg.latencyOffset);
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
