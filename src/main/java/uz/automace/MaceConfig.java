package uz.automace;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class MaceConfig {
    public boolean enabled = true;
    /** Mace'ga o'zi o'tsin (OFF - faqat qo'lda mace bo'lsa uradi). */
    public boolean autoSwitch = true;
    /** 0 = avto (zirhliga Breach, qolganiga Density), 1 = Density, 2 = Breach, 3 = Wind Burst. */
    public int prefer = 0;
    /** Urgandan keyin: 0 = mace'da qoladi, 1 = eski slotga qaytadi. */
    public int after = 1;
    /** Eski slotga qaytishdan oldin kutish (tick). */
    public int returnDelay = 8;
    /** Shu tushishdan (blok) keyin uradi. */
    public int minFall = 2;
    /** Urish masofasi (0.1 blok). */
    public int reachTenths = 33;
    /** 0 = eng kuchli (yerga tegishdan oldingi oxirgi tickda - tushish masofasi maksimal), 1 = darhol. */
    public int timing = 0;
    /** Faqat pritsel nishonda bo'lsa (OFF - eng yaqin nishonga o'zi qaraydi). */
    public boolean requireCrosshair = false;
    /** Zarbalar orasidagi eng kam kechikish (tick). */
    public int delay = 4;
    public boolean players = true;
    public boolean mobs = false;
    public boolean ignoreFriends = true;
    /** Kombo, 1-zarba: baland tushayotganda spear zaryadi (o'ng tugma) - tushish tezligi zararni oshiradi. */
    public boolean useSpear = true;
    /** Kombo, 2-zarba: mace'dan oldin qilich (nishon qalqon ushlamagan va mace'ga vaqt yetsa). */
    public boolean useSword = true;
    /** Nishon qalqon ushlasa qilich o'rniga bolta bilan o'chiradi, keyin mace. */
    public boolean axeShield = true;
    /** Bolta hotbar'da bo'lmasa (faqat qalqonga qarshi) inventardan oladi va keyin joyiga qaytaradi. */
    public boolean axeFromInventory = true;
    /** Ostingizdagi nishon gorizontal shundan yaqin bo'lsa kombo boshlanadi (0.1 blok). */
    public int rangeTenths = 40;
    /** Eski fayldagi sozlamalarni bir marta yangilash uchun. */
    public int version = 0;
    public boolean messages = false;
    public boolean hud = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static MaceConfig instance = new MaceConfig();

    public static MaceConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("automace.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                MaceConfig c = GSON.fromJson(Files.readString(p), MaceConfig.class);
                if (c != null) instance = c;
            }
            if (instance.version < 1) {
                instance.version = 1;
                if (instance.returnDelay == 0) instance.returnDelay = 3;
            }
            if (instance.version < 3 && instance.returnDelay < 8) instance.returnDelay = 8;   // mace qo'lda ko'rinsin
            instance.version = 3;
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
