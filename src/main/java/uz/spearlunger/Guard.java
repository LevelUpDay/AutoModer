package uz.spearlunger;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.spearlunger.gui.Module;
import uz.spearlunger.gui.Modules;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Anti-cheat nazoratchisi. Modul zarba berishdan oldin canHit, blok qo'yishdan oldin canPlace so'raydi: vanilla
 * o'yinchi qila olmaydigan harakat bo'lsa false - modul keyingi tickda yana urinadi. O'yinchining o'z bosishlariga
 * tegilmaydi. Server ketma-ket orqaga tortsa yoki "hammasini to'xtatish" tugmasi bosilsa modullarni vaqtincha o'chiradi.
 */
public final class Guard {
    public enum Reason {
        REACH("uzoq"), LOOK("qaramagan"), WALL("devor ortida"), HANDS("qo'l band"), GAP("juda tez");

        public final String title;
        int count = 0;

        Reason(String title) { this.title = title; }

        public int count() { return count; }
    }

    private static final Random RNG = new Random();
    private static int now = 0, nextHit = 0, nextPlace = 0;

    private Guard() {}

    // ------------------------------------------------------------ zarba va blok
    /** Shu nishonni hozir urish mumkinmi. true bo'lsa zarba berildi deb hisoblanadi. */
    public static boolean canHit(MinecraftClient c, ClientPlayerEntity p, Entity target) {
        Config.AntiCheat ac = Config.get().ac();
        if (ac.freeHands && !handsFree(c, p)) return deny(Reason.HANDS);
        Vec3d eye = p.getEyePos();
        Box box = target.getBoundingBox();
        // creative yoki atribut bilan uzaygan qo'l - server ham ruxsat beradi
        double reach = Math.max(ac.hitReach / 10.0, p.getEntityInteractionRange() > 3 ? p.getEntityInteractionRange() : 0);
        if (Rotations.boxDistance(eye, box) > reach) return deny(Reason.REACH);
        Vec3d at = box.contains(eye) ? eye : box.expand(0.05).raycast(eye, eye.add(p.getRotationVec(1f).multiply(reach + 0.5))).orElse(null);
        if (ac.hitLook && at == null) return deny(Reason.LOOK);
        if (ac.hitWalls) {
            Vec3d end = at != null ? at : box.getCenter();
            BlockHitResult wall = c.world.raycast(new RaycastContext(eye, end, RaycastContext.ShapeType.OUTLINE,
                    RaycastContext.FluidHandling.NONE, p));
            if (wall.getType() == HitResult.Type.BLOCK && wall.getPos().squaredDistanceTo(eye) < end.squaredDistanceTo(eye) - 0.01) {
                return deny(Reason.WALL);
            }
        }
        if (now < nextHit) return deny(Reason.GAP);
        nextHit = now + ac.hitGap + (ac.hitRandom > 0 ? RNG.nextInt(ac.hitRandom + 1) : 0);
        return true;
    }

    /** Shu blok yuzasini hozir bosish mumkinmi. */
    public static boolean canPlace(MinecraftClient c, ClientPlayerEntity p, BlockHitResult hit) {
        Config.AntiCheat ac = Config.get().ac();
        if (ac.freeHands && !handsFree(c, p)) return deny(Reason.HANDS);
        if (ac.placeLook) {
            BlockHitResult look = UseHelper.look(c.world, p, RaycastContext.FluidHandling.NONE);
            if (look == null || !look.getBlockPos().equals(hit.getBlockPos()) || look.getSide() != hit.getSide()) return deny(Reason.LOOK);
        }
        if (now < nextPlace) return deny(Reason.GAP);
        nextPlace = now + ac.placeGap;
        return true;
    }

    private static boolean handsFree(MinecraftClient c, ClientPlayerEntity p) {
        return !p.isUsingItem() && c.currentScreen == null;
    }

    private static boolean deny(Reason r) {
        r.count++;
        return false;
    }

    // ------------------------------------------------------------ orqaga tortish (setback)
    /** Bundan uzoqqa ko'chirish - oddiy teleport (/tp, pearl), orqaga tortish emas. */
    private static final double SETBACK_MAX = 8;
    private static final ArrayDeque<Integer> backs = new ArrayDeque<>();
    private static int calmUntil = 0, setbackCount = 0;
    private static Object world = null;

