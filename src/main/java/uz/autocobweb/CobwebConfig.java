package uz.autocobweb;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class CobwebConfig {
    public boolean enabled = true;

    /** Joyida turgan / devorga tiqilib qolgan dushman oyog'iga. */
    public boolean trapStill = true;
    /** Shuncha tick deyarli qimirlamasa "turibdi" deb hisoblanadi. */
    public int stillTicks = 4;
    /** Oldingizga yugurib/sakrab kelayotgan dushman yo'liga (tushadigan joyiga). */
    public boolean trapApproach = true;
    /** Shu masofadan yaqin kelsa (blok). */
    public int approachDist = 5;
    /** Dushman qayerda bo'lishini necha tick oldinga hisoblash. */
    public int lookahead = 3;
    /** Dushman birinchi ipga tushgach gavda balandligiga ham (2-qavat) qo'yish ehtimoli (foiz). */
    public int doubleWebChance = 40;

    /** Ustingizdan (mace bilan) tushayotgan dushman bo'lsa boshingiz ustiga. */
    public boolean antiMace = true;
    /** Anti-web: siz ipda qolsangiz suv paqiri bilan ipni yo'q qilib, suvni qaytarib oladi. Hech qachon kesmaydi. */
    public boolean antiWeb = true;
    /** Suv bo'lmasa (yoki Nether'da): qarab turgan tomonga ender pearl otib ipdan chiqib ketadi. */
    public boolean antiWebPearl = false;

    /** Qo'yish masofasi (0.1 blok). */
    public int reachTenths = 45;
    /** Bitta qo'ygach shuncha soniya yangisini qo'ymaydi (2-qavat bundan mustasno). */
    public int cooldownSec = 30;
    /** Cobweb qo'lga olingach qo'yishgacha eng kami (tick), ustiga 0-2 tasodifiy. */
    public int selectDelay = 3;
    /** Qo'ygach eski slotga qaytishgacha (tick), ustiga 0-2 tasodifiy. */
    public int returnDelay = 3;
    /** O'sha joyga o'zi burilishi; OFF - pritselingiz o'zi to'g'ri kelsagina qo'yadi. */
    public boolean rotate = true;
    /** Burilish tezligi (gradus/tick). */
    public int turnSpeed = 18;
    /** Hotbar'da bo'lmasa inventardan olib keladi. */
    public boolean fromInventory = true;
    /** O'yinchilardan tashqari dushman moblarga ham. */
    public boolean targetMobs = false;
    /** /tntfriend ro'yxatidagilarga qo'ymaydi. */
    public boolean ignoreFriends = true;
    public boolean messages = false;
    public boolean hud = true;
    /** Eski fayldagi sozlamalarni bir marta yangilash uchun. */
    public int version = 0;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static CobwebConfig instance = new CobwebConfig();

    public static CobwebConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("autocobweb.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                CobwebConfig c = GSON.fromJson(Files.readString(p), CobwebConfig.class);
                if (c != null) instance = c;
            }
            if (instance.version < 1) {
                instance.version = 1;
                instance.doubleWebChance = 40;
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
