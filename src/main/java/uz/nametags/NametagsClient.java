package uz.nametags;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import uz.spearlunger.Projector;
import uz.spearlunger.gui.Theme;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import org.joml.Matrix3x2fStack;
import org.lwjgl.glfw.GLFW;
import uz.autotnt.AutoTntConfig;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Nametags+: o'yinchi ustida (tepadan pastga) 10 ta kichik yurakcha, qo'lidagilar va zirhi, niki. Yerda yotgan
 * (tanlangan) narsalarning nomi ham. HUD qatlamida chiziladi, shuning uchun devor orqasidan ham ko'rinadi.
 */
public class NametagsClient implements ClientModInitializer {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET};
    private static final Identifier HEART_BG = Identifier.ofVanilla("hud/heart/container");
    private static final Identifier HEART_FULL = Identifier.ofVanilla("hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.ofVanilla("hud/heart/half");
    private static final Identifier GOLD_FULL = Identifier.ofVanilla("hud/heart/absorbing_full");
    private static final Identifier GOLD_HALF = Identifier.ofVanilla("hud/heart/absorbing_half");
    public static KeyBinding keyToggle;

    @Override
    public void onInitializeClient() {
        NametagsConfig.load();
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("nametags", "main"));
        keyToggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.nametags.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (c.world == null) TotemPops.clear();
            while (keyToggle.wasPressed()) {
                NametagsConfig cfg = NametagsConfig.get();
                cfg.enabled = !cfg.enabled;
                NametagsConfig.save();
                if (c.player != null) {
                    c.player.sendMessage(Text.literal(cfg.enabled ? "§aNametags+: ON" : "§cNametags+: OFF"), true);
                }
            }
        });
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of("nametags", "tags"),
                NametagsClient::render);
    }

    // ------------------------------------------------------------ kimga
    private static boolean shows(MinecraftClient c, NametagsConfig cfg, LivingEntity e) {
        if (e == c.player || !e.isAlive() || e.isSpectator() || e instanceof ArmorStandEntity) return false;
        if (e.isInvisible() && !cfg.invisible) return false;
        if (e instanceof PlayerEntity pl ? !cfg.players || (!cfg.bots && entry(c, pl) == null) : !cfg.mobs) return false;
        return e.distanceTo(c.player) <= cfg.range;
    }

    /** O'zimiz nikni chizyapmiz - vanilla yozuvi kerakmas (LivingEntityRendererMixin). */
    public static boolean replacesLabel(LivingEntity e) {
        MinecraftClient c = MinecraftClient.getInstance();
        NametagsConfig cfg = NametagsConfig.get();
        return cfg.enabled && cfg.hideVanilla && cfg.name && c.player != null && !c.options.hudHidden && shows(c, cfg, e);
    }

    private static PlayerListEntry entry(MinecraftClient c, PlayerEntity pl) {
        return c.getNetworkHandler() == null ? null : c.getNetworkHandler().getPlayerListEntry(pl.getUuid());
    }

    // ------------------------------------------------------------ chizish
    /** Bitta teg: ekrandagi joyi (pastki markaz), o'lchami, ustma-ust tushgani uchun ixchammi. */
    private record Tag(LivingEntity e, float x, float y, float s, boolean compact) {}

    private static void render(DrawContext ctx, RenderTickCounter counter) {
        MinecraftClient c = MinecraftClient.getInstance();
        NametagsConfig cfg = NametagsConfig.get();
        if (!cfg.enabled || c.player == null || c.world == null || c.options.hudHidden) return;
        float td = counter.getTickProgress(true);
        int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        Projector pr = Projector.create(c, td, w, h);

        if (cfg.ground) renderGround(ctx, c, cfg, pr, td, w, h);

        List<LivingEntity> list = new ArrayList<>();
        for (Entity e : c.world.getEntities()) if (e instanceof LivingEntity l && shows(c, cfg, l)) list.add(l);
        list.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(c.player)));

        // yaqindan uzoqqa joy taqsimlaymiz, keyin uzoqdan yaqinga chizamiz
        List<Tag> tags = new ArrayList<>();
        List<float[]> taken = new ArrayList<>();
        for (LivingEntity e : list) {
            if (tags.size() >= cfg.maxTags) break;
            double[] at = pr.project(e.getLerpedPos(td).add(0, e.getHeight() + cfg.heightTenths / 10.0, 0));
            if (at == null || at[0] < -60 || at[0] > w + 60 || at[1] < -10 || at[1] > h + 60) continue;
            float s = scale(cfg, e.distanceTo(c.player));
            float x = (float) at[0], y = (float) at[1];
            float half = (cfg.armor || cfg.hands ? 52 : 40) * s, tall = 42 * s;
            float[] r = {x - half, y - tall, x + half, y};
            boolean compact = false;
            if (cfg.declutter) {
                for (float[] t : taken) {
                    if (r[0] < t[2] && r[2] > t[0] && r[1] < t[3] && r[3] > t[1]) {
                        compact = true;
                        break;
                    }
                }
                if (!compact) taken.add(r);
            }
            tags.add(new Tag(e, x, y, s, compact));
        }
        for (int i = tags.size() - 1; i >= 0; i--) {
            Tag t = tags.get(i);
            List<ItemStack> items = t.compact ? List.of() : equipment(t.e, cfg);
            drawTag(ctx, c, cfg, t.x, t.y, t.s, line(c, cfg, t.e), items, t.compact ? -1 : t.e.getHealth(),
                    t.e.getMaxHealth(), t.e.getAbsorptionAmount());
        }
    }

    private static float scale(NametagsConfig cfg, double dist) {
        return (float) (cfg.scale / 100.0 * MathHelper.clamp(1.1 - dist / 60.0, 0.55, 1.0));
    }

    private static String line(MinecraftClient c, NametagsConfig cfg, LivingEntity e) {
        StringBuilder b = new StringBuilder();
        if (cfg.name) b.append(e instanceof PlayerEntity pl && isFriend(pl) ? "§a" : "§f").append(e.getName().getString());
        if (cfg.ping && e instanceof PlayerEntity pl) {
            PlayerListEntry en = entry(c, pl);
            if (en != null) b.append(' ').append(pingText(en.getLatency()));
        }
        if (cfg.distance) b.append(String.format(" §7%.0fm", e.distanceTo(c.player)));
        int pops = TotemPops.get(e.getUuid());
        if (cfg.totemPops && pops > 0) b.append(" §6-").append(pops);
        return b.toString().trim();
    }

    private static String pingText(int ms) {
        return (ms < 80 ? "§a" : ms < 160 ? "§e" : "§c") + ms + "ms";
    }

    /** Asosiy qo'l, zirh (boshdan oyoqqa), chap qo'l. */
    private static List<ItemStack> equipment(LivingEntity e, NametagsConfig cfg) {
        List<ItemStack> row = new ArrayList<>();
        if (cfg.hands) row.add(e.getMainHandStack());
        if (cfg.armor) for (EquipmentSlot slot : ARMOR) row.add(e.getEquippedStack(slot));
        if (cfg.hands) row.add(e.getOffHandStack());
        row.removeIf(ItemStack::isEmpty);
        return row;
    }

    /** (x, y) - tegning pastki markazi. Pastdan tepaga: nik, itemlar, yurakchalar (hp < 0 - yurakchasiz). */
    private static void drawTag(DrawContext ctx, MinecraftClient c, NametagsConfig cfg, float x, float y, float s,
                                String text, List<ItemStack> items, float hp, float maxHp, float absorption) {
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(s, s);
        int top = 0;
        if (!text.isEmpty()) {
            int half = c.textRenderer.getWidth(text) / 2 + 4;
            panel(ctx, cfg, -half, -12, half, 0);
            if (Math.floorMod(cfg.style, 3) != 2) ctx.fill(-half + 1, -1, half - 1, 0, Theme.accent(0xD0));
            ctx.drawTextWithShadow(c.textRenderer, text, -half + 4, -10, 0xFFFFFFFF);
            top = -13;
        }
        if (!items.isEmpty()) {
            int half = items.size() * 17 / 2 + 1;
            panel(ctx, cfg, -half, top - 18, half, top);
            int ix = -half + 1, iy = top - 17;
            for (ItemStack st : items) {
                ctx.drawItem(st, ix, iy);
                int mode = Math.floorMod(cfg.durabilityMode, 3);
                if (mode == 1 || !st.isDamageable()) ctx.drawStackOverlay(c.textRenderer, st, ix, iy);
                if (mode == 2 && st.isDamageable()) {
                    int pct = (int) Math.round(100.0 * (st.getMaxDamage() - st.getDamage()) / st.getMaxDamage());
                    drawSmall(ctx, c, pct + "%", ix + 8, iy + 12,
                            pct > 50 ? 0xFF55FF55 : pct > 20 ? 0xFFFFFF55 : 0xFFFF5555);
                }
                String ench = cfg.protection ? enchLabel(st) : null;
                if (ench != null) drawSmall(ctx, c, ench, ix + 5, iy, 0xFF8FE8FF);
                ix += 17;
            }
            top -= 19;
        }
        if (cfg.health && hp >= 0) hearts(ctx, top - 7, hp, maxHp, absorption);
        m.popMatrix();
    }

    /** 10 ta kichik yurakcha: joni maksimal jonining ulushi; oltin yurak (absorption) - keyin davomida, ko'pi 5 ta. */
    private static void hearts(DrawContext ctx, int y, float hp, float maxHp, float absorption) {
        int halves = MathHelper.clamp(MathHelper.ceil(hp / Math.max(1, maxHp) * 20), hp > 0 ? 1 : 0, 20);
        int gold = MathHelper.clamp(MathHelper.ceil(absorption), 0, 10);
        int n = 10 + (gold + 1) / 2;
        int x = -n * 7 / 2;
        for (int i = 0; i < n; i++) {
            boolean g = i >= 10;
            int left = g ? gold - (i - 10) * 2 : halves - i * 2;
            heart(ctx, HEART_BG, x, y);
            if (left > 0) heart(ctx, g ? (left > 1 ? GOLD_FULL : GOLD_HALF) : (left > 1 ? HEART_FULL : HEART_HALF), x, y);
            x += 7;
        }
    }

    /** Sprite 9x9 - 7 px qilib kichraytiramiz. */
    private static void heart(DrawContext ctx, Identifier id, int x, int y) {
        ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, id, x, y, 7, 7);
    }

    private static void panel(DrawContext ctx, NametagsConfig cfg, int x1, int y1, int x2, int y2) {
        int style = Math.floorMod(cfg.style, 3);
        if (style == 2) return;
        int col = style == 0 ? 0xB0101016 : 0x50101016;
        // burchaklari yumaloqroq ko'rinsin
        ctx.fill(x1 + 1, y1, x2 - 1, y2, col);
        ctx.fill(x1, y1 + 1, x1 + 1, y2 - 1, col);
        ctx.fill(x2 - 1, y1 + 1, x2, y2 - 1, col);
    }

    /** ClickGUI'dagi namuna (hozirgi sozlamalar bilan). */
    public static void preview(DrawContext ctx, int cx, int top, int height) {
        MinecraftClient c = MinecraftClient.getInstance();
        NametagsConfig cfg = NametagsConfig.get();
        List<ItemStack> row = new ArrayList<>();
        if (cfg.hands) row.add(new ItemStack(Items.NETHERITE_SWORD));
        if (cfg.armor) for (Item i : new Item[] {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE,
                Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS}) {
            ItemStack st = new ItemStack(i);
            st.setDamage(st.getMaxDamage() / 3);
            row.add(st);
        }
        if (cfg.hands) row.add(new ItemStack(Items.TOTEM_OF_UNDYING));
        String text = ((cfg.name ? "§fSteve " : "") + (cfg.ping ? pingText(47) + " " : "") + (cfg.distance ? "§712m " : "")
                + (cfg.totemPops ? "§6-2" : "")).trim();
        drawTag(ctx, c, cfg, cx, top + height - 6, Math.min(1.2f, cfg.scale / 100f), text, row, 15, 20, 0);
    }

    // ------------------------------------------------------------ yerdagi narsalar
    private static final class Pile {
        final ItemStack stack;
        final Vec3d pos;
        int count;

        Pile(ItemStack stack, Vec3d pos) {
            this.stack = stack;
            this.pos = pos;
        }
    }

    private static void renderGround(DrawContext ctx, MinecraftClient c, NametagsConfig cfg, Projector pr, float td,
                                     int w, int h) {
        // yonma-yon yotgan bir xil narsalar bitta yozuv bo'ladi
        List<Pile> piles = new ArrayList<>();
        for (Entity e : c.world.getEntities()) {
            if (!(e instanceof ItemEntity it) || it.distanceTo(c.player) > cfg.groundRange) continue;
            ItemStack st = it.getStack();
            if (st.isEmpty() || (!cfg.groundItems.isEmpty()
                    && !cfg.groundItems.contains(Registries.ITEM.getId(st.getItem()).toString()))) continue;
            Vec3d pos = it.getLerpedPos(td);
            Pile pile = null;
            for (Pile q : piles) {
                if (ItemStack.areItemsAndComponentsEqual(q.stack, st) && q.pos.squaredDistanceTo(pos) < 4) {
                    pile = q;
                    break;
                }
            }
            if (pile == null) {
                if (piles.size() >= 150) break;
                piles.add(pile = new Pile(st, pos));
            }
            pile.count += st.getCount();
        }
        piles.sort(Comparator.comparingDouble(q -> -q.pos.squaredDistanceTo(c.player.getEntityPos())));
        for (Pile q : piles) {
            double[] at = pr.project(q.pos.add(0, 0.6, 0));
            if (at == null || at[0] < -60 || at[0] > w + 60 || at[1] < -10 || at[1] > h + 30) continue;
            Integer color = q.stack.getRarity().getFormatting().getColorValue();
            String text = q.stack.getName().getString() + (q.count > 1 ? " §7x" + q.count : "");
            int icon = cfg.groundIcon ? 11 : 0;
            int half = (c.textRenderer.getWidth(text) + icon) / 2 + 3;
            Matrix3x2fStack m = ctx.getMatrices();
            m.pushMatrix();
            m.translate((float) at[0], (float) at[1]);
            float s = scale(cfg, Math.sqrt(q.pos.squaredDistanceTo(c.player.getEntityPos()))) * 0.85f;
            m.scale(s, s);
            panel(ctx, cfg, -half, -11, half, 1);
            if (icon > 0) {
                m.pushMatrix();
                m.translate(-half + 2, -10);
                m.scale(0.625f, 0.625f);
                ctx.drawItem(q.stack, 0, 0);
                m.popMatrix();
            }
            ctx.drawTextWithShadow(c.textRenderer, text, -half + 3 + icon, -9,
                    0xFF000000 | (color == null ? 0xFFFFFF : color));
            m.popMatrix();
        }
    }

    /** Yarim o'lchamda, markazlashtirilgan matn. */
    private static void drawSmall(DrawContext ctx, MinecraftClient c, String s, int cx, int y, int color) {
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(cx, y);
        m.scale(0.5f, 0.5f);
        ctx.drawTextWithShadow(c.textRenderer, s, -c.textRenderer.getWidth(s) / 2, 0, color);
        m.popMatrix();
    }

    /** Zirh: eng kuchli himoya (P4, B4, F4, PP4); qurol: Sharpness/Density/Breach kabi asosiylari. */
    private static String enchLabel(ItemStack st) {
        ItemEnchantmentsComponent comp = st.getEnchantments();
        String best = null;
        int bestLvl = 0;
        for (RegistryEntry<Enchantment> e : comp.getEnchantments()) {
            String path = e.getKey().map(k -> k.getValue().getPath()).orElse("");
            String tag = switch (path) {
                case "protection" -> "P";
                case "blast_protection" -> "B";
                case "fire_protection" -> "F";
                case "projectile_protection" -> "PP";
                case "sharpness" -> "S";
                case "density" -> "D";
                case "breach" -> "Br";
                case "power" -> "Pw";
                case "lunge" -> "L";
                default -> null;
            };
            if (tag == null) continue;
            int lvl = comp.getLevel(e);
            // oddiy protection'ni afzal ko'ramiz
            int score = lvl * 10 + (tag.equals("P") || tag.equals("S") ? 5 : 0);
            if (score > bestLvl) {
                bestLvl = score;
                best = tag + lvl;
            }
        }
        return best;
    }

    private static boolean isFriend(PlayerEntity pl) {
        String name = pl.getName().getString();
        for (String f : AutoTntConfig.get().friends) if (f.equalsIgnoreCase(name)) return true;
        return false;
    }
}
