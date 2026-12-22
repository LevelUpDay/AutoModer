package uz.playerchase;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class PlayerChaseConfig {
    /** Yoqilsa nishonga boradi, yetgach (yoki imkoni qolmasa) o'zi o'chadi. O'yinga kirganda har doim o'chiq. */
    public boolean enabled = false;
    public int version = 0;
    /** Nishon qidirish masofasi (blok). */
    public int range = 80;
    /** 0 = eng yaqin, 1 = pritselga eng yaqin. */
    public int targetSelect = 0;
    public boolean ignoreFriends = true;

    public boolean useElytra = true;
    /** Nishondan shuncha baland uchadi, keyin elytra'ni yechib mace bilan tushadi. */
    public int attackHeight = 12;
    /** Firework'lar orasida eng kami (tick). */
    public int fireworkDelay = 15;
    /** Elytra shundan kam durability bo'lsa ishlatilmaydi. */
    public int minDurability = 5;

    public boolean usePearl = true;
    /** Bitta quvishda eng ko'pi bilan nechta pearl. */
    public int maxPearls = 4;

    /** Kerakli narsa hotbar'da bo'lmasa E bilan inventardan oladi, tugagach qaytaradi. */
    public boolean fromInventory = true;
    /** Yerda yetib borsa qilich bilan bir marta uradi. */
    public boolean hitOnArrive = true;
    /** Kamera bir tickda eng ko'pi bilan shuncha gradus buriladi. */
    public int turnSpeed = 18;
    /** Eng ko'pi shuncha tick ishlaydi. */
    public int timeoutTicks = 800;

    public boolean messages = true;
    public boolean hud = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static PlayerChaseConfig instance = new PlayerChaseConfig();

    public static PlayerChaseConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("playerchase.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                PlayerChaseConfig c = GSON.fromJson(Files.readString(p), PlayerChaseConfig.class);
                if (c != null) instance = c;
                if (instance.version < 2) {   // eski sozlamalar boshqa uchish mantig'iga moslangan edi
                    int range = instance.range, select = instance.targetSelect;
                    boolean friends = instance.ignoreFriends;
                    instance = new PlayerChaseConfig();
                    instance.range = range;
                    instance.targetSelect = select;
                    instance.ignoreFriends = friends;
                }
            }
            instance.version = 2;
            instance.enabled = false;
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
