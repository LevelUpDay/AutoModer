package uz.spearlunger;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public class Config {
    /**
     * Anti-cheat moduli: modning harakatlari vanilla o'yinchi qila oladigan chegaradan chiqmasin. Standart qiymatlar -
     * "O'rtacha" daraja (LEVELS). Tekshiruvlar Guard, PacketGate, InvHelper va SmoothLook/Rotations'da.
     */
    public static class AntiCheat {
        // --- burilish
        /** Kamerani bir zumda emas, asta-sekin burish. */
        public boolean smoothRotation = true;
        /** Hamma modul uchun umumiy chegara: bir tickda eng ko'pi bilan shuncha gradus (SmoothLook). */
        public int turnLimit = 90;
        /** Oddiy (Rotations.turn) burilishlar uchun alohida, qattiqroq chegara. */
        public int maxTurnPerTick = 40;
        /** Burilish tezligiga tasodifiy ± qo'shimcha (gradus). */
        public int turnJitter = 6;
        /** Burilishni sichqoncha sezgirligi qadamiga (GCD) moslash. */
        public boolean gcdFix = true;
        /** Nishonga "qarab turibdi" deb hisoblash chegarasi (gradus). */
        public int aimTolerance = 8;
        // --- zarba
        /** Modullar bundan uzoqdagini urmaydi (0.1 blok; vanilla = 30). */
        public int hitReach = 30;
        /** Zarba faqat pritsel haqiqatan nishonda bo'lsa. */
        public boolean hitLook = true;
        /** Devor ortidagini urmaydi. */
        public boolean hitWalls = true;
        /** Ovqat yeyayotganda / qalqon ko'targanda yoki oyna ochiqda urmaydi va blok qo'ymaydi. */
        public boolean freeHands = true;
        /** Ikki zarba orasi kamida shuncha tick, ustiga 0..hitRandom. */
        public int hitGap = 1;
        public int hitRandom = 0;
        /** Har bir lunge oldidan 0..N tick tasodifiy kutish. */
        public int randomDelayMax = 0;
        // --- blok
        /** Blok/rail faqat pritsel o'sha yuzada bo'lsa qo'yiladi. */
        public boolean placeLook = true;
        /** Ikki blok qo'yish orasi kamida shuncha tick. */
        public int placeGap = 1;
        /** Ishi tugagach kamerani avvalgi holatiga qaytarish. */
        public boolean restoreView = true;
        // --- hotbar va inventar
        /** Slot almashtirish va ishlatish hech qachon bir tickda serverga ketmaydi (PacketGate). */
        public boolean humanHotbar = true;
        /** Tanlangan narsa qo'lda kamida shuncha tick turgach ishlatiladi. */
        public int holdTicks = 1;
        /** Inventardan hotbar'ga olishda inventarni ochib-yopadi (E), aks holda ochmasdan. */
        public boolean openInventory = true;
        /** O'zi ochgan inventar necha tick ochiq turadi (0 = darhol yopiladi, ko'rinmaydi). */
        public int invShowTicks = 4;
        /** Inventar bosishlari alohida ticklarda, ochiq inventar bilan narsa ishlatilmaydi (PacketGate). */
        public boolean invOrder = true;
        /** Inventardagi ikki bosish orasi kamida shuncha tick, ustiga 0..clickRandom. */
        public int clickGap = 1;
        public int clickRandom = 1;
        /** Inventardan olingan narsa ishlatilgach eski joyiga qaytariladi (hotbar'da o'zi qolmaydi). */
        public boolean returnItems = true;
        // --- himoya
        /** Cooldown skip, bir tickda bir nechta blok kabi oson seziladigan usullar yoqilgan bo'lsa ham ishlamaydi. */
        public boolean blockRisky = false;
        /** Server ketma-ket orqaga tortsa (setback) modullarni vaqtincha to'xtatish. */
        public boolean pauseOnSetback = true;
        /** 10 soniyada shuncha marta tortilsa ... */
        public int setbacks = 3;
        /** ... shuncha soniya to'xtaydi. */
        public int pauseSeconds = 10;

        /** Daraja nomlari (0 = o'zi sozlagan). */
        public static final String[] LEVEL_NAMES = {"O'zim sozlagan", "Yengil", "O'rtacha", "Qattiq"};
        private static final Map<String, int[]> LEVELS = new LinkedHashMap<>();

        static {
            // maydon -> Yengil, O'rtacha, Qattiq (boolean: 0/1)
            level("smoothRotation", 1, 1, 1);
            level("turnLimit", 180, 90, 45);
            level("maxTurnPerTick", 60, 40, 25);
            level("turnJitter", 4, 6, 8);
            level("gcdFix", 1, 1, 1);
            level("aimTolerance", 10, 8, 5);
            level("hitReach", 32, 30, 29);
            level("hitLook", 1, 1, 1);
            level("hitWalls", 1, 1, 1);
            level("freeHands", 1, 1, 1);
            level("hitGap", 1, 1, 2);
            level("hitRandom", 0, 0, 2);
            level("randomDelayMax", 0, 0, 3);
            level("placeLook", 0, 1, 1);
            level("placeGap", 0, 1, 3);
            level("humanHotbar", 1, 1, 1);
            level("holdTicks", 1, 1, 2);
            level("openInventory", 1, 1, 1);
            level("invShowTicks", 2, 4, 6);
            level("invOrder", 0, 1, 1);
            level("clickGap", 0, 1, 3);
            level("clickRandom", 0, 1, 2);
            level("blockRisky", 0, 0, 1);
            level("pauseOnSetback", 1, 1, 1);
            level("setbacks", 5, 3, 2);
            level("pauseSeconds", 5, 10, 30);
        }

        private static void level(String field, int light, int normal, int strict) {
            LEVELS.put(field, new int[] {light, normal, strict});
        }

        /** Hozirgi qiymatlar qaysi darajaga aynan mos (1..3), hech biriga mos bo'lmasa 0. */
        public int level() {
            for (int l = 1; l <= 3; l++) if (run(l, false)) return l;
            return 0;
        }

        public void setLevel(int l) {
            if (l > 0) run(l, true);
        }

        private boolean run(int l, boolean write) {
            try {
                for (var e : LEVELS.entrySet()) {
                    var f = AntiCheat.class.getField(e.getKey());
                    int v = e.getValue()[l - 1];
                    Object want = f.getType() == boolean.class ? (Object) (v == 1) : (Object) v;
                    if (write) f.set(this, want);
                    else if (!want.equals(f.get(this))) return false;
                }
                return true;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /**
     * Cooldown to'lgandan keyin qo'shimcha kutish (tick, 20 tick = 1 soniya).
     * Nayza cooldown'i baribir majburiy (netherite ~23 tick, diamond ~21 tick), bu undan tashqari.
     */
    public int extraDelayTicks = 0;
    /** Modul yoqilganmi (ClickGUI'da chap tugma). */
    public boolean enabled = true;
    /** Ochlik shundan past bo'lsa lunge qilmaydi (0 = o'chiq). Lunge III har safar ~3 ochlik yeydi. */
    public int minFood = 6;
    /** R: ochlik kam bo'lsa hotbar'dagi ovqatni avtomatik yeydi. */
    public boolean autoEat = true;
    /** Avto-ovqat oltin olmalarni ham yesinmi. */
    public boolean eatGoldenApples = false;
    /** Nayza durability'si shundan kam qolsa ishlatmaydi (0 = o'chiq). */
    public int minDurability = 10;
    /** Eski sozlama (rMode'ga almashdi), faylni buzmaslik uchun qoldirilgan. */
    public boolean holdToggle = false;
    /** R: 0 = bosib turish, 1 = bitta bosish - bitta lunge, 2 = bosib yoqish / yana bosib o'chirish, 3 = avto. */
    public int rMode = 0;
    public int version = 0;
    /** Bir nechta tugmali bog'lashlar (KeyCombo): tugma id'si -> {qo'shimcha tugmalar..., asosiy tugma}. */
    public Map<String, java.util.List<String>> combos = new LinkedHashMap<>();
    /** Ekranda lunge holati (cooldown, ochlik). */
    public boolean hud = true;
    /**
     * Cooldown skip: server STAB'da hujum tezligini OLDINGI tickda qo'lda bo'lgan narsadan oladi (atribut faqat
     * player tick'ida yangilanadi): bo'sh slotdan nayzaga o'tib shu tickda jab qilinsa har doim o'tadi.
     * Hotbar'da bo'sh slot (yoki qurol bo'lmagan narsa) bo'lishi kerak.
     */
    public boolean fastSwitch = false;
    /** fastSwitch: jab'lar orasi (tick, 4 = 0.2 soniya) - har tickda bo'lsa bir bosishda 100 blok uchib ketadi. */
    public int fastGap = 4;
    /** fastSwitch: hotbar'da 2-chi Lunge nayza bo'lsa navbatma-navbat ishlatadi (oraliq bir xil). */
    public boolean dualSpear = false;

    /** X uchun qidiruv: gorizontal masofa (blok). */
    public int rangeHorizontal = 50;
    /** X uchun qidiruv: vertikal masofa (blok). */
    public int rangeVertical = 100;
    /** X: 0 = eng yaqin, 1 = qarash yo'nalishiga eng yaqin. */
    public int targetSelect = 0;
    /** X: o'yinchilardan tashqari dushman moblarni ham nishonga olish. */
    public boolean targetMobs = false;
    /** X (eski usul): uzoqda pitch = 0 qilib qarash (Lunge impulsi faqat gorizontal). */
    public boolean flattenPitch = true;
    /** X (eski usul): faqat havoda ishga tushadi (yerda bo'lsa wind charge bilan ko'tariladi). */
    public boolean targetRequireAir = true;
    /** X: yerda bo'lsangiz wind charge bilan sakrab, keyin lunge qiladi. */
    public boolean windChargeJump = true;
    /** X: nishongacha shu masofada mace bilan uradi (blok). */
    public double maceReach = 3.0;
    /** X: eng ko'pi bilan shuncha tick ishlaydi. */
    public int targetTimeoutTicks = 400;
    /** X: kamera bir tickda eng ko'pi bilan shuncha gradus buriladi. */
    public int targetTurnSpeed = 18;

    public AntiCheat antiCheat = new AntiCheat();

    /** 0 = English, 1 = O'zbekcha (Lang). */
    public int language = 0;
    /** ClickGUI: asosiy rang (Theme.ACCENT_NAMES). */
    public int guiAccent = 0;
    /** Arraylist HUD: yoqilgan modullar ro'yxati ekran chetida. */
    public boolean arraylist = true;
    /** 0 = yuqori chap, 1 = yuqori o'ng, 2 = pastki o'ng. */
    public int arraylistPos = 2;
    public boolean arraylistRainbow = false;
    /** Arraylist (va asosiy HUD) matnlari o'lchami, % (100 = odatiy). */
    public int hudScale = 100;
    /** Arraylist'ni ClickGUI ichida sudrab, o'zi belgilagan joyga qo'yilganmi (ON bo'lsa "Joyi" sozlamasi e'tiborga olinmaydi). */
    public boolean arraylistCustomPos = false;
    public int arraylistX = 6;
    public int arraylistY = 32;

    /**
     * Profillar: masalan "Bedwars", "PvP" - har birida qaysi modullar yoqilgan/o'chirilgani alohida saqlanadi.
     * ClickGUI pastki markazida "+" bilan xohlagancha yangisini yaratish, ‹ › bilan almashtirish mumkin.
     */
    public Map<String, Map<String, Boolean>> profiles = new LinkedHashMap<>();
    public String activeProfile = "Standart";
    /** Tayyor profillar (BedWars, Crystal PvP, SMP) bir marta qo'shilgan. */
    public boolean presetsAdded = false;

    public AntiCheat ac() {
        if (antiCheat == null) antiCheat = new AntiCheat();
        return antiCheat;
    }

    /** "Tez almashtirish" amalda ishlaydimi (Anti-cheat xavfli usullarni bloklagan bo'lishi mumkin). */
    public boolean skip() {
        return fastSwitch && !ac().blockRisky;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Config instance = new Config();

    public static Config get() { return instance; }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("spearlunger.json");
    }

    public static void load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                Config c = GSON.fromJson(Files.readString(p), Config.class);
                if (c != null) instance = c;
            }
            instance.ac();
            if (instance.version < 1) {
                // eski: 0 = avto, 1 = bosib turish, 2 = bosib yoqish
                instance.rMode = instance.rMode == 2 ? 2 : 0;
                instance.targetTimeoutTicks = Math.max(400, instance.targetTimeoutTicks);
            }
            instance.version = 1;
            if (instance.profiles == null) instance.profiles = new LinkedHashMap<>();
            if (instance.activeProfile == null) instance.activeProfile = "Standart";
            save();   // yangi maydonlarni faylga yozib qo'yamiz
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
