package uz.autoorder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class OrderConfig {
    /** Har bir profilning o'z tugmasi bor (AutoOrderClient.KEYS), shuning uchun soni cheklangan. */
    public static final int MAX_PROFILES = 9;

    /** Bitta slot qoidasi: bo'lim va (bo'lsa) tanlangan itemlar - birinchisi eng ma'qul. Bo'sh = bo'limning o'z tartibi. */
    public static class Rule {
        public String kind = ItemKind.ALL.name();
        public List<String> items = new ArrayList<>();

        public Rule() {}

        public Rule(ItemKind kind, String... ids) {
            this.kind = kind.name();
            for (String id : ids) items.add("minecraft:" + id);
        }

        public ItemKind kind() { return ItemKind.of(kind); }

        public Rule copy() {
            Rule r = new Rule();
            r.kind = kind;
            r.items = new ArrayList<>(items);
            return r;
        }
    }

    public static class Profile {
        public String name = "";
        /** Kalit - o'yinchi inventaridagi raqam: 0-8 hotbar, 9-35 inventar, 36-39 zirh (oyoqdan), 40 chap qo'l. */
        public Map<Integer, Rule> slots = new TreeMap<>();

        public Profile() {}

        public Profile(String name) { this.name = name; }
    }

    public List<Profile> profiles = new ArrayList<>();
    /** Tahrirlash oynasida oxirgi ochiq turgan profil. */
    public int current = 0;
    /** Har bir almashtirish orasida (tick). */
    public int clickDelay = 2;
    /** Kechikishga tasodifiy 0..N tick. */
    public int randomDelay = 1;
    public boolean armor = true;
    public boolean messages = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static OrderConfig instance = new OrderConfig();

    public static OrderConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("autoorder.json"); }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                OrderConfig c = GSON.fromJson(Files.readString(p), OrderConfig.class);
                if (c != null && c.profiles != null) instance = c;
            }
            if (instance.profiles.isEmpty()) instance.profiles.add(Templates.create(0));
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
