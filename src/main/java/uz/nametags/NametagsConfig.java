package uz.nametags;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class NametagsConfig {
    public boolean enabled = true;
    public int version = 0;

    // ---- kimlar
    public boolean players = true;
    public boolean mobs = false;
    /** Tab ro'yxatida yo'q "o'yinchilar" (NPC, anti-cheat botlari). */
    public boolean bots = false;
    public boolean invisible = false;
    public int range = 64;
    public int maxTags = 30;

    // ---- teg ichida
    /** 10 ta kichik yurakcha. */
    public boolean health = true;
    public boolean armor = true;
    public boolean hands = true;
    public boolean name = true;
    public boolean ping = true;
    public boolean distance = false;
    public boolean totemPops = true;
    public boolean protection = false;
    /** 0 = yo'q, 1 = chiziq, 2 = foiz. */
    public int durabilityMode = 1;

    // ---- yerdagi narsalar
    public boolean ground = true;
    /** Faqat shular ("minecraft:diamond"); bo'sh bo'lsa hammasi. */
    public List<String> groundItems = new ArrayList<>();
    public boolean groundIcon = true;
    public int groundRange = 32;

    // ---- ko'rinish
    /** Fon: 0 = to'q, 1 = yengil, 2 = fonsiz. */
    public int style = 0;
    public int scale = 100;
    /** Bosh ustidan qancha baland (0.1 blok). */
    public int heightTenths = 4;
    public boolean declutter = true;
    public boolean hideVanilla = true;
    /** Chatga "X totem ishlatdi" xabari. */
    public boolean popChat = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static NametagsConfig instance = new NametagsConfig();

    public static NametagsConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("nametags.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                NametagsConfig c = GSON.fromJson(Files.readString(p), NametagsConfig.class);
                if (c != null) instance = c;
                if (instance.version < 2) {   // eski ko'rinishdan yangisiga: standartlar yangilanadi
                    NametagsConfig n = new NametagsConfig();
                    n.enabled = instance.enabled;
                    n.range = instance.range;
                    n.invisible = instance.invisible;
                    n.popChat = instance.popChat;
                    instance = n;
                }
                if (instance.groundItems == null) instance.groundItems = new ArrayList<>();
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
