package uz.zoom;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;

/** Zoom: tugma bosib turilganda ko'rish burchagi (FOV) kichrayadi, g'ildirak bilan kuchi o'zgaradi. */
public final class Zoom {
    private static final double MIN = 1.5, MAX = 30;

    private static boolean active = false;
    /** Shu yaqinlashtirishdagi kuch (g'ildirak o'zgartiradi; keyingi safar yana sozlamadagidan). */
    private static double target = 4;
    /** Hozirgi (silliq o'zgarayotgan) kuch; 1 = oddiy. */
    private static double now = 1;
    private static long last = 0;

    private Zoom() {}

    static void tick(MinecraftClient c) {
        ZoomConfig cfg = ZoomConfig.get();
        boolean was = active;
        boolean pressed = false;
        while (ZoomClient.keyZoom.wasPressed()) pressed = true;
        if (!cfg.enabled || c.player == null || c.currentScreen != null) active = false;
        else if (cfg.toggle) active ^= pressed;
        else active = ZoomClient.keyZoom.isPressed();
        if (active && !was) target = MathHelper.clamp(cfg.zoomTenths / 10.0, MIN, MAX);
    }

    public static boolean active() { return active; }

    /** GameRendererMixin: har kadr. */
    public static float fov(float fov) {
        long t = System.nanoTime();
        double dt = Math.min(0.1, (t - last) / 1e9), to = active ? target : 1;
        last = t;
        now = ZoomConfig.get().smooth ? now + (to - now) * (1 - Math.exp(-dt * 18)) : to;
        if (Math.abs(now - to) < 0.005) now = to;
        return now == 1 ? fov : (float) Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(fov) / 2) / now));
    }

    /** MouseMixin: sichqoncha burilishi shuncha ko'paytiriladi. */
    public static double mouse() { return now > 1 && ZoomConfig.get().slowMouse ? 1 / now : 1; }

    /** MouseMixin: true = g'ildirak yaqinlashtirishga ketdi (slot almashmaydi). */
    public static boolean scroll(double vertical) {
        if (!active || !ZoomConfig.get().scroll || MinecraftClient.getInstance().currentScreen != null) return false;
        target = MathHelper.clamp(target * Math.pow(1.2, Math.signum(vertical)), MIN, MAX);
        return true;
    }
}
