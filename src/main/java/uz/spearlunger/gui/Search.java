package uz.spearlunger.gui;

import uz.spearlunger.Lang;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * ClickGUI qidiruvi: modul nomi, sozlama nomi va izohlardan, ikkala tilda. Katta-kichik harf, bo'sh joy va tutuq
 * belgisining farqi yo'q ("autopvp" = "Auto PvP", "ochirish" = "o'chirish").
 */
final class Search {
    /** settings - so'rovga mos sozlamalar (bo'sh bo'lsa modulning o'zi mos keldi). */
    record Result(Module module, List<Setting> settings, int rank) {}

    private Search() {}

    static List<Result> find(String query) {
        String[] words = words(query);
        List<Result> out = new ArrayList<>();
        if (words.length == 0) return out;
        String whole = String.join("", words);
        for (Module m : Modules.all()) {
            int name = nameRank(m.name, words, whole);
            List<Setting> in = new ArrayList<>(), about = new ArrayList<>();
            for (Setting s : m.settings()) {
                if (s instanceof Setting.Group) continue;
                if (nameRank(s.name, words, whole) < 9) in.add(s);
                else if (has(s.desc, words, whole)) about.add(s);
            }
            int rank = name < 9 ? name : !in.isEmpty() ? 3 : has(m.desc, words, whole) ? 4 : !about.isEmpty() ? 5 : 9;
            if (rank == 9) continue;
            if (in.isEmpty() && rank == 5) in = about;
            // modulning o'zi qidirilgan bo'lsa oddiy ochiladi, sozlamaga sakramaydi
            out.add(new Result(m, rank < 3 ? List.of() : in, rank));
        }
        out.sort(Comparator.comparingInt(Result::rank));
        return out;
    }

    /** 0 = aynan shu, 1 = shu bilan boshlanadi, 2 = ichida bor, 9 = yo'q. */
    private static int nameRank(String text, String[] words, String whole) {
        String a = squeeze(text), b = squeeze(Lang.en(text));
        if (a.equals(whole) || b.equals(whole)) return 0;
        if (a.startsWith(whole) || b.startsWith(whole)) return 1;
        return has(text, words, whole) ? 2 : 9;
    }

    private static boolean has(String text, String[] words, String whole) {
        return hasIn(squeeze(text), words, whole) || hasIn(squeeze(Lang.en(text)), words, whole);
    }

    private static boolean hasIn(String text, String[] words, String whole) {
        if (text.contains(whole)) return true;
        for (String w : words) if (!text.contains(w)) return false;
        return true;
    }

    private static String[] words(String q) {
        List<String> l = new ArrayList<>();
        for (String w : q.split("\\s+")) if (!squeeze(w).isEmpty()) l.add(squeeze(w));
        return l.toArray(new String[0]);
    }

    /** Faqat harf va raqamlar, kichik harfda. */
    private static String squeeze(String s) {
        StringBuilder b = new StringBuilder();
        s.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetterOrDigit).forEach(b::appendCodePoint);
        return b.toString();
    }
}
