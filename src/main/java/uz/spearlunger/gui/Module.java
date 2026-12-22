package uz.spearlunger.gui;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** ClickGUI'dagi bitta modul: chap tugma yoqadi/o'chiradi, o'ng tugma sozlamalarini ochadi. */
public final class Module {
    public enum Category {
        /** CLIENT alohida bo'lim emas - Render ichida, pastki guruh bo'lib turadi. */
        PVP("PvP"), MOVEMENT("Movement"), RENDER("Render"), CLIENT("Client");

        public final String title;

        Category(String title) { this.title = title; }
    }

    public final String name;
    public final String desc;
    public final Category category;
    private final BooleanSupplier enabled;
    private final Consumer<Boolean> setEnabled;
    private final Supplier<List<Setting>> settings;

    Module(String name, String desc, Category category, BooleanSupplier enabled, Consumer<Boolean> setEnabled,
           Supplier<List<Setting>> settings) {
        this.name = name;
        this.desc = desc;
        this.category = category;
        this.enabled = enabled;
        this.setEnabled = setEnabled;
        this.settings = settings;
    }

    /** false = faqat sozlamalar (masalan Anti-cheat), chap tugma ham sozlamalarni ochadi. */
    public boolean toggleable() { return enabled != null; }

    public boolean isEnabled() { return enabled != null && enabled.getAsBoolean(); }

    public void toggle() {
        if (setEnabled == null) return;
        setEnabled.accept(!isEnabled());
        Modules.saveAll();
    }

    /** Profil almashtirishda ishlatiladi: saveAll() chaqirmaydi (chaqiruvchi o'zi, hammasi tayyor bo'lgach, qiladi). */
    public void applyEnabled(boolean on) {
        if (setEnabled != null) setEnabled.accept(on);
    }

    /** Modulni yoqib-o'chiradigan tugma sozlamasi (birinchi "Yoqish/o'chirish" Key), yo'q bo'lsa null. */
    public Setting.Key toggleKey() {
        if (!toggleable()) return null;
        for (Setting s : settings()) {
            if (s instanceof Setting.Key k && s.name.startsWith(Setting.TOGGLE_KEY)) return k;
        }
        return null;
    }

    /** Har chizishda qayta yig'iladi (masalan TNT profili almashsa qiymatlar yangilanadi). */
    public List<Setting> settings() { return settings.get(); }
}
