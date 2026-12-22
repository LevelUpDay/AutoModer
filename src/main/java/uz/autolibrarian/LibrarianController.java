package uz.autolibrarian;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.MerchantScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.MerchantScreenHandler;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.RaycastContext;
import uz.spearlunger.Grip;
import uz.spearlunger.InvHelper;
import uz.spearlunger.Lang;
import uz.spearlunger.Rotations;
import uz.spearlunger.SmoothLook;
import uz.spearlunger.Steer;
import uz.spearlunger.UseHelper;

/**
 * Auto Librarian: lectern qo'yadi, villager kutubxonachi bo'lgach savdosini ochib o'qiydi; kerakli kitob bo'lmasa
 * lecternni bolta bilan sindirib, qaytadan qo'yadi - ro'yxatdagi kitoblardan biri chiqquncha.
 */
public class LibrarianController {
    private enum Step { FIND, PLACE, WAIT_JOB, OPEN, READ, BREAK, WAIT_LOSS, PICK_UP }

    private final Grip grip = new Grip();
    private Step step = null;
    private VillagerEntity villager = null;
    private BlockPos lectern = null;
    private Vec3d home = null;
    private int ticks = 0, wait = 0, tries = 0, replaced = 0;
    private boolean walking = false;
    private String last = "";

    public String hudLine() {
        if (step == null || !LibrarianConfig.get().hud) return null;
        return "§eLibrarian: §f" + tries + Lang.t(" urinish") + (last.isEmpty() ? "" : " §7| " + last);
    }
    /** Villager shu joydagi lecternni kamida bir marta olgan. */
    private boolean worked = false;
    /** Villager kamida bir marta olgan joy - iloji boricha doim shu yerga. */
    private BlockPos good = null;
    private int bump = 0, detour = 0, detourSide = 1;
    /** Villager olmagan joylar. */
    private final java.util.Set<BlockPos> bad = new java.util.HashSet<>();

