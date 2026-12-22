package uz.aimassist;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class AimAssistConfig {
    public boolean enabled = false;
    /** Sozlamalar versiyasi (eski fayl yangi standartlarga o'tkaziladi). */
    public int version = 0;

    // ---- pritsel
    /** Nishon qidirish masofasi (blok). */
    public int range = 6;
    /** Pritseldan shuncha gradus (to'liq burchak) ichidagi eng yaqini olinadi. */
    public int fov = 120;
    /** Qayerga: 0 = gavda, 1 = bosh, 2 = eng yaqin nuqta. */
    public int aimPoint = 0;
    /** Har tickda qolgan burchakning necha % i yopiladi (nishon harakati alohida qo'shiladi). */
    public int strength = 45;
    /** Bir tickda eng ko'pi shuncha gradus. */
    public int maxSpeed = 28;
    public boolean vertical = true;
    public boolean stickyTarget = true;
    public boolean onlyWhileClicking = false;

    // ---- urish
    public boolean autoAttack = true;
    /** Sakrab, faqat tushayotganda (crit) urish. */
    public boolean jumpCrit = true;
    /** Cooldown to'lgach 0..N tick tasodifiy kutish. */
    public int attackRandomDelay = 1;
    public boolean axeShield = true;
    public boolean autoWeapon = true;
    public boolean weaponOnly = false;

    // ---- kimga
    public boolean players = true;
    public boolean mobs = false;
    public boolean ignoreFriends = true;
    public boolean visibleOnly = true;

    // ---- odamga o'xshash
    /** Har soniyada chalg'ish ehtimoli (%) - faqat zarbalar orasida. */
    public int distractChance = 20;
    public int distractAngle = 8;
    public int distractTicks = 8;
    /** Silliq qo'l titrashi (gradus * 10). */
    public int shake = 6;
    public int speedRandom = 25;
    public int reactionTicks = 3;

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
                if (instance.version < 2) {   // eski modul boshqacha ishlagan - yangi standartlar, faqat nishon turi qoladi
                    AimAssistConfig n = new AimAssistConfig();
                    n.enabled = instance.enabled;
                    n.players = instance.players;
                    n.mobs = instance.mobs;
                    n.ignoreFriends = instance.ignoreFriends;
                    n.hud = instance.hud;
                    instance = n;
                }
            }
            instance.version = 2;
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
