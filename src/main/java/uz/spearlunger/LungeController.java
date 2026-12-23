package uz.spearlunger;

import uz.friends.Friends;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.component.type.PiercingWeaponComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import uz.spearlunger.gui.ClickGuiScreen;

import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * 1.21.11 nayza mexanikasi:
 *  - nayzada minimum_attack_charge = 1.0, ya'ni jab (chap tugma) faqat attack cooldown TO'LIQ bo'lganda ishlaydi;
 *  - qo'ldagi item almashsa cooldown 0 ga tushadi (PlayerEntity.resetTicksSince);
 *  - Lunge impulsi faqat gorizontal: qarash yo'nalishi * cos(pitch), shuning uchun pastga qarasangiz kuchsiz uchadi;
 *  - suvda, elytra'da va minib turganda Lunge ishlamaydi.
 * Shuning uchun nayzani qo'lda ushlab turamiz va cooldown to'lishi bilan jab qilamiz.
 */
public class LungeController {
    private enum Mode { NONE, HOLD, TARGET }

    private static final Set<Item> BAD_FOOD = Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO,
            Items.PUFFERFISH, Items.CHORUS_FRUIT, Items.SUSPICIOUS_STEW);
    private static final Random RNG = new Random();

    private Mode mode = Mode.NONE;
    private int sinceReady = 0;
    private int nextExtraDelay = 0;
    private boolean toggled = false;
    private boolean engaged = false;
    private boolean rWasDown = false;
    /** "Bitta bosish": hali qilinmagan lunge'lar va oxirgisidan keyin nayza qo'lda turadigan tick. */
    private int pending = 0, linger = 0;
    /** Tez almashtirish: keyingi jab'gacha qolgan tick va 2 nayzaning navbati. */
    private int fastCd = 0;
    private int lastFast = -1;
    private String lastWarn = null;
    private final Grip grip = new Grip();
    private final LungeTarget chase = new LungeTarget(this, grip);
    /** X eski usulda (classic()) ketyapti. */
    private final ClassicTarget old = new ClassicTarget(this);
    private boolean oldTarget = false;
    /** "Avto" rejimi: tugma necha tickdan beri bosilgan va shu bosish faqat o'chirish uchunmi. */
    private int rTicks = 0;
    private boolean rIgnore = false;

    // avto-ovqat
    private boolean eating = false;
    private boolean eatStarted = false;
    private int eatSlot = -1;
    private int eatTicks = 0;

    /** Tez almashtirish ham, 2 nayza ham o'chiq - eski usul. */
    private static boolean classic() {
        return !Config.get().fastSwitch && !Config.get().dualSpear;
    }

    // ------------------------------------------------------------ tick
    public void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null || client.interactionManager == null || !player.isAlive()) {
            if (eating) client.options.useKey.setPressed(false);
            chase.releaseKeys(client);
            grip.clear();
            mode = Mode.NONE;
            eating = toggled = rWasDown = false;
            pending = linger = 0;
            return;
        }

        boolean xPressed = false;
        while (SpearLungerClient.keyTarget.wasPressed()) xPressed = true;
        int presses = 0;
        while (SpearLungerClient.keyHold.wasPressed()) presses++;
        grip.tick();
        if (fastCd > 0) fastCd--;

        if (InvHelper.screenOpen(client)) {
            if (mode != Mode.NONE) stop(client, player, null);
            toggled = false;
            pending = 0;
            return;
        }
        while (SpearLungerClient.keySettings.wasPressed()) {
            client.setScreen(new ClickGuiScreen(null));
            return;
        }
        while (SpearLungerClient.keyToggle.wasPressed()) {
            Config.get().enabled = !Config.get().enabled;
            Config.save();
            player.sendMessage(Text.literal(Config.get().enabled ? "§aSpear Lunger: ON" : "§cSpear Lunger: OFF"), true);
        }
        if (!Config.get().enabled && !engaged) {
            // Quick Click'dagi "lunge" modul o'chiq bo'lsa ham bitta lunge so'rashi mumkin
            presses = 0;
            xPressed = false;
            toggled = false;
            if (mode == Mode.TARGET || (mode == Mode.HOLD && pending == 0 && linger == 0)) stop(client, player, null);
        }

        if (mode == Mode.TARGET) {
            if (xPressed) {
                stop(client, player, Lang.t("§eX: bekor qilindi."));
                return;
            }
            String done = oldTarget ? old.tick(client, player) : chase.tick(client, player);
            if (oldTarget && ClassicTarget.HAND_OVER.equals(done)) {
                oldTarget = false;
                chase.start(player, old.target());
            } else if (done != null) {
                stop(client, player, done);
            }
            return;
        }
        if (xPressed) {
            if (mode == Mode.HOLD) stop(client, player, null);
            startTarget(client, player);
            return;
        }

        if (wantHold(client, player, presses)) {
            if (mode != Mode.HOLD) {
                mode = Mode.HOLD;
                sinceReady = 0;
                lastWarn = null;
                if (Grip.find(player, LungeController::lungeScore, true) < 0) {
                    say(player, Lang.t("§cLunge enchantli (yaroqli) nayza topilmadi - hotbar'da ham, inventarda ham yo'q."));
                    stop(client, player, null);
                    mode = Mode.HOLD;   // tugma qo'yib yuborilguncha qayta yozmaymiz
                    return;
                }
                grip.begin(player);
            }
            tickHold(client, player);
        } else if (mode == Mode.HOLD) {
            stop(client, player, null);
        } else if (grip.active()) {
            grip.release(client, player);
        }
    }

    // ------------------------------------------------------------ R rejimi
    /**
     * rMode: 0 = bosib turish, 1 = bitta bosish - bitta lunge, 2 = bosib yoqish / yana bosib o'chirish,
     * 3 = avto (eski): qisqa bosish yoqadi/o'chiradi, bosib turilsa qo'yib yuborguncha.
     */
    private boolean wantHold(MinecraftClient client, ClientPlayerEntity player, int presses) {
        // inventarni o'zimiz ochganda vanilla tugmalarni "qo'yib yuborilgan" deb hisoblaydi
        boolean down = client.currentScreen != null ? rWasDown : SpearLungerClient.keyHold.isPressed();
        boolean before = rWasDown;
        rWasDown = down && Config.get().enabled;
        int rMode = Math.floorMod(Config.get().rMode, 4);
        if (rMode == 1) {
            if (presses > 0) pending = Math.min(3, pending + presses);
        } else if (rMode == 2) {
            if (presses % 2 == 1) toggle(player);
        } else if (rMode == 3) {
            if (rWasDown && !before) {
                rTicks = 0;
                rIgnore = toggled;
                if (toggled) toggle(player);
            } else if (!rWasDown && !before && presses % 2 == 1) {
                toggle(player);   // bitta tick ichida bosib qo'yib yuborildi
            } else if (!rWasDown && before && !rIgnore && rTicks <= 6) {
                toggle(player);
            }
            if (rWasDown) rTicks++;
        } else {
            toggled = false;
        }
        if (pending == 0 && linger > 0) linger--;
        return pending > 0 || linger > 0 || (rMode == 0 && rWasDown)
                || (rMode == 3 && rWasDown && !rIgnore) || (rMode >= 2 && toggled);
    }

    private void toggle(ClientPlayerEntity player) {
        toggled = !toggled;
        player.sendMessage(Text.literal(toggled ? Lang.t("§aAuto Lunge: ON §7(yana bossangiz o'chadi)") : "§cAuto Lunge: OFF"), true);
    }

    /** Bitta lunge (Quick Click). */
    public void once() {
        if (mode != Mode.TARGET) pending = Math.min(3, pending + 1);
    }

    /** Auto PvP: shu nishonga lunge / wind charge + mace bilan boradi (modul o'chiq bo'lsa ham). */
    public void engage(ClientPlayerEntity p, LivingEntity t) {
        if (mode == Mode.TARGET) return;
        toggled = false;
        pending = linger = sinceReady = 0;
        lastWarn = null;
        mode = Mode.TARGET;
        engaged = true;
        oldTarget = false;
        chase.start(p, t);
    }

    /** Auto PvP o'chirildi - topshirilgan ish to'xtaydi. */
    public void dismiss(MinecraftClient c, ClientPlayerEntity p) {
        if (engaged) stop(c, p, null);
    }

    /** Hech narsa qilmayapti va slotlar joyiga qaytgan. */
    public boolean idle() { return mode == Mode.NONE && !grip.active(); }

    public boolean targeting() {
        return mode == Mode.TARGET;
    }

    public boolean diving(ClientPlayerEntity p) {
        return mode == Mode.TARGET && (oldTarget ? old.diving(p) : chase.diving(p));
    }

    private void tickHold(MinecraftClient client, ClientPlayerEntity player) {
        if (!grip.active()) return;
        if (eating) {
            tickEat(client, player);
            return;
        }
        if (hungerLow(player) && Config.get().autoEat) {
            int f = findFood(player);
            if (f >= 0) {
                startEat(client, player, f);
                return;
            }
        }
        if (step(client, player, pending > 0 || linger == 0) && pending > 0 && --pending == 0) linger = 12;
        // bitta bosishda ishlamaydigan holat (suv, ochlik...) - abadiy kutib turmasin
        if (pending > 0 && lastWarn != null) pending = 0;
    }

    /**
     * Har tick chaqiriladi: nayzani qo'lga oladi (inventarda bo'lsa E bilan) va jab = true bo'lsa mumkin bo'lishi bilan
     * lunge qiladi. true = shu tickda lunge bo'ldi.
     */
    boolean step(MinecraftClient client, ClientPlayerEntity player, boolean jab) {
        if (grip.take(client, player, LungeController::lungeScore) || client.currentScreen != null) return false;
        int spear = findLungeSpear(player);
        if (spear < 0) return false;
        Config cfg = Config.get();
        if (cfg.fastSwitch) return fastStep(client, player, spear, jab);
        if (player.getInventory().getSelectedSlot() != spear) {
            select(player, spear);
            nextExtraDelay = 0;
            sinceReady = 1;
            // Slot va jab alohida ticklarda ketsa server cooldown'ni noldan boshlaydi - bu yerda ham kutamiz.
            if (PacketGate.enabled()) return false;
        }
        return jab && attackNow(client, player);
    }

    /** Tez almashtirish: jab'lar orasida kamida fastGap tick; orada bo'sh slotga qaytiladi (cooldown skip shunga tayanadi). */
    private boolean fastStep(MinecraftClient client, ClientPlayerEntity player, int spear, boolean jab) {
        Config cfg = Config.get();
        int second = cfg.dualSpear ? findSecondLungeSpear(player, spear) : -1;
        int gap = Math.max(2, cfg.fastGap);
        if (fastCd > 0 || !jab) {
            // jab'dan keyin nayza bir oz qo'lda turadi, keyin bo'sh slot
            if (fastCd <= gap - Math.max(1, gap / 2)) select(player, restSlot(player, spear, second));
            return false;
        }
        int use = second >= 0 && lastFast == spear ? second : spear;
        boolean[] ok = {false};
        // cooldown skip aynan "bir tickda almashtirish"ga asoslangan - foydalanuvchi ataylab yoqqan
        PacketGate.bypass(() -> ok[0] = stabFast(client, player, use));
        if (ok[0]) {
            lastFast = use;
            fastCd = gap;
            return true;
        }
        int rest = restSlot(player, spear, second);
        select(player, rest);
        if (lastWarn == null && slowsAttack(player.getInventory().getStack(rest))) {
            player.sendMessage(Text.literal(Lang.t("§eLunge: hotbar'da bo'sh slot (yoki oddiy blok) kerak - cooldown skip uchun.")), true);
        }
        return false;
    }

    /**
     * Cooldown skip (1.21.11 vanilla kodidan):
     *  - server STAB paketida faqat {@code isBelowMinimumAttackCharge(stack, 5)} ni tekshiradi:
     *    (ticksSinceLastAttack + 5) / attackCooldownTicks >= 1.0;
     *  - attackCooldownTicks qo'ldagi narsaning ATTACK_SPEED atributidan olinadi, atribut esa faqat player
     *    TICK'ida yangilanadi - paket kelgan paytda u OLDINGI tickda qo'lda bo'lgan narsaniki bo'ladi;
     *  - bo'sh qo'l / oddiy blok: attack speed 4 => 5 tick, ya'ni (0 + 5) / 5 = 1.0 - har doim o'tadi.
     * Shuning uchun har tick: [nayzaga o'tish][STAB] ... [bo'sh (tez) slotga qaytish] paketlarini ketma-ket
     * yuboramiz - server player tick'ida qo'lda yana bo'sh slot turadi va atribut "tez" bo'lib qoladi.
     * Shuning uchun slot + STAB bir tickda ketadi, bo'sh slotga esa bir-ikki tickdan keyin qaytiladi.
     * Server tekshiruvi client'da takrorlanadi.
     */
    private boolean stabFast(MinecraftClient client, ClientPlayerEntity player, int slot) {
        select(player, slot);
        ItemStack stack = player.getMainHandStack();
        PiercingWeaponComponent piercing = stack.get(DataComponentTypes.PIERCING_WEAPON);
        if (piercing == null) return false;
        String block = blockedReason(player, stack);
        if (block != null) {
            warnOnce(player, block);
            return false;
        }
        // client atributi ham hali yangilanmagan - server bilan bir xil natija beradi
        if (player.isBelowMinimumAttackCharge(stack, 5)) return false;
        if (client.interactionManager.isFlyingLocked()) return false;
        lastWarn = null;
        client.interactionManager.attackWithPiercingWeapon(piercing);
        player.swingHand(Hand.MAIN_HAND);
        sinceReady = 0;
        return true;
    }

    /** Hujum tezligini pasaytirmaydigan slot: avval bo'sh, keyin ATTACK_SPEED modifikatori yo'q narsa. */
    private static int restSlot(ClientPlayerEntity p, int a, int b) {
        int sel = p.getInventory().getSelectedSlot();
        if (sel != a && sel != b && !slowsAttack(p.getInventory().getStack(sel))) return sel;
        for (int i = 0; i < 9; i++) if (i != a && i != b && p.getInventory().getStack(i).isEmpty()) return i;
        for (int i = 0; i < 9; i++) if (i != a && i != b && !slowsAttack(p.getInventory().getStack(i))) return i;
        for (int i = 8; i >= 0; i--) if (i != a && i != b) return i;
        return a;
    }

    private static boolean slowsAttack(ItemStack s) {
        if (s.isEmpty()) return false;
        AttributeModifiersComponent mods = s.getOrDefault(DataComponentTypes.ATTRIBUTE_MODIFIERS, AttributeModifiersComponent.DEFAULT);
        for (AttributeModifiersComponent.Entry e : mods.modifiers()) {
            if (e.attribute().equals(EntityAttributes.ATTACK_SPEED)) return true;
        }
        return false;
    }

    private int findSecondLungeSpear(ClientPlayerEntity p, int exclude) {
        int best = -1, bestLevel = 0;
        for (int i = 0; i < 9; i++) {
            if (i == exclude) continue;
            ItemStack s = p.getInventory().getStack(i);
            if (s.isEmpty() || !s.contains(DataComponentTypes.PIERCING_WEAPON) || lowDurability(s)) continue;
            int lvl = enchantLevel(s, "lunge");
            if (lvl > bestLevel) {
                bestLevel = lvl;
                best = i;
            }
        }
        return best;
    }

    // ------------------------------------------------------------ avto-ovqat
    private void startEat(MinecraftClient client, ClientPlayerEntity player, int slot) {
        eating = true;
        eatStarted = false;
        eatSlot = slot;
        eatTicks = 0;
        select(player, slot);
        client.options.useKey.setPressed(true);
        player.sendMessage(Text.literal(Lang.t("§6Auto Lunge: ovqat yeyapman...")), true);
    }

    private void tickEat(MinecraftClient client, ClientPlayerEntity player) {
        eatTicks++;
        if (player.getInventory().getSelectedSlot() != eatSlot) select(player, eatSlot);
        client.options.useKey.setPressed(true);
        if (player.isUsingItem()) eatStarted = true;
        boolean finished = (eatStarted && !player.isUsingItem()) || eatTicks > 80
                || (!eatStarted && eatTicks > 10);
        if (finished) {
            client.options.useKey.setPressed(false);
            eating = false;
            sinceReady = 0;
            int s = findLungeSpear(player);
            if (s >= 0) select(player, s);
        }
    }

    private int findFood(ClientPlayerEntity p) {
        int best = -1, bestNutrition = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getStack(i);
            FoodComponent food = s.get(DataComponentTypes.FOOD);
            if (food == null || BAD_FOOD.contains(s.getItem())) continue;
            boolean golden = s.isOf(Items.GOLDEN_APPLE) || s.isOf(Items.ENCHANTED_GOLDEN_APPLE);
            if (golden && !Config.get().eatGoldenApples) continue;
            if (food.nutrition() > bestNutrition) {
                bestNutrition = food.nutrition();
                best = i;
            }
        }
        return best;
    }

    // ------------------------------------------------------------ X rejimi
    private void startTarget(MinecraftClient client, ClientPlayerEntity player) {
        Config cfg = Config.get();
        toggled = false;
        pending = linger = 0;
        LivingEntity t = findTarget(client, player);
        if (t == null) {
            say(player, Lang.t("§cX: atrofda (") + cfg.rangeHorizontal + "x" + cfg.rangeVertical
                    + Lang.t(" blok) mos nishon topilmadi."));
            return;
        }
        if (Grip.find(player, LungeController::lungeScore, true) < 0) {
            say(player, Lang.t("§cLunge enchantli (yaroqli) nayza topilmadi - hotbar'da ham, inventarda ham yo'q."));
            return;
        }
        oldTarget = classic() && ClassicTarget.ready(player);   // inventardan olish kerak bo'lsa - yangi usul
        if (oldTarget) {
            old.start(player, t);
            grip.begin(player);
        } else {
            chase.start(player, t);
        }
        mode = Mode.TARGET;
        sinceReady = 0;
        lastWarn = null;
        say(player, Lang.t("§aX: nishon — ") + t.getName().getString());
    }

    // ------------------------------------------------------------ lunge
    /** Cooldown (va qo'shimcha kechikish) to'lgan bo'lsa jab qiladi - Lunge shu jab'dan ishga tushadi. */
    private boolean attackNow(MinecraftClient client, ClientPlayerEntity player) {
        ItemStack stack = player.getMainHandStack();
        PiercingWeaponComponent piercing = stack.get(DataComponentTypes.PIERCING_WEAPON);
        if (piercing == null) return false;

        String block = blockedReason(player, stack);
        if (block != null) {
            warnOnce(player, block);
            return false;
        }
        lastWarn = null;

        if (player.isBelowMinimumAttackCharge(stack, 0) || player.getAttackCooldownProgress(0.0f) < 1.0f) {
            sinceReady = 0;
            return false;
        }
        if (sinceReady == 0) {
            int r = Config.get().ac().randomDelayMax;
            nextExtraDelay = Config.get().extraDelayTicks + (r > 0 ? RNG.nextInt(r + 1) : 0);
        }
        if (sinceReady++ < nextExtraDelay) return false;
        if (client.interactionManager.isFlyingLocked()) return false;

        client.interactionManager.attackWithPiercingWeapon(piercing);
        player.swingHand(Hand.MAIN_HAND);
        sinceReady = 0;
        return true;
    }

    private boolean hungerLow(ClientPlayerEntity player) {
        int minFood = Config.get().minFood;
        return minFood > 0 && !player.getAbilities().creativeMode
                && player.getHungerManager().getFoodLevel() < minFood;
    }

    /** Lunge ishlamaydigan holatlar (enchantment talablari + ochlik/durability limiti). */
    private String blockedReason(ClientPlayerEntity player, ItemStack stack) {
        if (player.hasVehicle()) return Lang.t("§eLunge: minib turganda ishlamaydi.");
        if (player.isGliding()) return Lang.t("§eLunge: elytra bilan uchayotganda ishlamaydi.");
        if (player.isTouchingWater()) return Lang.t("§eLunge: suvda ishlamaydi.");
        if (hungerLow(player)) {
            return Lang.t("§eLunge: ochlik ") + player.getHungerManager().getFoodLevel() + " < " + Config.get().minFood
                    + (Config.get().autoEat && mode == Mode.HOLD ? Lang.t(" va hotbar'da ovqat yo'q.") : ".");
        }
        if (lowDurability(stack)) return Lang.t("§eLunge: nayza buzilishiga oz qoldi.");
        return null;
    }

    private static boolean lowDurability(ItemStack s) {
        int min = Config.get().minDurability;
        return min > 0 && s.isDamageable() && s.getMaxDamage() - s.getDamage() <= min;
    }

    private void warnOnce(ClientPlayerEntity player, String msg) {
        if (!msg.equals(lastWarn)) {
            player.sendMessage(Text.literal(msg), true);
            lastWarn = msg;
        }
    }

    private void stop(MinecraftClient client, ClientPlayerEntity player, String msg) {
        if (eating) {
            client.options.useKey.setPressed(false);
            eating = false;
        }
        chase.releaseKeys(client);
        if (msg != null && !engaged) say(player, msg);
        engaged = false;
        mode = Mode.NONE;
        toggled = false;
        pending = linger = 0;
        grip.release(client, player);
    }

    // ------------------------------------------------------------ HUD
    /** Ekranda ko'rsatiladigan qator, ko'rsatish kerak bo'lmasa null. */
    public String hudLine(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null) return null;
        ItemStack st = p.getMainHandStack();
        boolean spear = st.contains(DataComponentTypes.PIERCING_WEAPON);
        if (mode == Mode.NONE && !spear) return null;
        StringBuilder sb = new StringBuilder("§bLunge ");
        if (spear) {
            float prog = p.getAttackCooldownProgress(0.0f);
            sb.append(prog >= 1.0f ? Lang.t("§aTAYYOR") : "§e" + (int) (prog * 100) + "%");
            if (st.isDamageable()) sb.append(" §7| Dur: ").append(st.getMaxDamage() - st.getDamage());
        } else {
            sb.append("§7-");
        }
        sb.append(Lang.t(" §7| Ochlik: ")).append(p.getHungerManager().getFoodLevel());
        if (mode == Mode.HOLD) sb.append(eating ? Lang.t(" §7| §6Yeyapti") : " §7| §aR ON");
        LivingEntity t = oldTarget ? old.target() : chase.target();
        if (mode == Mode.TARGET && t != null) {
            sb.append(" §7| §cX: ").append(t.getName().getString()).append(" §7")
                    .append(oldTarget ? String.format("%.1f m", p.distanceTo(t)) : chase.status);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ yordamchilar
    /**
     * Hotbar slotini almashtiradi VA serverga xabar beradi (UpdateSelectedSlotC2SPacket) - xuddi raqam tugmasini
     * bosgandek. setSelectedSlot() yolg'iz o'zi faqat mahalliy (client) holatni o'zgartiradi; shu paket yuborilmasa
     * server hamon eski slot tanlangan deb biladi, shu sababli "tez almashtirish" (cooldown skip) va "2 nayza"
     * ishlamaydi - server nayza haqiqatan qo'lga olinganini bilmaydi.
     */
    private void select(ClientPlayerEntity player, int slot) {
        if (slot < 0 || slot >= 9) return;
        if (player.getInventory().getSelectedSlot() == slot) return;
        player.getInventory().setSelectedSlot(slot);
        player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
    }

    private void say(ClientPlayerEntity player, String msg) {
        player.sendMessage(Text.literal(msg), false);
    }

    private LivingEntity findTarget(MinecraftClient client, ClientPlayerEntity player) {
        Config c = Config.get();
        var box = player.getBoundingBox().expand(c.rangeHorizontal, c.rangeVertical, c.rangeHorizontal);
        List<LivingEntity> list = client.world.getEntitiesByClass(LivingEntity.class, box, e -> e != player
                && e.isAlive() && !e.isSpectator() && !Friends.is(e)
                && (e instanceof PlayerEntity || (c.targetMobs && e instanceof Monster)));
        Vec3d eye = player.getEyePos();
        Vec3d look = player.getRotationVec(1.0f);
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : list) {
            double score;
            if (c.targetSelect == 1) {
                Vec3d to = e.getBoundingBox().getCenter().subtract(eye);
                double cos = to.normalize().dotProduct(look);
                if (cos < 0.87) continue;   // ~30 gradus konus
                score = 1.0 - cos;
            } else {
                score = e.squaredDistanceTo(player);
            }
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private static int enchantLevel(ItemStack s, String name) {
        for (RegistryEntry<Enchantment> e : s.getEnchantments().getEnchantments()) {
            if (e.getKey().map(k -> k.getValue().getPath().equals(name)).orElse(false)) {
                return s.getEnchantments().getLevel(e);
            }
        }
        return 0;
    }

    /** Eng yuqori Lunge darajali, durability'si yetarli nayza (tenglikda hozir qo'ldagisi). */
    private int findLungeSpear(ClientPlayerEntity p) {
        int best = -1, bestLevel = 0;
        int sel = p.getInventory().getSelectedSlot();
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s.isEmpty() || !s.contains(DataComponentTypes.PIERCING_WEAPON) || lowDurability(s)) continue;
            int lvl = enchantLevel(s, "lunge");
            if (lvl > bestLevel || (lvl == bestLevel && lvl > 0 && i == sel)) {
                bestLevel = lvl;
                best = i;
            }
        }
        return best;
    }

    /** Grip uchun: yaroqli Lunge nayza darajasi (0 = mos emas). */
    public static int lungeScore(ItemStack s) {
        return s.contains(DataComponentTypes.PIERCING_WEAPON) && !lowDurability(s) ? enchantLevel(s, "lunge") : 0;
    }

    /** Nayza necha tickdan keyin jab'ga tayyor bo'ladi. */
    int chargeTicks(ClientPlayerEntity p) {
        if (Config.get().fastSwitch) return fastCd;
        boolean held = p.getMainHandStack().contains(DataComponentTypes.PIERCING_WEAPON);
        return held ? (int) Math.ceil((1 - p.getAttackCooldownProgress(0f)) * p.getAttackCooldownProgressPerTick()) : 24;
    }

    int lungeLevel(ClientPlayerEntity p) {
        int s = findLungeSpear(p);
        return s < 0 || hungerLow(p) || p.isTouchingWater() ? 0 : enchantLevel(p.getInventory().getStack(s), "lunge");
    }
}
