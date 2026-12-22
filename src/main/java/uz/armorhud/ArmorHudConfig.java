package uz.armorhud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class ArmorHudConfig {
    public static final String[] POSITIONS = {"Pastki chap", "Yuqori chap", "Pastki o'ng", "Yuqori o'ng"};

    public boolean enabled = true;
    public int position = 0;
    public boolean vertical = false;
    /** Foiz. */
    public int scale = 100;
    public boolean percent = true;
    /** Shuncha foizdan kam qolsa ogohlantiradi (0 = yo'q). */
    public int warnAt = 15;
    public boolean sound = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ArmorHudConfig instance = new ArmorHudConfig();

    public static ArmorHudConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("armorhud.json"); }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                ArmorHudConfig c = GSON.fromJson(Files.readString(p), ArmorHudConfig.class);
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
