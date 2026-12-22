package uz.autodrop;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class DropConfig {
    public boolean enabled = false;
    /** Tashlanadigan narsalar. */
    public List<String> items = new ArrayList<>(List.of("minecraft:rotten_flesh", "minecraft:poisonous_potato", "minecraft:spider_eye"));
    /** Faqat inventarda bo'sh joy qolmaganda. */
    public boolean whenFull = false;
    /** Har turdan shuncha to'plam qoldiriladi. */
    public int keep = 0;
    /** Yerdan yig'ilgan narsa avval bo'sh hotbar slotiga tushadi, shuning uchun boshidan yoqiq. */
    public boolean hotbar = true;
    /** Sehrlangan, nomlangan va ichida narsasi bor (shulker) narsalarga tegmaydi. */
    public boolean protect = true;
    /** Dushman yaqinida inventar ochmaydi. */
    public boolean calm = true;
    /** Bosishlar orasida kamida shuncha tick. */
    public int delay = 3;
    /** Ikki tashlash orasida shuncha soniya. */
    public int pause = 5;
    public boolean messages = false;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static DropConfig instance = new DropConfig();

    public static DropConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("autodrop.json"); }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                DropConfig c = GSON.fromJson(Files.readString(p), DropConfig.class);
                if (c != null) instance = c;
                if (instance.items == null) instance.items = new ArrayList<>();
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
