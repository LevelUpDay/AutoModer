package uz.autocpvp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class CpvpConfig {
    public boolean enabled = false;
    /** 1 = eski Crystal HUD sozlamalari Auto CPVP'ga ko'chirilgan. */
    public int version = 0;

    // ---- HUD
    public boolean hud = true;
    /** Joylar faqat qo'lda end crystal bo'lsa ko'rsatiladi. */
    public boolean onlyHolding = true;
    public int range = 12;
    /** Nechta eng yaxshi joy ko'rsatiladi. */
    public int count = 3;

    // ---- zarar chegaralari (yarim yurak)
    public int minDamage = 2;
    public int maxSelf = 10;
    public boolean ignoreFriends = true;

    // ---- hujum
    /** Obsidian/bedrock ustiga crystal qo'yadi. */
    public boolean placeCrystal = true;
    /** Zarar beradigan crystal'ni portlatadi. */
    public boolean breakCrystal = true;
    /** Obsidianni o'zi qo'yish: 0 = yo'q, 1 = dushmanni urgach, 2 = har doim (yaqinda dushman bo'lsa). */
    public int obsidian = 1;
    /** Player Chase bilan yetib borgach obsidian + crystal. */
    public boolean afterChase = true;
    /** Dushmanga tegib turgan bo'lsak portlatishdan oldin orqaga yuradi. */
    public boolean stepBack = true;
    /** Dushman hali oldingi zarbadan himoyada (0.5 s) bo'lsa portlatmay kutadi. */
    public boolean waitHurt = true;

    // ---- qochish
    public boolean escape = true;
    public int escapePops = 2;
    /** Shu vaqt (tick) ichida. */
    public int escapeWindow = 60;
    /** Totem tugaganda ham, jon shundan kam bo'lsa (0 = yo'q). */
    public int escapeHealth = 8;
    public boolean eatAfter = true;

    // ---- odamga o'xshash
    /** Narsa qo'lda kamida shuncha tick turadi, keyin ishlatiladi. */
    public int holdTicks = 1;
    /** Bosishlar orasida eng kami (tick) va tasodifiy qo'shimcha. */
    public int delay = 2;
    public int randomDelay = 1;
    public int turnSpeed = 45;
    public boolean fromInventory = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static CpvpConfig instance = new CpvpConfig();

    public static CpvpConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("crystalhud.json"); }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                CpvpConfig c = GSON.fromJson(Files.readString(p), CpvpConfig.class);
                if (c != null) instance = c;
                if (instance.version < 1) {
                    instance.enabled = false;   // endi o'zi hujum ham qiladi - birinchi marta o'yinchi o'zi yoqsin
                    instance.maxSelf = 10;
                }
                // 6 to'liq Protection IV netherite'dagi dushman uchun juda baland edi: crystal deyarli qo'yilmasdi
                if (instance.version < 2 && instance.minDamage == 6) instance.minDamage = 2;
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
