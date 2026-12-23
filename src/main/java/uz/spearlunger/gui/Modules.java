package uz.spearlunger.gui;

import uz.aimassist.AimAssistClient;
import uz.aimassist.AimAssistConfig;
import uz.autobridge.AutoBridgeClient;
import uz.autobridge.BridgeConfig;
import uz.autobridge.BridgeStyle;
import uz.autoclutch.AutoClutchClient;
import uz.autoclutch.ClutchConfig;
import uz.autocobweb.AutoCobwebClient;
import uz.autocobweb.CobwebConfig;
import uz.autoelytra.AutoElytraClient;
import uz.automace.AutoMaceClient;
import uz.automace.MaceConfig;
import uz.autopvp.AutoPvpClient;
import uz.autopvp.PvpConfig;
import uz.autoelytra.ElytraConfig;
import uz.autotnt.AutoTntClient;
import uz.autotnt.AutoTntConfig;
import uz.autototem.AutoTotemClient;
import uz.autototem.TotemConfig;
import uz.autovault.AutoVaultClient;
import uz.autovault.VaultConfig;
import uz.autotrident.AutoTridentClient;
import uz.autotrident.TridentConfig;
import uz.bowaim.BowAimClient;
import uz.bowaim.BowAimConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import uz.autocpvp.AutoCpvpClient;
import uz.autocpvp.CpvpConfig;
import uz.autolibrarian.AutoLibrarianClient;
import uz.autolibrarian.BookListScreen;
import uz.autolibrarian.LibrarianConfig;
import uz.autoorder.AutoOrderClient;
import uz.autoorder.OrderConfig;
import uz.autoorder.OrderScreen;
import uz.fastplace.FastPlaceClient;
import uz.fastplace.FastPlaceConfig;
import uz.cheststealer.ChestStealerClient;
import uz.cheststealer.StealerConfig;
import uz.nametags.NametagsClient;
import uz.nametags.NametagsConfig;
import uz.norender.NoRenderClient;
import uz.norender.NoRenderConfig;
import uz.pearlboost.PearlBoostClient;
import uz.pearlboost.PearlBoostConfig;
import uz.pearltracker.PearlTrackerClient;
import uz.pearltracker.PearlTrackerConfig;
import uz.playerchase.PlayerChaseClient;
import uz.playerchase.PlayerChaseConfig;
import uz.quickclick.Bind;
import uz.quickclick.QuickClickClient;
import uz.quickclick.QuickClickConfig;
import uz.spearlunger.Config;
import uz.spearlunger.Guard;
import uz.spearlunger.Lang;
import uz.spearlunger.SpearLungerClient;

import java.util.ArrayList;
import uz.autorefill.AutoRefillClient;
import uz.autorefill.RefillConfig;
import uz.armorhud.ArmorHudClient;
import uz.armorhud.ArmorHudConfig;
import uz.autodrop.AutoDropClient;
import uz.autodrop.DropConfig;
import uz.waypoints.WaypointsClient;
import uz.waypoints.WaypointsConfig;
import uz.waypoints.WaypointsScreen;
import uz.friends.FriendsClient;
import uz.friends.FriendsConfig;
import uz.friends.FriendsScreen;
import uz.zoom.ZoomClient;
import uz.zoom.ZoomConfig;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static uz.spearlunger.gui.Setting.action;
import static uz.spearlunger.gui.Setting.bool;
import static uz.spearlunger.gui.Setting.choice;
import static uz.spearlunger.gui.Setting.group;
import static uz.spearlunger.gui.Setting.items;
import static uz.spearlunger.gui.Setting.key;
import static uz.spearlunger.gui.Setting.num;

/** Barcha modullar va ularning sozlamalari. */
public final class Modules {
    private static List<Module> all;

    private Modules() {}

    public static List<Module> all() {
        if (all == null) {
            all = build();
            for (Module m : all) m.settings();   // tugmalar KeyCombo'ga yozilsin
            ensureDefaultProfile();
            addPresets();
        }
        return all;
    }

    public static Module byName(String name) {
        for (Module m : all()) if (m.name.equals(name)) return m;
        return null;
    }

    // ------------------------------------------------------------ profillar
    /** Birinchi marta ishga tushganda: profil bo'lmasa hozirgi holatdan bittasini yaratadi. */
    private static void ensureDefaultProfile() {
        Config c = Config.get();
        if (c.profiles.isEmpty()) {
            c.profiles.put(c.activeProfile, snapshot());
        } else if (!c.profiles.containsKey(c.activeProfile)) {
            c.activeProfile = c.profiles.keySet().iterator().next();
        }
    }

    /** Tayyor profillar: o'yin turi -> yoqiladigan modullar. Jang modullari (Auto PvP) o'z tugmasida qoladi. */
    private static final Map<String, List<String>> PRESETS = new LinkedHashMap<>();

    static {
        PRESETS.put("BedWars", List.of("Fast Place", "Auto Refill", "Auto Clutch", "Quick Click", "Chest Stealer", "Nametags+", "Pearl Tracker", "NoRender",
                "Zoom", "Armor HUD", "Waypoints", "Friends"));
        PRESETS.put("Crystal PvP", List.of("Auto CPVP", "Auto Totem", "Auto Refill", "Nametags+", "Pearl Tracker", "NoRender",
                "Zoom", "Armor HUD", "Waypoints", "Friends"));
        PRESETS.put("SMP", List.of("Spear Lunger", "Auto Totem", "Auto Mace", "Auto Elytra", "Auto Clutch", "Auto Cobweb", "Auto Refill",
                "Quick Click", "Nametags+", "Pearl Tracker", "NoRender", "Zoom", "Armor HUD", "Waypoints", "Friends"));
    }

    /** Bir marta qo'shiladi; hozirgi profil o'zgarmaydi. O'chirilgan/o'zgartirilganlari qaytib kelmaydi. */
    private static void addPresets() {
        Config c = Config.get();
        if (c.presetsAdded) return;
        c.presetsAdded = true;
        PRESETS.forEach((name, on) -> {
            Map<String, Boolean> m = new LinkedHashMap<>();
            for (Module mod : all) if (mod.toggleable()) m.put(mod.name, on.contains(mod.name) || mod.name.equals("Arraylist") && c.arraylist);
            c.profiles.putIfAbsent(name, m);
        });
        Config.save();
    }

    /** Profil tugmalari (SpearLungerClient) - har tick. */
    public static void profileKeys(MinecraftClient mc) {
        String before = activeProfile();
        while (SpearLungerClient.keyNextProfile.wasPressed()) cycleProfile(1);
        List<String> names = profileNames();
        for (int i = 0; i < SpearLungerClient.keyProfiles.length; i++) {
            while (SpearLungerClient.keyProfiles[i].wasPressed()) if (i < names.size()) switchProfile(names.get(i));
        }
        if (mc.player != null && !before.equals(activeProfile())) {
            mc.player.sendMessage(net.minecraft.text.Text.literal("§d" + Lang.t("Profil") + ": §f" + Lang.t(activeProfile())), true);
        }
    }

    private static Map<String, Boolean> snapshot() {
        Map<String, Boolean> m = new LinkedHashMap<>();
        for (Module mod : all) if (mod.toggleable()) m.put(mod.name, mod.isEnabled());
        return m;
    }

    public static List<String> profileNames() {
        return new ArrayList<>(Config.get().profiles.keySet());
    }

    public static String activeProfile() {
        return Config.get().activeProfile;
    }

    /** Hozirgi profil nomi ostiga, hozir qaysi modullar yoqilganini saqlab qo'yadi. */
    private static void saveCurrentIntoProfile() {
        Config c = Config.get();
        c.profiles.put(c.activeProfile, snapshot());
    }

    /** Boshqa profilga o'tadi: hozirgisini saqlaydi, yangisining saqlangan on/off holatlarini qo'llaydi. */
    public static void switchProfile(String name) {
        Config c = Config.get();
        if (name.equals(c.activeProfile)) return;
        saveCurrentIntoProfile();
        c.activeProfile = name;
        Map<String, Boolean> data = c.profiles.computeIfAbsent(name, k -> new LinkedHashMap<>());
        for (Module mod : all()) {
            if (!mod.toggleable()) continue;
            Boolean on = data.get(mod.name);
            // yangilanishda qo'shilgan modul eski profilda yozilmagan - hozirgi holida qoladi
            if (on == null && !data.isEmpty()) continue;
            mod.applyEnabled(on != null && on);
        }
        saveAll();
    }

    /** ‹ › bilan navbatdagi/oldingi profilga o'tadi. */
    public static void cycleProfile(int dir) {
        List<String> names = profileNames();
        if (names.size() < 2) return;
        int i = names.indexOf(Config.get().activeProfile);
        switchProfile(names.get(Math.floorMod((i < 0 ? 0 : i) + dir, names.size())));
    }

    /** Yangi, bo'sh (hammasi o'chiq) profil yaratadi va shunga o'tadi. */
    public static void createProfile(String name) {
        Config c = Config.get();
        if (name == null || name.isBlank() || c.profiles.containsKey(name)) return;
        saveCurrentIntoProfile();
        c.profiles.put(name, new LinkedHashMap<>());
        switchProfile(name);
    }

    /** Anti-cheat hisoboti: sabab va nechta, ikki ustunda. */
    private static void drawReport(net.minecraft.client.gui.DrawContext ctx, int centerX, int top, int height) {
        var font = MinecraftClient.getInstance().textRenderer;
        List<String> rows = new ArrayList<>();
        for (Guard.Reason r : Guard.Reason.values()) rows.add(Lang.t(r.title) + ": §f" + r.count());
        rows.add(Lang.t("server tortdi") + ": §f" + Guard.setbackCount());
        for (int i = 0; i < rows.size(); i++) {
            ctx.drawTextWithShadow(font, rows.get(i), centerX - 114 + i % 2 * 118, top + 3 + i / 2 * 12, Theme.TEXT_OFF);
        }
    }

    private static void openScreen(Screen s) {
        MinecraftClient.getInstance().setScreen(s);
    }

    public static void saveAll() {
        Config.save();
        AutoTntConfig.save();
        ElytraConfig.save();
        TotemConfig.save();
        CobwebConfig.save();
        BowAimConfig.save();
        TridentConfig.save();
        FastPlaceConfig.save();
        StealerConfig.save();
        NametagsConfig.save();
        ClutchConfig.save();
        PvpConfig.save();
        PearlBoostConfig.save();
        MaceConfig.save();
        CpvpConfig.save();
        OrderConfig.save();
        LibrarianConfig.save();
        NoRenderConfig.save();
        PearlTrackerConfig.save();
        BridgeConfig.save();
        PlayerChaseConfig.save();
        AimAssistConfig.save();
        VaultConfig.save();
        QuickClickConfig.save();
        RefillConfig.save();
        DropConfig.save();
        ZoomConfig.save();
        FriendsConfig.save();
        ArmorHudConfig.save();
        WaypointsConfig.save();
    }

