package uz.autobridge;

import uz.friends.Friends;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.Block;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.FallingBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.EmptyBlockView;
import net.minecraft.world.RaycastContext;
import uz.spearlunger.Grip;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Lang;
import uz.spearlunger.SmoothLook;
import uz.spearlunger.Steer;
import uz.spearlunger.UseHelper;

import java.util.Random;

/**
 * Yoqilganda qarab turgan tomonga ko'prik quradi: kamera orqaga buriladi, blok qo'lga olinadi va o'yinchi orqaga yurib,
 * oxirgi blokning yon tomoniga haqiqiy pritsel bilan yangi blok qo'yadi (bedwars'dagidek).
 *
 * Yo'l - kataklar ketma-ketligi (cell(k)); front - oxirgi qurilgan katak. Har tick keyingi tickda ko'z qayerda bo'lishi
 * hisoblanib, front'ning yon yuzasiga qaratiladi; pritsel shu yuzada bo'lsa bosiladi. Keyingi qadamda tagida blok
 * bo'lmasa har qanday uslubda ham shift bosiladi - shuning uchun yerda yurib yiqilib bo'lmaydi.
 */
public class BridgeController {
    private enum State { IDLE, RUNNING, STOPPING }

    private static final Random RNG = new Random();
    private static final double EDGE = 0.3;   // gavdaning yarmi: markaz blokdan shuncha chiqsa yiqiladi
    /** Ko'z yuzadan kamida shuncha o'tganda qo'yiladi (kichik = tikroq qarash, ko'proq vaqt). */
    private static final double MIN_OUT = 0.06;
    private static final int STUCK_TICKS = 80;

    private final Grip grip = new Grip();
    private State state = State.IDLE;
    private BridgeStyle style = BridgeStyle.NINJA;
    private BlockPos start;
    private Direction a, b;          // b == null: to'g'ri; aks holda diagonal (a, b navbat bilan)
    private Vec3d dir;               // yurish yo'nalishi (birlik)
    private float dirYaw, sideSign;
    private int front, placed, sinceJump, stuck, stopTicks, pause, nextPause, groundTicks;
    private int side = 1;
    private boolean lookedBack;
    private String status = null;

    private Float hiredYaw = null;
    /** Tepaga ko'tarilish: ustida turgan blok (null = ko'tarilmayapmiz). */
    private BlockPos climb = null;
    private int climbTicks, climbTries, climbCd, steadyUntil, climbAsk;

    /** Auto PvP: shu yo'nalishga ko'prik (kamera qayerga qarashidan qat'i nazar). */
    public void engage(float yaw) {
        if (state != State.IDLE) return;
        hiredYaw = yaw;
        BridgeConfig.get().enabled = true;
    }

    public void dismiss() {
        if (hiredYaw != null) BridgeConfig.get().enabled = false;
    }

    public boolean hired() { return hiredYaw != null; }

    /** Hozir quriladigan yo'nalish. */
    public float yaw() { return dirYaw; }

    public int placed() { return placed; }

