# Loyiha qoidalari

- Minecraft 1.21.11 Fabric client mod (Yarn mappings). Qismlar: `uz.spearlunger` (Auto Lunge, anti-cheat, ClickGUI `uz.spearlunger.gui` — yangi modul shu yerda `Modules`ga qo'shiladi, umumiy pearl-ballistika `uz.spearlunger.PearlHelper`), `uz.autotnt` (Auto TNT Cart),
  `uz.autoelytra` (Auto Elytra), `uz.autocobweb` (Auto Cobweb), `uz.autobridge` (Auto Bridge — orqaga yurib haqiqiy pritsel bilan qo'yadi; uslublar `BridgeStyle`da, yerda keyingi qadamda tayanch bo'lmasa har doim shift), `uz.autotrident` (Auto Trident — Riptide + mace, Loyalty otish), `uz.bowaim` (Bow Aim), `uz.aimassist` (Aim Assist — pritselga eng yaqin o'yinchi ortidan kadrma-kadr burilish, chalg'ish, o'zi sakrab faqat crit urish), `uz.autototem` (Auto Totem), `uz.fastplace` (Fast Place — faqat bloklar, `off` ro'yxatidagilar oddiy tezlikda),
  `uz.cheststealer` (Chest Stealer), `uz.autovault` (Auto Vault — vault'da tanlangan item ko'ringanda kalit tiqish), `uz.nametags` (Nametags+ — yurakcha, zirh/qo'l, nik; yerdagi tanlangan itemlar nomi), `uz.autoclutch` (Auto Clutch), `uz.autopvp` (Auto PvP — to'liq avtomatik jang: `PvpController` faqat qaror qiladi, ishni sinalgan modullarga topshiradi: yaqin jang `AimAssistController.hire`, crystal/qochish `CpvpController.fight/flee` (umumiy `grip()`), uchish/pearl `PlayerChaseController.engage`, lunge `LungeController.engage`, tushishda `MaceController.arm`; o'zi: otish, qalqon, ovqat/eliksir, wind charge + mace, jardan ehtiyot yurish. U yoqilganda Aim Assist/Bow Aim/Quick Click/Auto Trident mustaqil ishlamaydi), `uz.norender` (NoRender — olov/tuman/qorayish/yomg'ir/zarrachalar; olov bloki `FireModel` orqali kichrayadi), `uz.pearltracker` (Pearl Tracker), `uz.pearlboost` (Pearl Boost), `uz.automace` (Auto Mace — tushayotganda kombo: spear → qilich/bolta → mace; eski "Fall Combo" shu modulga birlashtirilgan), `uz.autocpvp` (Auto CPVP — obsidian/crystal qo'yib portlatadi, pearl bilan qochadi; eski "Crystal HUD" shu modul ichida, config fayli hamon `crystalhud.json`), `uz.autoorder` (Auto Order — inventar profillari; kategoriyalar va mashhurlik tartibi `ItemKind`, tayyor shablonlar `Templates`), `uz.autolibrarian` (Auto Librarian — kerakli kitob chiqquncha lectern qo'yib-buzadi); elytra/firework yordamchilari `uz.spearlunger.ElytraHelper`.
  Kamerani silliq (kadrma-kadr) burish: `uz.spearlunger.SmoothLook`; nishon t tickdan keyin qayerda bo'lishi (ping bilan): `uz.spearlunger.TargetMotion`.
  `uz.playerchase` (Player Chase — yoqilsa o'yinchiga yetib boradi: elytra + mace yoki oldindan hisoblangan pearl, keyin o'zi o'chadi).
  `uz.quickclick` (Quick Click — qo'ldagi narsa + o'ng/chap tugma = boshqa narsa; yangi bog'lash faqat `Bind.ALL` jadvaliga qo'shiladi).
  Narsani odamdek qo'lga olish (hotbar yoki E, kutish, joyiga qaytarish): `uz.spearlunger.Grip`; X nishonga lunge: `uz.spearlunger.LungeTarget`.
  Til: koddagi matn o'zbekcha (kalit), inglizchasi `assets/automod/translations/en.json`; standart til - English. Yangi matn qo'shilsa
  en.json'ga tarjimasi ham yoziladi; ekran xabari/HUD/qiymat matnlari `Lang.t("...")` bilan (sozlama nomi va izohi o'zi tarjima bo'ladi).
  Kamera qayerga qarashidan qat'i nazar yurish: `uz.spearlunger.Steer`; aniq shu tickda qarab bo'lish: `SmoothLook.exact`.
  Boshqa modul uchun mace zarbasi: `AutoMaceClient.CONTROLLER.arm(target, ticks)` (mace'ni oldin ko'rinib tanlaydi).
  ClickGUI bo'limlari: PvP, Movement, Render (Client guruhi Render ichida).
  Inventar <-> hotbar almashtirish faqat `uz.spearlunger.InvHelper.swap` orqali (inventarni ochib-yopadi).
  Dunyo nuqtasini ekranga o'tkazish: `uz.spearlunger.Projector` (haqiqiy render matritsasi).
  Blok/paqirni haqiqiy qarash bo'yicha bosish: `uz.spearlunger.UseHelper`.
  Tugma kombinatsiyasi (Shift+1, sichqoncha yon tugmalari): `uz.spearlunger.KeyCombo` (`KeyBindingMixin` orqali; sozlamadagi `Setting.key` o'zi ulaydi), GUI'da tutish `gui.KeyCapture`.
  Bir nechta inventar bosishi ketma-ket kerak bo'lsa: `InvHelper.open/keepOpen`; hitboxgacha masofa: `Rotations.boxDistance`.
  Hotbar slot faqat `InvHelper.select` bilan; `uz.spearlunger.PacketGate` (Anti-cheat "Odamdek hotbar") slot almashtirish va ishlatishni hech qachon bir tickda yubormaydi — yangi kodda ham narsani oldin tanlab, keyingi tickda ishlatish ma'qul.
  Mixin'lar: `uz.spearlunger.mixin` (`spearlunger.mixins.json`); render mixin'lari `require = 0` (nom mos kelmasa crash bo'lmasin).
- Egasi bilan kelishuv: ish tugagach PR ochiladi va CI (`build` workflow) yashil bo'lsa, PR **squash merge** qilinadi —
  egasidan qayta so'rash shart emas.
- Foydalanuvchiga javoblar o'zbek tilida.
