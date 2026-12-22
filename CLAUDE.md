# Loyiha qoidalari

- Minecraft 1.21.11 Fabric client mod (Yarn mappings). Qismlar: `uz.spearlunger` (Auto Lunge, anti-cheat, ClickGUI `uz.spearlunger.gui` — yangi modul shu yerda `Modules`ga qo'shiladi, umumiy pearl-ballistika `uz.spearlunger.PearlHelper`), `uz.autotnt` (Auto TNT Cart),
  `uz.autoelytra` (Auto Elytra), `uz.autocobweb` (Auto Cobweb), `uz.autobridge` (Auto Bridge), `uz.autopotion` (Auto Potion), `uz.bowaim` (Bow Aim), `uz.aimassist` (Aim Assist — pritselni o'yinchi ortidan olib borish, anti-cheat chalg'ish, o'zi urish + sakrab crit), `uz.autototem` (Auto Totem), `uz.fastplace` (Fast Place),
  `uz.anchorguard` (Anchor Guard), `uz.cheststealer` (Chest Stealer), `uz.autovault` (Auto Vault — vault'da tanlangan item ko'ringanda kalit tiqish), `uz.nametags` (Nametags+), `uz.autoclutch` (Auto Clutch), `uz.autopvp` (Auto PvP — to'liq avtomatik jang: yerda qilich/bolta/nayza/mace, elytra bilan uchib-sho'ng'ish, ovqat va totem o'zi; eski "Elytra PvP" shu modulga birlashtirilgan), `uz.norender` (NoRender), `uz.pearltracker` (Pearl Tracker), `uz.pearlboost` (Pearl Boost), `uz.automace` (Auto Mace — tushayotganda kombo: spear → qilich/bolta → mace; eski "Fall Combo" shu modulga birlashtirilgan), `uz.autotravel` (Auto Travel, /goto), `uz.automine` (Auto Mine, /mine — belgilangan hudud ichida ruda qazish, sotish, keraksizni tashlash), `uz.crystalhud` (Crystal HUD); elytra/firework yordamchilari `uz.spearlunger.ElytraHelper`.
  Inventar <-> hotbar almashtirish faqat `uz.spearlunger.InvHelper.swap` orqali (inventarni ochib-yopadi).
  Blok/paqirni haqiqiy qarash bo'yicha bosish: `uz.spearlunger.UseHelper`.
  Hotbar slot faqat `InvHelper.select` bilan; `uz.spearlunger.PacketGate` (Anti-cheat "Odamdek hotbar") slot almashtirish va ishlatishni hech qachon bir tickda yubormaydi — yangi kodda ham narsani oldin tanlab, keyingi tickda ishlatish ma'qul.
  Mixin'lar: `uz.spearlunger.mixin` (`spearlunger.mixins.json`); render mixin'lari `require = 0` (nom mos kelmasa crash bo'lmasin).
- Egasi bilan kelishuv: ish tugagach PR ochiladi va CI (`build` workflow) yashil bo'lsa, PR **squash merge** qilinadi —
  egasidan qayta so'rash shart emas.
- Foydalanuvchiga javoblar o'zbek tilida.
