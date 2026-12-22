package uz.norender;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;

public class NoRenderConfig {
    /** Olov uchun: o'yindagidek / kichik / yo'q. */
    public static final int VANILLA = 0, SMALL = 1, NONE = 2;

    public boolean enabled = true;
    public int version = 0;

    public int screenFire = SMALL;
    public int entityFire = SMALL;
    public int blockFire = SMALL;
    /** Kichik olov balandligi (%). */
    public int fireSize = 35;

    public boolean waterFog = true;
    public boolean underwaterOverlay = true;
    public boolean waterParticles = true;
    public boolean lavaFog = true;
    public boolean lavaParticles = true;
    public boolean powderSnowFog = true;

    public boolean darkness = true;
    public boolean blindness = true;

    public boolean weather = true;
    public boolean stormSky = true;
    public boolean airFog = false;

    public boolean showInvisible = true;
    public int invisibleAlpha = 45;

    public boolean totemAnimation = true;
    public boolean hurtCam = true;
    public boolean portalNausea = true;
    public boolean pumpkin = true;
    public boolean inWall = true;
    public boolean vignette = true;
    public boolean elderGuardian = true;

    public boolean explosions = true;
    public boolean totemParticles = false;
    /** 0 = o'yindagidek, 1 = o'zimniki yo'q (dushmanniki uni sezish uchun qoladi), 2 = hammasi yo'q. */
    public int potionParticles = 1;
    public boolean smoke = true;
    public boolean wind = false;
    public boolean fireworks = false;

    /** Hamma bandni standart (tavsiya etilgan) holatga qaytaradi. */
    public void recommended() {
        copy(new NoRenderConfig());
    }

    /** remove = true: hammasi olib tashlanadi, false: hammasi o'yindagidek. */
    public void setAll(boolean remove) {
        NoRenderConfig c = new NoRenderConfig();
        try {
            for (Field f : NoRenderConfig.class.getFields()) {
                if (f.getType() == boolean.class) f.setBoolean(c, remove);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        c.screenFire = c.entityFire = c.blockFire = c.potionParticles = remove ? NONE : VANILLA;
        copy(c);
    }

    private void copy(NoRenderConfig from) {
        try {
            for (Field f : NoRenderConfig.class.getFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getName().equals("enabled") || f.getName().equals("version")) continue;
                f.set(this, f.get(from));
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static NoRenderConfig instance = new NoRenderConfig();

    public static NoRenderConfig get() { return instance; }

    /** Modul yoqilgan va shu bandi ham yoqilgan. */
    public static boolean on(boolean option) {
        return instance.enabled && option;
    }

    /** Olov/iksir bandining hozirgi rejimi (modul o'chiq bo'lsa - o'yindagidek). */
    public static int mode(int option) {
        return instance.enabled ? Math.floorMod(option, 3) : VANILLA;
    }

    /** Kichik olovning balandlik ko'paytuvchisi. */
    public static float fireScale() {
        return Math.max(5, Math.min(100, instance.fireSize)) / 100.0f;
    }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("norender.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                NoRenderConfig c = GSON.fromJson(Files.readString(p), NoRenderConfig.class);
                if (c != null) instance = c;
                if (instance.version < 2) instance.recommended();   // eski, chalkash bandlar o'rniga yangilari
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
