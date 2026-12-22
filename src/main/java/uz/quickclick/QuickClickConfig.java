package uz.quickclick;

import uz.spearlunger.Lang;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class QuickClickConfig {
    public boolean enabled = false;
    /** Yoqilgan bog'lashlar (Bind.id()). */
    public Set<String> on = new LinkedHashSet<>(List.of("sword_right_pearl", "elytra_left_wind", "gliding_left_firework"));
    /** Narsa qo'lga olingach shuncha tickdan keyin ishlatiladi. */
    public int useDelay = 2;
    /** Ishlatgach shuncha tickdan keyin avvalgi slotga qaytadi. */
    public int returnDelay = 3;
    /** Yoqilganda ekranda "nima o'rniga yoqildi" xabari. */
    public boolean notices = true;

    public boolean has(Bind b) {
        return on.contains(b.id());
    }

    /** Yoqadi/o'chiradi; bir tugmaga bitta ish: eskisi o'chadi. Xabar matnini qaytaradi. */
    public String set(Bind b, boolean v) {
        String name = Lang.t(b.held().title) + " • " + b.title();
        if (!v) {
            on.remove(b.id());
            return "§c" + name + Lang.t(" o'chirildi");
        }
        StringBuilder replaced = new StringBuilder();
        for (Bind o : Bind.ALL) if (b.conflicts(o) && on.remove(o.id())) replaced.append(Lang.t(o.act().title));
        on.add(b.id());
        return "§a" + name + Lang.t(" yoqildi") + (replaced.isEmpty() ? "" : " §e(" + replaced + Lang.t(" o'rniga)"));
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static QuickClickConfig instance = new QuickClickConfig();

    public static QuickClickConfig get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("quickclick.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                QuickClickConfig c = GSON.fromJson(Files.readString(p), QuickClickConfig.class);
                if (c != null) instance = c;
            }
            if (instance.on == null) instance.on = new LinkedHashSet<>();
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
