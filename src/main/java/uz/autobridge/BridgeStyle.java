package uz.autobridge;

/** Ko'prik qurish uslubi (ClickGUI'dagi "Uslub" sozlamasi). Hammasi orqaga yurib quradi, Telly esa sakrab. */
public enum BridgeStyle {
    NINJA("Ninja", "Orqaga yuradi, faqat blok chetida shift bosadi - xavfsiz va tez, boshlash uchun eng yaxshisi"),
    CLASSIC("Shift (safe)", "Doim shift bosib orqaga yuradi - eng sekin, lekin yiqilish deyarli mumkin emas"),
    GOD("God Bridge", "45° burilib, shiftsiz orqaga yuradi, har 8 blokda sakraydi"),
    DOUBLE_GOD("Double God", "God Bridge, lekin har 4 blokda sakraydi - urib tushirish qiyinroq"),
    SPEED("Speed", "45° burilib, shiftsiz va sakramasdan to'xtovsiz yuradi - yerda eng tez va tekis"),
    BREEZY("Breezily", "To'g'ri orqaga yurib, A va D ni almashtirib bosadi (shiftsiz)"),
    WITCHLY("Witchly", "Biroz qiyshiq qarab yuradi, tasodifiy to'xtab va shift bosib turadi - odamga eng o'xshashi"),
    ANDROMEDA("Moonwalk", "To'g'ri orqaga, shiftsiz va sakramasdan yuradi"),
    JUMP("Telly", "Oldinga yugurib sakraydi, havoda orqaga burilib 3 tacha blok qo'yadi - eng tezi, xavfi ham ko'proq");

    public final String title;
    public final String desc;

    BridgeStyle(String title, String desc) {
        this.title = title;
        this.desc = desc;
    }

    /** Qarash orqa tomonga nisbatan necha gradus burilgan. */
    float yawOffset() {
        return switch (this) {
            case GOD, DOUBLE_GOD, SPEED -> 45f;
            case WITCHLY -> 18f;
            default -> 0f;
        };
    }

    /** Nechta blokdan keyin sakraydi (0 = sakramaydi). */
    int jumpEvery() {
        return this == GOD ? 8 : this == DOUBLE_GOD ? 4 : 0;
    }

    public static BridgeStyle of(int ordinal) {
        BridgeStyle[] v = values();
        return v[Math.floorMod(ordinal, v.length)];
    }

    public static String[] titles() {
        BridgeStyle[] v = values();
        String[] out = new String[v.length];
        for (int i = 0; i < v.length; i++) out[i] = v[i].title;
        return out;
    }
}
