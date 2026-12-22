package uz.friends;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttackRangeComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import uz.spearlunger.Lang;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Do'stlar: hamma modul nishon tanlashda {@link #is} ni so'raydi, zarbaning o'zini esa mixin'lar to'xtatadi. */
public final class Friends {
    private static final double RANGE = 64;
    private static final int ADDED = 0xFFFFFF, REMOVED = 0xFF4040;

    private record Glow(long until, int color) {}

    private static final Map<UUID, Glow> glow = new HashMap<>();
    private static long warned = 0;

    private Friends() {}

    // ------------------------------------------------------------ ro'yxat
    public static boolean listed(String name) {
        for (String f : FriendsConfig.get().names) if (f.equalsIgnoreCase(name)) return true;
        return false;
    }

    /** Shu mavjudotga tegmaslik kerakmi. */
    public static boolean is(Entity e) {
        return e instanceof PlayerEntity && FriendsConfig.get().enabled && listed(e.getName().getString());
    }

    public static void add(String name) {
        if (listed(name)) return;
        FriendsConfig.get().names.add(name);
        FriendsConfig.save();
    }

    public static void remove(String name) {
        FriendsConfig.get().names.removeIf(f -> f.equalsIgnoreCase(name));
        FriendsConfig.save();
    }

    // ------------------------------------------------------------ tugma
    static void tick(MinecraftClient c) {
        while (FriendsClient.keyAdd.wasPressed()) {
            if (c.player != null && c.world != null && c.currentScreen == null && FriendsConfig.get().enabled) toggle(c, c.player);
        }
    }

    private static void toggle(MinecraftClient c, ClientPlayerEntity p) {
        PlayerEntity t = aimed(c, p);
        if (t == null) {
            // g'ildirak tugmasi blok olishga ham ishlaydi - blokka qarab turganda jim turamiz
            if (c.crosshairTarget == null || c.crosshairTarget.getType() == HitResult.Type.MISS) {
                p.sendMessage(Text.literal(Lang.t("§7Pritselda o'yinchi yo'q")), true);
            }
            return;
        }
        String name = t.getName().getString();
        boolean add = !listed(name);
        if (add) add(name); else remove(name);
        glow.put(t.getUuid(), new Glow(System.currentTimeMillis() + FriendsConfig.get().outlineSec * 1000L, add ? ADDED : REMOVED));
        p.sendMessage(Text.literal((add ? "§a+ §f" : "§c- §f") + name + Lang.t(add ? " §ado'st bo'ldi" : " §cendi do'st emas")), true);
        p.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4f, add ? 1.4f : 0.7f);
    }

    /** Pritseldagi (yoki unga juda yaqin) o'yinchi; uzoqdagini aniq nishonga olish shart emas. */
    private static PlayerEntity aimed(MinecraftClient c, ClientPlayerEntity p) {
        Vec3d eye = p.getEyePos(), look = p.getRotationVec(1f);
        PlayerEntity best = null;
        double bestAngle = Double.MAX_VALUE;
        for (PlayerEntity e : c.world.getPlayers()) {
            double d = e.distanceTo(p);
            if (e == p || !e.isAlive() || e.isSpectator() || d > RANGE) continue;
            if (e.getBoundingBox().expand(0.1 + d * 0.015).raycast(eye, eye.add(look.multiply(RANGE + 2))).isEmpty()) continue;
            if (!seen(c, p, eye, e.getEyePos()) && !seen(c, p, eye, e.getBoundingBox().getCenter())) continue;
            double angle = -look.dotProduct(e.getBoundingBox().getCenter().subtract(eye).normalize());
            if (angle < bestAngle) {
                bestAngle = angle;
                best = e;
            }
        }
        return best;
    }

    private static boolean seen(MinecraftClient c, ClientPlayerEntity p, Vec3d from, Vec3d to) {
        return c.world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, p)).getType() == HitResult.Type.MISS;
    }

    // ------------------------------------------------------------ chiziq
    /** Chiziq rangi yoki -1. */
    public static int outline(Entity e) {
        if (glow.isEmpty() || !(e instanceof PlayerEntity)) return -1;
        Glow g = glow.get(e.getUuid());
        if (g == null) return -1;
        if (System.currentTimeMillis() < g.until) return g.color;
        glow.remove(e.getUuid());
        return -1;
    }

    // ------------------------------------------------------------ himoya
    /** Qo'lda bosilgan zarba do'stga tegadimi. */
    public static boolean blocksAttack(MinecraftClient c) {
        if (c.player == null || c.world == null || !FriendsConfig.get().guard) return false;
        Entity f = c.crosshairTarget instanceof EntityHitResult h && is(h.getEntity()) ? h.getEntity()
                : c.player.getMainHandStack().contains(DataComponentTypes.PIERCING_WEAPON) ? onSpear(c, 0) : null;
        if (f != null) warn(c.player, f);
        return f != null;
    }

    /** Nayza bosib turilganda (zaryad) ham yo'lidagi hammani uradi. */
    public static boolean blocksCharge(MinecraftClient c) {
        if (c.player == null || c.world == null || !FriendsConfig.get().guard) return false;
        ItemStack s = c.player.isUsingItem() ? c.player.getActiveItem() : c.player.getMainHandStack();
        if (!s.contains(DataComponentTypes.KINETIC_WEAPON)) return false;
        Entity f = onSpear(c, 1.5 + c.player.getVelocity().length() * 3);
        if (f != null) warn(c.player, f);
        return f != null;
    }

    /** Nayza bitta emas, chiziqdagi hamma mavjudotni teshib o'tadi. */
    public static Entity onSpear(MinecraftClient c, double extra) {
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null || FriendsConfig.get().names.isEmpty()) return null;
        AttackRangeComponent r = p.getMainHandStack().get(DataComponentTypes.ATTACK_RANGE);
        double reach = (r == null ? p.getEntityInteractionRange() : r.getEffectiveMaxRange(p)) + extra;
        double margin = 0.15 + (r == null ? 0 : r.hitboxMargin());
        Vec3d eye = p.getEyePos(), end = eye.add(p.getRotationVec(1f).multiply(reach));
        for (PlayerEntity e : c.world.getPlayers()) {
            if (e == p || !is(e)) continue;
            var box = e.getBoundingBox().expand(margin);
            if (box.contains(eye) || box.raycast(eye, end).isPresent()) return e;
        }
        return null;
    }

    private static void warn(ClientPlayerEntity p, Entity f) {
        long now = System.currentTimeMillis();
        if (now - warned < 700) return;
        warned = now;
        p.sendMessage(Text.literal("§a" + f.getName().getString() + Lang.t(" §7- do'stingiz, urilmadi")), true);
    }
}
