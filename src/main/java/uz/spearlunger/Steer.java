package uz.spearlunger;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.util.math.MathHelper;

/** Kamera qayerga qaraganidan qat'i nazar kerakli tomonga yurish - haqiqiy W/A/S/D tugmalari bilan. */
public final class Steer {
    private Steer() {}

    /** Dunyo yo'nalishiga yurish uchun W/A/S/D (qarashga nisbatan 45° qadam bilan); null = yurmaydi. */
    public static void press(MinecraftClient c, Float worldYaw, boolean sneak, boolean jump, boolean sprint) {
        GameOptions o = c.options;
        int k = -1;
        if (worldYaw != null) k = Math.floorMod(Math.round(MathHelper.wrapDegrees(worldYaw - c.player.getYaw()) / 45f), 8);
        o.forwardKey.setPressed(k == 0 || k == 1 || k == 7);
        o.rightKey.setPressed(k == 1 || k == 2 || k == 3);
        o.backKey.setPressed(k == 3 || k == 4 || k == 5);
        o.leftKey.setPressed(k == 5 || k == 6 || k == 7);
        o.sneakKey.setPressed(sneak);
        o.jumpKey.setPressed(jump);
        o.sprintKey.setPressed(sprint);
    }
}
