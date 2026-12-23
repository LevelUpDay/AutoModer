package uz.spearlunger;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.MathHelper;

/**
 * Kamerani haqiqiy sichqonchadek burish: har tickda yo'nalish beriladi (towards), burilish esa har KADRDA bo'lib-bo'lib
 * qo'llanadi (MouseMixin). Sekin boshlanadi, nishonga yaqinlashganda sekinlashadi, qadamlari sichqoncha GCD'siga mos.
 */
public final class SmoothLook {
    private static float stepYaw, stepPitch, doneYaw, donePitch;
    private static float goalYaw, goalPitch;
    private static int idle = 99;
    private static boolean active = false;
    private static float endYaw, endPitch;
    /** O'tgan tickda foydalanuvchining o'zi sichqonchani qancha burgani. */
    private static float userYaw, userPitch;

    private SmoothLook() {}

    /** START_CLIENT_TICK boshida, boshqa modullardan oldin. */
    public static void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null) {
            active = false;
            idle = 99;
            return;
        }
        apply(p, 1f);
        userYaw = active ? MathHelper.wrapDegrees(p.getYaw() - endYaw) : 0;
        userPitch = active ? p.getPitch() - endPitch : 0;
        active = false;
        idle++;
    }

    /** Har kadr. */
    public static void frame() {
        MinecraftClient c = MinecraftClient.getInstance();
        if (c.player == null || !active) return;
        apply(c.player, MathHelper.clamp(c.getRenderTickCounter().getTickProgress(false), 0f, 1f));
    }

    /** Shu tickda (yaw, pitch) tomonga buriladi. maxTurn - bir tickda eng ko'pi (gradus). */
    public static void towards(ClientPlayerEntity p, float yaw, float pitch, float maxTurn) {
        maxTurn = Math.min(maxTurn, cap());
        pitch = MathHelper.clamp(pitch, -90f, 90f);
        boolean fresh = idle > 1;
        float lastYaw = fresh ? 0 : stepYaw, lastPitch = fresh ? 0 : stepPitch;
        // nishonning o'zi ham siljiyapti - shu siljish qo'shilmasa pritsel doim orqada qoladi
        float leadYaw = fresh ? 0 : MathHelper.clamp(MathHelper.wrapDegrees(yaw - goalYaw), -6f, 6f);
        float leadPitch = fresh ? 0 : MathHelper.clamp(pitch - goalPitch, -6f, 6f);
        goalYaw = yaw;
        goalPitch = pitch;
        float dy = MathHelper.wrapDegrees(yaw - p.getYaw()) * 0.45f + leadYaw * 0.55f;
        float dp = (pitch - p.getPitch()) * 0.45f + leadPitch * 0.55f;
        dy = lastYaw * 0.25f + dy * 0.75f;
        dp = lastPitch * 0.25f + dp * 0.75f;
        float len = (float) Math.hypot(dy, dp);
        // qo'l birdan tezlashmaydi
        float max = Math.min(maxTurn, (float) Math.hypot(lastYaw, lastPitch) + Math.max(3f, maxTurn * 0.4f));
        if (len > max) {
            dy *= max / len;
            dp *= max / len;
        }
        stepYaw = dy;
        stepPitch = dp;
        doneYaw = donePitch = 0;
        endYaw = p.getYaw();
        endPitch = p.getPitch();
        active = true;
        idle = 0;
    }

    /** Auto PvP yoqilganda hamma modul uchun umumiy chegara (gradus/tick). */
    public static float limit = 180;

    /** Haqiqiy chegara: yuqoridagi va Anti-cheat "Umumiy chegara"sining kichigi. */
    static float cap() {
        Config.AntiCheat ac = Config.get().ac();
        return ac.smoothRotation ? Math.min(limit, ac.turnLimit) : limit;
    }

    /** Shu tick oxirida aynan (yaw, pitch) bo'ladi (maxTurn yetsa) - aniq vaqtda bosish kerak bo'lgan ishlar uchun. */
    public static void exact(ClientPlayerEntity p, float yaw, float pitch, float maxTurn) {
        maxTurn = Math.min(maxTurn, cap());
        float dy = MathHelper.wrapDegrees(yaw - p.getYaw()), dp = MathHelper.clamp(pitch, -90f, 90f) - p.getPitch();
        float len = (float) Math.hypot(dy, dp), k = len > maxTurn ? maxTurn / len : 1;
        goalYaw = yaw;
        goalPitch = pitch;
        stepYaw = dy * k;
        stepPitch = dp * k;
        doneYaw = donePitch = 0;
        endYaw = p.getYaw();
        endPitch = p.getPitch();
        active = true;
        idle = 0;
    }

    /** Foydalanuvchi sichqonchani nishondan boshqa tomonga keskin buryaptimi. */
    public static boolean userPullsAway(ClientPlayerEntity p, float yaw, float pitch, float degrees) {
        if (Math.hypot(userYaw, userPitch) < degrees) return false;
        return MathHelper.wrapDegrees(yaw - p.getYaw()) * userYaw + (pitch - p.getPitch()) * userPitch < 0;
    }

    /** O'tgan tick oxirida (serverga ketgan) qarash. */
    private static float sentYaw, sentPitch;

    /** END_CLIENT_TICK: shu tickdagi qarash serverga ketdi. */
    public static void sent(MinecraftClient c) {
        if (c.player == null) return;
        sentYaw = c.player.getYaw();
        sentPitch = c.player.getPitch();
    }

    /**
     * Yana (dy, dp) burilsa bir tickdagi jami burilish limit'dan oshib ketmasin (bir tickda ikki modul burishi mumkin):
     * qancha qismi mumkinligi, 0..1.
     */
    public static float allowed(ClientPlayerEntity p, float dy, float dp) {
        float limit = cap();
        if (limit >= 180) return 1;
        float a = MathHelper.wrapDegrees(p.getYaw() - sentYaw), b = p.getPitch() - sentPitch;
        float max = Math.max(limit, (float) Math.hypot(a, b));
        for (float k = 1; k > 0; k -= 0.05f) if (Math.hypot(a + dy * k, b + dp * k) <= max) return k;
        return 0;
    }

    private static void apply(ClientPlayerEntity p, float progress) {
        if (!active) return;
        float g = Rotations.gcd();
        float needYaw = stepYaw * progress - doneYaw, needPitch = stepPitch * progress - donePitch, k = allowed(p, needYaw, needPitch);
        float dy = (int) (needYaw * k / g) * g;
        float dp = (int) (needPitch * k / g) * g;
        if (dy == 0 && dp == 0) return;
        float before = p.getPitch();
        p.changeLookDirection(dy / 0.15, dp / 0.15);
        doneYaw += dy;
        donePitch += dp;
        endYaw += dy;
        endPitch += p.getPitch() - before;
    }
}
