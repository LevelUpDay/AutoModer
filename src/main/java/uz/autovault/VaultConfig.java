package uz.autovault;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class VaultConfig {
    public boolean enabled = false;
    /** Vault ichida shulardan biri ko'rinsagina kalit tiqiladi. */
    public List<String> items = new ArrayList<>(List.of(
            "minecraft:mace", "minecraft:heavy_core", "minecraft:enchanted_golden_apple"));
    /** Trial key'lardan tashqari kalitlar (server o'z kalitini ishlatsa). */
    public List<String> extraKeys = new ArrayList<>();
    /** Oddiy vault'lar (trial key). */
    public boolean normal = true;
    /** Ominous vault'lar (ominous trial key). */
    public boolean ominous = true;
    /** Kalit hotbar'da bo'lmasa inventardan oladi. */
    public boolean fromInventory = true;
    /** Kerakli item ko'ringach kutish (tick), ustiga 0..randomDelay tasodifiy qo'shiladi. */
    public int delay = 2;
    public int randomDelay = 2;
    /** Ping hisobi: kalit serverga yetguncha item almashib ketadigan bo'lsa tiqmaydi. */
    public boolean pingCheck = true;
    public boolean messages = true;
    public boolean hud = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static VaultConfig instance = new VaultConfig();

    public static VaultConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("autovault.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                VaultConfig c = GSON.fromJson(Files.readString(p), VaultConfig.class);
                if (c != null) instance = c;
            }
            if (instance.items == null) instance.items = new ArrayList<>();
            if (instance.extraKeys == null) instance.extraKeys = new ArrayList<>();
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
