package uz.autopvp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Auto PvP: qo'lda nima bo'lsa shundan foydalanib to'liq kuchda jang qiladi. Bu yerda faqat ruxsatlar va chegaralar -
 * qaysi usul mosligini PvpController har tickda narsalar, masofa va jonga qarab o'zi tanlaydi.
 */
public class PvpConfig {
    /** Tugma (standart K) bilan yoqiladi, o'chirguningizcha o'zi jang qiladi. */
    public boolean enabled = false;
    /** Nishon qidirish masofasi (blok). */
    public int range = 48;

    // ---- nimadan foydalansin
    /** Qo'ldagi eng kuchli qurol (qilich, bolta, nayza, trident, mace, asbob) yoki bo'sh qo'l. */
    public boolean melee = true;
    public boolean crystal = true;
    /** Obsidianni o'zi qo'yadi (o'chiq bo'lsa faqat tayyor obsidian/bedrock). */
    public boolean obsidian = true;
    /** Mace: wind charge bilan ko'tarilib yoki tushayotganda. */
    public boolean mace = true;
    /** Nayza bilan uchib borish. */
    public boolean lunge = true;
    public boolean elytra = true;
    public boolean pearl = true;
    /** Kamon, arbalet, Loyalty trident, qor to'pi/tuxum. */
    public boolean ranged = true;
    public boolean shield = true;
    /** Cobweb va lava: dushman oyog'iga (lava keyin paqirga qaytarib olinadi). */
    public boolean traps = true;
    /** TNT minecart (rail + cart + kamon/arbalet): yaqindagi dushman oyog'iga. */
    public boolean tnt = true;
    /** Suv: yonayotganda o'zini o'chirish, cobweb'ni yuvish. */
    public boolean water = true;
    /** Bloklar: davolanishdan oldin devor, jar ustidan ko'prik. */
    public boolean blocks = true;
    public boolean potions = true;
    public boolean food = true;
    /** Hotbar'da yo'q narsani E bilan inventardan oladi. */
    public boolean inventory = true;

    // ---- cheklovlar
    /** Crystal'dan o'zimizga eng ko'p zarar (yarim yurak). */
    public int maxSelf = 10;
    /** Qochish uchun qoldiriladigan pearl. */
    public int keepPearls = 1;
    public int pearlDist = 14;
    public int flyDist = 16;
    /** Bir tickda eng ko'p burilish (gradus). */
    public int turnSpeed = 35;
    /** Jar, bo'shliq, lava tomonga yurmaydi. */
    public boolean edgeSafe = true;

    // ---- harakat
    public boolean walk = true;
    /** Nishon atrofida yonga yurish. */
    public boolean strafe = true;
    /** Bir nechta dushman: o'rab olishlariga yo'l qo'ymaydi, ertaroq chekinadi. */
    public boolean crowd = true;
    /** Sakrab crit urish. */
    public boolean crit = true;

    // ---- omon qolish
    /** Jon shundan kam/teng bo'lsa davolanadi. */
    public int eatHealth = 10;
    public boolean retreatPearl = true;
    /** Jon + absorption shundan kam/teng bo'lsa totemni chap qo'lga oladi (0 = o'chiq). */
    public int totemHealth = 14;
    public boolean totem = true;

    // ---- nishon
    public boolean players = true;
    public boolean mobs = false;
    /** O'z jamoamizdagilar (BedWars va h.k.). */
    public boolean ignoreTeam = true;
    /** Ro'yxatda (Tab) yo'q "o'yinchilar" - do'kondor NPC'lar. */
    public boolean ignoreNpc = true;
    public boolean messages = true;
    public boolean hud = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static PvpConfig instance = new PvpConfig();

    public static PvpConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("autopvp.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                PvpConfig c = GSON.fromJson(Files.readString(p), PvpConfig.class);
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