    private static List<Module> build() {
        List<Module> l = new ArrayList<>();

        l.add(new Module("Spear Lunger", "Lunge nayza bilan avto jab (R) va nishonga uchib mace bilan urish (X)",
                Module.Category.PVP, () -> Config.get().enabled, v -> Config.get().enabled = v, () -> {
            Config c = Config.get();
            return List.of(
                    group("Tugmalar"),
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", SpearLungerClient.keyToggle),
                    key("Auto Lunge", "Bosib turing (yoki bir bosib yoqing) - avto jab", SpearLungerClient.keyHold),
                    key("Nishonga lunge", "Eng yaqin o'yinchiga uchib mace bilan uradi", SpearLungerClient.keyTarget),
                    choice("R rejimi", "Bosib turish: qo'yib yuborsangiz to'xtaydi. Bitta bosish: bitta lunge. "
                            + "Bosib yoqish: bossangiz yonadi, yana bossangiz o'chadi. Avto: qisqa bosish yoqadi, bosib tursangiz qo'yib yuborguncha",
                            new String[] {"Bosib turish", "Bitta bosish - bitta", "Bosib yoqish", "Avto"},
                            () -> Math.floorMod(c.rMode, 4), v -> c.rMode = v),
                    group("Lunge"),
                    bool("Tez almashtirish (cooldown skip)", "Cooldown kutilmaydi (hotbar'da bo'sh slot kerak). "
                            + "Nayza va jab bir tickda ketadi - ban xavfi bor. Bu ham, 2 nayza ham o'chiq bo'lsa - eski usul (X darhol uchadi)", () -> c.fastSwitch, v -> c.fastSwitch = v),
                    num("Tez almashtirish oralig'i", "Tez almashtirishda har bir lunge orasi", 2, 20,
                            () -> c.fastGap, v -> c.fastGap = v, v -> (v / 20.0) + Lang.t(" sek")),
                    bool("2 nayza bilan", "Tez almashtirishda ikkita Lunge nayzani navbat bilan ishlatadi",
                            () -> c.dualSpear, v -> c.dualSpear = v),
                    num("Qo'shimcha kechikish", "Cooldown to'lgach yana kutish (Tez almashtirish OFF bo'lsa)", 0, 40,
                            () -> c.extraDelayTicks, v -> c.extraDelayTicks = v, v -> v + Lang.t(" tick")),
                    num("Min ochlik", "Ochlik shundan kam bo'lsa lunge qilmaydi", 0, 20,
                            () -> c.minFood, v -> c.minFood = v, v -> v == 0 ? Lang.t("o'chiq") : String.valueOf(v)),
                    num("Min durability", "Nayza durability'si shundan kam bo'lsa ishlatmaydi", 0, 100,
                            () -> c.minDurability, v -> c.minDurability = v, v -> v == 0 ? Lang.t("o'chiq") : String.valueOf(v)),
                    bool("Avto-ovqat", "Ochlik kam bo'lsa hotbar'dagi ovqatni yeydi", () -> c.autoEat, v -> c.autoEat = v),
                    bool("Oltin olma yeyish", "Avto-ovqat oltin olmalarni ham yesin", () -> c.eatGoldenApples,
                            v -> c.eatGoldenApples = v),
                    bool("HUD", "Ekranda lunge holati", () -> c.hud, v -> c.hud = v),
                    group("Nishon (X)"),
                    choice("Nishon tanlash", "Qaysi o'yinchini tanlash", new String[] {"Eng yaqin", "Qarash bo'yicha"},
                            () -> Math.floorMod(c.targetSelect, 2), v -> c.targetSelect = v),
                    bool("Moblar ham", "Dushman moblarni ham nishonga olish", () -> c.targetMobs, v -> c.targetMobs = v),
                    bool("Wind charge", "Wind charge bilan ko'tarilib, ustidan mace bilan uradi", () -> c.windChargeJump,
                            v -> c.windChargeJump = v),
                    bool("Faqat havoda", "Eski usulda: yerda bo'lsangiz avval wind charge bilan ko'tariladi", () -> c.targetRequireAir,
                            v -> c.targetRequireAir = v),
                    bool("Gorizontal qarash", "Eski usulda: to'g'ri oldinga qaraydi - lunge kuchi to'liq bo'ladi", () -> c.flattenPitch,
                            v -> c.flattenPitch = v),
                    num("Kamera tezligi", "Kichik - silliqroq va sekinroq burilish", 6, 40, () -> c.targetTurnSpeed,
                            v -> c.targetTurnSpeed = v, v -> v + Lang.t("°/tick")),
                    num("Gorizontal masofa", "Nishon qidirish (blok)", 5, 200,
                            () -> c.rangeHorizontal, v -> c.rangeHorizontal = v),
                    num("Vertikal masofa", "Nishon qidirish (blok)", 5, 400, () -> c.rangeVertical, v -> c.rangeVertical = v),
                    num("Mace masofasi", "Shu masofada mace bilan uradi", 20, 60, () -> (int) Math.round(c.maceReach * 10),
                            v -> c.maceReach = v / 10.0, v -> (v / 10.0) + Lang.t(" blok")),
                    num("Vaqt limiti", "X eng ko'pi bilan shuncha ishlaydi", 40, 600,
                            () -> c.targetTimeoutTicks, v -> c.targetTimeoutTicks = v, v -> v + Lang.t(" tick")));
        }));

        l.add(new Module("Quick Click", "Qo'ldagi narsaga qarab o'ng/chap tugma boshqa narsani ishlatadi (qilich + o'ng = pearl)",
                Module.Category.PVP, () -> QuickClickConfig.get().enabled, v -> QuickClickConfig.get().enabled = v, () -> {
            QuickClickConfig c = QuickClickConfig.get();
            List<Setting> list = new ArrayList<>(List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang", QuickClickClient.keyToggle),
                    num("Ishlatish kechikishi", "Narsa qo'lga olingach shuncha kutib ishlatadi", 1, 8,
                            () -> c.useDelay, v -> c.useDelay = v, v -> v + Lang.t(" tick")),
                    num("Qaytish kechikishi", "Ishlatgach shuncha kutib avvalgi slotga qaytadi", 1, 10,
                            () -> c.returnDelay, v -> c.returnDelay = v, v -> v + Lang.t(" tick")),
                    bool("Xabarlar", "Yoqilganda nima o'rniga yoqilgani ekranda chiqadi", () -> c.notices, v -> c.notices = v)));
            Bind.Held last = null;
            for (Bind b : Bind.ALL) {
                if (b.held() != last) list.add(group(b.held().title));
                last = b.held();
                list.add(bool(b.title(), b.act().desc, () -> c.has(b), v -> {
                    String msg = c.set(b, v);
                    if (c.notices) ModuleScreen.notice(msg);
                }));
            }
            return list;
        }));

        l.add(new Module("Friends", "Pritseldagi o'yinchini tugma bilan do'st qiladi - hech bir modul va o'z zarbangiz unga tegmaydi",
                Module.Category.PVP, () -> FriendsConfig.get().enabled, v -> FriendsConfig.get().enabled = v, () -> {
            FriendsConfig c = FriendsConfig.get();
            return List.of(
                    key("Do'st qilish tugmasi", "O'yinchiga qarab bosing: do'st bo'ladi, yana bossangiz - o'chadi", FriendsClient.keyAdd),
                    action("Do'stlar ro'yxati", "Ko'rish, nik yozib qo'shish, o'chirish", () -> {
                        MinecraftClient mc = MinecraftClient.getInstance();
                        openScreen(new FriendsScreen(mc.currentScreen));
                    }),
                    num("Chiziq vaqti", "Do'st bo'lgan o'yinchi atrofi shuncha vaqt oq chiziq bilan yonadi", 0, 10, () -> c.outlineSec,
                            v -> c.outlineSec = v, v -> v == 0 ? Lang.t("o'chiq") : v + " s"),
                    bool("O'zim ham urmayman", "Qo'lda bosgan zarbangiz ham do'stga ketmaydi", () -> c.guard, v -> c.guard = v));
        }));