    public static int setbackCount() { return setbackCount; }

    /** Server joyimizni o'zgartirdi (mixin): before - shu paketgacha turgan joyimiz. */
    public static void moved(ClientPlayerEntity p, Vec3d before) {
        Config.AntiCheat ac = Config.get().ac();
        if (now < calmUntil || p.hasVehicle() || p.getEntityPos().distanceTo(before) > SETBACK_MAX) return;
        setbackCount++;
        backs.addLast(now);
        while (backs.peekFirst() < now - 200) backs.pollFirst();
        if (!ac.pauseOnSetback || backs.size() < ac.setbacks || !stopped.isEmpty()) return;
        backs.clear();
        if (stop(ac.pauseSeconds * 20)) {
            p.sendMessage(Text.literal(Lang.t("§eAnti-cheat: server sizni ketma-ket orqaga tortdi - modullar to'xtatildi: ")
                    + ac.pauseSeconds + Lang.t(" sek")), false);
        }
    }

    // ------------------------------------------------------------ modullarni to'xtatish
    private static final List<Module> stopped = new ArrayList<>();
    /** Shu tickda qaytadi (Integer.MAX_VALUE = tugma yana bosilguncha). */
    private static int resumeAt = 0;

    public static boolean isStopped() { return !stopped.isEmpty(); }

    /** PvP va Movement modullarini o'chiradi va eslab qoladi. Friends qoladi - do'stlar himoyada tursin. */
    private static boolean stop(int ticks) {
        for (Module m : Modules.all()) {
            boolean acts = m.category == Module.Category.PVP || m.category == Module.Category.MOVEMENT;
            if (acts && m.toggleable() && m.isEnabled() && !m.name.equals("Friends")) stopped.add(m);
        }
        for (Module m : stopped) m.applyEnabled(false);
        resumeAt = ticks == Integer.MAX_VALUE ? ticks : now + ticks;
        return !stopped.isEmpty();
    }

    /** To'xtatilganlarni qaytaradi (o'yinchi orada o'zi yoqqani o'zgarmaydi). */
    private static void resume() {
        if (stopped.isEmpty()) return;
        for (Module m : stopped) m.applyEnabled(true);
        stopped.clear();
        Modules.saveAll();
    }

    /** O'yindan chiqishda: to'xtatilgan modullar o'chiq holda saqlanib qolmasin. */
    public static void quit(MinecraftClient c) {
        resume();
    }

    /** START_CLIENT_TICK, modullardan oldin. */
    public static void tick(MinecraftClient c) {
        now++;
        ClientPlayerEntity p = c.player;
        while (SpearLungerClient.keyStop.wasPressed()) {
            if (p == null) continue;
            boolean was = isStopped();
            if (was) resume();
            else if (!stop(Integer.MAX_VALUE)) {
                p.sendMessage(Text.literal(Lang.t("§7Anti-cheat: yoqilgan modul yo'q")), true);
                continue;
            }
            p.sendMessage(Text.literal(was ? Lang.t("§aAnti-cheat: modullar qaytdi") : Lang.t("§cAnti-cheat: hamma modul to'xtatildi §7(yana bossangiz qaytadi)")), true);
        }
        if (p == null) {
            resume();
            world = null;
            return;
        }
        if (c.world != world || !p.isAlive()) {   // kirish, dunyo almashish, qayta tug'ilish
            world = c.world;
            calmUntil = now + 100;
            backs.clear();
        }
        // pearl yaqinga tushsa ham teleport bo'ladi
        if (now % 5 == 0 && !c.world.getEntitiesByClass(EnderPearlEntity.class, p.getBoundingBox().expand(64), e -> e.getOwner() == p).isEmpty()) {
            calmUntil = Math.max(calmUntil, now + 40);
        }
        if (isStopped() && resumeAt != Integer.MAX_VALUE && now >= resumeAt) {
            resume();
            p.sendMessage(Text.literal(Lang.t("§aAnti-cheat: modullar qaytdi")), true);
        }
    }
}