    public boolean busy() {
        return state != State.IDLE;
    }

    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        BridgeConfig cfg = BridgeConfig.get();
        while (AutoBridgeClient.keyToggle.wasPressed()) {
            cfg.enabled = !cfg.enabled;
            BridgeConfig.save();
            if (p != null) p.sendMessage(Text.literal(cfg.enabled ? "§aAuto Bridge: ON" : "§cAuto Bridge: OFF"), true);
        }
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive()) {
            if (state != State.IDLE) release(c);
            state = State.IDLE;
            status = null;
            grip.clear();
            return;
        }
        grip.tick();
        if (InvHelper.screenOpen(c)) {
            if (state != State.IDLE) release(c);
            return;
        }
        if (cfg.enabled && state == State.IDLE) begin(c, p, cfg);
        if (!cfg.enabled && state == State.RUNNING) stop(null);
        if (!cfg.enabled && state == State.IDLE) hiredYaw = null;
        switch (state) {
            case RUNNING -> run(c, p, cfg);
            case STOPPING -> stopping(c, p, cfg);
            default -> {
                if (grip.active()) grip.release(c, p);
            }
        }
    }

    // ------------------------------------------------------------ boshlash / to'xtash
    private void begin(MinecraftClient c, ClientPlayerEntity p, BridgeConfig cfg) {
        if (!p.isOnGround()) {
            status = Lang.t("§eyerga tushishni kutyapman");
            return;
        }
        style = BridgeStyle.of(cfg.style);
        double rad = Math.toRadians(hiredYaw != null ? hiredYaw : p.getYaw()), dx = -Math.sin(rad), dz = Math.cos(rad);
        Direction x = dx > 0 ? Direction.EAST : Direction.WEST, z = dz > 0 ? Direction.SOUTH : Direction.NORTH;
        boolean xMain = Math.abs(dx) >= Math.abs(dz);
        a = xMain ? x : z;
        double ratio = Math.min(Math.abs(dx), Math.abs(dz)) / Math.max(Math.abs(dx), Math.abs(dz));
        b = cfg.diagonal && ratio > 0.5 ? (xMain ? z : x) : null;
        dir = new Vec3d(a.getOffsetX() + (b == null ? 0 : b.getOffsetX()), 0, a.getOffsetZ() + (b == null ? 0 : b.getOffsetZ())).normalize();
        dirYaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        sideSign = MathHelper.wrapDegrees(p.getYaw() - dirYaw) > 0 ? 1 : -1;
        start = supportBlock(c.world, p);
        if (start == null) {
            status = Lang.t("§etagida blok yo'q");
            return;
        }
        front = placed = sinceJump = stuck = stopTicks = pause = groundTicks = 0;
        nextPause = 6 + RNG.nextInt(6);
        side = 1;
        lookedBack = false;
        climb = null;
        climbCd = steadyUntil = climbAsk = 0;
        state = State.RUNNING;
        grip.begin(p);
    }

    /** Turgan blokimiz: chetda turganda markaz tagida blok bo'lmasligi mumkin. */
    private static BlockPos supportBlock(ClientWorld w, ClientPlayerEntity p) {
        BlockPos best = null;
        double bestD = 9;
        int y = MathHelper.floor(p.getY() - 0.2);
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                BlockPos q = BlockPos.ofFloored(p.getX() + i * EDGE, y, p.getZ() + j * EDGE);
                double d = q.toCenterPos().squaredDistanceTo(p.getX(), y + 0.5, p.getZ());
                if (solid(w, q) && d < bestD) {
                    bestD = d;
                    best = q;
                }
            }
        }
        return best;
    }

    private void stop(String msg) {
        BridgeConfig cfg = BridgeConfig.get();
        cfg.enabled = false;
        BridgeConfig.save();
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        if (msg != null && hiredYaw == null && cfg.messages && p != null) p.sendMessage(Text.literal("§6Auto Bridge: " + msg), true);
        Steer.press(MinecraftClient.getInstance(), null, true, false, false);
        state = State.STOPPING;
        stopTicks = 0;
    }

    /** Havoda bo'lsa qo'yishda davom etadi; yerda shift bilan to'xtab, kamerani yo'l tomonga qaytaradi. */
    private void stopping(MinecraftClient c, ClientPlayerEntity p, BridgeConfig cfg) {
        status = Lang.t("§eto'xtayapti");
        Steer.press(c, null, true, false, false);
        if (!p.isOnGround() && ++stopTicks < 60) {
            updateFront(c.world, p);
            boolean safe = willLand(c.world, p, 0);
            if (!safe) build(c, p, cfg, hold(c, p, cfg));
            Steer.press(c, safe || beyond(p.getEntityPos()) < 0.3 ? null : dirYaw + 180, true, false, false);
            return;
        }
        SmoothLook.towards(p, dirYaw, 10f, 40f);
        // blok chetida qolmasin: ichkariga qaytadi
        if (beyond(p.getEntityPos()) > -0.1 && stopTicks < 80) {
            stopTicks++;
            Steer.press(c, dirYaw + 180, true, false, false);
            return;
        }
        boolean turned = Math.abs(MathHelper.wrapDegrees(dirYaw - p.getYaw())) < 3;
        if (++stopTicks < 5 || !turned && stopTicks < 80 || p.getVelocity().horizontalLength() > 0.03) return;
        release(c);
        state = State.IDLE;
        status = null;
    }

    // ------------------------------------------------------------ yo'l
    /** Yo'lning k-katagi (0 = boshlangan blok). Diagonalda a va b navbat bilan: (1,0), (1,1), (2,1)... */
    private BlockPos cell(int k) {
        if (b == null) return start.offset(a, k);
        return start.offset(a, Math.floorDiv(k + 1, 2)).offset(b, Math.floorDiv(k, 2));
    }

    private Direction step(int k) {   // cell(k) -> cell(k + 1)
        return b == null || Math.floorMod(k, 2) == 0 ? a : b;
    }

    private void updateFront(ClientWorld w, ClientPlayerEntity p) {
        while (front > 0 && !solid(w, cell(front))) front--;
        for (int i = 0; i < 24 && solid(w, cell(front + 1)); i++) front++;
    }

    /** Markazning yo'l chizig'idan chetlashishi (chapga musbat). Diagonalda chiziq burchakdan emas, blok ichidan o'tadi. */
    private double lateral(ClientPlayerEntity p) {
        Vec3d o = start.toCenterPos();
        double lx = dir.z, lz = -dir.x;   // chap tomon
        double off = (p.getX() - o.x) * lx + (p.getZ() - o.z) * lz;
        if (b != null) off -= 0.177 * Math.signum(a.getOffsetX() * lx + a.getOffsetZ() * lz);
        return off;
    }

    /** Ko'z front blokining oldingi yuzasidan qancha o'tgan (manfiy = hali yetmagan). */
    private double beyond(Vec3d pos) {
        Direction f = step(front);
        Vec3d o = cell(front).toCenterPos();
        return (pos.x - o.x) * f.getOffsetX() + (pos.z - o.z) * f.getOffsetZ() - 0.5;
    }

    /** Shu joyda turganda gavda tagida yo'l balandligida blok bormi. */
    private boolean supported(ClientWorld w, Vec3d pos) {
        for (int i = -1; i <= 1; i += 2) {
            for (int j = -1; j <= 1; j += 2) {
                if (solid(w, BlockPos.ofFloored(pos.x + i * (EDGE - 0.03), start.getY(), pos.z + j * (EDGE - 0.03)))) return true;
            }
        }
        return false;
    }

    /** Havodamiz: shu tezlik bilan (push - har tickda oldinga bosish kuchi) qurilgan blokka tushib, undan chiqib ketmaymizmi. */
    private boolean willLand(ClientWorld w, ClientPlayerEntity p, double push) {
        Vec3d pos = p.getEntityPos(), v = p.getVelocity();
        for (int i = 0; i < 40; i++) {
            v = v.add(dir.multiply(push));
            pos = pos.add(v);
            if (v.y < 0 && pos.y <= start.getY() + 1) return supported(w, pos) && supported(w, pos.add(v.x, 0, v.z));
            v = new Vec3d(v.x * 0.91, (v.y - 0.08) * 0.98, v.z * 0.91);
        }
        return false;
    }

    // ------------------------------------------------------------ asosiy tsikl
    private void run(MinecraftClient c, ClientPlayerEntity p, BridgeConfig cfg) {
        ClientWorld w = c.world;
        updateFront(w, p);
        groundTicks = p.isOnGround() ? groundTicks + 1 : 0;
        if (p.getY() < start.getY() - 1.5) {
            stop(Lang.t("§cyiqildi"));
            return;
        }
        if (climbCd > 0) climbCd--;
        // havoda turganda bosilgani ham yo'qolmasin (sakrab qurish uslublari)
        if (climb == null && jumpHeld(c)) climbAsk = 20;
        else if (climbAsk > 0) climbAsk--;
        if (climb == null && cfg.tower && hiredYaw == null && climbCd == 0 && p.isOnGround() && climbAsk > 0
                && Grip.find(p, BridgeController::score, cfg.fromInventory) >= 0) startClimb(c.world, p, cfg);
        if (climb != null) {
            climb(c, p, cfg);
            return;
        }
        BlockPos next = cell(front + 1);
        double o = beyond(p.getEntityPos());
        if (p.isOnGround()) {
            if (o > -1.5 && (solid(w, next.up()) || solid(w, next.up(2)))) {
                stop(Lang.t("§adevorga yetdi"));
                return;
            }
            if (o > -2 && cfg.stopAtLiquid && !w.getFluidState(next).isEmpty()) {
                stop(Lang.t("§eoldinda suv/lava bor"));
                return;
            }
            if (cfg.maxBlocks > 0 && placed >= cfg.maxBlocks) {
                stop(Lang.t("§ablok chegarasiga yetdi"));
                return;
            }
            if (Grip.find(p, BridgeController::score, cfg.fromInventory) < 0) {
                stop(Lang.t("§cqurilish bloki yo'q"));
                return;
            }
            if (cfg.pauseOnEnemy && enemyNearby(w, p, cfg)) {
                Steer.press(c, null, true, false, false);
                status = Lang.t("§cdushman yaqin - pauza");
                return;
            }
            if (++stuck > STUCK_TICKS && o > -EDGE) {
                stop(Lang.t("§cblok qo'yilmayapti (himoyalangan joymi?)"));
                return;
            }
        }
        boolean holding = hold(c, p, cfg);
        if (style == BridgeStyle.JUMP && placed >= steadyUntil) telly(c, p, cfg, o, holding);
        else walk(c, p, cfg, o, holding);
    }

    // ------------------------------------------------------------ tepaga (Space)
    private static boolean jumpHeld(MinecraftClient c) {
        InputUtil.Key k = KeyBindingHelper.getBoundKeyOf(c.options.jumpKey);
        return k.getCategory() == InputUtil.Type.KEYSYM && k.getCode() > 0 && InputUtil.isKeyPressed(c.getWindow(), k.getCode());
    }

    private void startClimb(ClientWorld w, ClientPlayerEntity p, BridgeConfig cfg) {
        BlockPos on = supportBlock(w, p);
        if (on == null) return;
        for (int i = 1; i <= 3; i++) {
            if (!solid(w, on.up(i))) continue;
            if (cfg.messages) p.sendMessage(Text.literal("§6Auto Bridge: " + Lang.t("§etepada joy yo'q")), true);
            climbCd = 20;
            return;
        }
        climb = on;
        climbAsk = 0;
        climbTicks = climbTries = 0;
    }

    /** Blok o'rtasiga turadi (shift bilan), pastga qarab sakraydi va eng tepada tagiga blok qo'yadi. */
    private void climb(MinecraftClient c, ClientPlayerEntity p, BridgeConfig cfg) {
        ClientWorld w = c.world;
        status = Lang.t("§atepaga");
        boolean holding = hold(c, p, cfg);
        Vec3d mid = climb.toCenterPos();
        double off = Math.hypot(mid.x - p.getX(), mid.z - p.getZ());
        Vec3d v = p.getVelocity();
        SmoothLook.exact(p, p.getYaw(), 90f, 35f);
        if (p.isOnGround()) {
            if (solid(w, climb.up()) && p.getY() > climb.getY() + 1.9) {   // yangi blok ustidamiz - ko'prik shu balandlikdan davom etadi
                start = climb.up();
                front = stuck = 0;
                lookedBack = false;
                steadyUntil = placed + 3;   // bitta blok ustidan yugurib sakrab bo'lmaydi
                climb = null;
                Steer.press(c, null, true, false, false);
                return;
            }
            if (++climbTicks > 80 || climbTries > 3) {
                climb = null;
                climbCd = 30;
                if (cfg.messages) p.sendMessage(Text.literal("§6Auto Bridge: " + Lang.t("§ctepaga blok qo'yilmadi")), true);
                Steer.press(c, null, true, false, false);
                return;
            }
            boolean ready = off < 0.2 && v.horizontalLength() < 0.02 && p.getPitch() > 85 && holding && c.currentScreen == null;
            if (ready) climbTries++;
            float to = (float) Math.toDegrees(Math.atan2(-(mid.x - p.getX()), mid.z - p.getZ()));
            Steer.press(c, off > 0.15 && !ready ? Float.valueOf(to) : null, true, ready, false);
            return;
        }
        Steer.press(c, null, true, false, false);
        if (p.getY() < climb.getY() + 2 || solid(w, climb.up()) || !holding || score(p.getMainHandStack()) == 0 || c.currentScreen != null) return;
        BlockHitResult look = UseHelper.look(w, p, RaycastContext.FluidHandling.NONE);
        if (look == null || !look.getBlockPos().equals(climb) || look.getSide() != Direction.UP || !uz.spearlunger.Guard.canPlace(c, p, look)) return;
        if (c.interactionManager.interactBlock(p, Hand.MAIN_HAND, look).isAccepted()) {
            p.swingHand(Hand.MAIN_HAND);
            placed++;
        }
    }

    private boolean hold(MinecraftClient c, ClientPlayerEntity p, BridgeConfig cfg) {
        if (score(p.getMainHandStack()) == 0 && Grip.find(p, BridgeController::score, false) < 0 && !cfg.fromInventory) return false;
        return grip.hold(c, p, BridgeController::score, 1);
    }

    /** Orqaga yurib quradigan uslublar. */
    private void walk(MinecraftClient c, ClientPlayerEntity p, BridgeConfig cfg, double o, boolean holding) {
        boolean aligned = build(c, p, cfg, holding);
        double lat = lateral(p);
        // kamera hali burilib bo'lmagan - chetga yaqin turganda yurmaymiz
        if (!lookedBack) lookedBack = aligned || Math.abs(MathHelper.wrapDegrees(backYaw() - p.getYaw())) < 12;
        boolean go = lookedBack && holding || o < -2;

        if (style == BridgeStyle.WITCHLY && p.isOnGround()) {
            if (pause > 0) {
                pause--;
                go = false;
            } else if (placed >= nextPause) {
                pause = 3 + RNG.nextInt(6);
                nextPause = placed + 5 + RNG.nextInt(8);
            }
        }
        // chetlashsa 45° ichkariga; Breezily ataylab chapga-o'ngga
        double turn = 0;
        if (style == BridgeStyle.BREEZY && b == null) {
            if (lat > 0.12) side = -1;
            else if (lat < -0.12) side = 1;
            turn = -45 * side;
        } else if (Math.abs(lat) > 0.1) {
            turn = lat > 0 ? 45 : -45;
        }
        boolean danger = p.isOnGround() && !supported(c.world, nextStep(p, go ? dirYaw + (float) turn : null, false));
        boolean sneak = danger || style == BridgeStyle.CLASSIC || !go && o > -0.5
                || style == BridgeStyle.NINJA && o > -0.15
                || style == BridgeStyle.WITCHLY && pause > 0;
        boolean jump = style.jumpEvery() > 0 && p.isOnGround() && !danger && go && sinceJump >= style.jumpEvery() && o < -0.4;
        if (jump) sinceJump = 0;
        Steer.press(c, go ? dirYaw + (float) turn : null, sneak, jump, false);
        status = Lang.t("§aqurilyapti");
    }

    /** Oldinga yugurib sakraydi, havoda orqaga burilib tagiga qo'yadi, tushguncha yana oldinga buriladi. */
    private void telly(MinecraftClient c, ClientPlayerEntity p, BridgeConfig cfg, double o, boolean holding) {
        status = Lang.t("§aqurilyapti");
        float off = Math.abs(MathHelper.wrapDegrees(dirYaw - p.getYaw()));
        double lat = lateral(p);
        float move = dirYaw + (Math.abs(lat) > 0.15 ? (lat > 0 ? 45 : -45) : 0);   // chiziqdan chiqsa ichkariga
        if (p.isOnGround()) {
            SmoothLook.exact(p, dirYaw, 25f, 70f);
            boolean danger = !supported(c.world, nextStep(p, move, true));
            boolean ready = off < 12 && holding && Math.abs(lat) < 0.45;
            boolean jump = ready && p.isSprinting() && o > -0.45 && o < 0.25;
            if (ready && danger) jump = true;   // yugurishga joy qolmadi - chetdan sakraydi
            Steer.press(c, off < 60 ? Float.valueOf(move) : null, danger && !jump, jump, !danger || jump);
            return;
        }
        // tushish aniq bo'lsagina oldinga buriladi va oldinga bosadi; aks holda sekinlashib, blok qo'yishda davom etadi
        boolean safe = willLand(c.world, p, 0.026);
        if (safe && p.getVelocity().y < 0) SmoothLook.exact(p, dirYaw, 25f, 70f);
        else build(c, p, cfg, holding);
        Float to = safe || p.getVelocity().y > 0.1 ? Float.valueOf(move) : o > 0.7 ? Float.valueOf(dirYaw + 180) : null;
        Steer.press(c, to, false, false, safe && off < 45);
    }

    /** Oxirgi tickdagi haqiqiy siljish: yerda getVelocity() ishqalanishdan keyingi (kichik) qiymatni beradi. */
    private static Vec3d moved(ClientPlayerEntity p) {
        if (!p.isOnGround()) return p.getVelocity();
        return new Vec3d(p.getX() - p.lastX, 0, p.getZ() - p.lastZ);
    }

    /** Keyingi tickda yerda qayerda bo'lamiz (shiftsiz): qolgan tezlik + oldinga bosish kuchi. */
    private Vec3d nextStep(ClientPlayerEntity p, Float worldYaw, boolean sprint) {
        Vec3d v = p.getVelocity();
        Vec3d to = p.getEntityPos().add(v.x, 0, v.z);
        if (worldYaw == null) return to;
        return to.add(Vec3d.fromPolar(0, worldYaw).multiply(p.getMovementSpeed() * (sprint && !p.isSprinting() ? 1.3 : 1)));
    }

    private float backYaw() {
        return dirYaw + 180 + style.yawOffset() * sideSign;
    }

    /** Keyingi tickdagi ko'z joyidan front yuzasiga qaraydi; pritsel hozir to'g'ri yuzada bo'lsa bosadi. */
    private boolean build(MinecraftClient c, ClientPlayerEntity p, BridgeConfig cfg, boolean holding) {
        BlockPos against = cell(front);
        Direction face = step(front);
        boolean hit = false;
        BlockHitResult look = UseHelper.look(c.world, p, RaycastContext.FluidHandling.NONE);
        if (look != null && look.getBlockPos().equals(against) && look.getSide() == face) {
            hit = true;
            if (holding && score(p.getMainHandStack()) > 0 && c.currentScreen == null
                    && uz.spearlunger.Guard.canPlace(c, p, look)
                    && c.interactionManager.interactBlock(p, Hand.MAIN_HAND, look).isAccepted()) {
                p.swingHand(Hand.MAIN_HAND);
                placed++;
                sinceJump++;
                stuck = 0;
                updateFront(c.world, p);
                against = cell(front);
                face = step(front);
            }
        }
        Vec3d eye = p.getEyePos().add(moved(p));
        double out = beyond(eye);
        // hali yuzaga yetmaganmiz: yetgandagi qarashni oldindan tayyorlab turamiz
        double shift = Math.max(MIN_OUT, out) - out;
        eye = eye.add(dir.multiply(shift / (dir.x * face.getOffsetX() + dir.z * face.getOffsetZ())));
        out = Math.max(MIN_OUT, out);
        // yuzadagi nuqta: uslubning qiyaligi bo'yicha yon siljish, lekin yuzadan chiqmaydi
        Vec3d back = Vec3d.fromPolar(0, backYaw());
        double toward = -(back.x * face.getOffsetX() + back.z * face.getOffsetZ());
        Vec3d mid = against.toCenterPos();
        boolean xFace = face.getAxis() == Direction.Axis.X;
        double sideMove = (xFace ? back.z : back.x) / Math.max(0.3, toward) * out;
        double lat = (xFace ? eye.z - mid.z : eye.x - mid.x) + sideMove;
        lat = MathHelper.clamp(lat, -0.4, 0.4);
        double y = against.getY() + (p.isOnGround() ? 0.55 : 0.5);
        Vec3d to = new Vec3d(xFace ? mid.x + face.getOffsetX() * 0.5 : mid.x + lat, y, xFace ? mid.z + lat : mid.z + face.getOffsetZ() * 0.5);
        Vec3d d = to.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalLength()));
        SmoothLook.exact(p, yaw, pitch, style == BridgeStyle.JUMP ? 70f : 35f);
        return hit;
    }

    private static void release(MinecraftClient c) {
        if (c.player != null) Steer.press(c, null, false, false, false);
    }

    // ------------------------------------------------------------ bloklar
    /** Grip uchun: 3 = arzon (jun, taxta, tosh...), 2 = boshqa to'liq blok, 0 = yaramaydi. */
    public static int score(ItemStack s) {
        if (!(s.getItem() instanceof BlockItem bi)) return 0;
        String id = Grip.id(s);
        if (id.matches("cobblestone|cobbled_deepslate|dirt|netherrack|stone|andesite|diorite|granite|tuff"
                + "|blackstone|end_stone|deepslate|.*_planks|.*_wool|.*terracotta")) return 3;
        Block block = bi.getBlock();
        if (block instanceof BlockWithEntity || block instanceof FallingBlock) return 0;
        if (id.matches(".*(diamond|emerald|netherite|gold|iron|obsidian|tnt|ancient|beacon|lapis|redstone"
                + "|copper|amethyst|anchor|shulker|spawner).*")) return 0;
        return block.getDefaultState().isFullCube(EmptyBlockView.INSTANCE, BlockPos.ORIGIN) ? 2 : 0;
    }

    private static int countBlocks(ClientPlayerEntity p, BridgeConfig cfg) {
        int total = 0;
        for (int i = 0; i < (cfg.fromInventory ? 36 : 9); i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (score(s) > 0) total += s.getCount();
        }
        return total;
    }

    private static boolean enemyNearby(ClientWorld w, ClientPlayerEntity p, BridgeConfig cfg) {
        for (PlayerEntity t : w.getPlayers()) {
            if (t == p || t.isSpectator() || t.isCreative() || t.distanceTo(p) > cfg.enemyRange) continue;
            if (!Friends.is(t)) return true;
        }
        return false;
    }

    private static boolean solid(ClientWorld w, BlockPos pos) {
        return !w.getBlockState(pos).getCollisionShape(w, pos).isEmpty();
    }

    public String hudLine(MinecraftClient c) {
        BridgeConfig cfg = BridgeConfig.get();
        if (!cfg.hud || status == null || c.player == null || state == State.IDLE && !cfg.enabled) return null;
        return "§6" + style.title + ": " + status + " §7| §f" + placed + " §7(" + countBlocks(c.player, cfg) + ")";
    }
}
