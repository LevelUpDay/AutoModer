package uz.spearlunger;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bir nechta tugmali bog'lash (Shift + 1, sichqoncha 4 + R ...). KeyBinding'ning o'zida oxirgi (asosiy) tugma turadi,
 * qolganlari Config.combos'da: {qo'shimcha tugmalar..., asosiy tugma}. Kombinatsiya to'liq bosilganda shu tugmaning
 * oddiy (kombinatsiyasiz) vazifalari ishlamaydi - Shift+1 modulni yoqsa, hotbar 1-slotga o'tib ketmaydi.
 */
public final class KeyCombo {
    private static final Set<InputUtil.Key> held = new HashSet<>();
    /** Bizning modullar tugmalari: bosib turilganda klaviatura takrori ularni qayta-qayta yoqib-o'chirmasin. */
    private static final Set<KeyBinding> ours = new HashSet<>();
    private static boolean repeat = false;

    private KeyCombo() {}

    public static void own(KeyBinding kb) { ours.add(kb); }

    public static boolean any() { return !Config.get().combos.isEmpty(); }

    /** Qo'shimcha tugmalar (kombinatsiya bo'lmasa bo'sh). */
    public static List<InputUtil.Key> extras(KeyBinding kb) {
        List<String> l = Config.get().combos.get(kb.getId());
        // asosiy tugma o'yinning "Controls" oynasida almashtirilgan bo'lsa - eski kombinatsiya kuchini yo'qotadi
        if (l == null || l.size() < 2 || !l.get(l.size() - 1).equals(kb.getBoundKeyTranslationKey())) return List.of();
        List<InputUtil.Key> out = new ArrayList<>();
        for (int i = 0; i < l.size() - 1; i++) out.add(InputUtil.fromTranslationKey(l.get(i)));
        return out;
    }

    /** keys bo'sh = tugmani olib tashlash; oxirgisi - asosiy tugma. */
    public static void bind(KeyBinding kb, List<InputUtil.Key> keys) {
        Map<String, List<String>> combos = Config.get().combos;
        combos.remove(kb.getId());
        kb.setBoundKey(keys.isEmpty() ? InputUtil.UNKNOWN_KEY : keys.get(keys.size() - 1));
        if (keys.size() > 1) {
            combos.put(kb.getId(), new ArrayList<>(keys.stream().map(InputUtil.Key::getTranslationKey).toList()));
        }
        KeyBinding.updateKeysByCode();
        MinecraftClient.getInstance().options.write();
        Config.save();
    }

    /** Hozirgi bog'lash (bind() ga beriladigan ko'rinishda). */
    public static List<InputUtil.Key> keys(KeyBinding kb) {
        List<InputUtil.Key> l = new ArrayList<>(extras(kb));
        if (!kb.isUnbound()) l.add(InputUtil.fromTranslationKey(kb.getBoundKeyTranslationKey()));
        return l;
    }

    public static String name(List<InputUtil.Key> keys) {
        StringBuilder sb = new StringBuilder();
        for (InputUtil.Key k : keys) sb.append(sb.isEmpty() ? "" : " + ").append(shortName(k));
        return sb.toString();
    }

    private static String shortName(InputUtil.Key k) {
        if (k.getCategory() == InputUtil.Type.MOUSE && k.getCode() > 2) return "Mouse " + (k.getCode() + 1);
        return switch (k.getCategory() == InputUtil.Type.KEYSYM ? k.getCode() : -1) {
            case GLFW.GLFW_KEY_LEFT_SHIFT -> "Shift";
            case GLFW.GLFW_KEY_RIGHT_SHIFT -> "R-Shift";
            case GLFW.GLFW_KEY_LEFT_CONTROL -> "Ctrl";
            case GLFW.GLFW_KEY_RIGHT_CONTROL -> "R-Ctrl";
            case GLFW.GLFW_KEY_LEFT_ALT -> "Alt";
            case GLFW.GLFW_KEY_RIGHT_ALT -> "R-Alt";
            default -> k.getLocalizedText().getString();
        };
    }

    // ------------------------------------------------------------ KeyBindingMixin
    public static void track(InputUtil.Key key, boolean pressed) {
        if (pressed) pressedAt.put(key, System.nanoTime());
        if (pressed) repeat = !held.add(key);
        else held.remove(key);
    }

    private static final Map<InputUtil.Key, Long> pressedAt = new java.util.HashMap<>();

    /** Shu bog'lashning tugmasi oxirgi ms ichida bosilganmi (bir tickdan qisqa bosish ham hisob). */
    public static boolean pressedWithin(KeyBinding kb, int ms) {
        Long at = pressedAt.get(InputUtil.fromTranslationKey(kb.getBoundKeyTranslationKey()));
        return at != null && System.nanoTime() - at < ms * 1_000_000L;
    }

    public static void forgetHeld() { held.clear(); }

    /** Takroriy (bosib turilgan) signal shu tugma uchun hisobga olinmasin. */
    public static boolean ignoreRepeat(KeyBinding kb) { return repeat && ours.contains(kb); }

    public static boolean isDown(InputUtil.Key k) {
        if (held.contains(k)) return true;
        MinecraftClient c = MinecraftClient.getInstance();
        if (c.getWindow() == null || k.getCode() < 0) return false;
        return k.getCategory() == InputUtil.Type.MOUSE
                ? GLFW.glfwGetMouseButton(c.getWindow().getHandle(), k.getCode()) == GLFW.GLFW_PRESS
                : k.getCategory() == InputUtil.Type.KEYSYM && InputUtil.isKeyPressed(c.getWindow(), k.getCode());
    }

    /**
     * key bosilganda qaysi bog'lashlar ishlaydi: to'liq bosilgan eng uzun kombinatsiya(lar); bo'lmasa oddiylari.
     * plain - shu tugmaga bog'langanlar, all - barcha bog'lashlar.
     */
    public static List<KeyBinding> fired(InputUtil.Key key, List<KeyBinding> plain, Iterable<KeyBinding> all) {
        List<KeyBinding> out = new ArrayList<>();
        int best = 0;
        for (KeyBinding kb : all) {
            List<InputUtil.Key> ex = extras(kb);
            if (ex.isEmpty()) continue;
            List<InputUtil.Key> keys = keys(kb);
            if (!keys.contains(key) || !keys.stream().allMatch(k -> k.equals(key) || isDown(k))) continue;
            if (ex.size() > best) out.clear();
            if (ex.size() >= best) {
                best = ex.size();
                out.add(kb);
            }
        }
        if (best == 0 && plain != null) for (KeyBinding kb : plain) if (extras(kb).isEmpty()) out.add(kb);
        return out;
    }
}
