package uz.autocpvp;

import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.explosion.ExplosionImpl;
import uz.spearlunger.Grip;

/** End crystal portlashi (kuch 6) qancha zarar beradi - vanilla formulasi: masofa, to'siq, qiyinlik, zirh, sehrlar. */
final class Blast {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private Blast() {}

    static float damage(ClientWorld w, Vec3d boom, LivingEntity e) {
        double dist = Math.sqrt(e.squaredDistanceTo(boom)) / 12.0;
        if (dist > 1.0) return 0;
        return reduce(w, e, raw((1.0 - dist) * ExplosionImpl.calculateReceivedDamage(boom, e)));
    }

    /** To'siqsiz hisob (tez) - eng ko'pi shuncha bo'lishi mumkin. */
    static float upperBound(ClientWorld w, Vec3d boom, LivingEntity e) {
        double dist = Math.sqrt(e.squaredDistanceTo(boom)) / 12.0;
        return dist > 1.0 ? 0 : reduce(w, e, raw(1.0 - dist));
    }

    private static float raw(double impact) {
        return (float) ((impact * impact + impact) / 2.0 * 7.0 * 12.0 + 1.0);
    }

    private static float reduce(ClientWorld w, LivingEntity e, float dmg) {
        switch (w.getDifficulty()) {
            case PEACEFUL -> { return 0; }
            case EASY -> dmg = Math.min(dmg / 2 + 1, dmg);
            case HARD -> dmg *= 1.5f;
            default -> { }
        }
        float armor = e.getArmor(), tough = (float) e.getAttributeValue(EntityAttributes.ARMOR_TOUGHNESS);
        float g = MathHelper.clamp(armor - dmg / (2.0f + tough / 4.0f), armor * 0.2f, 20.0f);
        dmg *= 1.0f - g / 25.0f;
        if (e.hasStatusEffect(StatusEffects.RESISTANCE)) {
            dmg *= Math.max(0, 1 - 0.2f * (e.getStatusEffect(StatusEffects.RESISTANCE).getAmplifier() + 1));
        }
        int epf = 0;
        for (EquipmentSlot s : ARMOR) {
            ItemStack st = e.getEquippedStack(s);
            if (!st.isEmpty()) epf += Grip.enchant(st, "protection") + 2 * Grip.enchant(st, "blast_protection");
        }
        return dmg * (1 - Math.min(20, epf) / 25f);
    }
}
