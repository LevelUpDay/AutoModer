package uz.autotnt;

import uz.friends.FriendsConfig;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class AutoTntConfig {

    /** Har bir profilning o'z sozlamalari bor (3 ta profil). */
    public static class Profile {
        public int delayTicks = 0;        // amallar orasidagi kechikish (tick), 0 = bir tickda
        public int reachTenths = 45;      // blok qo'yish masofasi (0.1 blok)
        public int minSelfDistTenths = 30;// o'zingizdan eng kami shuncha uzoqda (0.1 blok)
        public int cartCount = 1;         // nechta TNT minecart (zanjir)
        public int ignition = 0;          // 0 Auto, 1 kamon, 2 o'qlangan arbalet, 3 activator rail + redstone
        public int maxSelf = 12;          // portlash o'zimizga bundan ko'p zarar bermasin (yarim yurak, 0 = o'ldirmasa bas)
        public boolean predictTarget = true; // harakatlanayotgan o'yinchini oldindan hisoblash
        public int lookaheadTicks = 10;   // necha tick oldinga hisoblash
        public int friendRadius = 6;      // do'st shu radiusda bo'lsa ishlamaydi (0 = o'chiq)
    }

    /** Modul yoqilganmi (ClickGUI'da chap tugma). Yoqilganda: rail qo'lda, o'ng tugmani yerga qarab bosib
     *  turasiz - rail qo'yilgani bilanoq o'zi TNT minecart, kerak bo'lsa olov qo'yadi va kamon bilan otadi,
     *  o'ng tugmani qo'yib yuborsangiz hali bajarilmagan qadamlar bekor qilinadi. */
    public boolean enabled = true;
    public boolean sounds = true;
    public boolean messages = true;
    public boolean hud = true;
    public boolean autoRefill = true;     // hotbar'da yo'q narsani inventardan olib keladi
    public boolean restoreInventory = true; // ishlatib bo'lgach olib kelinganlarini joyiga qaytaradi
    public int version = 0;
    /** Kamonni necha tick tortish (4 = eng kami, shunda ham o'q uchadi). */
    public int bowPullTicks = 6;
    public int active = 0;
    public Profile[] profiles = { new Profile(), new Profile(), new Profile() };
    /** Eskirgan: endi FriendsConfig.names (birinchi ishga tushishda ko'chiriladi). */
    public List<String> friends = new ArrayList<>();

    public Profile p() {
        return profiles[Math.floorMod(active, profiles.length)];
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static AutoTntConfig instance = new AutoTntConfig();

    public static AutoTntConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("autotntcart.json");
    }

    public static void load() {
        try {
            Path pth = path();
            if (Files.exists(pth)) {
                AutoTntConfig c = GSON.fromJson(Files.readString(pth), AutoTntConfig.class);
                if (c != null) instance = c;
            }
            if (instance.profiles == null || instance.profiles.length < 3) {
                instance.profiles = new Profile[] { new Profile(), new Profile(), new Profile() };
            }
            for (int i = 0; i < instance.profiles.length; i++) {
                if (instance.profiles[i] == null) instance.profiles[i] = new Profile();
            }
            if (instance.version < 1) {
                for (Profile pr : instance.profiles) {   // eski 1-2 (flint/fire charge bilan yoqish) vanilla'da ishlamasdi
                    if (pr.ignition == 1 || pr.ignition == 2) pr.ignition = 0;
                    pr.predictTarget = true;
                }
                instance.version = 1;
            }
            if (instance.friends == null) instance.friends = new ArrayList<>();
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
