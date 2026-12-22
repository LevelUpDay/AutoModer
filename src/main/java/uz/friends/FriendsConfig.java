package uz.friends;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class FriendsConfig {
    /** O'chiq bo'lsa do'stlar ham oddiy o'yinchi (masalan do'st bilan duel). */
    public boolean enabled = true;
    public List<String> names = new ArrayList<>();
    /** Qo'shilgandan keyin atrofi necha soniya chiziq bilan yonadi. */
    public int outlineSec = 3;
    /** O'zimiz bosgan zarba ham do'stga ketmaydi. */
    public boolean guard = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static FriendsConfig instance = new FriendsConfig();

    public static FriendsConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("friends.json"); }

    /** old - Friends modulidan oldingi /tntfriend ro'yxati (faqat birinchi marta olinadi). */
    public static void load(List<String> old) {
        try {
            Path p = path();
            if (Files.exists(p)) {
                FriendsConfig c = GSON.fromJson(Files.readString(p), FriendsConfig.class);
                if (c != null) instance = c;
                if (instance.names == null) instance.names = new ArrayList<>();
            } else if (old != null) instance.names.addAll(old);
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
