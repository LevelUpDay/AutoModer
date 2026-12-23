package uz.spearlunger;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Til: koddagi matn - o'zbekcha va u kalit bo'lib xizmat qiladi, inglizchasi assets/automod/translations/en.json da.
 * Sozlama va modul matnlari o'zi tarjima qilinadi (Setting/Module), boshqa joylarda Lang.t("...") yoziladi.
 * Tarjimasi yo'q matn o'zbekcha ko'rinadi.
 */
public final class Lang {
    public static final String[] NAMES = {"English", "O'zbekcha"};
    private static final Map<String, String> EN = new HashMap<>();

    static {
        try (Reader r = new InputStreamReader(Lang.class.getResourceAsStream("/assets/automod/translations/en.json"),
                StandardCharsets.UTF_8)) {
            EN.putAll(new Gson().fromJson(r, new TypeToken<Map<String, String>>() {}.getType()));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private Lang() {}

    public static String t(String uz) {
        return uz == null || Config.get().language == 1 ? uz : EN.getOrDefault(uz, uz);
    }

    /** Hozirgi tildan qat'i nazar inglizchasi (qidiruv ikkala tilda ishlaydi). */
    public static String en(String uz) {
        return EN.getOrDefault(uz, uz);
    }

    public static String[] t(String[] uz) {
        String[] out = new String[uz.length];
        for (int i = 0; i < uz.length; i++) out[i] = t(uz[i]);
        return out;
    }
}
