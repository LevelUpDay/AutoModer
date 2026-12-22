package uz.autorefill;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class RefillConfig {
    public boolean enabled = false;
    /** To'plamning shuncha foizi qolganda to'ldiradi (0 = faqat butunlay tugaganda). */
    public int percent = 15;
    /** Aynan shu narsa tugasa o'xshashi: boshqa blok, boshqa qilich/cho'kich, boshqa ovqat. */
    public boolean similar = true;
    /** Chap qo'l ham (totem Auto Totem yoqilgan bo'lsa uniki). */
    public boolean offhand = true;
    /** Dushman yaqinida faqat butunlay tugaganda - inventar behuda ochilmasin. */
    public boolean calm = true;
    /** Kamida shuncha tick kutadi, ustiga 0-2 tasodifiy. */
    public int delay = 2;
    /** Shu narsalar to'ldirilmaydi. */
    public List<String> off = new ArrayList<>();
    public boolean messages = false;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static RefillConfig instance = new RefillConfig();

    public static RefillConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("autorefill.json"); }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                RefillConfig c = GSON.fromJson(Files.readString(p), RefillConfig.class);
                if (c != null) instance = c;
                if (instance.off == null) instance.off = new ArrayList<>();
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