    // ------------------------------------------------------------ tick
    public void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        LibrarianConfig cfg = LibrarianConfig.get();
        while (AutoLibrarianClient.keyToggle.wasPressed()) cfg.enabled = !cfg.enabled;
        if (p == null || c.world == null || c.interactionManager == null || !p.isAlive()) {
            cfg.enabled = false;
            step = null;
            walking = false;
            grip.clear();
            return;
        }
        grip.tick();
        if (!cfg.enabled) {
            if (step != null) stop(c);
            if (grip.active() && !InvHelper.screenOpen(c)) grip.release(c, p);
            return;
        }
        if (step == null) {
            if (cfg.wanted.isEmpty()) {
                fail(c, Lang.t("§cAuto Librarian: avval kitoblar ro'yxatini tanlang (sozlamalarda)"));
                return;
            }
            tries = replaced = 0;
            worked = false;
            bad.clear();
            good = null;
            bump = detour = 0;
            last = "";
            home = p.getEntityPos();
            villager = null;
            grip.begin(p);
            go(Step.FIND);
        }
        boolean trading = c.currentScreen instanceof MerchantScreen;
        if (InvHelper.screenOpen(c) && !(trading && (step == Step.READ || step == Step.OPEN))) return;
        ticks++;
        if (step != Step.FIND && (villager == null || !villager.isAlive() || villager.isRemoved())) {
            fail(c, Lang.t("§cAuto Librarian: villager yo'qoldi"));
            return;
        }
        if (step != Step.FIND && villager.getEntityPos().distanceTo(home) > 12) {
            fail(c, Lang.t("§cAuto Librarian: villager qochib ketdi - uni qayiqqa o'tqazing yoki atrofini to'sing"));
            return;
        }
        // yurish faqat shu tickda kerak bo'lsa davom etadi
        if (walking) Steer.press(c, null, false, false, false);
        walking = false;
        if (wait > 0) {
            wait--;
            return;
        }
        switch (step) {
            case FIND -> find(c, p);
            case PLACE -> place(c, p, cfg);
            case WAIT_JOB -> waitJob(c, p, cfg);
            case OPEN -> open(c, p, cfg);
            case READ -> read(c, p, cfg);
            case BREAK -> breakLectern(c, p, cfg);
            case WAIT_LOSS -> {
                if (bad.contains(lectern)) lectern = null;
                if (none(villager)) go(count(p) > 0 ? Step.PLACE : Step.PICK_UP);
                else if (ticks > 200) fail(c, Lang.t("§cAuto Librarian: villager kasbini yo'qotmayapti (yaqinda boshqa lectern bormi?)"));
            }
            case PICK_UP -> pickUp(c, p, cfg);
        }
    }

    private void go(Step s) {
        step = s;
        ticks = 0;
    }

    private void stop(MinecraftClient c) {
        if (walking) Steer.press(c, null, false, false, false);
        walking = false;
        if (c.interactionManager != null) c.interactionManager.cancelBlockBreaking();
        LibrarianConfig.get().enabled = false;
        step = null;
    }

    private void fail(MinecraftClient c, String msg) {
        c.player.sendMessage(Text.literal(msg), false);
        stop(c);
    }

    /** goal tomonga yuradi (yaqin bo'lsa to'xtaydi). true = yetib keldi. */
    private boolean walk(MinecraftClient c, ClientPlayerEntity p, Vec3d goal, double near) {
        if (goal.subtract(p.getEntityPos()).horizontalLength() < near) return true;
        if (!LibrarianConfig.get().walk) return true;
        walking = true;
        float yaw = Rotations.yawTo(p.getEntityPos(), goal);
        // panjara ustiga sakrab chiqib ketmaymiz: to'siqqa tiralsa yonlab aylanib o'tadi
        bump = p.horizontalCollision ? bump + 1 : 0;
        if (bump > 8 && detour == 0) {
            detour = 16;
            detourSide = -detourSide;
            bump = 0;
        }
        if (detour > 0) {
            detour--;
            yaw += 80 * detourSide;
        }
        boolean step = p.horizontalCollision && p.isOnGround() && !fenceAhead(c.world, p, yaw);
        Steer.press(c, yaw, false, step, false);
        return false;
    }

    /** Oldinda bir blokdan baland to'siq (panjara, devor) bormi - unga sakrash foydasiz. */
    private static boolean fenceAhead(ClientWorld w, ClientPlayerEntity p, float yaw) {
        BlockPos b = BlockPos.ofFloored(p.getEntityPos().add(Vec3d.fromPolar(0, yaw).multiply(0.6)).add(0, 0.2, 0));
        var shape = w.getBlockState(b).getCollisionShape(w, b);
        return !shape.isEmpty() && shape.getMax(Direction.Axis.Y) > 1.01 || !w.getBlockState(b.up()).getCollisionShape(w, b.up()).isEmpty();
    }

    // ------------------------------------------------------------ boshlash
    private static boolean librarian(VillagerEntity v) { return v.getVillagerData().profession().matchesKey(VillagerProfession.LIBRARIAN); }

    private static boolean none(VillagerEntity v) { return v.getVillagerData().profession().matchesKey(VillagerProfession.NONE); }

    private static int count(ClientPlayerEntity p) { return p.getInventory().count(Items.LECTERN); }

    private void find(MinecraftClient c, ClientPlayerEntity p) {
        double best = 6;
        for (VillagerEntity v : c.world.getEntitiesByClass(VillagerEntity.class, p.getBoundingBox().expand(5), e -> !e.isBaby())) {
            if (!librarian(v) && !none(v)) continue;
            // qaralayotgani afzal
            double d = v.distanceTo(p) - 2 * p.getRotationVec(1f).dotProduct(v.getEyePos().subtract(p.getEyePos()).normalize());
            if (d < best) {
                best = d;
                villager = v;
            }
        }
        if (villager == null) {
            fail(c, Lang.t("§cAuto Librarian: yaqinda ishsiz villager yo'q (yashil nitwit bo'lmaydi)"));
            return;
        }
        lectern = null;
        double near = 100;
        BlockPos feet = villager.getBlockPos();
        for (BlockPos b : BlockPos.iterate(feet.add(-4, -2, -4), feet.add(4, 2, 4))) {
            if (!c.world.getBlockState(b).isOf(Blocks.LECTERN)) continue;
            double d = b.getSquaredDistance(feet);
            if (d < near && Rotations.boxDistance(p.getEyePos(), new Box(b)) < p.getBlockInteractionRange()) {
                near = d;
                lectern = b.toImmutable();
            }
        }
        if (librarian(villager)) {
            go(Step.OPEN);
        } else if (lectern != null) {
            go(Step.WAIT_JOB);
        } else if (count(p) == 0) {
            fail(c, Lang.t("§cAuto Librarian: inventarda lectern yo'q"));
        } else {
            go(Step.PLACE);
        }
    }

    // ------------------------------------------------------------ lectern qo'yish
    private void place(MinecraftClient c, ClientPlayerEntity p, LibrarianConfig cfg) {
        if (lectern != null && c.world.getBlockState(lectern).isOf(Blocks.LECTERN)) {
            go(Step.WAIT_JOB);
            return;
        }
        // villager bir marta olgan joy eng ishonchlisi - uni osonlikcha almashtirmaymiz
        if (good != null && !good.equals(lectern) && ticks < 160 && free(c.world, p, good)) lectern = good;
        if (lectern != null && lectern.equals(good) && ticks < 400 && !villager.hasVehicle() && villager.getBoundingBox().intersects(new Box(lectern))) {
            nudge(c, p);
            return;
        }
        boolean taken = lectern != null && ticks > (lectern.equals(good) ? 160 : 15) && villager.getBoundingBox().intersects(new Box(lectern));   // villager o'sha katakka kirib oldi
        if (lectern == null || taken || ticks > (worked ? 200 : 60)) {
            BlockPos next = spot(c.world, p);
            // panjara ustidagi lecternni villager ololmaydi: ishlagan joy bor ekan, bo'shashini kutamiz
            if (next != null && next.getY() != level() && !villager.hasVehicle() && good != null && ticks < 600) {
                nudge(c, p);
                return;
            }
            if (next == null || taken && next.getY() != level()) {   // joyni villager to'sib turibdi
                nudge(c, p);
                if (ticks > 600) fail(c, Lang.t("§cAuto Librarian: villager yonida lectern qo'yishga joy yo'q"));
                return;
            }
            lectern = next;
            worked = false;
            if (ticks > 60) ticks = 0;
        }
        // lecternni olgani borganda o'zimiz uning katagiga kirib qolgan bo'lishimiz mumkin - avval chiqamiz
        boolean inside = p.getBoundingBox().expand(0.05).intersects(new Box(lectern));
        if (!walk(c, p, home, inside ? 0.1 : 0.7)) return;
        BlockHitResult aim = face(c.world, p, lectern);
        boolean ready = grip.hold(c, p, s -> s.isOf(Items.LECTERN) ? 1 : 0, 1);
        if (aim == null) return;
        look(p, aim.getPos(), cfg);
        BlockHitResult hit = UseHelper.look(c.world, p, RaycastContext.FluidHandling.NONE);
        if (!ready || hit == null || !hit.getBlockPos().offset(hit.getSide()).equals(lectern) || blocked(p, hit.getPos(), null)
                || !c.world.getOtherEntities(null, new Box(lectern), e -> e.intersectionChecked).isEmpty()) return;
        if (c.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit).isAccepted()) {
            p.swingHand(Hand.MAIN_HAND);
            wait = cfg.delay;
            go(Step.WAIT_JOB);
        }
    }

    /** Pritsel turgan joy, bo'lmasa villager'ga eng yaqin qo'ysa bo'ladigan joy. */
    private BlockPos spot(ClientWorld w, ClientPlayerEntity p) {
        java.util.Set<BlockPos> area = area(w);
        BlockHitResult now = UseHelper.look(w, p, RaycastContext.FluidHandling.NONE);
        if (now != null) {
            BlockPos b = now.getBlockPos().offset(now.getSide());
            if (b.getY() == level() && b.isWithinDistance(villager.getBlockPos(), 3.5) && !bad.contains(b) && free(w, p, b) && reaches(area, b)) return b;
        }
        BlockPos feet = villager.getBlockPos(), best = null;
        double score = 1e9;
        for (BlockPos b : BlockPos.iterate(feet.add(-3, -1, -3), feet.add(3, 1, 3))) {
            if (bad.contains(b) || !free(w, p, b) || !reaches(area, b)) continue;
            // qayiq/vagondagi villager yurolmaydi - kasbni faqat 2 blok ichidagi lecterndan oladi
            if (villager.hasVehicle() && villager.getEntityPos().distanceTo(Vec3d.ofCenter(b)) > 1.9) continue;
            // villager faqat o'zi turgan balandlikdagi lecternga bemalol yetadi (panjara ustidagisiga yo'q)
            double s = b.getSquaredDistance(feet) * 2 + (b.getY() == level() ? 0 : 60) + p.getEyePos().squaredDistanceTo(Vec3d.ofCenter(b));
            if (s < score) {
                score = s;
                best = b.toImmutable();
            }
        }
        return best;
    }

    /** Tor joyda villager lectern o'rnida turib qolsa: ozgina turtib qo'yamiz va joyimizga qaytamiz. */
    private void nudge(MinecraftClient c, ClientPlayerEntity p) {
        if (ticks < 30) return;
        if (ticks % 40 < 14 && !villager.hasVehicle()) walk(c, p, villager.getEntityPos(), 0.2);
        else walk(c, p, home, 0.15);
    }

    /** Villager yurib bora oladigan kataklar (panjara, devor ortiga o'tolmaydi); qayiqda bo'lsa bo'sh. */
    private java.util.Set<BlockPos> area(ClientWorld w) {
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        if (villager.hasVehicle()) return seen;
        BlockPos from = villager.getBlockPos();
        if (!w.getBlockState(from).getCollisionShape(w, from).isEmpty()) {   // panjaraga suyanib turibdi: markazi panjara katagida
            double near = 9;
            for (Direction d : Direction.Type.HORIZONTAL) {
                BlockPos n = villager.getBlockPos().offset(d);
                double dist = Vec3d.ofBottomCenter(n).squaredDistanceTo(villager.getEntityPos());
                if (dist < near && w.getBlockState(n).getCollisionShape(w, n).isEmpty()) {
                    near = dist;
                    from = n;
                }
            }
        }
        java.util.ArrayDeque<BlockPos> q = new java.util.ArrayDeque<>(java.util.List.of(from));
        seen.add(from);
        while (!q.isEmpty()) {
            BlockPos at = q.poll();
            for (Direction d : Direction.Type.HORIZONTAL) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos n = at.offset(d).up(dy);
                    if (seen.contains(n) || !n.isWithinDistance(from, 5) || !w.getBlockState(n).getCollisionShape(w, n).isEmpty()
                            || !w.getBlockState(n.up()).getCollisionShape(w, n.up()).isEmpty()) continue;
                    var floor = w.getBlockState(n.down()).getCollisionShape(w, n.down());
                    if (floor.isEmpty() || floor.getMax(Direction.Axis.Y) > 1.01) continue;   // jar yoki panjara usti
                    seen.add(n);
                    q.add(n);
                }
            }
        }
        return seen;
    }

    /** Lectern shu joyda bo'lsa villager yoniga bora oladimi. */
    private static boolean reaches(java.util.Set<BlockPos> area, BlockPos b) {
        if (area.isEmpty() || area.contains(b)) return true;
        for (Direction d : Direction.Type.HORIZONTAL) if (area.contains(b.offset(d))) return true;
        return false;
    }

    /** Villager turgan pol balandligi (qayiqda o'tirganda oyog'i poldan pastroq bo'ladi). */
    private int level() { return villager.hasVehicle() ? villager.getVehicle().getBlockY() : villager.getBlockY(); }

    private static boolean free(ClientWorld w, ClientPlayerEntity p, BlockPos b) {
        return w.getBlockState(b).isReplaceable() && w.getFluidState(b).isEmpty()
                && w.getOtherEntities(null, new Box(b), e -> e.intersectionChecked).isEmpty() && face(w, p, b) != null;
    }

    /** b joyiga blok qo'yish uchun qaysi yuzaga qarash kerak. */
    private static BlockHitResult face(ClientWorld w, ClientPlayerEntity p, BlockPos b) {
        for (Direction d : Direction.values()) {
            BlockPos n = b.offset(d);
            BlockState st = w.getBlockState(n);
            if (st.isReplaceable() || st.createScreenHandlerFactory(w, n) != null) continue;
            BlockHitResult hit = see(w, p, Vec3d.ofCenter(n).add(Vec3d.of(d.getVector()).multiply(-0.49)), n);
            if (hit != null && hit.getSide() == d.getOpposite() && !blocked(p, hit.getPos(), null)) return hit;
        }
        return null;
    }

    private static BlockHitResult see(ClientWorld w, ClientPlayerEntity p, Vec3d at, BlockPos block) {
        Vec3d eye = p.getEyePos();
        if (eye.distanceTo(at) > p.getBlockInteractionRange() - 0.05) return null;
        BlockHitResult hit = w.raycast(new RaycastContext(eye, eye.lerp(at, 1.02), RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, p));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(block) ? hit : null;
    }

    private static boolean blocked(ClientPlayerEntity p, Vec3d at, Entity except) {
        Vec3d eye = p.getEyePos();
        for (Entity e : p.getEntityWorld().getOtherEntities(p, new Box(eye, at).expand(1), x -> x.canHit() && x != except)) {
            if (e.getBoundingBox().raycast(eye, at).isPresent()) return true;
        }
        return false;
    }

    private static void look(ClientPlayerEntity p, Vec3d at, LibrarianConfig cfg) {
        Vec3d eye = p.getEyePos();
        SmoothLook.exact(p, Rotations.yawTo(eye, at), Rotations.pitchTo(eye, at), cfg.turnSpeed);
    }

    private void waitJob(MinecraftClient c, ClientPlayerEntity p, LibrarianConfig cfg) {
        lookAtVillager(p, cfg);
        if (librarian(villager)) {
            replaced = 0;
            worked = true;
            good = lectern;
            go(Step.OPEN);
        } else if (ticks > 20 && !c.world.getBlockState(lectern).isOf(Blocks.LECTERN)) {
            go(Step.PLACE);   // server qabul qilmadi
        } else if (ticks > (good != null && !good.equals(lectern) ? 140 : 300)) {
            if (++replaced > 2) {
                fail(c, Lang.t("§cAuto Librarian: villager lecternni olmayapti - kunduzi urinib ko'ring, yo'li ochiq bo'lsin"));
                return;
            }
            if (!worked) bad.add(lectern);   // keyingi safar boshqa joyga
            go(Step.BREAK);
        }
    }

    private static Vec3d lookAtVillager(VillagerEntity v) { return v.getEntityPos().add(0, v.getHeight() * 0.7, 0); }

    private void lookAtVillager(ClientPlayerEntity p, LibrarianConfig cfg) { look(p, lookAtVillager(villager), cfg); }

    // ------------------------------------------------------------ savdoni o'qish
    private void open(MinecraftClient c, ClientPlayerEntity p, LibrarianConfig cfg) {
        if (c.currentScreen instanceof MerchantScreen) {
            go(Step.READ);
            return;
        }
        if (ticks > 200) {
            fail(c, Lang.t("§cAuto Librarian: villagerga yetib bo'lmayapti - yaqinroq turing"));
            return;
        }
        lookAtVillager(p, cfg);
        if (Rotations.boxDistance(p.getEyePos(), villager.getBoundingBox()) > p.getEntityInteractionRange() - 0.3) {
            walk(c, p, villager.getEntityPos(), 1.5);
            return;
        }
        Vec3d eye = p.getEyePos(), end = eye.add(Vec3d.fromPolar(p.getPitch(), p.getYaw()).multiply(p.getEntityInteractionRange()));
        var at = villager.getBoundingBox().raycast(eye, end);
        if (at.isEmpty() || blocked(p, at.get(), villager) || c.world.raycast(new RaycastContext(eye, at.get(), RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE, p)).getType() != HitResult.Type.MISS) return;
        // vanilla o'ng tugma tartibi
        ActionResult r = c.interactionManager.interactEntityAtLocation(p, villager, new EntityHitResult(villager, at.get()), Hand.MAIN_HAND);
        if (!r.isAccepted()) r = c.interactionManager.interactEntity(p, villager, Hand.MAIN_HAND);
        if (r.isAccepted()) p.swingHand(Hand.MAIN_HAND);
        // javob kelmasa READ yana shu yerga qaytaradi
        go(Step.READ);
    }

    private void read(MinecraftClient c, ClientPlayerEntity p, LibrarianConfig cfg) {
        if (!(p.currentScreenHandler instanceof MerchantScreenHandler h) || h.getRecipes().isEmpty()) {
            if (ticks > 25) go(Step.OPEN);
            return;
        }
        tries++;
        String found = null, seen = null;
        for (TradeOffer o : h.getRecipes()) {
            ItemStack s = o.getSellItem();
            var stored = s.get(DataComponentTypes.STORED_ENCHANTMENTS);
            if (stored == null) continue;
            int price = o.getDisplayedFirstBuyItem().getCount();
            for (RegistryEntry<Enchantment> e : stored.getEnchantments()) {
                int level = stored.getLevel(e);
                seen = Enchantment.getName(e, level).getString() + " (" + price + ")";
                LibrarianConfig.Want w = cfg.wanted.get(e.getIdAsString());
                if (w != null && level >= w.level && price <= w.price) found = seen;
            }
        }
        last = seen == null ? Lang.t("kitob yo'q") : seen;
        if (found != null) {   // savdo oynasi ochiq qoladi - darhol sotib olib qotirib qo'yish uchun
            if (cfg.sound) p.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1f, 1f);
            fail(c, String.format(Lang.t("§aAuto Librarian: §f%s §atopildi! %d urinish. Qotirish uchun bitta savdo qiling."), found, tries));
            return;
        }
        boolean locked = h.getExperience() > 0 || villager.getVillagerData().level() > 1;
        p.closeHandledScreen();
        if (locked) {
            fail(c, Lang.t("§cAuto Librarian: bu villager bilan savdo qilingan - savdosi endi o'zgarmaydi"));
        } else if (cfg.maxTries > 0 && tries >= cfg.maxTries) {
            fail(c, String.format(Lang.t("§eAuto Librarian: %d urinishda topilmadi"), tries));
        } else if (lectern == null) {
            fail(c, Lang.t("§cAuto Librarian: villagerning lecterni yaqinda emas"));
        } else {
            wait = cfg.delay;
            go(Step.BREAK);
        }
    }

    // ------------------------------------------------------------ sindirish va olish
    private void breakLectern(MinecraftClient c, ClientPlayerEntity p, LibrarianConfig cfg) {
        if (c.world.getBlockState(lectern).isAir()) {
            wait = cfg.delay;
            go(Step.WAIT_LOSS);
            return;
        }
        if (ticks > 300) {
            fail(c, Lang.t("§cAuto Librarian: lecternni sindirib bo'lmadi"));
            return;
        }
        boolean ready = Grip.find(p, LibrarianController::axe, cfg.fromInventory) < 0 || grip.hold(c, p, LibrarianController::axe, 1);
        BlockHitResult aim = null;
        for (double y : new double[] {0.1, 0.4, 0.8, 0.95}) {
            aim = see(c.world, p, Vec3d.ofBottomCenter(lectern).add(0, y, 0), lectern);
            if (aim != null && !blocked(p, aim.getPos(), null)) break;
        }
        if (aim == null) {
            walk(c, p, home, 0.3);
            return;
        }
        look(p, aim.getPos(), cfg);
        BlockHitResult hit = UseHelper.look(c.world, p, RaycastContext.FluidHandling.NONE);
        if (!ready || hit == null || !hit.getBlockPos().equals(lectern) || blocked(p, hit.getPos(), null)) return;
        if (c.interactionManager.updateBlockBreakingProgress(lectern, hit.getSide())) p.swingHand(Hand.MAIN_HAND);
    }

    private static int axe(ItemStack s) {
        return Grip.id(s).endsWith("_axe") ? 1 + Grip.quality(s) + 10 * Grip.enchant(s, "efficiency") : 0;
    }

    /** Tushgan lecternni kutadi; uzoqqa tushgan bo'lsa borib oladi va joyiga qaytadi. */
    private void pickUp(MinecraftClient c, ClientPlayerEntity p, LibrarianConfig cfg) {
        if (count(p) > 0) {
            go(Step.PLACE);
            return;
        }
        if (ticks > 200) {
            fail(c, Lang.t("§cAuto Librarian: lectern yo'qoldi - yana bittasini oling"));
            return;
        }
        if (ticks < 12) return;
        for (ItemEntity e : c.world.getEntitiesByClass(ItemEntity.class, p.getBoundingBox().expand(6), i -> i.getStack().isOf(Items.LECTERN))) {
            walk(c, p, e.getEntityPos(), 0.2);
            return;
        }
    }
}