        l.add(new Module("Auto PvP", "Yoqing - eng yaqin dushman bilan o'zi to'liq kuchda jang qiladi. Nimangiz bo'lsa shundan foydalanadi "
                + "va o'yin turiga o'zi moslashadi; pastda ruxsat va cheklovlar",
                Module.Category.PVP, () -> PvpConfig.get().enabled, v -> PvpConfig.get().enabled = v, () -> {
            PvpConfig c = PvpConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (standart K)",
                            AutoPvpClient.keyToggle),
                    num("Nishon masofasi", "Eng yaqin dushmanni shu masofada qidiradi", 8, 64, () -> c.range,
                            v -> c.range = v, v -> v + Lang.t(" blok")),
                    group("Nimadan foydalansin"),
                    bool("Yaqin jang", "Eng kuchli qurol: qilich, bolta, trident, asbob... hech nima bo'lmasa musht", () -> c.melee, v -> c.melee = v),
                    bool("Crystal", "End crystal bo'lsa: urib, orasida crystal qo'yib portlatadi", () -> c.crystal, v -> c.crystal = v),
                    bool("Obsidian qo'yish", "O'chirsangiz faqat tayyor obsidian/bedrock ustiga", () -> c.obsidian, v -> c.obsidian = v),
                    bool("Mace", "Wind charge bilan ko'tarilib yoki tushayotganda mace bilan uradi", () -> c.mace, v -> c.mace = v),
                    bool("Lunge", "Lunge'li nayza bilan uchib boradi", () -> c.lunge, v -> c.lunge = v),
                    bool("Elytra", "Uzoqdagi nishonga uchib boradi (uchish sozlamalari Player Chase'da)", () -> c.elytra, v -> c.elytra = v),
                    bool("Ender pearl", "Uzoq yoki yo'l yopiq bo'lsa nishon oldiga pearl", () -> c.pearl, v -> c.pearl = v),
                    bool("Kamon va otish", "Kamon, arbalet, Loyalty trident, qor to'pi - uzoqdagi nishonga", () -> c.ranged, v -> c.ranged = v),
                    bool("Qalqon", "O'q kelsa yoki tepadan mace bilan tushishsa ko'taradi", () -> c.shield, v -> c.shield = v),
                    bool("Tuzoqlar", "Dushman oyog'iga cobweb yoki lava (lavani qaytarib oladi)", () -> c.traps, v -> c.traps = v),
                    bool("TNT minecart", "Rail + TNT minecart + kamon/arbalet: yaqindagi dushman oyog'iga qo'yib portlatadi", () -> c.tnt, v -> c.tnt = v),
                    bool("Suv", "Yonayotganda o'chiradi, cobweb'da qolsangiz yuvib chiqadi va suvni qaytarib oladi", () -> c.water, v -> c.water = v),
                    bool("Bloklar", "Davolanishdan oldin devor; jar bo'lsa ko'prik qurib boradi", () -> c.blocks, v -> c.blocks = v),
                    bool("Eliksirlar", "Jon kamaysa healing, jangdan oldin kuch/tezlik", () -> c.potions, v -> c.potions = v),
                    bool("Ovqat", "Jon kamaysa oltin olma, tinch paytda oddiy ovqat", () -> c.food, v -> c.food = v),
                    bool("Inventar ham", "Inventardagi kuchliroq qurol va kerakli narsalarni jangdan oldin hotbar'ga oladi, zirhni kiyadi, keyin qaytaradi", () -> c.inventory, v -> c.inventory = v),
                    group("Cheklovlar"),
                    num("O'zimga eng ko'p zarar", "Crystal sizga shundan ko'p zarar bersa portlatmaydi", 2, 20, () -> c.maxSelf,
                            v -> c.maxSelf = v, v -> (v / 2.0) + Lang.t(" yurak")),
                    num("Pearl qoldirish", "Qochish uchun shuncha pearl tegilmaydi", 0, 16, () -> c.keepPearls, v -> c.keepPearls = v, v -> v + Lang.t(" ta")),
                    num("Pearl masofasi", "Shundan uzoqda pearl", 6, 60, () -> c.pearlDist, v -> c.pearlDist = v, v -> v + Lang.t(" blok")),
                    num("Uchish masofasi", "Nishon shundan uzoq bo'lsa uchadi", 10, 64, () -> c.flyDist, v -> c.flyDist = v, v -> v + Lang.t(" blok")),
                    num("Burilish tezligi", "Bir tickda eng ko'pi - pastroq odamga o'xshashroq", 10, 60, () -> c.turnSpeed, v -> c.turnSpeed = v, v -> v + "°"),
                    bool("Jardan ehtiyot", "Bo'shliq, lava va olov tomonga yurmaydi (BedWars, SkyWars)", () -> c.edgeSafe, v -> c.edgeSafe = v),
                    group("Harakat"),
                    bool("O'zi yurish", "Siz boshqa tomonga yurmasangiz nishonga yaqinlashadi", () -> c.walk, v -> c.walk = v),
                    bool("Yonga yurish", "Nishon atrofida aylanib uradi - unga tegish qiyinroq", () -> c.strafe, v -> c.strafe = v),
                    bool("Guruhga qarshi", "Bir nechta dushman bo'lsa o'rab olishlariga yo'l qo'ymaydi va ertaroq davolanadi", () -> c.crowd, v -> c.crowd = v),
                    bool("Crit", "Sakrab, tushayotganda uradi", () -> c.crit, v -> c.crit = v),
                    group("Omon qolish"),
                    num("Davolanish joni", "Jon shundan kam/teng bo'lsa davolanadi", 2, 18, () -> c.eatHealth, v -> c.eatHealth = v,
                            v -> (v / 2.0) + Lang.t(" yurak")),
                    bool("Qochish pearl'i", "Davolanishdan oldin nishondan uzoqqa pearl otadi", () -> c.retreatPearl, v -> c.retreatPearl = v),
                    bool("Totem", "Jon+absorption kam qolsa totemni o'zi chap qo'lga oladi", () -> c.totem, v -> c.totem = v),
                    num("Totem joni", "Shundan kam/teng bo'lsa totem oladi", 0, 20, () -> c.totemHealth,
                            v -> c.totemHealth = v, v -> v == 0 ? Lang.t("o'chiq") : (v / 2.0) + Lang.t(" yurak")),
                    group("Nishon"),
                    bool("O'yinchilar", "O'yinchilarga", () -> c.players, v -> c.players = v),
                    bool("Moblar", "Dushman moblarga ham", () -> c.mobs, v -> c.mobs = v),
                    bool("Jamoamga emas", "O'z jamoangizdagilar (BedWars va h.k.)", () -> c.ignoreTeam, v -> c.ignoreTeam = v),
                    bool("NPC'larga emas", "Tab ro'yxatida yo'q \"o'yinchilar\" - do'kondorlar", () -> c.ignoreNpc, v -> c.ignoreNpc = v),
                    bool("Xabarlar", "Action bar xabarlari (nishon, qochish)", () -> c.messages, v -> c.messages = v),
                    bool("HUD", "Ekranda nishon va holat", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Player Chase", "Yoqsangiz qochayotgan o'yinchiga yetib boradi (elytra + mace yoki pearl) va o'zi o'chadi",
                Module.Category.PVP, () -> PlayerChaseConfig.get().enabled, v -> PlayerChaseConfig.get().enabled = v, () -> {
            PlayerChaseConfig c = PlayerChaseConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bossangiz nishonga boradi, yana bossangiz to'xtaydi", PlayerChaseClient.keyChase),
                    group("Nishon"),
                    choice("Kimni quvadi", "Qaysi o'yinchini tanlash", new String[] {"Eng yaqin", "Pritseldagi"},
                            () -> Math.floorMod(c.targetSelect, 2), v -> c.targetSelect = v),
                    num("Masofa", "Shu masofagacha qidiradi", 10, 150, () -> c.range, v -> c.range = v, v -> v + Lang.t(" blok")),
                    group("Elytra"),
                    bool("Elytra bilan uchsin", "Elytra va firework bo'lsa uchadi; tepasida yechib mace bilan tushadi",
                            () -> c.useElytra, v -> c.useElytra = v),
                    num("Hujum balandligi", "Nishondan shuncha baland uchadi (baland - kuchliroq mace)", 7, 40,
                            () -> c.attackHeight, v -> c.attackHeight = v, v -> v + Lang.t(" blok")),
                    num("Firework oralig'i", "Firework'lar orasida eng kami", 5, 60, () -> c.fireworkDelay,
                            v -> c.fireworkDelay = v, v -> v + Lang.t(" tick")),
                    num("Min durability", "Elytra shundan kam bo'lsa ishlatilmaydi", 1, 100, () -> c.minDurability,
                            v -> c.minDurability = v),
                    group("Pearl"),
                    bool("Pearl bilan", "Elytra bo'lmasa: o'yinchi yugurib boradigan joyga oldindan otadi",
                            () -> c.usePearl, v -> c.usePearl = v),
                    num("Nechta pearl", "Bitta quvishda eng ko'pi", 1, 10, () -> c.maxPearls, v -> c.maxPearls = v,
                            v -> v + Lang.t(" ta")),
                    group("Boshqa"),
                    bool("Inventardan olish", "Hotbar'da bo'lmasa E bilan inventardan oladi, keyin qaytaradi",
                            () -> c.fromInventory, v -> c.fromInventory = v),
                    bool("Yetganda urish", "Yerda yetib borsa qilich bilan bir marta uradi", () -> c.hitOnArrive,
                            v -> c.hitOnArrive = v),
                    num("Kamera tezligi", "Kichik - silliqroq va sekinroq burilish", 6, 40, () -> c.turnSpeed,
                            v -> c.turnSpeed = v, v -> v + Lang.t("°/tick")),
                    num("Vaqt limiti", "Shuncha vaqtda yetolmasa to'xtaydi", 5, 90, () -> c.timeoutTicks / 20,
                            v -> c.timeoutTicks = v * 20, v -> v + Lang.t(" sek")),
                    bool("Xabarlar", "Ekran pastidagi xabarlar", () -> c.messages, v -> c.messages = v),
                    bool("HUD", "Ekranda nishon va holat", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Auto Mace", "Tepadan tushayotganda kombo: spear zaryadi → qilich (qalqonga qarshi bolta) → mace eng kuchli paytda",
                Module.Category.PVP, () -> MaceConfig.get().enabled, v -> MaceConfig.get().enabled = v, () -> {
            MaceConfig c = MaceConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi", AutoMaceClient.keyToggle),
                    group("Kombo"),
                    bool("Spear zaryadi", "Baland tushayotganda avval spear (o'ng tugma) - tezlik zararni oshiradi",
                            () -> c.useSpear, v -> c.useSpear = v),
                    bool("Qilich", "Mace'dan oldin qilich bilan uradi (vaqt yetsa)", () -> c.useSword, v -> c.useSword = v),
                    bool("Qalqonga bolta", "Nishon qalqon ushlasagina: qilich o'rniga bolta, keyin mace", () -> c.axeShield,
                            v -> c.axeShield = v),
                    bool("Boltani inventardan", "Hotbar'da bo'lmasa E bilan oladi, urgach joyiga qaytaradi (faqat qalqonga qarshi)",
                            () -> c.axeFromInventory, v -> c.axeFromInventory = v),
                    group("Mace"),
                    bool("Avto almashtirish", "Qurollarni o'zi almashtiradi (OFF - kombosiz, faqat qo'lda mace bo'lsa)", () -> c.autoSwitch,
                            v -> c.autoSwitch = v),
                    choice("Qaysi mace", "Avto: zirhli nishonga Breach, qolganiga Density",
                            new String[] {"Avto", "Density", "Breach", "Wind Burst"}, () -> Math.floorMod(c.prefer, 4),
                            v -> c.prefer = v),
                    choice("Urgandan keyin", "Mace'da qoladimi yoki eski slotga qaytadimi",
                            new String[] {"Mace'da qolish", "Eskisiga qaytish"}, () -> Math.floorMod(c.after, 2),
                            v -> c.after = v),
                    num("Qaytish kechikishi", "Eski slotga qaytishdan oldin", 1, 20, () -> c.returnDelay,
                            v -> c.returnDelay = v, v -> v + Lang.t(" tick")),
                    choice("Qachon", "Eng kuchli: yerga tegishdan oldingi oxirgi tickda (maksimal tushish). Darhol: yetishi bilan",
                            new String[] {"Eng kuchli", "Darhol"}, () -> Math.floorMod(c.timing, 2), v -> c.timing = v),
                    num("Min tushish", "Shundan baland tushganda uradi", 1, 30, () -> c.minFall, v -> c.minFall = v,
                            v -> v + Lang.t(" blok")),
                    num("Masofa", "Urish masofasi", 20, 45, () -> c.reachTenths, v -> c.reachTenths = v,
                            v -> (v / 10.0) + Lang.t(" blok")),
                    num("Kechikish", "Zarbalar orasida eng kami", 1, 20, () -> c.delay, v -> c.delay = v,
                            v -> v + Lang.t(" tick")),
                    group("Nishon"),
                    num("Nishon radiusi", "Ostingizdagi nishon gorizontal shundan yaqin bo'lsa", 10, 80, () -> c.rangeTenths,
                            v -> c.rangeTenths = v, v -> (v / 10.0) + Lang.t(" blok")),
                    bool("Faqat pritselda", "Faqat qarab turgan nishonga (OFF - eng yaqiniga o'zi qaraydi)",
                            () -> c.requireCrosshair, v -> c.requireCrosshair = v),
                    bool("O'yinchilar", "O'yinchilarga", () -> c.players, v -> c.players = v),
                    bool("Moblar", "Dushman moblarga ham", () -> c.mobs, v -> c.mobs = v),
                    group("Boshqa"),
                    bool("Xabarlar", "Har zarbada action bar xabari", () -> c.messages, v -> c.messages = v),
                    bool("HUD", "Tushish balandligi va oxirgi zarba", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Auto CPVP", "Crystal jangi: obsidian qo'yib crystal portlatadi, eng yaxshi joylarni ko'rsatadi, totem tez ketsa pearl bilan qochadi",
                Module.Category.PVP, () -> CpvpConfig.get().enabled, v -> CpvpConfig.get().enabled = v, () -> {
            CpvpConfig c = CpvpConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi", AutoCpvpClient.keyToggle),
                    group("Hujum"),
                    bool("Crystal qo'yish", "Dushman yonidagi obsidian/bedrock ustiga o'zi crystal qo'yadi", () -> c.placeCrystal, v -> c.placeCrystal = v),
                    bool("Crystal portlatish", "Dushmanga ko'p, sizga kam zarar beradigan crystal'ni (kimniki bo'lsa ham) portlatadi",
                            () -> c.breakCrystal, v -> c.breakCrystal = v),
                    choice("Obsidian qo'yish", "Dushman yoniga obsidianni o'zi qo'yib, ustida crystal portlatadi",
                            new String[] {"Yo'q", "Urgandan keyin", "Har doim"}, () -> Math.floorMod(c.obsidian, 3), v -> c.obsidian = v),
                    bool("Player Chase'dan keyin", "Player Chase yetib borishi bilan obsidian + crystal", () -> c.afterChase, v -> c.afterChase = v),
                    bool("Orqaga chekinish", "Juda yaqin bo'lsa avval 2-3 blok orqaga yuradi - portlash o'zingizga kam tegsin",
                            () -> c.stepBack, v -> c.stepBack = v),
                    bool("Zarba vaqtini kutish", "Dushman hali oldingi zarbadan himoyada (0.5 s) bo'lsa kutadi - har portlash to'liq zarar beradi",
                            () -> c.waitHurt, v -> c.waitHurt = v),
                    num("Dushman masofasi", "Shu masofadagi eng yaqin dushman", 4, 24, () -> c.range, v -> c.range = v, v -> v + Lang.t(" blok")),
                    num("Min zarar", "Dushmanga kamida (1 = yarim yurak)", 1, 30, () -> c.minDamage, v -> c.minDamage = v, v -> v + ""),
                    num("Max o'zimga", "O'zingizga eng ko'pi (o'ldiradigan portlash hech qachon qilinmaydi)", 1, 20, () -> c.maxSelf, v -> c.maxSelf = v, v -> v + ""),
                    group("Qochish"),
                    bool("Pearl bilan qochish", "Totemlar tez ketsa xavfsiz, dushmandan uzoq joyga pearl otadi", () -> c.escape, v -> c.escape = v),
                    num("Nechta totem", "Shuncha totem ketsa qochadi", 1, 5, () -> c.escapePops, v -> c.escapePops = v, v -> v + ""),
                    num("Shu vaqt ichida", "Totemlar shu vaqt ichida ketgan bo'lsa", 20, 200, () -> c.escapeWindow, v -> c.escapeWindow = v,
                            v -> String.format("%.1f", v / 20.0) + Lang.t(" sek")),
                    num("Totem tugab jon kam", "Oxirgi totem ketib, jon shundan kam bo'lsa ham qochadi (0 = yo'q)", 0, 20, () -> c.escapeHealth,
                            v -> c.escapeHealth = v, v -> v + ""),
                    bool("Qochgach olma yesin", "Uzoqlashib olgach oltin olma yeydi", () -> c.eatAfter, v -> c.eatAfter = v),
                    group("Crystal HUD"),
                    bool("Joylarni ko'rsatish", "Eng ko'p zarar beradigan crystal joylari (yashil - eng yaxshisi)", () -> c.hud, v -> c.hud = v),
                    bool("Faqat crystal qo'lda", "Qo'lda end crystal bo'lganda ko'rsatadi", () -> c.onlyHolding, v -> c.onlyHolding = v),
                    num("Nechta joy", "Eng yaxshi joylar soni (yashil - eng yaxshisi)", 1, 8, () -> c.count, v -> c.count = v, v -> v + ""),
                    group("Odamga o'xshash"),
                    num("Qo'lda turishi", "Narsa ishlatishdan oldin qo'lda kamida shuncha turadi", 1, 10, () -> c.holdTicks, v -> c.holdTicks = v,
                            v -> v + Lang.t(" tick")),
                    num("Bosishlar orasida", "Kattaroq - sekinroq, lekin xavfsizroq", 1, 15, () -> c.delay, v -> c.delay = v, v -> v + Lang.t(" tick")),
                    num("Tasodifiy qo'shimcha", "Har safar 0 dan shunchagacha qo'shiladi", 0, 6, () -> c.randomDelay, v -> c.randomDelay = v,
                            v -> v + Lang.t(" tick")),
                    num("Burilish tezligi", "Kamera bir tickda eng ko'pi bilan shuncha buriladi", 15, 90, () -> c.turnSpeed, v -> c.turnSpeed = v,
                            v -> v + "°/tick"),
                    bool("Inventardan olish", "Hotbar'da bo'lmasa inventardan (keyin joyiga qaytaradi)", () -> c.fromInventory, v -> c.fromInventory = v));
        }));

        l.add(new Module("Auto Order", "Tugma bosilganda butun inventarni tanlangan profil bo'yicha joylashtiradi",
                Module.Category.PVP, null, null, () -> {
            OrderConfig c = OrderConfig.get();
            List<Setting> s = new ArrayList<>();
            s.add(action("Profillarni tahrirlash", "Qaysi slotda nima turishi: slotga o'ng tugma - bo'lim, keyin itemlar",
                    () -> openScreen(new OrderScreen(MinecraftClient.getInstance().currentScreen))));
            s.add(group("Profil tugmalari"));
            for (int i = 0; i < c.profiles.size() && i < AutoOrderClient.KEYS.length; i++) {
                s.add(key((i + 1) + ". " + c.profiles.get(i).name, "Bosilganda inventar shu profilga o'tadi", AutoOrderClient.KEYS[i]));
            }
            s.add(group("Joylashtirish"));
            s.add(num("Bosishlar orasida", "Kattaroq - sekinroq, lekin xavfsizroq", 1, 15, () -> c.clickDelay, v -> c.clickDelay = v,
                    v -> v + Lang.t(" tick")));
            s.add(num("Tasodifiy qo'shimcha", "Har safar 0 dan shunchagacha qo'shiladi", 0, 6, () -> c.randomDelay, v -> c.randomDelay = v,
                    v -> v + Lang.t(" tick")));
            s.add(bool("Zirh ham", "Profilda zirh slotlari bo'lsa yaxshirog'ini kiydiradi", () -> c.armor, v -> c.armor = v));
            s.add(bool("Xabarlar", "Tugagach ekranda xabar", () -> c.messages, v -> c.messages = v));
            return s;
        }));

        l.add(new Module("Auto Refill", "Hotbar'dagi narsa tugasa yoki oz qolsa inventardan o'sha slotga to'ldiradi",
                Module.Category.PVP, () -> RefillConfig.get().enabled, v -> RefillConfig.get().enabled = v, () -> {
            RefillConfig c = RefillConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi", AutoRefillClient.keyToggle),
                    num("Qancha qolganda", "To'plamning shuncha foizi qolsa to'ldiradi (0 - faqat tugaganda)", 0, 50, () -> c.percent,
                            v -> c.percent = v, v -> v == 0 ? Lang.t("tugaganda") : v + "%"),
                    bool("O'xshashi ham", "Aynan o'zi qolmasa: boshqa blok, qilich, asbob yoki ovqat", () -> c.similar, v -> c.similar = v),
                    bool("Chap qo'l", "Chap qo'ldagi narsa ham (totem - Auto Totem yoqilgan bo'lsa uniki)", () -> c.offhand, v -> c.offhand = v),
                    bool("Jangda faqat tugaganda", "Dushman yaqin bo'lsa oz qolganini kutib turadi", () -> c.calm, v -> c.calm = v),
                    num("Kechikish", "Shuncha tickdan keyin (ustiga 0-2 tasodifiy)", 0, 20, () -> c.delay, v -> c.delay = v,
                            v -> v + Lang.t(" tick")),
                    items("To'ldirilmaydi", "Shu narsalarga tegmaydi", c.off),
                    bool("Xabarlar", "Nima to'ldirilganini yozadi", () -> c.messages, v -> c.messages = v));
        }));

        l.add(new Module("Auto Drop", "Ro'yxatdagi keraksiz narsalarni inventardan o'zi tashlab turadi",
                Module.Category.PVP, () -> DropConfig.get().enabled, v -> DropConfig.get().enabled = v, () -> {
            DropConfig c = DropConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi", AutoDropClient.keyToggle),
                    items("Tashlanadi", "Qaysi narsalar keraksiz - faqat shular tashlanadi", c.items),
                    bool("Faqat inventar to'lganda", "Bo'sh joy bor ekan tegmaydi", () -> c.whenFull, v -> c.whenFull = v),
                    num("Qoldirish", "Har turdan shuncha to'plam qoladi", 0, 10, () -> c.keep, v -> c.keep = v),
                    bool("Hotbar'dan ham", "O'chiq bo'lsa hotbar'dagi narsalar qoladi", () -> c.hotbar, v -> c.hotbar = v),
                    bool("Qimmatlisini saqlash", "Sehrlangan, nomlangan va ichida narsasi bor shulker tashlanmaydi", () -> c.protect, v -> c.protect = v),
                    bool("Dushman yaqinida kutish", "12 blok ichida o'yinchi bo'lsa inventarni ochmaydi", () -> c.calm, v -> c.calm = v),
                    num("Bosishlar orasida", "Kattaroq - sekinroq, lekin xavfsizroq", 1, 15, () -> c.delay, v -> c.delay = v, v -> v + Lang.t(" tick")),
                    num("Tekshirish oralig'i", "Tashlab bo'lgach shuncha kutadi", 1, 60, () -> c.pause, v -> c.pause = v, v -> v + Lang.t(" sek")),
                    bool("Xabarlar", "Nechta narsa tashlanganini yozadi", () -> c.messages, v -> c.messages = v));
        }));

        l.add(new Module("Pearl Boost", "H: pearl + uning yo'liga wind charge - havoga teleport (keyin mace)",
                Module.Category.PVP, () -> PearlBoostConfig.get().enabled, v -> PearlBoostConfig.get().enabled = v, () -> {
            PearlBoostConfig c = PearlBoostConfig.get();
            return List.of(
                    key("Pearl Boost tugmasi", "Qaragan tomonga pearl, keyin unga tegadigan wind charge (standart H)",
                            PearlBoostClient.keyBoost),
                    choice("Wind charge qachon", "Pearl eng baland nuqtasida (eng baland teleport) yoki iloji boricha tez",
                            new String[] {"Eng balandda", "Tez"}, () -> Math.floorMod(c.timing, 2), v -> c.timing = v),
                    choice("Pearl qayerga", "Qaragan tomonga, tik yuqoriga (mace uchun) yoki oldinga-yuqoriga",
                            new String[] {"Qaragan tomonga", "Tik yuqoriga", "60° tepaga"},
                            () -> Math.floorMod(c.direction, 3), v -> c.direction = v),
                    num("Tegmasa qayta otish", "Pearl hali havoda bo'lsa yana wind charge otadi", 0, 4, () -> c.retries,
                            v -> c.retries = v, v -> v == 0 ? Lang.t("yo'q") : v + Lang.t(" marta")),
                    num("Qo'shimcha tuzatish", "Ping endi o'zi o'lchanadi - 0 da qoldiring", -3, 3,
                            () -> c.latencyOffset, v -> c.latencyOffset = v, v -> (v > 0 ? "+" : "") + v + Lang.t(" tick")),
                    bool("Inventardan olish", "Hotbar'da bo'lmasa inventardan (keyin joyiga qaytaradi)",
                            () -> c.fromInventory, v -> c.fromInventory = v),
                    bool("Xabarlar", "Action bar xabarlari", () -> c.messages, v -> c.messages = v));
        }));

        l.add(new Module("Auto Totem", "Chap qo'lda totem bo'lmasa inventardan qo'yadi",
                Module.Category.PVP, () -> TotemConfig.get().enabled, v -> TotemConfig.get().enabled = v, () -> {
            TotemConfig c = TotemConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", AutoTotemClient.keyToggle),
                    choice("Turi", "Inventar: E ochadi, sichqonchani totemga olib borib F bosadi. Hotbar: totem hotbar'da bo'lsa shundan F",
                            new String[] {"Inventar (E + F)", "Hotbar (F)"},
                            () -> Math.floorMod(c.mode, 2), v -> c.mode = v),
                    num("Jon", "Faqat jon shundan kam bo'lsa ishlaydi", 0, 20, () -> c.health, v -> c.health = v,
                            v -> v == 0 ? Lang.t("har doim") : (v / 2.0) + Lang.t(" yurak")),
                    bool("Hotbar'dan ham", "Totemni hotbar'dan ham olish", () -> c.fromHotbar, v -> c.fromHotbar = v),
                    group("Vaqt"),
                    num("Kechikish min", "Totem kerak bo'lgach tasodifiy kutish", 0, 10,
                            () -> c.delayMin, v -> c.delayMin = v, v -> v + Lang.t(" tick")),
                    num("Kechikish max", "Totem kerak bo'lgach tasodifiy kutish", 0, 10,
                            () -> c.delayMax, v -> c.delayMax = v, v -> v + Lang.t(" tick")),
                    num("Sichqoncha", "Sichqonchani totemga olib borish vaqti", 1, 10,
                            () -> c.moveTicks, v -> c.moveTicks = v, v -> v + Lang.t(" tick")),
                    num("Yopishdan oldin", "F bosilgach inventarni yopishdan oldin kutish", 1, 10,
                            () -> c.closeDelay, v -> c.closeDelay = v, v -> v + Lang.t(" tick")),
                    group("Boshqa"),
                    bool("Pop xabari", "Totem ishlatilganda nechta qolganini yozadi", () -> c.popMessage,
                            v -> c.popMessage = v),
                    bool("Xabarlar", "Chatdagi xabarlar", () -> c.messages, v -> c.messages = v),
                    bool("HUD", "Ekranda totemlar soni", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Auto Cobweb", "Dushman oyog'iga, yo'liga va mace'ga qarshi cobweb; yiqilganda MLG",
                Module.Category.PVP, () -> CobwebConfig.get().enabled, v -> CobwebConfig.get().enabled = v, () -> {
            CobwebConfig c = CobwebConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", AutoCobwebClient.keyToggle),
                    group("Dushmanga"),
                    bool("Turgan dushman", "Joyida turgan / devorga tiqilgan dushman oyog'iga", () -> c.trapStill,
                            v -> c.trapStill = v),
                    num("Turish vaqti", "Shuncha tick qimirlamasa \"turibdi\"", 1, 20, () -> c.stillTicks,
                            v -> c.stillTicks = v, v -> v + Lang.t(" tick")),
                    bool("Kelayotgan dushman", "Yugurib/sakrab kelayotgan dushman tushadigan joyiga", () -> c.trapApproach,
                            v -> c.trapApproach = v),
                    num("Kelish masofasi", "Shundan yaqin kelsa", 2, 8, () -> c.approachDist, v -> c.approachDist = v,
                            v -> v + Lang.t(" blok")),
                    num("Oldindan hisoblash", "Dushman necha tickdan keyin qayerda bo'lishi", 0, 10, () -> c.lookahead,
                            v -> c.lookahead = v, v -> v + Lang.t(" tick")),
                    num("Ikki qavat", "Dushman ipga tushishi bilan gavda balandligiga ham qo'yish ehtimoli",
                            0, 100, () -> c.doubleWebChance, v -> c.doubleWebChance = v, v -> v + "%"),
                    bool("Moblar ham", "Dushman moblarga ham", () -> c.targetMobs, v -> c.targetMobs = v),
                    group("Himoya"),
                    bool("Anti-mace", "Ustingizdan tushayotgan dushman bo'lsa boshingiz ustiga", () -> c.antiMace,
                            v -> c.antiMace = v),
                    bool("Anti-web", "Ipga ilinsangiz: suv paqirini tanlab ipga quyadi, ip yuvilgach suvni qaytarib oladi. Hech qachon qilich/qaychi bilan kesmaydi",
                            () -> c.antiWeb, v -> c.antiWeb = v),
                    bool("Anti-web: pearl", "Suv bo'lmasa (yoki Nether'da): qarab turgan tomonga ender pearl otib ipdan chiqib ketadi",
                            () -> c.antiWebPearl, v -> c.antiWebPearl = v),
                    group("Qo'yish"),
                    num("Masofa", "Qo'yish masofasi", 30, 60, () -> c.reachTenths, v -> c.reachTenths = v,
                            v -> (v / 10.0) + Lang.t(" blok")),
                    num("Qayta qo'yish", "Bitta qo'ygach shuncha vaqt yangisini qo'ymaydi (2-qavat bundan mustasno)", 0, 120,
                            () -> c.cooldownSec, v -> c.cooldownSec = v, v -> v + " s"),
                    num("Tanlab turish", "Cobweb qo'lga olingach qo'yishgacha (+0-2 tasodifiy)", 1, 15,
                            () -> c.selectDelay, v -> c.selectDelay = v, v -> v + Lang.t(" tick")),
                    num("Qaytish", "Qo'ygach eski slotga qaytishgacha (+0-2 tasodifiy)", 1, 15,
                            () -> c.returnDelay, v -> c.returnDelay = v, v -> v + Lang.t(" tick")),
                    bool("O'zi qarash", "O'sha joyga o'zi buriladi; OFF - pritselingiz to'g'ri kelsagina qo'yadi", () -> c.rotate,
                            v -> c.rotate = v),
                    num("Burilish tezligi", "Bir tickda eng ko'pi bilan (sekinroq - odamga o'xshaydi)", 5, 40,
                            () -> c.turnSpeed, v -> c.turnSpeed = v, v -> v + "°"),
                    bool("Inventardan olish", "Hotbar'da bo'lmasa inventardan olib keladi", () -> c.fromInventory,
                            v -> c.fromInventory = v),
                    bool("Xabarlar", "Nima uchun qo'yganini action bar'da yozadi", () -> c.messages,
                            v -> c.messages = v),
                    bool("HUD", "Ekranda cobweb soni", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Aim Assist", "Siz faqat yurasiz: pritselni eng yaqin nishon ortidan olib boradi, cooldownni kutib sakrab crit uradi",
                Module.Category.PVP, () -> AimAssistConfig.get().enabled, v -> AimAssistConfig.get().enabled = v, () -> {
            AimAssistConfig c = AimAssistConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", AimAssistClient.keyToggle),
                    group("1. Pritsel"),
                    num("Masofa", "Shu masofadagi nishonlar", 3, 20, () -> c.range, v -> c.range = v, v -> v + Lang.t(" blok")),
                    num("FOV", "Pritseldan shuncha gradus ichidagi eng yaqini", 10, 360, () -> c.fov, v -> c.fov = v,
                            v -> v + "°"),
                    choice("Qayerga", "Nishonning qaysi joyiga", new String[] {"Gavda", "Bosh", "Eng yaqin nuqta"},
                            () -> Math.floorMod(c.aimPoint, 3), v -> c.aimPoint = v),
                    num("Kuch", "Qanchalik mahkam ergashadi (ko'p - tez, lekin shubhaliroq)", 10, 90, () -> c.strength,
                            v -> c.strength = v, v -> v + "%"),
                    num("Max tezlik", "Bir tickda eng ko'pi", 5, 60, () -> c.maxSpeed, v -> c.maxSpeed = v, v -> v + "°"),
                    bool("Vertikal ham", "Yuqori-pastga ham tortadi", () -> c.vertical, v -> c.vertical = v),
                    bool("Nishonda qolish", "Boshqasiga sakramaydi (sichqonchani o'zingiz burib almashtirasiz)",
                            () -> c.stickyTarget, v -> c.stickyTarget = v),
                    bool("Faqat bosib turganda", "Faqat chap tugma bosilganda tortadi", () -> c.onlyWhileClicking,
                            v -> c.onlyWhileClicking = v),
                    group("2. Urish"),
                    bool("O'zi ursin", "Cooldown to'lib, pritsel nishonda bo'lsa uradi", () -> c.autoAttack,
                            v -> c.autoAttack = v),
                    bool("Sakrab crit", "O'zi sakraydi, sprintni to'xtatadi va faqat tushayotganda uradi",
                            () -> c.jumpCrit, v -> c.jumpCrit = v),
                    num("Tasodifiy kechikish", "Cooldown to'lgach 0..N tick kutadi", 0, 6, () -> c.attackRandomDelay,
                            v -> c.attackRandomDelay = v, v -> v + Lang.t(" tick")),
                    bool("Qalqonga bolta", "Dushman qalqon ko'tarsa hotbar'dagi bolta bilan uradi va qaytadi",
                            () -> c.axeShield, v -> c.axeShield = v),
                    bool("Qurolni o'zi olsin", "Dushman yaqin, qo'lda qurol yo'q bo'lsa hotbar'dan qilich/bolta tanlaydi",
                            () -> c.autoWeapon, v -> c.autoWeapon = v),
                    bool("Faqat qurol bilan", "Qo'lda qilich/bolta/mace/nayza bo'lsagina ishlaydi", () -> c.weaponOnly,
                            v -> c.weaponOnly = v),
                    group("Kimga"),
                    bool("O'yinchilar", "O'yinchilarni nishonga olish", () -> c.players, v -> c.players = v),
                    bool("Moblar", "Dushman moblarni ham", () -> c.mobs, v -> c.mobs = v),
                    bool("Faqat ko'rinadigan", "Devor orqasidagilarni olmaydi", () -> c.visibleOnly, v -> c.visibleOnly = v),
                    group("Shubhasiz ko'rinish"),
                    num("Chalg'ish ehtimoli", "Zarbalar orasida pritsel biroz chetga ketib qaytadi (har soniyada)", 0, 100,
                            () -> c.distractChance, v -> c.distractChance = v, v -> v == 0 ? Lang.t("o'chiq") : v + "%"),
                    num("Chalg'ish burchagi", "Eng ko'pi necha gradus chetga ketadi", 1, 30, () -> c.distractAngle,
                            v -> c.distractAngle = v, v -> v + "°"),
                    num("Chalg'ish davomi", "Eng ko'pi necha tick", 3, 30, () -> c.distractTicks,
                            v -> c.distractTicks = v, v -> v + Lang.t(" tick")),
                    num("Qo'l titrashi", "Silliq mayda og'ish", 0, 30, () -> c.shake, v -> c.shake = v,
                            v -> v == 0 ? Lang.t("o'chiq") : String.format("%.1f°", v / 10f)),
                    num("Tezlik tasodifi", "Burilish tezligi ±%", 0, 60, () -> c.speedRandom,
                            v -> c.speedRandom = v, v -> v + "%"),
                    num("Reaksiya", "Yangi nishonga o'tishda kechikish (eng ko'pi)", 0, 20, () -> c.reactionTicks,
                            v -> c.reactionTicks = v, v -> v + Lang.t(" tick")),
                    group("Boshqa"),
                    bool("HUD", "Ekranda nishon va holat", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Auto Trident", "Riptide bilan nishon tepasiga uchib mace bilan uradi, Loyalty tridentni aniq otadi",
                Module.Category.PVP, () -> TridentConfig.get().enabled, v -> TridentConfig.get().enabled = v, () -> {
            TridentConfig c = TridentConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi", AutoTridentClient.keyToggle),
                    group("Riptide"),
                    key("Riptide hujumi", "Bossangiz nishonga uchadi; nishon bo'lmasa qarab turgan tomonga uchadi. Suv yoki yomg'ir kerak",
                            AutoTridentClient.keyRiptide),
                    choice("Hujum turi", "Avto: mace bo'lsa tepaga uchib mace bilan, bo'lmasa to'g'ridan riptide zarbasi",
                            new String[] {"Avto", "Mace (tepadan)", "To'g'ridan"}, () -> Math.floorMod(c.attack, 3), v -> c.attack = v),
                    num("Eng baland", "Mace uchun nishondan shuncha balandga ko'tariladi", 8, 45, () -> c.maxHeight,
                            v -> c.maxHeight = v, v -> v + Lang.t(" blok")),
                    num("Nishon masofasi", "Riptide uchun eng uzoq nishon", 5, 60, () -> c.range, v -> c.range = v, v -> v + Lang.t(" blok")),
                    bool("Paqirdagi suv", "Quruq joyda suvni oyoq ostiga quyib uchadi (suv o'sha yerda qoladi)", () -> c.water,
                            v -> c.water = v),
                    bool("Havoda boshqarish", "Uchayotganda nishon ustiga o'zi to'g'rilaydi", () -> c.steer, v -> c.steer = v),
                    group("Otish"),
                    key("Otish", "Bosib tursangiz mo'ljallab otadi, Loyalty qaytarsa yana otadi", AutoTridentClient.keyThrow),
                    bool("O'zi otsin", "Tugmasiz: pritselga yaqin nishon ko'rinsa o'zi otadi", () -> c.autoThrow, v -> c.autoThrow = v),
                    num("Otish masofasi", "Eng uzoq nishon", 10, 80, () -> c.throwRange, v -> c.throwRange = v, v -> v + Lang.t(" blok")),
                    num("Eng yaqin", "Bundan yaqin nishonga otmaydi", 0, 15, () -> c.throwMin, v -> c.throwMin = v, v -> v + Lang.t(" blok")),
                    bool("Loyalty'siz ham", "Qaytib kelmaydigan tridentni ham otadi", () -> c.throwWithoutLoyalty,
                            v -> c.throwWithoutLoyalty = v),
                    bool("Channeling", "Momaqaldiroqda chaqmoq chaqiradigan tridentni tanlaydi", () -> c.channeling, v -> c.channeling = v),
                    group("Nishon"),
                    num("Pritselga yaqinlik", "Nishon shundan uzoq bo'lsa modul aralashmaydi", 5, 90, () -> c.fov, v -> c.fov = v,
                            v -> v + "°"),
                    bool("O'yinchilar", "O'yinchilarni nishonga olish", () -> c.players, v -> c.players = v),
                    bool("Moblar", "Dushman moblarni ham", () -> c.mobs, v -> c.mobs = v),
                    group("Boshqa"),
                    bool("Inventardan olish", "Hotbar'da bo'lmasa E bilan oladi, keyin joyiga qaytaradi", () -> c.fromInventory,
                            v -> c.fromInventory = v),
                    bool("Xabarlar", "Nega ishlamaganini aytadi", () -> c.messages, v -> c.messages = v),
                    bool("HUD", "Ekranda holat", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Bow Aim", "Kamon tortganda pritselga yaqin o'yinchiga aniq mo'ljallaydi (harakati, ping va o'q tushishi bilan)",
                Module.Category.PVP, () -> BowAimConfig.get().enabled, v -> BowAimConfig.get().enabled = v, () -> {
            BowAimConfig c = BowAimConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", BowAimClient.keyToggle),
                    group("Nishon"),
                    num("Pritselga yaqinlik", "Nishon shundan uzoq bo'lsa modul aralashmaydi", 3, 60, () -> c.fov, v -> c.fov = v,
                            v -> v + "°"),
                    num("Masofa", "Eng uzoq masofa", 10, 150, () -> c.range, v -> c.range = v, v -> v + Lang.t(" blok")),
                    choice("Qayerga", "Nishonning qaysi joyiga", new String[] {"Gavda", "Bosh", "Oyoq"},
                            () -> Math.floorMod(c.aimPoint, 3), v -> c.aimPoint = v),
                    bool("O'yinchilar", "O'yinchilarni nishonga olish", () -> c.players, v -> c.players = v),
                    bool("Moblar", "Dushman moblarni ham", () -> c.mobs, v -> c.mobs = v),
                    bool("Faqat ko'rinadigan", "Devor orqasidagilarni olmaydi", () -> c.visibleOnly,
                            v -> c.visibleOnly = v),
                    bool("Nishonda qolish", "Tanlangan nishondan sakramaydi", () -> c.stickyTarget,
                            v -> c.stickyTarget = v),
                    group("Hisoblash"),
                    bool("Harakatni oldindan", "Qayerga yurayotgani / sakrayotganini hisobga oladi", () -> c.predict,
                            v -> c.predict = v),
                    bool("O'z tezligim", "Yugurib otganda o'z tezligingizni ham hisobga oladi", () -> c.selfVelocity,
                            v -> c.selfVelocity = v),
                    num("Kamera tezligi", "Kichik - silliqroq va sekinroq burilish", 3, 30, () -> c.turnSpeed,
                            v -> c.turnSpeed = v, v -> v + Lang.t("°/tick")),
                    num("Qachon boshlaydi", "Kamon shuncha % tortilganda pritselni ola boshlaydi", 0, 90, () -> c.startCharge,
                            v -> c.startCharge = v, v -> v + "%"),
                    bool("Trident", "Trident otganda ham", () -> c.trident, v -> c.trident = v),
                    group("Otish"),
                    bool("O'zi otsin", "Kamon tortilib nishonga qaraganda o'zi qo'yib yuboradi", () -> c.autoShoot,
                            v -> c.autoShoot = v),
                    num("Tortish", "Kamonni necha % tortganda otadi", 10, 100, () -> c.shootCharge,
                            v -> c.shootCharge = v, v -> v + "%"),
                    bool("Arbalet ham", "O'qlangan arbaletni nishonga qaraganda otadi", () -> c.crossbowShoot,
                            v -> c.crossbowShoot = v),
                    bool("HUD", "Ekranda nishon; yashil OTING - hozir qo'yib yuborsangiz tegadi", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Auto Elytra", "Firework bosilganda elytra'ni kiyadi, ochadi va firework'ga qaytadi",
                Module.Category.MOVEMENT, () -> ElytraConfig.get().enabled, v -> ElytraConfig.get().enabled = v, () -> {
            ElytraConfig c = ElytraConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", AutoElytraClient.keyToggle),
                    group("Uchish"),
                    bool("Inventardan olish", "Hotbar'da bo'lmasa inventardan qidiradi", () -> c.fromInventory,
                            v -> c.fromInventory = v),
                    bool("Yerda sakrash", "Yerda bo'lsangiz o'zi sakraydi", () -> c.autoJump, v -> c.autoJump = v),
                    bool("Elytra'ni ochish", "Havoda elytra'ni o'zi ochadi", () -> c.autoDeploy, v -> c.autoDeploy = v),
                    bool("Firework ishlatish", "Elytra ochilgach firework'ni o'zi ishlatadi", () -> c.autoFirework,
                            v -> c.autoFirework = v),
                    num("Kechikish", "Amallar orasida kutish", 0, 10, () -> c.delayTicks, v -> c.delayTicks = v,
                            v -> v + Lang.t(" tick")),
                    group("Mace (dushman ustida yechish)"),
                    bool("Dushman oldida yechish", "Uchib dushman ustiga kelganda elytra yechiladi, pastga tushasiz",
                            () -> c.unequipNearEnemy, v -> c.unequipNearEnemy = v),
                    num("Masofa", "Dushmangacha shu masofada", 3, 20, () -> c.unequipDist, v -> c.unequipDist = v,
                            v -> v + Lang.t(" blok")),
                    num("Balandlik", "Dushmandan kamida shuncha baland bo'lsangiz", 0, 20, () -> c.unequipMinAbove,
                            v -> c.unequipMinAbove = v, v -> v + Lang.t(" blok")),
                    num("Oldindan", "Dushmangacha shuncha tick qolganda yechadi (tez uchsangiz uzoqroqdan)", 2, 30,
                            () -> c.unequipLeadTicks, v -> c.unequipLeadTicks = v, v -> v + Lang.t(" tick")),
                    bool("Mace'ni olish", "Yechgach mace'ni qo'lga oladi", () -> c.unequipToMace,
                            v -> c.unequipToMace = v),
                    group("Qo'nish"),
                    bool("Nagrudnikni qaytarish", "Qo'nganda avvalgi nagrudnikni kiyadi", () -> c.restoreChest,
                            v -> c.restoreChest = v),
                    num("Qo'ngach kutish", "Nagrudnik kiyishdan oldin", 0, 40, () -> c.landDelayTicks,
                            v -> c.landDelayTicks = v, v -> v + Lang.t(" tick")),
                    group("Durability"),
                    bool("Almashtirish", "Uchayotganda elytra sinay desa boshqasiga almashtiradi", () -> c.autoReplace,
                            v -> c.autoReplace = v),
                    num("Min durability", "Bundan kam elytra'ni ishlatmaydi", 0, 100, () -> c.minDurability,
                            v -> c.minDurability = v),
                    num("Ogohlantirish", "Durability shundan kam qolsa ogohlantiradi", 0, 100, () -> c.warnDurability,
                            v -> c.warnDurability = v, v -> v == 0 ? Lang.t("o'chiq") : String.valueOf(v)),
                    group("Boshqa"),
                    bool("Xabarlar", "Action bar xabarlari", () -> c.messages, v -> c.messages = v),
                    bool("HUD", "Uchayotganda elytra durability'si va firework soni", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Auto Clutch", "Yiqilayotganda tagingizga suv/slime/cobweb/wind charge/qayiq... ishlatadi (MLG), blok burchagida ham",
                Module.Category.MOVEMENT, () -> ClutchConfig.get().enabled, v -> ClutchConfig.get().enabled = v, () -> {
            ClutchConfig c = ClutchConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)",
                            AutoClutchClient.keyToggle),
                    num("Min yiqilish", "Jami yiqilish shundan ko'p bo'lsa (3 blokdan ko'pi zarar)", 4, 40,
                            () -> c.minFall, v -> c.minFall = v, v -> v + Lang.t(" blok")),
                    group("Nimalar (ustuvorlik tartibida)"),
                    bool("Suv paqiri", "Nether'da ishlatilmaydi", () -> c.water, v -> c.water = v),
                    bool("Powder snow", "Powder snow paqiri", () -> c.powderSnow, v -> c.powderSnow = v),
                    bool("Slime", "Slime block", () -> c.slime, v -> c.slime = v),
                    bool("Cobweb", "Cobweb", () -> c.cobweb, v -> c.cobweb = v),
                    bool("Wind charge", "Yerga tegishdan oldin tagiga otadi", () -> c.windCharge, v -> c.windCharge = v),
                    bool("Twisting vines", "Nether'da ham ishlaydi", () -> c.vines, v -> c.vines = v),
                    bool("Sweet berries", "Faqat tuproq/o't ustida, ozgina tikan zarari", () -> c.berries, v -> c.berries = v),
                    bool("Qayiq", "Oxirgi chora: qo'yib, ichiga minadi. Doim ham ulgurmaydi, ping past bo'lishi kerak", () -> c.boat, v -> c.boat = v),
                    bool("Scaffolding", "Scaffolding", () -> c.scaffolding, v -> c.scaffolding = v),
                    bool("Honey", "Honey block (zararni 80% kamaytiradi)", () -> c.honey, v -> c.honey = v),
                    bool("Pichan", "Hay bale (zararni 80% kamaytiradi)", () -> c.hay, v -> c.hay = v),
                    group("Boshqa"),
                    bool("Suvni qaytarib olish", "Qo'ngach suvni paqirga oladi", () -> c.pickupWater,
                            v -> c.pickupWater = v),
                    bool("Inventardan olish", "Hotbar'da bo'lmasa inventardan (keyin joyiga qaytaradi)",
                            () -> c.fromInventory, v -> c.fromInventory = v),
                    bool("Xabarlar", "Action bar xabarlari", () -> c.messages, v -> c.messages = v));
        }));

        l.add(new Module("Auto Bridge", "Bormoqchi bo'lgan tomonga qarab yoqing: orqaga burilib, o'zi yurib ko'prik quradi (bedwars)",
                Module.Category.MOVEMENT, () -> BridgeConfig.get().enabled, v -> BridgeConfig.get().enabled = v, () -> {
            BridgeConfig c = BridgeConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bossangiz qarab turgan tomonga quradi, yana bossangiz xavfsiz to'xtaydi",
                            AutoBridgeClient.keyToggle),
                    choice("Uslub", BridgeStyle.of(c.style).desc, BridgeStyle.titles(),
                            () -> Math.floorMod(c.style, BridgeStyle.values().length), v -> c.style = v),
                    bool("Inventardan olish", "Hotbar'da qurilish bloki bo'lmasa inventardan (keyin joyiga qaytaradi)",
                            () -> c.fromInventory, v -> c.fromInventory = v),
                    bool("Diagonal", "Burchakka (45°) qarab yoqsangiz diagonal quradi",
                            () -> c.diagonal, v -> c.diagonal = v),
                    bool("Space - tepaga", "Qurayotganda Space bossangiz blok o'rtasiga turib, tagiga qo'yib bir blok ko'tariladi va davom etadi",
                            () -> c.tower, v -> c.tower = v),
                    group("Xavfsizlik"),
                    bool("Suv/lava oldida to'xtash", "Oldinda suv/lava bo'lsa ustidan o'tmay, o'zi to'xtaydi",
                            () -> c.stopAtLiquid, v -> c.stopAtLiquid = v),
                    num("Blok chegarasi", "Shuncha blok qo'yilgach o'zi to'xtaydi (0 = chegarasiz)", 0, 200,
                            () -> c.maxBlocks, v -> c.maxBlocks = v, v -> v == 0 ? Lang.t("chegarasiz") : v + Lang.t(" blok")),
                    bool("Dushman bo'lsa pauza", "Yaqinda begona o'yinchi ko'rinsa to'xtab turadi, ketsa davom etadi",
                            () -> c.pauseOnEnemy, v -> c.pauseOnEnemy = v),
                    num("Dushman masofasi", "Shu masofada o'yinchi ko'rinsa pauza qiladi", 3, 30,
                            () -> c.enemyRange, v -> c.enemyRange = v, v -> v + Lang.t(" blok")),
                    group("Boshqa"),
                    bool("Xabarlar", "Devor/suv/blok tugaganda ogohlantiradi", () -> c.messages, v -> c.messages = v),
                    bool("HUD", "Ekranda holat va qolgan blok soni", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Auto TNT Cart", "Tugma: yaqindagi o'yinchi oyog'iga rail + TNT minecart qo'yib portlatadi. Yoki qo'lda rail bilan "
                + "o'ng tugmani bosib turing - qolganini o'zi qiladi",
                Module.Category.PVP, () -> AutoTntConfig.get().enabled, v -> AutoTntConfig.get().enabled = v, () -> {
            AutoTntConfig c = AutoTntConfig.get();
            AutoTntConfig.Profile p = c.p();
            return List.of(
                    group("Tugmalar"),
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", AutoTntClient.keyToggle),
                    key("Nishonga TNT", "Bossangiz pritselga yaqin o'yinchi oyog'iga o'zi qo'yib portlatadi", AutoTntClient.keyTarget),
                    key("Profil", "Profilni almashtirish", AutoTntClient.keyProfile),
                    key("Sozlamalar", "Shu oynani ochadi", AutoTntClient.keySettings),
                    num("Kamon tortish", "Ko'proq tortilsa o'q tezroq va portlash kuchliroq, lekin sekinroq", 4, 20, () -> c.bowPullTicks,
                            v -> c.bowPullTicks = v, v -> v + Lang.t(" tick")),
                    group(Lang.t("Profil ") + (c.active + 1)),
                    choice("Profil", "Har bir profilning o'z sozlamalari", new String[] {"1", "2", "3"},
                            () -> Math.floorMod(c.active, c.profiles.length), v -> c.active = v),
                    choice("Yoqish", "Auto - bor narsadan eng tezi: o'qlangan arbalet, Flame kamon, flint + kamon, activator rail + redstone",
                            new String[] {"Auto", "Kamon", "Arbalet", "Activator"},
                            () -> Math.floorMod(p.ignition, 4), v -> p.ignition = v),
                    num("Delay", "Amallar orasidagi kechikish", 0, 20, () -> p.delayTicks, v -> p.delayTicks = v,
                            v -> v + Lang.t(" tick")),
                    num("Reach", "Blok qo'yish masofasi", 30, 60, () -> p.reachTenths, v -> p.reachTenths = v,
                            v -> (v / 10.0) + Lang.t(" blok")),
                    num("O'zimga eng ko'p zarar", "Portlash sizga shundan ko'p zarar beradigan bo'lsa qo'ymaydi (0 - faqat o'ldirmasa bas)", 0, 40, () -> p.maxSelf,
                            v -> p.maxSelf = v, v -> v == 0 ? Lang.t("o'ldirmasa") : (v / 2.0) + Lang.t(" yurak")),
                    num("O'zimdan min", "Nishonga TNT: portlash joyi sizdan eng kami shuncha uzoqda", 0, 60,
                            () -> p.minSelfDistTenths, v -> p.minSelfDistTenths = v, v -> (v / 10.0) + Lang.t(" blok")),
                    num("Minecart soni", "Bitta rail ustiga nechta - birinchisi portlasa qolganlari ham portlaydi", 1, 5, () -> p.cartCount, v -> p.cartCount = v),
                    num("Do'st radiusi", "Do'st shu radiusda bo'lsa ishlamaydi", 0, 20, () -> p.friendRadius,
                            v -> p.friendRadius = v, v -> v == 0 ? Lang.t("o'chiq") : String.valueOf(v)),
                    bool("Nishonni oldindan", "Yurayotgan o'yinchi boradigan joyga qo'yadi", () -> p.predictTarget,
                            v -> p.predictTarget = v),
                    num("Oldinga", "Necha tick oldinga hisoblash", 0, 40, () -> p.lookaheadTicks,
                            v -> p.lookaheadTicks = v, v -> v + Lang.t(" tick")),
                    group("Inventar"),
                    bool("Inventardan olish", "Hotbar'da yo'q narsani inventardan olib keladi", () -> c.autoRefill,
                            v -> c.autoRefill = v),
                    bool("Inventarga qaytarish", "Olib kelinganlarini joyiga qaytaradi", () -> c.restoreInventory,
                            v -> c.restoreInventory = v),
                    group("Boshqa"),
                    bool("Tovush", "Muvaffaqiyat/xato tovushlari", () -> c.sounds, v -> c.sounds = v),
                    bool("Xabarlar", "Chat va action bar xabarlari", () -> c.messages, v -> c.messages = v),
                    bool("HUD", "Rail va cart soni, nima bilan yoqishi, o'q tushadigan joy", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Fast Place", "O'ng tugmani bosib turganda faqat bloklar tez qo'yiladi (vanilla 4 tick)",
                Module.Category.MOVEMENT, () -> FastPlaceConfig.get().enabled, v -> FastPlaceConfig.get().enabled = v, () -> {
            FastPlaceConfig c = FastPlaceConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", FastPlaceClient.keyToggle),
                    num("Kechikish", "Qo'yishlar orasida (vanilla 4, eng tezi 1)", 1, 4, () -> c.delay, v -> c.delay = v,
                            v -> v == 4 ? Lang.t("4 tick (vanilla)") : v + Lang.t(" tick")),
                    num("Bloklar/tick", "Bir tickda nechta blok (tepaga ko'tarilish, ko'prik)", 1, 4, () -> c.perTick,
                            v -> c.perTick = v),
                    Setting.blocks("O'chiq bloklar", "Shu ro'yxatdagi bloklar oddiy tezlikda qo'yiladi", c.off),
                    choice("Qachon tez", "Qurayotganda xalaqit bermasligi uchun cheklash", new String[] {"Har doim", "Faqat havoda", "Wind charge'dan keyin"},
                            () -> Math.floorMod(c.when, 3), v -> c.when = v));
        }));

        l.add(new Module("Chest Stealer", "Sandiq ochilganda faqat tanlangan itemlarni o'zi oladi",
                Module.Category.MOVEMENT, () -> StealerConfig.get().enabled, v -> StealerConfig.get().enabled = v, () -> {
            StealerConfig c = StealerConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", ChestStealerClient.keyToggle),
                    choice("Nima olinadi", "Tanlanganlar / hammasi / tanlanganlardan tashqari",
                            new String[] {"Tanlanganlar", "Hammasi", "Tanlanmaganlar"},
                            () -> Math.floorMod(c.mode, 3), v -> c.mode = v),
                    items("Itemlar", "Bosing va olinadigan itemlarni tanlang", c.items),
                    num("Kechikish", "Itemlar orasida (0 - hammasi birdaniga)", 0, 10, () -> c.delay,
                            v -> c.delay = v, v -> v + Lang.t(" tick")),
                    num("Ochilgach kutish", "Birinchi itemdan oldin", 0, 20, () -> c.openDelay, v -> c.openDelay = v,
                            v -> v + Lang.t(" tick")),
                    bool("Avto yopish", "Tugagach sandiqni yopadi", () -> c.autoClose, v -> c.autoClose = v),
                    bool("Faqat haqiqiy sandiq", "Server menyulari (sandiqqa o'xshash oynalar) dan olmaydi",
                            () -> c.realOnly, v -> c.realOnly = v),
                    bool("Shulker ham", "Shulker box'dan ham oladi", () -> c.shulkers, v -> c.shulkers = v),
                    bool("Shift - to'xtatish", "Shift bosib ochsangiz ishlamaydi", () -> c.shiftPause,
                            v -> c.shiftPause = v));
        }));

        l.add(new Module("Auto Librarian", "Villager yonida yoqing: kerakli kitob chiqquncha lecternni sindirib-qo'yib turadi",
                Module.Category.MOVEMENT, () -> LibrarianConfig.get().enabled, v -> LibrarianConfig.get().enabled = v, () -> {
            LibrarianConfig c = LibrarianConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi", AutoLibrarianClient.keyToggle),
                    action("Kerakli kitoblar", "Qaysi sehr, eng kam daraja va eng ko'p narx",
                            () -> openScreen(new BookListScreen(MinecraftClient.getInstance().currentScreen))),
                    num("Urinishlar soni", "Shuncha urinishdan keyin to'xtaydi", 0, 500, () -> c.maxTries, v -> c.maxTries = v,
                            v -> v == 0 ? Lang.t("cheksiz") : v + ""),
                    num("Amallar orasida", "Kattaroq - sekinroq, lekin xavfsizroq", 1, 20, () -> c.delay, v -> c.delay = v, v -> v + Lang.t(" tick")),
                    num("Burilish tezligi", "Kamera bir tickda eng ko'pi bilan shuncha buriladi", 10, 90, () -> c.turnSpeed, v -> c.turnSpeed = v,
                            v -> v + "°/tick"),
                    bool("Lecternni borib olish", "Uzoqqa tushsa yurib borib oladi va joyiga qaytadi", () -> c.walk, v -> c.walk = v),
                    bool("Inventardan olish", "Hotbar'da bo'lmasa inventardan (keyin joyiga qaytaradi)", () -> c.fromInventory, v -> c.fromInventory = v),
                    bool("Ovoz", "Kitob topilganda ovoz chiqaradi", () -> c.sound, v -> c.sound = v),
                    bool("HUD", "Nechta urinish va oxirgi kitob", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Auto Vault", "Trial chamber: vault'ga qarab turadi va ichida ro'yxatdagi item ko'ringandagina "
                + "kalitni tiqadi. Ko'ringan item tushishi serverga bog'liq (vanilla'da mukofot alohida tanlanadi)",
                Module.Category.MOVEMENT, () -> VaultConfig.get().enabled, v -> VaultConfig.get().enabled = v, () -> {
            VaultConfig c = VaultConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", AutoVaultClient.keyToggle),
                    items("Itemlar", "Vault'da shulardan biri ko'rinsagina kalit tiqiladi", c.items),
                    group("Vault va kalit"),
                    bool("Oddiy vault", "Trial key bilan ochiladiganlar", () -> c.normal, v -> c.normal = v),
                    bool("Ominous vault", "Ominous trial key bilan ochiladiganlar", () -> c.ominous, v -> c.ominous = v),
                    bool("Inventardan olish", "Kalit hotbar'da bo'lmasa inventardan oladi", () -> c.fromInventory,
                            v -> c.fromInventory = v),
                    items("Boshqa kalitlar", "Server o'z kalitini ishlatsa (trial key bo'lmasa) shu itemlar ham kalit",
                            c.extraKeys),
                    group("Vaqt"),
                    num("Kechikish", "Kerakli item ko'ringach kutish", 0, 10, () -> c.delay, v -> c.delay = v,
                            v -> v + Lang.t(" tick")),
                    num("Tasodifiy qo'shimcha", "Kechikishga 0 dan shunchagacha qo'shiladi", 0, 8, () -> c.randomDelay,
                            v -> c.randomDelay = v, v -> v + Lang.t(" tick")),
                    bool("Ping hisobi", "Kalit serverga yetguncha item almashib ketadigan bo'lsa tiqmaydi",
                            () -> c.pingCheck, v -> c.pingCheck = v),
                    bool("Xabarlar", "Action bar xabarlari", () -> c.messages, v -> c.messages = v),
                    bool("HUD", "Ekranda holat", () -> c.hud, v -> c.hud = v));
        }));

        l.add(new Module("Nametags+", "O'yinchi ustida yurakchalar, zirh, qo'lidagilar va nik; yerdagi narsalarning nomi",
                Module.Category.RENDER, () -> NametagsConfig.get().enabled, v -> NametagsConfig.get().enabled = v, () -> {
            NametagsConfig c = NametagsConfig.get();
            return List.of(
                    Setting.preview("Namuna", "Teg o'yinda shunday ko'rinadi", 62, NametagsClient::preview),
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi (ClickGUI'da o'rta tugma ham)", NametagsClient.keyToggle),
                    group("Kimlar"),
                    bool("O'yinchilar", "O'yinchilar ustida", () -> c.players, v -> c.players = v),
                    bool("Moblar", "Moblar ustida ham", () -> c.mobs, v -> c.mobs = v),
                    bool("NPC va botlar", "Tab ro'yxatida yo'q o'yinchilar", () -> c.bots, v -> c.bots = v),
                    bool("Ko'rinmaslar", "Invisibility ichganlar", () -> c.invisible, v -> c.invisible = v),
                    num("Uzoqlik", "Shundan uzoqdagilar ko'rsatilmaydi", 8, 256, () -> c.range, v -> c.range = v,
                            v -> v + Lang.t(" blok")),
                    num("Eng ko'pi", "Bir vaqtda ko'pi bilan nechta teg (eng yaqinlari)", 5, 80, () -> c.maxTags,
                            v -> c.maxTags = v, v -> v + Lang.t(" ta")),
                    group("Teg ichida"),
                    bool("Yurakchalar", "Eng tepada 10 ta kichik yurakcha - joni", () -> c.health, v -> c.health = v),
                    bool("Kiyimi", "Kiygan zirhi", () -> c.armor, v -> c.armor = v),
                    bool("Ikki qo'lidagi", "Zirhning ikki yonida: asosiy va chap qo'l", () -> c.hands, v -> c.hands = v),
                    bool("Nik", "O'yinchi niki (do'stlar yashil)", () -> c.name, v -> c.name = v),
                    bool("Ping", "Nik yonida, rangi pingga qarab", () -> c.ping, v -> c.ping = v),
                    bool("Masofa", "Necha blok uzoqda", () -> c.distance, v -> c.distance = v),
                    bool("Totemlari", "Nechta totem ishlatgani (o'lsa nolga tushadi)", () -> c.totemPops,
                            v -> c.totemPops = v),
                    bool("Himoya darajasi", "Item burchagida: P4, B4, S5, D5...", () -> c.protection,
                            v -> c.protection = v),
                    choice("Chidamliligi", "Zirh va qurol qancha qolgani", new String[] {"Yo'q", "Chiziq", "Foiz"},
                            () -> Math.floorMod(c.durabilityMode, 3), v -> c.durabilityMode = v),
                    group("Yerdagi narsalar"),
                    bool("Nomini ko'rsatish", "Yerda yotgan blok va itemlar", () -> c.ground, v -> c.ground = v),
                    items("Qaysilari", "Bosib tanlang. Hech narsa tanlanmasa - hammasi", c.groundItems),
                    bool("Rasmi ham", "Nomi yonida item rasmi", () -> c.groundIcon, v -> c.groundIcon = v),
                    num("Uzoqlik (yerda)", "Shundan uzoqdagi itemlar ko'rsatilmaydi", 8, 128, () -> c.groundRange,
                            v -> c.groundRange = v, v -> v + Lang.t(" blok")),
                    group("Ko'rinishi"),
                    choice("Fon", "Teg orqasidagi fon", new String[] {"To'q", "Yengil", "Fonsiz"},
                            () -> Math.floorMod(c.style, 3), v -> c.style = v),
                    num("Kattaligi", "Teg kattaligi", 50, 200, () -> c.scale, v -> c.scale = v, v -> v + "%"),
                    num("Balandligi", "Bosh ustidan qancha baland", 0, 30, () -> c.heightTenths,
                            v -> c.heightTenths = v, v -> (v / 10.0) + Lang.t(" blok")),
                    bool("Ustma-ust tushmasin", "Yaqinroq teg to'sib qolsa, orqadagisining faqat niki qoladi",
                            () -> c.declutter, v -> c.declutter = v),
                    bool("Oddiy nikni yashirish", "O'yinning o'z yozuvi ikki marta ko'rinmasligi uchun",
                            () -> c.hideVanilla, v -> c.hideVanilla = v),
                    bool("Pop xabari", "Chatga \"X totem ishlatdi\"", () -> c.popChat, v -> c.popChat = v));
        }));

        l.add(new Module("NoRender", "Ekranni to'sadigan narsalarni olib tashlaydi: olov, tuman, qorayish, yomg'ir, zarrachalar. "
                + "ON = olib tashlanadi, OFF = o'yindagidek",
                Module.Category.RENDER, () -> NoRenderConfig.get().enabled, v -> NoRenderConfig.get().enabled = v, () -> {
            NoRenderConfig c = NoRenderConfig.get();
            String[] fire = {"O'yindagidek", "Kichik", "Yo'q"};
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi", NoRenderClient.keyToggle),
                    group("Olov"),
                    choice("Ekranimdagi olov", "O'zingiz yonayotganda ekranni yopadigan olov", fire,
                            () -> Math.floorMod(c.screenFire, 3), v -> c.screenFire = v),
                    choice("Yonayotgan o'yinchilar", "O'yinchi va moblar ustidagi olov (F5 da o'zingizniki ham)", fire,
                            () -> Math.floorMod(c.entityFire, 3), v -> c.entityFire = v),
                    choice("Yerdagi olov", "Yerda yonayotgan olov va soul olov bloklari (crystal PvP)", fire,
                            () -> Math.floorMod(c.blockFire, 3), v -> c.blockFire = v),
                    num("Kichik olov balandligi", "\"Kichik\" tanlangan olovlar asl balandligining necha foizi", 10, 80,
                            () -> c.fireSize, v -> c.fireSize = v, v -> v + "%"),
                    group("Suv va lava ichida"),
                    bool("Suv tumani", "Suv ostida uzoqqacha tiniq ko'rinadi", () -> c.waterFog, v -> c.waterFog = v),
                    bool("Suvning ko'k qatlami", "Suv ostida ekran ustidagi ko'k rasm", () -> c.underwaterOverlay,
                            v -> c.underwaterOverlay = v),
                    bool("Suv zarrachalari", "Pufakcha, sachratqi, tomchi", () -> c.waterParticles,
                            v -> c.waterParticles = v),
                    bool("Lava tumani", "Lava ichida atrof ko'rinadi", () -> c.lavaFog, v -> c.lavaFog = v),
                    bool("Lava zarrachalari", "Lavadan sachraydigan uchqun va tomchilar", () -> c.lavaParticles,
                            v -> c.lavaParticles = v),
                    bool("Powder snow tumani", "Yumshoq qor ichidagi oq tuman", () -> c.powderSnowFog,
                            v -> c.powderSnowFog = v),
                    group("Qorayish"),
                    bool("Warden qorayishi", "Darkness effekti: ekran qorayib-yorishmaydi", () -> c.darkness,
                            v -> c.darkness = v),
                    bool("Ko'rlik (Blindness)", "Ko'rlik effektida ham uzoqni ko'rasiz", () -> c.blindness,
                            v -> c.blindness = v),
                    group("Ob-havo va havo"),
                    bool("Yomg'ir va qor", "Yog'in chizilmaydi (ovozi qoladi)", () -> c.weather, v -> c.weather = v),
                    bool("Yomg'irda qoraygan osmon", "Yomg'ir va momaqaldiroqda osmon ochiq kundagidek yorug'",
                            () -> c.stormSky, v -> c.stormSky = v),
                    bool("Havodagi tuman", "Nether, boss va uzoqdagi tuman", () -> c.airFog, v -> c.airFog = v),
                    group("Ko'rinmas o'yinchilar"),
                    bool("Ko'rinmaslarni ko'rsatish", "Ko'rinmaslik iksiri ichganlar yarim shaffof ko'rinadi",
                            () -> c.showInvisible, v -> c.showInvisible = v),
                    num("Qanchalik aniq", "Ko'rinmas o'yinchi qanchalik quyuq chizilsin", 15, 100, () -> c.invisibleAlpha,
                            v -> c.invisibleAlpha = v, v -> v + "%"),
                    group("Ekranni yopadigan narsalar"),
                    bool("Totem animatsiyasi", "Totem ishlaganda ekran o'rtasida aylanadigan totem", () -> c.totemAnimation,
                            v -> c.totemAnimation = v),
                    bool("Zarba silkinishi", "Zarba yeganda kamera qiyshaymaydi", () -> c.hurtCam, v -> c.hurtCam = v),
                    bool("Portal va bosh aylanishi", "Portal rasmi va nausea effekti", () -> c.portalNausea,
                            v -> c.portalNausea = v),
                    bool("Qovoq va muz qatlami", "Boshdagi qovoq va yumshoq qordagi muz rasmi", () -> c.pumpkin,
                            v -> c.pumpkin = v),
                    bool("Blok ichidagi qora ekran", "Blok ichida qolganda ekranni yopadigan rasm", () -> c.inWall,
                            v -> c.inWall = v),
                    bool("Qoraygan chetlar", "Ekran chetidagi soya (vignette)", () -> c.vignette, v -> c.vignette = v),
                    bool("Elder Guardian yuzi", "Ekranga chiqadigan qo'rqinchli baliq", () -> c.elderGuardian,
                            v -> c.elderGuardian = v),
                    group("Zarrachalar"),
                    bool("Portlash", "Crystal, anchor, TNT portlashi (FPS ham oshadi)", () -> c.explosions,
                            v -> c.explosions = v),
                    bool("Totem uchqunlari", "Totem ishlagandagi yashil-sariq uchqunlar", () -> c.totemParticles,
                            v -> c.totemParticles = v),
                    choice("Iksir pufakchalari", "Iksir ichgan o'yinchi atrofidagi rangli pufakchalar",
                            new String[] {"O'yindagidek", "O'zimnikisiz", "Yo'q"},
                            () -> Math.floorMod(c.potionParticles, 3), v -> c.potionParticles = v),
                    bool("Tutun", "Olov, lava va gulxan tutuni", () -> c.smoke, v -> c.smoke = v),
                    bool("Wind charge shamoli", "Wind charge va mace shamol to'lqini", () -> c.wind, v -> c.wind = v),
                    bool("Raketa uchqunlari", "Elytra raketasi va salyut uchqunlari", () -> c.fireworks,
                            v -> c.fireworks = v),
                    group("Tez sozlash"),
                    action("Tavsiya etilgan", "Hamma bandni PvP uchun qulay holatga qaytaradi", c::recommended),
                    action("Hammasini olib tashlash", "Yuqoridagi hamma narsa ko'rinmaydi", () -> c.setAll(true)),
                    action("Hammasi o'yindagidek", "Hech narsa olib tashlanmaydi", () -> c.setAll(false)));
        }));

        l.add(new Module("Armor HUD", "Ekran burchagida 4 ta slot: kiygan zirhingiz va necha foiz qolgani",
                Module.Category.RENDER, () -> ArmorHudConfig.get().enabled, v -> ArmorHudConfig.get().enabled = v, () -> {
            ArmorHudConfig c = ArmorHudConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi", ArmorHudClient.keyToggle),
                    choice("Joylashuvi", "Ekranning qaysi burchagida", ArmorHudConfig.POSITIONS, () -> c.position, v -> c.position = v),
                    bool("Tik ustun", "Yonma-yon emas, ustma-ust", () -> c.vertical, v -> c.vertical = v),
                    num("O'lchami", "Slotlar kattaligi", 50, 300, () -> c.scale, v -> c.scale = v, v -> v + "%"),
                    bool("Foizi", "Har slot tepasida necha foiz qolgani", () -> c.percent, v -> c.percent = v),
                    num("Ogohlantirish", "Shundan kam qolsa slot qizarib yonadi va xabar chiqadi (0 - yo'q)", 0, 50, () -> c.warnAt, v -> c.warnAt = v,
                            v -> v == 0 ? Lang.t("yo'q") : v + "%"),
                    bool("Ogohlantirish ovozi", "Xabar bilan birga ovoz", () -> c.sound, v -> c.sound = v));
        }));

        l.add(new Module("Waypoints", "Saqlangan joylar ekranda nomi va masofasi bilan ko'rinadi; o'lgan joyingizni o'zi belgilaydi",
                Module.Category.RENDER, () -> WaypointsConfig.get().enabled, v -> WaypointsConfig.get().enabled = v, () -> {
            WaypointsConfig c = WaypointsConfig.get();
            return List.of(
                    action("Joylar ro'yxati", "Qo'shish, tahrirlash, yashirish, o'chirish", () -> {
                        MinecraftClient mc = MinecraftClient.getInstance();
                        if (mc.player != null) openScreen(new WaypointsScreen(mc.currentScreen));
                    }),
                    key("Joy qo'shish", "Turgan joyingizni saqlaydi (nomini so'raydi)", WaypointsClient.keyAdd),
                    key("Ro'yxatni ochish", "Saqlangan joylar oynasi", WaypointsClient.keyList),
                    bool("O'lgan joy", "O'lsangiz o'sha joy belgilanadi (oxirgisi)", () -> c.death, v -> c.death = v),
                    bool("Borgach o'chirish", "O'lgan joyga yetib borganda belgisi yo'qoladi", () -> c.deathClear, v -> c.deathClear = v),
                    bool("Nether hisobi", "Boshqa o'lchamdagi joyni 8 ga bo'lib/ko'paytirib ko'rsatadi", () -> c.nether, v -> c.nether = v),
                    num("Eng uzoq masofa", "Shundan uzoqdagisi ko'rinmaydi (0 - chegarasiz)", 0, 5000, () -> c.maxDistance, v -> c.maxDistance = v,
                            v -> v == 0 ? Lang.t("chegarasiz") : v + Lang.t(" blok")),
                    num("O'lchami", "Belgi va yozuv kattaligi", 50, 300, () -> c.scale, v -> c.scale = v, v -> v + "%"));
        }));

        l.add(new Module("Zoom", "Tugma bosib turilganda yaqinlashtiradi, g'ildirak bilan kuchi o'zgaradi",
                Module.Category.RENDER, () -> ZoomConfig.get().enabled, v -> ZoomConfig.get().enabled = v, () -> {
            ZoomConfig c = ZoomConfig.get();
            return List.of(
                    key("Zoom tugmasi", "Bosib turing - yaqinlashtiradi", ZoomClient.keyZoom),
                    num("Kuchi", "Necha marta yaqinlashtiradi", 15, 100, () -> c.zoomTenths, v -> c.zoomTenths = v, v -> v / 10.0 + "x"),
                    bool("G'ildirak bilan", "Zoom paytida g'ildirak kuchini o'zgartiradi (slot almashmaydi)", () -> c.scroll, v -> c.scroll = v),
                    bool("Silliq", "Sekin-asta yaqinlashadi", () -> c.smooth, v -> c.smooth = v),
                    bool("Sekin sichqoncha", "Yaqinlashtirganda sichqoncha ham sekinlashadi", () -> c.slowMouse, v -> c.slowMouse = v),
                    bool("Bosib yoqish", "Bosib turish shart emas: bossangiz yonadi, yana bossangiz o'chadi", () -> c.toggle, v -> c.toggle = v));
        }));

        l.add(new Module("Pearl Tracker", "Pearl qayerga tushishini ajratadi - o'zingizniki va dushmanniki 2 xil rangda",
                Module.Category.RENDER, () -> PearlTrackerConfig.get().enabled, v -> PearlTrackerConfig.get().enabled = v, () -> {
            PearlTrackerConfig c = PearlTrackerConfig.get();
            return List.of(
                    key(Setting.TOGGLE_KEY, "Bosing va harf tanlang - modulni yoqib-o'chiradi", PearlTrackerClient.keyToggle),
                    bool("Uchish yo'li", "Pearl uchadigan yo'lni nuqtalar bilan ko'rsatadi", () -> c.trajectory,
                            v -> c.trajectory = v),
                    num("Doira radiusi", "Tushadigan joy atrofidagi doira", 5, 40, () -> c.radiusTenths,
                            v -> c.radiusTenths = v, v -> (v / 10.0) + Lang.t(" blok")),
                    bool("O'zimniki ham", "O'zingiz otgan pearl'lar ham (pastdagi \"O'zimniki rangi\" bilan)",
                            () -> c.own, v -> c.own = v),
                    bool("Do'stlarniki emas", "Friends ro'yxatidagilar", () -> c.ignoreFriends,
                            v -> c.ignoreFriends = v),
                    bool("Chat xabari", "\"X pearl otdi: koordinata\"", () -> c.chat, v -> c.chat = v),
                    group("Dushman rangi"),
                    choice("Dushman tushish joyi rangi", "Ko'zingizga yaxshi ko'rinadigan rangni tanlang",
                            new String[] {"Qizil", "Yashil", "Sariq", "Ko'k", "Custom"},
                            () -> Math.floorMod(c.markColor, 5), v -> c.markColor = v),
                    num("Custom - qizil", "Faqat \"Custom\" tanlanganda ishlatiladi", 0, 255, () -> c.customR,
                            v -> c.customR = v),
                    num("Custom - yashil", "Faqat \"Custom\" tanlanganda ishlatiladi", 0, 255, () -> c.customG,
                            v -> c.customG = v),
                    num("Custom - ko'k", "Faqat \"Custom\" tanlanganda ishlatiladi", 0, 255, () -> c.customB,
                            v -> c.customB = v),
                    group("O'zimniki rangi"),
                    choice("O'zimniki tushish joyi rangi", "Dushmandan farqli rang tanlang (standart - ko'k)",
                            new String[] {"Qizil", "Yashil", "Sariq", "Ko'k", "Custom"},
                            () -> Math.floorMod(c.ownMarkColor, 5), v -> c.ownMarkColor = v),
                    num("Custom - qizil", "Faqat \"Custom\" tanlanganda ishlatiladi", 0, 255, () -> c.ownCustomR,
                            v -> c.ownCustomR = v),
                    num("Custom - yashil", "Faqat \"Custom\" tanlanganda ishlatiladi", 0, 255, () -> c.ownCustomG,
                            v -> c.ownCustomG = v),
                    num("Custom - ko'k", "Faqat \"Custom\" tanlanganda ishlatiladi", 0, 255, () -> c.ownCustomB,
                            v -> c.ownCustomB = v));
        }));

        l.add(new Module("Til", "Butun modning tili", Module.Category.CLIENT, null, null, () -> {
            Config c = Config.get();
            return List.of(choice("Til", "Butun modning tili", Lang.NAMES,
                    () -> Math.floorMod(c.language, Lang.NAMES.length), v -> c.language = v));
        }));

        l.add(new Module("Profillar", "O'yin turiga qarab modullar to'plamini bitta tugma bilan almashtirish",
                Module.Category.CLIENT, null, null, () -> {
            List<Setting> s = new ArrayList<>();
            s.add(key("Keyingi profil", "Bosilganda navbatdagi profilga o'tadi", SpearLungerClient.keyNextProfile));
            s.add(group("Profil tugmalari"));
            List<String> names = profileNames();
            for (int i = 0; i < names.size() && i < SpearLungerClient.keyProfiles.length; i++) {
                s.add(key((i + 1) + ". " + Lang.t(names.get(i)), "Bosilganda shu profil modullari yoqiladi", SpearLungerClient.keyProfiles[i]));
            }
            return s;
        }));

        l.add(new Module("Arraylist", "Ekran chetida yoqilgan modullar ro'yxati (Meteor kabi)",
                Module.Category.CLIENT, () -> Config.get().arraylist, v -> Config.get().arraylist = v, () -> {
            Config c = Config.get();
            return List.of(
                    choice("Joyi", "Ekranning qaysi burchagida (Custom joy yoqilgan bo'lsa e'tiborga olinmaydi)",
                            ArrayListHud.POSITIONS, () -> Math.floorMod(c.arraylistPos, ArrayListHud.POSITIONS.length),
                            v -> c.arraylistPos = v),
                    bool("Kamalak", "Rangi kamalak bo'lib o'zgarib turadi (OFF - asosiy rang)", () -> c.arraylistRainbow,
                            v -> c.arraylistRainbow = v),
                    num("Matn o'lchami", "Sig'masa kichiklashtiring, kerak bo'lsa kattalashtiring", 25, 300,
                            () -> c.hudScale, v -> c.hudScale = v, v -> v + "%"),
                    group("Joylashuv"),
                    bool("Custom joy", "ClickGUI ochiq paytda \"Arraylist\" yorlig'ini sudrab o'zingiz joylashtirasiz",
                            () -> c.arraylistCustomPos, v -> c.arraylistCustomPos = v),
                    action("Standart joyga qaytarish", "Custom joyni bekor qiladi, \"Joyi\" sozlamasiga qaytadi",
                            () -> c.arraylistCustomPos = false));
        }));

        l.add(new Module("Anti-cheat", "Modullar odam qila olmaydigan harakat qilmasin: burilish, zarba, blok, hotbar va inventar chegaralari",
                Module.Category.CLIENT, null, null, () -> {
            Config.AntiCheat ac = Config.get().ac();
            return List.of(
                    choice("Himoya darajasi", "Hamma sozlamani birdan o'rnatadi. Yengil - tezroq, Qattiq - xavfsizroq, lekin modullar sekinlashadi",
                            Config.AntiCheat.LEVEL_NAMES, ac::level, v -> ac.setLevel(v == 0 ? ac.level() == 1 ? 3 : 1 : v)),
                    key("Hammasini to'xtatish", "Bossangiz hamma PvP va Movement modul birdan o'chadi, yana bossangiz qaytadi",
                            SpearLungerClient.keyStop),
                    group("Burilish"),
                    bool("Silliq burilish", "Kamera bir zumda emas, asta-sekin buriladi", () -> ac.smoothRotation,
                            v -> ac.smoothRotation = v),
                    num("Umumiy chegara", "Hech bir modul kamerani bir tickda bundan ko'p burmaydi", 15, 180, () -> ac.turnLimit,
                            v -> ac.turnLimit = v, v -> v + Lang.t("°/tick")),
                    num("Max burilish", "Clutch, TNT va Anti-web burilishlari uchun alohida chegara", 5, 180, () -> ac.maxTurnPerTick,
                            v -> ac.maxTurnPerTick = v, v -> v + Lang.t("°/tick")),
                    num("Tasodifiy ±", "Burilish tezligiga tasodifiy qo'shimcha", 0, 30, () -> ac.turnJitter,
                            v -> ac.turnJitter = v, v -> v + "°"),
                    num("Nishon aniqligi", "Shuncha gradus ichida \"qarab turibdi\"", 1, 30, () -> ac.aimTolerance,
                            v -> ac.aimTolerance = v, v -> v + "°"),
                    bool("GCD fix", "Burilish sichqoncha sezgirligi qadamiga moslanadi", () -> ac.gcdFix,
                            v -> ac.gcdFix = v),
                    group("Zarba"),
                    num("Zarba masofasi", "Modullar bundan uzoqdagini urmaydi (vanilla - 3.0 blok)", 25, 60, () -> ac.hitReach,
                            v -> ac.hitReach = v, v -> (v / 10.0) + Lang.t(" blok")),
                    bool("Qarab urish", "Faqat pritsel haqiqatan nishonda bo'lsa uradi", () -> ac.hitLook, v -> ac.hitLook = v),
                    bool("Devor ortidan urmaslik", "Orada blok bo'lsa urmaydi", () -> ac.hitWalls, v -> ac.hitWalls = v),
                    bool("Qo'l band bo'lsa kutish", "Ovqat yeyayotganda, qalqon ko'targanda yoki inventar ochiqda urmaydi va blok qo'ymaydi",
                            () -> ac.freeHands, v -> ac.freeHands = v),
                    num("Zarba oralig'i", "Ikki zarba orasi kamida shuncha", 1, 10, () -> ac.hitGap, v -> ac.hitGap = v,
                            v -> v + Lang.t(" tick")),
                    num("Zarba tasodifi", "Oraliqqa tasodifiy qo'shimcha - zarbalar bir maromda ketmasin", 0, 10, () -> ac.hitRandom,
                            v -> ac.hitRandom = v, v -> "0-" + v + Lang.t(" tick")),
                    num("Tasodifiy kechikish", "Har lunge oldidan 0..N tick", 0, 10, () -> ac.randomDelayMax,
                            v -> ac.randomDelayMax = v, v -> "0-" + v + Lang.t(" tick")),
                    group("Blok qo'yish"),
                    bool("Blokka qarab qo'yish", "Blok va rail faqat pritsel aynan o'sha yuzada bo'lsa qo'yiladi", () -> ac.placeLook,
                            v -> ac.placeLook = v),
                    num("Qo'yish oralig'i", "Ikki blok orasi kamida shuncha (Fast Place'ga ta'sir qilmaydi)", 0, 10, () -> ac.placeGap,
                            v -> ac.placeGap = v, v -> v + Lang.t(" tick")),
                    bool("Kamerani qaytarish", "Tugagach kamerani avvalgi holatiga qaytaradi", () -> ac.restoreView,
                            v -> ac.restoreView = v),
                    group("Hotbar"),
                    bool("Odamdek hotbar (ban'dan himoya)", "Hamma modullar: avval hotbar'dan tanlaydi, keyingi tickda "
                            + "ishlatadi - slot almashtirish va ishlatish hech qachon bir tickda emas", () -> ac.humanHotbar,
                            v -> ac.humanHotbar = v),
                    num("Qo'lda turishi", "Narsa tanlangach kamida shuncha tick o'tib ishlatiladi", 1, 6, () -> ac.holdTicks,
                            v -> ac.holdTicks = v, v -> v + Lang.t(" tick")),
                    group("Inventar"),
                    bool("Inventarni ochib olish", "Inventardan hotbar'ga olishda E ochilib-yopiladi (serverlar uchun)",
                            () -> ac.openInventory, v -> ac.openInventory = v),
                    num("Inventar ochiq turishi", "O'zi ochgan inventar necha tick ko'rinib turadi (0 - darhol yopiladi)",
                            0, 20, () -> ac.invShowTicks, v -> ac.invShowTicks = v, v -> v + Lang.t(" tick")),
                    bool("Inventar tartibi", "Bosishlar alohida ticklarda; narsa ishlatishdan oldin inventar yopiladi",
                            () -> ac.invOrder, v -> ac.invOrder = v),
                    num("Bosish oralig'i", "Inventar va sandiqdagi ikki bosish orasi kamida shuncha", 0, 10, () -> ac.clickGap,
                            v -> ac.clickGap = v, v -> v + Lang.t(" tick")),
                    num("Bosish tasodifi", "Oraliqqa tasodifiy qo'shimcha", 0, 6, () -> ac.clickRandom,
                            v -> ac.clickRandom = v, v -> "0-" + v + Lang.t(" tick")),
                    bool("Joyiga qaytarish", "Olingan narsa ishlatilgach eski joyiga qaytadi, hotbar'dagi narsa o'z joyida",
                            () -> ac.returnItems, v -> ac.returnItems = v),
                    group("Himoya"),
                    bool("Xavfli usullarni bloklash", "Cooldown skip va bir tickda bir nechta blok yoqilgan bo'lsa ham ishlamaydi",
                            () -> ac.blockRisky, v -> ac.blockRisky = v),
                    bool("Server tortsa to'xtash", "Server sizni ketma-ket orqaga tortsa modullar vaqtincha to'xtaydi",
                            () -> ac.pauseOnSetback, v -> ac.pauseOnSetback = v),
                    num("Necha marta tortsa", "10 soniya ichida shuncha marta", 1, 10, () -> ac.setbacks, v -> ac.setbacks = v),
                    num("To'xtash vaqti", "Shuncha vaqtdan keyin modullar o'zi qaytadi", 3, 120, () -> ac.pauseSeconds,
                            v -> ac.pauseSeconds = v, v -> v + Lang.t(" sek")),
                    group("Hisobot"),
                    Setting.preview("To'xtatilgan harakatlar", "O'yin ochilgandan beri Anti-cheat necha marta to'xtatgani va sababi", 40,
                            Modules::drawReport));
        }));

        l.add(new Module("ClickGUI", "Shu menyu: tugmasi va rangi", Module.Category.CLIENT, null, null, () -> {
            Config c = Config.get();
            return List.of(
                    key("Menyu tugmasi", "ClickGUI'ni ochadigan tugma", SpearLungerClient.keySettings),
                    choice("Rang", "Asosiy rang", Theme.ACCENT_NAMES, () -> c.guiAccent, v -> c.guiAccent = v));
        }));
        return l;
    }
}
