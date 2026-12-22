package uz.pearlboost;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class PearlBoostConfig {
    public boolean enabled = true;
    /** 0 = pearl eng balandga chiqqanda urish (eng baland teleport), 1 = iloji boricha tez. */
    public int timing = 0;
    /** Hotbar'da bo'lmasa inventardan oladi (keyin joyiga qaytaradi). */
    public boolean fromInventory = true;

    /** Pearl yo'nalishi: 0 = qaragan tomonga, 1 = tik yuqoriga, 2 = qaragan tomonga 60 gradus tepaga. */
    public int direction = 0;
    /** Tegmasa, pearl hali havoda bo'lsa yana shuncha marta otadi. */
    public int retries = 2;
    public int version = 0;
    /** Qo'shimcha tuzatish (tick). Kechikish pearl'ning o'zidan o'lchanadi, odatda 0. */
    public int latencyOffset = 0;
    public boolean messages = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static PearlBoostConfig instance = new PearlBoostConfig();

    public static PearlBoostConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("pearlboost.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                PearlBoostConfig c = GSON.fromJson(Files.readString(p), PearlBoostConfig.class);
                if (c != null) instance = c;
                if (instance.version < 2) instance.latencyOffset = 0;   // eski (noto'g'ri) hisobga moslangan tuzatish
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
