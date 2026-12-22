package uz.autolibrarian;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.EnchantmentTags;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import uz.spearlunger.Lang;
import uz.spearlunger.gui.Theme;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Qaysi kitoblar kerakligi: qatorni bosish - tanlash, o'ngdagi tugmalar - eng kam daraja va eng ko'p narx. */
public class BookListScreen extends Screen {
    private static final int W = 300, ROW = 16;

    private final Screen parent;
    private TextFieldWidget search;
    private List<RegistryEntry<Enchantment>> shown = List.of();
    private double scroll = 0;
    /** Oyna ochilganda tanlangan bo'lganlar tepada (bosganda qatorlar sakrab ketmasin). */
    private final java.util.Set<String> picked = new java.util.HashSet<>(LibrarianConfig.get().wanted.keySet());

    public BookListScreen(Screen parent) {
        super(Text.literal(Lang.t("Kerakli kitoblar")));
        this.parent = parent;
    }

    private int x0() { return (width - W) / 2; }

    private int listTop() { return 46; }

    private int rows() { return Math.max(1, (height - listTop() - 24) / ROW); }

    @Override
    protected void init() {
        search = new TextFieldWidget(textRenderer, x0() + 6, 24, W - 12, 16, Text.literal(Lang.t("Qidirish")));
        search.setPlaceholder(Text.literal(Lang.t("§7Qidirish...")));
        search.setChangedListener(s -> scroll = 0);
        addDrawableChild(search);
    }

    /** Villager sotishi mumkin bo'lgan sehrlar (serverniki); tanlanganlari tepada. */
    private List<RegistryEntry<Enchantment>> list() {
        if (client.world == null) return List.of();
        List<RegistryEntry<Enchantment>> l = new ArrayList<>();
        String q = search.getText().toLowerCase(Locale.ROOT).trim();
        client.world.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT).streamEntries().forEach(e -> {
            if (!e.isIn(EnchantmentTags.TRADEABLE)) return;
            if (q.isEmpty() || name(e).toLowerCase(Locale.ROOT).contains(q) || e.getIdAsString().contains(q)) l.add(e);
        });
        l.sort(Comparator.<RegistryEntry<Enchantment>>comparingInt(e -> picked.contains(e.getIdAsString()) ? 0 : 1).thenComparing(BookListScreen::name));
        return l;
    }

    private static String name(RegistryEntry<Enchantment> e) { return e.value().description().getString(); }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int maxScroll() { return Math.max(0, shown.size() - rows()); }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        shown = list();
        scroll = MathHelper.clamp(scroll, 0, maxScroll());
        int x = x0(), h = rows() * ROW;
        ctx.fill(x, 4, x + W, 20, Theme.accent());
        ctx.drawTextWithShadow(textRenderer, Lang.t("‹ Orqaga"), x + 6, 8, Theme.TEXT);
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(title.getString() + " (" + LibrarianConfig.get().wanted.size() + ")"), width / 2, 8, Theme.TEXT);
        ctx.fill(x, 20, x + W, listTop() + h + 2, 0xF0141418);
        for (int i = 0; i < rows() && i + (int) scroll < shown.size(); i++) {
            RegistryEntry<Enchantment> e = shown.get(i + (int) scroll);
            LibrarianConfig.Want w = LibrarianConfig.get().wanted.get(e.getIdAsString());
            int y = listTop() + i * ROW;
            if (w != null) ctx.fill(x + 4, y, x + W - 6, y + ROW - 1, Theme.accent(0x50));
            if (inside(mouseX, mouseY, x + 4, y, W - 10, ROW)) ctx.fill(x + 4, y, x + W - 6, y + ROW - 1, Theme.ROW_HOVER);
            ctx.fill(x + 8, y + 3, x + 17, y + 12, w != null ? Theme.accent() : Theme.WIDGET_BG);
            ctx.drawTextWithShadow(textRenderer, name(e), x + 22, y + 4, w != null ? Theme.TEXT : Theme.TEXT_OFF);
            if (w == null) continue;
            if (e.value().getMaxLevel() > 1) {
                chip(ctx, x + W - 126, y, 42, Text.translatable("enchantment.level." + w.level).getString() + (w.level < e.value().getMaxLevel() ? "+" : ""), mouseX, mouseY);
            }
            chip(ctx, x + W - 80, y, 70, "≤ " + w.price + Lang.t(" emerald"), mouseX, mouseY);
        }
        if (maxScroll() > 0) {
            int bar = Math.max(12, h * rows() / shown.size()), y = listTop() + (int) ((h - bar) * scroll / maxScroll());
            ctx.fill(x + W - 4, y, x + W - 1, y + bar, Theme.accent());
        }
        String hint = client.world == null ? Lang.t("Ro'yxat uchun avval dunyoga kiring")
                : Lang.t("Qator - tanlash  •  Daraja va narx: chap/o'ng tugma yoki g'ildirak");
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(hint), width / 2, height - 14, Theme.TEXT_OFF);
        super.render(ctx, mouseX, mouseY, delta);
    }

    private void chip(DrawContext ctx, int x, int y, int w, String s, int mouseX, int mouseY) {
        ctx.fill(x, y + 1, x + w, y + ROW - 2, inside(mouseX, mouseY, x, y, w, ROW) ? Theme.accent() : Theme.WIDGET_BG);
        ctx.drawCenteredTextWithShadow(textRenderer, s, x + w / 2, y + 4, Theme.TEXT);
    }

    /** Daraja yoki narx ustida bo'lsa o'zgartiradi. */
    private boolean change(double mx, double my, int dir) {
        int i = (int) ((my - listTop()) / ROW) + (int) scroll;
        if (my < listTop() || i >= shown.size() || i - (int) scroll >= rows()) return false;
        LibrarianConfig.Want w = LibrarianConfig.get().wanted.get(shown.get(i).getIdAsString());
        if (w == null) return false;
        int max = shown.get(i).value().getMaxLevel();
        if (max > 1 && mx >= x0() + W - 126 && mx < x0() + W - 84) w.level = Math.floorMod(w.level - 1 + dir, max) + 1;
        else if (mx >= x0() + W - 80 && mx < x0() + W - 10) w.price = MathHelper.clamp(w.price + dir * (client.isShiftPressed() ? 10 : 1), 1, 64);
        else return false;
        return true;
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = client.mouse.getScaledX(client.getWindow()), my = client.mouse.getScaledY(client.getWindow());
        if (inside(mx, my, x0(), 4, 60, 16)) {
            close();
            return true;
        }
        if (change(mx, my, click.button() == 1 ? -1 : 1)) return true;
        int i = (int) ((my - listTop()) / ROW) + (int) scroll;
        if (my >= listTop() && i < shown.size() && i - (int) scroll < rows() && mx >= x0() && mx < x0() + W) {
            RegistryEntry<Enchantment> e = shown.get(i);
            var wanted = LibrarianConfig.get().wanted;
            if (wanted.remove(e.getIdAsString()) == null) {
                LibrarianConfig.Want w = new LibrarianConfig.Want();
                w.level = e.value().getMaxLevel();
                wanted.put(e.getIdAsString(), w);
            }
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (!change(mouseX, mouseY, (int) Math.signum(vertical))) scroll = MathHelper.clamp(scroll - Math.signum(vertical) * 2, 0, maxScroll());
        return true;
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() {
        LibrarianConfig.save();
        client.setScreen(parent);
    }
}
