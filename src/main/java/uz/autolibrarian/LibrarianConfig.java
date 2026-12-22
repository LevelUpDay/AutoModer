package uz.autolibrarian;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public class LibrarianConfig {
    /** Qidirilayotgan kitob: kamida shu daraja, ko'pi bilan shuncha emerald. */
    public static class Want {
        public int level = 1;
        public int price = 64;
    }

    public boolean enabled = false;
    /** Sehr id'si ("minecraft:mending") -> shartlari. */
    public Map<String, Want> wanted = new LinkedHashMap<>();
    /** Amallar orasida (tick). */
    public int delay = 2;
    public int turnSpeed = 35;
    /** Shuncha urinishdan keyin to'xtaydi (0 = cheksiz). */
    public int maxTries = 0;
    /** Lectern uzoqqa tushsa borib oladi. */
    public boolean walk = true;
    public boolean fromInventory = true;
    public boolean sound = true;
    public boolean hud = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static LibrarianConfig instance = new LibrarianConfig();

    public static LibrarianConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("autolibrarian.json"); }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                LibrarianConfig c = GSON.fromJson(Files.readString(p), LibrarianConfig.class);
                if (c != null && c.wanted != null) instance = c;
            } else {
                Want w = new Want();
                instance.wanted.put("minecraft:mending", w);
            }
            instance.enabled = false;   // o'yin ochilishi bilan ish boshlamasin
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
