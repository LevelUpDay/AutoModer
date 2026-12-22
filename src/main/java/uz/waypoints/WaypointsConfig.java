package uz.waypoints;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class WaypointsConfig {
    public static class Point {
        public String name = "";
        public int x, y, z;
        /** "minecraft:overworld" */
        public String dim = "";
        /** Server manzili yoki dunyo nomi: boshqa serverda ko'rinmaydi. */
        public String world = "";
        public int color = 0;
        public boolean visible = true;
        public boolean death = false;
    }

    public boolean enabled = true;
    public List<Point> points = new ArrayList<>();
    /** O'lgan joyni o'zi belgilaydi. */
    public boolean death = true;
    /** O'lgan joyga yetib borilgach belgi o'chadi. */
    public boolean deathClear = true;
    /** Shundan uzoqdagisi ko'rinmaydi (0 = chegarasiz). */
    public int maxDistance = 0;
    public int scale = 100;
    /** Overworld <-> Nether koordinatasini 8 ga ko'paytirib/bo'lib ko'rsatadi. */
    public boolean nether = false;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static WaypointsConfig instance = new WaypointsConfig();

    public static WaypointsConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("waypoints.json"); }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                WaypointsConfig c = GSON.fromJson(Files.readString(p), WaypointsConfig.class);
                if (c != null) instance = c;
                if (instance.points == null) instance.points = new ArrayList<>();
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
