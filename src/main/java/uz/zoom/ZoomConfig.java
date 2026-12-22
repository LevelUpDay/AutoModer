package uz.zoom;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class ZoomConfig {
    public boolean enabled = true;
    /** Necha marta yaqinlashtiradi (o'ndan bir). */
    public int zoomTenths = 40;
    /** Bosib turish o'rniga bosib yoqish. */
    public boolean toggle = false;
    /** G'ildirak bilan kuchini o'zgartirish. */
    public boolean scroll = true;
    public boolean smooth = true;
    /** Sichqoncha yaqinlashtirishga mos sekinlashadi. */
    public boolean slowMouse = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ZoomConfig instance = new ZoomConfig();

    public static ZoomConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("zoom.json"); }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                ZoomConfig c = GSON.fromJson(Files.readString(p), ZoomConfig.class);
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
