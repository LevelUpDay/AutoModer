package uz.aimassist;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class AimAssistConfig {
    public boolean enabled = false;

    // ---- nishon
    /** Nishon qidirish masofasi (blok). */
    public int range = 6;
    /** Pritseldan shuncha gradus ichidagilar olinadi. */
    public int fov = 90;
    /** Qayerga: 0 = gavda, 1 = bosh, 2 = eng yaqin nuqta. */
    public int aimPoint = 0;
    public boolean players = true;
    public boolean mobs = false;
    public boolean ignoreFriends = true;
    public boolean visibleOnly = true;
    /** Tanlangan nishondan boshqasiga sakramaydi (u FOV/masofadan chiqmaguncha). */
    public boolean stickyTarget = true;
    /** Faqat chap tugma bosib turilganda nishonga tortadi. */
    public boolean onlyWhileClicking = false;
    /** Faqat qo'lda qurol (qilich/bolta/mace/nayza/trident) bo'lsa. */
    public boolean weaponOnly = false;

    // ---- burilish
    /** Tortish kuchi: har tickda qolgan burchakning necha % i (10..100). */
    public int strength = 35;
    /** Bir tickda eng ko'pi shuncha gradus. */
    public int maxSpeed = 25;
    /** Vertikal (pitch) ham tortilsinmi. */
    public boolean vertical = true;

    // ---- anti-cheat (odamga o'xshash)
    /** Har soniyada chalg'ish ehtimoli (%): nishondan biroz chetga qochib, keyin qaytadi. */
    public int distractChance = 15;
    /** Chalg'iganda nishondan necha gradus chetga ketadi. */
    public int distractAngle = 12;
    /** Chalg'ish necha tick davom etadi (eng ko'pi). */
    public int distractTicks = 10;
    /** Mayda qo'l titrashi (gradus * 10). */
    public int shake = 6;
    /** Tezlik har tick tasodifiy ±% ga o'zgaradi. */
    public int speedRandom = 30;
    /** Hitbox ichida nishon nuqtasi asta-sekin "suzib" turadi. */
    public boolean wanderPoint = true;
    /** Yangi nishonga o'tganda shuncha tick reaksiya kechikishi (eng ko'pi). */
    public int reactionTicks = 3;
    /** Burilishni sichqoncha sezgirligi qadamiga (GCD) moslash. */
    public boolean gcdFix = true;

    // ---- o'zi urish
    /** Cooldown tugashi bilan o'zi uradi (pritsel nishonda bo'lsa). */
    public boolean autoAttack = false;
    /** Cooldown necha % to'lganda uradi. */
    public int attackCharge = 100;
    /** Cooldown to'lgach 0..N tick tasodifiy kutish. */
    public int attackRandomDelay = 2;
    /** Chalg'iganda urmaslik. */
    public boolean noHitWhileDistracted = true;
    /** Sakrab urish (crit): cooldown tugay deganda sakraydi va tushayotganda uradi. */
    public boolean jumpCrit = false;
    /** Sakrab urishda tushishni kutish chegarasi (tick) - keyin baribir uradi. */
    public int critWaitTicks = 12;

    public boolean hud = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static AimAssistConfig instance = new AimAssistConfig();

    public static AimAssistConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("aimassist.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                AimAssistConfig c = GSON.fromJson(Files.readString(p), AimAssistConfig.class);
                if (c != null) instance = c;
            }
            save();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void save() {
        try {
            Files.writeString(path(), GSON.toJson(instance));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
