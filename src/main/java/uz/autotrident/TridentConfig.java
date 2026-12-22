package uz.autotrident;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class TridentConfig {
    public boolean enabled = false;
    /** Riptide hujumi: 0 = avto (mace bo'lsa tepadan mace, bo'lmasa to'g'ridan), 1 = mace, 2 = to'g'ridan (riptide zarbasi). */
    public int attack = 0;
    /** Nishondan eng ko'pi bilan shuncha blok balandga ko'tariladi (mace uchun). */
    public int maxHeight = 25;
    /** Nishon qidirish masofasi (Riptide). */
    public int range = 30;
    /** Nishon pritselga shuncha gradus yaqin bo'lishi kerak. */
    public int fov = 40;
    /** Quruq joyda paqirdagi suvni oyoq ostiga quyib Riptide qiladi. */
    public boolean water = true;
    /** Uchayotganda nishon tomon o'zi boshqaradi. */
    public boolean steer = true;

    /** Tugmasiz, pritselga yaqin nishon ko'rinsa o'zi otadi. */
    public boolean autoThrow = false;
    public int throwRange = 40;
    /** Bundan yaqin bo'lsa otmaydi (qilich qulayroq). */
    public int throwMin = 5;
    /** Loyalty'siz tridentni ham otadi (qaytib kelmaydi). */
    public boolean throwWithoutLoyalty = false;
    /** Momaqaldiroqda Channeling'li tridentni afzal ko'radi. */
    public boolean channeling = true;

    public boolean fromInventory = true;
    public boolean players = true;
    public boolean mobs = false;
    public boolean ignoreFriends = true;
    public boolean messages = true;
    public boolean hud = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static TridentConfig instance = new TridentConfig();

    public static TridentConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("autotrident.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                TridentConfig c = GSON.fromJson(Files.readString(p), TridentConfig.class);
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
