package uz.spearlunger.gui;

import uz.spearlunger.Lang;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import uz.spearlunger.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * Menyu (O): chapda bo'limlar (PvP, Movement, Render), o'ngda tanlangan bo'lim modullari uzun qatorlarda.
 * Qator ustida chap tugma - yoqish/o'chirish, o'ng tugma (yoki "›") - sozlamalar, o'rta tugma - tugma berish.
 * Har ochilganda PvP'dan boshlanadi.
 */
public class ClickGuiScreen extends Screen {
    private static final Module.Category[] TABS = {Module.Category.PVP, Module.Category.MOVEMENT, Module.Category.RENDER};
    private static final int SIDE_W = 92, HEADER_H = 24, TAB_H = 24, ROW_H = 26, GAP = 2, GROUP_H = 16, GEAR_W = 18;

    /** Ro'yxat qatori: modul yoki (module == null) guruh sarlavhasi. */
    private record Row(Module module, String group, int y, int h) {}

    private final Screen parent;
    private Module.Category tab = Module.Category.PVP;
    private double scroll = 0;
    private int maxScroll = 0;
    private boolean draggingArraylist = false, draggingBar = false;
    private double dragArrDx, dragArrDy;

    public ClickGuiScreen(Screen parent) {
        super(Text.literal("ClickGUI"));
        this.parent = parent;
    }

    // ------------------------------------------------------------ joylashuv
    private int winW() { return Math.min(width - 24, 440); }

    private int winH() { return Math.min(height - 44, 270); }

    private int left() { return (width - winW()) / 2; }

    private int top() { return Math.max(6, (height - winH()) / 2 - 8); }

    private int listX() { return left() + SIDE_W + 8; }

    private int listW() { return winW() - SIDE_W - 18; }

    private int listTop() { return top() + HEADER_H + 4; }

    private int listBottom() { return top() + winH() - 6; }

    private int tabY(int i) { return top() + HEADER_H + 8 + i * (TAB_H + 3); }

    private static List<Module> modules(Module.Category cat) {
        List<Module> l = new ArrayList<>();
        for (Module m : Modules.all()) if (m.category == cat) l.add(m);
        return l;
    }

    /** Tanlangan bo'lim qatorlari (y - ro'yxat boshidan, scroll'siz). */
    private List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        int y = 0;
        for (Module m : modules(tab)) {
            rows.add(new Row(m, null, y, ROW_H));
            y += ROW_H + GAP;
        }
        if (tab == Module.Category.RENDER) {
            rows.add(new Row(null, "Client", y, GROUP_H));
            y += GROUP_H;
            for (Module m : modules(Module.Category.CLIENT)) {
                rows.add(new Row(m, null, y, ROW_H));
                y += ROW_H + GAP;
            }
        }
        return rows;
    }

    private Module rowAt(double mx, double my) {
        if (my < listTop() || my >= listBottom()) return null;
        for (Row r : rows()) {
            if (r.module != null && inside(mx, my, listX(), listTop() + r.y - (int) scroll, listW(), r.h)) return r.module;
        }
        return null;
    }

    private double mouseX() { return client.mouse.getScaledX(client.getWindow()); }

    private double mouseY() { return client.mouse.getScaledY(client.getWindow()); }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** Arraylist'ni menyu ichida sudrash uchun "ushlagich" qutisi: {x, y, w, h}. */
    private int[] arrHandle() {
        int tw = textRenderer.getWidth("Arraylist");
        int[] a = ArrayListHud.anchor(client, width, height, 1, tw);
        return new int[] { a[0] - 3, a[1], tw + 6, 11 };
    }

    // ------------------------------------------------------------ chizish
    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int accent = Theme.accent();
        int x = left(), y = top(), w = winW(), h = winH();

        if (Config.get().arraylist) {
            int[] hb = arrHandle();
            boolean hover = inside(mouseX, mouseY, hb[0], hb[1], hb[2], hb[3]);
            ctx.fill(hb[0], hb[1], hb[0] + hb[2], hb[1] + hb[3], draggingArraylist || hover ? Theme.accent(0xCC) : 0x80000000);
            ctx.drawTextWithShadow(textRenderer, "Arraylist", hb[0] + 3, hb[1] + 1, Theme.TEXT);
        }

        ctx.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x50000000);
        ctx.fill(x, y, x + w, y + h, 0xF0121216);
        ctx.fill(x, y, x + SIDE_W, y + h, 0xF01A1A20);
        ctx.fill(x, y, x + w, y + 2, accent);
        ctx.drawTextWithShadow(textRenderer, "AutoModer", x + 10, y + 9, accent);

        for (int i = 0; i < TABS.length; i++) drawTab(ctx, i, mouseX, mouseY, accent);
        String tip = drawProfile(ctx, mouseX, mouseY);

        int on = 0, all = 0;
        for (Module m : modules(tab)) {
            if (!m.toggleable()) continue;
            all++;
            if (m.isEnabled()) on++;
        }
        ctx.drawTextWithShadow(textRenderer, tab.title, listX(), y + 9, Theme.TEXT);
        String count = on + "/" + all + Lang.t(" yoqilgan");
        ctx.drawTextWithShadow(textRenderer, count, listX() + listW() - textRenderer.getWidth(count), y + 9, Theme.TEXT_DIM);
        ctx.fill(listX(), y + HEADER_H, listX() + listW(), y + HEADER_H + 1, 0x30FFFFFF);

        List<Row> rows = rows();
        Row last = rows.get(rows.size() - 1);
        int view = listBottom() - listTop();
        maxScroll = Math.max(0, last.y + last.h - view);
        scroll = MathHelper.clamp(scroll, 0, maxScroll);
        Module hovered = rowAt(mouseX, mouseY);
        ctx.enableScissor(listX(), listTop(), listX() + listW(), listBottom());
        for (Row r : rows) {
            int ry = listTop() + r.y - (int) scroll;
            if (ry + r.h <= listTop() || ry >= listBottom()) continue;
            if (r.module == null) {
                ctx.drawTextWithShadow(textRenderer, r.group.toUpperCase(), listX() + 2, ry + 5, accent);
                ctx.fill(listX() + 8 + textRenderer.getWidth(r.group.toUpperCase()), ry + 9, listX() + listW(), ry + 10,
                        Theme.accent(0x60));
            } else {
                drawModule(ctx, r.module, ry, r.module == hovered, mouseX);
            }
        }
        ctx.disableScissor();
        if (maxScroll > 0) {
            int barH = Math.max(16, view * view / (view + maxScroll));
            int barY = listTop() + (int) ((view - barH) * (scroll / maxScroll));
            ctx.fill(x + w - 6, listTop(), x + w - 3, listBottom(), 0x20FFFFFF);
            ctx.fill(x + w - 6, barY, x + w - 3, barY + barH, Theme.accent(0xCC));
        }

        if (tip == null) tip = hovered != null ? Lang.t(hovered.desc)
                : Lang.t("Chap: yoqish/o'chirish  •  O'ng: sozlamalar  •  O'rta: tugma berish");
        // uzun izoh ikki qatorga bo'linadi
        int ty = y + h + 7;
        for (var line : textRenderer.wrapLines(Text.literal(tip), Math.min(width - 16, 460))) {
            if (ty > height - 9) break;
            ctx.drawCenteredTextWithShadow(textRenderer, line, width / 2, ty, hovered != null ? Theme.TEXT : Theme.TEXT_DIM);
            ty += 10;
        }
    }

    private void drawTab(DrawContext ctx, int i, int mouseX, int mouseY, int accent) {
        int x = left() + 6, y = tabY(i), w = SIDE_W - 12;
        boolean active = TABS[i] == tab, hover = inside(mouseX, mouseY, x, y, w, TAB_H);
        if (active) {
            ctx.fill(x, y, x + w, y + TAB_H, Theme.accent(0x55));
            ctx.fill(x, y, x + 2, y + TAB_H, accent);
        } else if (hover) {
            ctx.fill(x, y, x + w, y + TAB_H, Theme.ROW_HOVER);
        }
        ctx.drawTextWithShadow(textRenderer, TABS[i].title, x + 9, y + 8, active || hover ? Theme.TEXT : Theme.TEXT_OFF);
        int n = modules(TABS[i]).size() + (TABS[i] == Module.Category.RENDER ? modules(Module.Category.CLIENT).size() : 0);
        String count = String.valueOf(n);
        ctx.drawTextWithShadow(textRenderer, count, x + w - 5 - textRenderer.getWidth(count), y + 8, Theme.TEXT_DIM);
    }

    private void drawModule(DrawContext ctx, Module m, int y, boolean hover, int mouseX) {
        int x = listX(), w = listW();
        boolean on = m.isEnabled();
        ctx.fill(x, y, x + w, y + ROW_H, on ? Theme.accent(0x33) : 0xFF1C1C22);
        if (on) ctx.fill(x, y, x + 2, y + ROW_H, Theme.accent());
        if (hover) ctx.fill(x, y, x + w, y + ROW_H, Theme.ROW_HOVER);

        int right = x + w;
        boolean gearHover = hover && mouseX >= right - GEAR_W;
        if (gearHover) ctx.fill(right - GEAR_W, y, right, y + ROW_H, Theme.accent(0x88));
        ctx.drawCenteredTextWithShadow(textRenderer, "›", right - GEAR_W / 2, y + 9, gearHover ? Theme.TEXT : Theme.TEXT_OFF);
        right -= GEAR_W + 4;
        if (m.toggleable()) {
            ctx.fill(right - 20, y + 8, right, y + 18, on ? Theme.accent() : Theme.WIDGET_BG);
            int k = on ? right - 9 : right - 19;
            ctx.fill(k, y + 9, k + 8, y + 17, 0xFFE8E8E8);
            right -= 26;
            Setting.Key key = m.toggleKey();
            if (key != null && !key.kb.isUnbound()) {
                String name = key.kb.getBoundKeyLocalizedText().getString();
                int kw = textRenderer.getWidth(name) + 8;
                ctx.fill(right - kw, y + 7, right, y + 19, Theme.WIDGET_BG);
                ctx.drawTextWithShadow(textRenderer, name, right - kw + 4, y + 9, Theme.TEXT);
                right -= kw + 4;
            }
        }
        ctx.drawTextWithShadow(textRenderer, Lang.t(m.name), x + 9, y + 4, on || !m.toggleable() ? Theme.TEXT : Theme.TEXT_OFF);
        int room = right - x - 13;
        String desc = Lang.t(m.desc);
        if (textRenderer.getWidth(desc) > room) desc = textRenderer.trimToWidth(desc, room - 6).stripTrailing() + "...";
        ctx.drawTextWithShadow(textRenderer, desc, x + 9, y + 15, Theme.TEXT_DIM);
    }

    // ------------------------------------------------------------ profil (chap panel tagida)
    private int profileY() { return top() + winH() - 20; }

    private String drawProfile(DrawContext ctx, int mouseX, int mouseY) {
        int x = left() + 6, y = profileY();
        boolean plus = inside(mouseX, mouseY, x, y, 14, 14), name = inside(mouseX, mouseY, x + 17, y, SIDE_W - 29, 14);
        ctx.drawTextWithShadow(textRenderer, Lang.t("Profil"), x + 1, y - 11, Theme.TEXT_DIM);
        ctx.fill(x, y, x + 14, y + 14, plus ? Theme.accent() : Theme.WIDGET_BG);
        ctx.drawCenteredTextWithShadow(textRenderer, "+", x + 7, y + 3, Theme.TEXT);
        ctx.fill(x + 17, y, x + SIDE_W - 12, y + 14, name ? Theme.accent(0x88) : Theme.WIDGET_BG);
        String label = textRenderer.trimToWidth(Lang.t(Modules.activeProfile()), SIDE_W - 35);
        ctx.drawTextWithShadow(textRenderer, label, x + 21, y + 3, Theme.TEXT);
        return plus ? Lang.t("Yangi profil yaratish") : name ? Lang.t("Chap: keyingi profil  •  O'ng: oldingi profil") : null;
    }

    // ------------------------------------------------------------ sichqoncha
    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = mouseX(), my = mouseY();
        int button = click.button();
        if (button == 0 && maxScroll > 0
                && inside(mx, my, left() + winW() - 8, listTop(), 8, listBottom() - listTop())) {
            draggingBar = true;
            scrollTo(my);
            return true;
        }
        for (int i = 0; i < TABS.length; i++) {
            if (!inside(mx, my, left() + 6, tabY(i), SIDE_W - 12, TAB_H)) continue;
            tab = TABS[i];
            scroll = 0;
            return true;
        }
        int px = left() + 6, py = profileY();
        if (button == 0 && inside(mx, my, px, py, 14, 14)) {
            client.setScreen(new ProfileNameScreen(this));
            return true;
        }
        if ((button == 0 || button == 1) && inside(mx, my, px + 17, py, SIDE_W - 29, 14)) {
            Modules.cycleProfile(button == 1 ? -1 : 1);
            return true;
        }
        Module m = rowAt(mx, my);
        if (m != null) {
            boolean gear = mx >= listX() + listW() - GEAR_W;
            if (button == 0 && !gear && m.toggleable()) m.toggle();
            else if (button == 0 || button == 1) client.setScreen(new ModuleScreen(m, this));
            else if (button == 2 && m.toggleKey() != null) client.setScreen(new ModuleScreen(m, this, true));
            return true;
        }
        if (button == 0 && Config.get().arraylist && !inside(mx, my, left(), top(), winW(), winH())) {
            int[] hb = arrHandle();
            if (inside(mx, my, hb[0], hb[1], hb[2], hb[3])) {
                draggingArraylist = true;
                dragArrDx = mx - hb[0];
                dragArrDy = my - hb[1];
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    private void scrollTo(double my) {
        int view = listBottom() - listTop();
        scroll = MathHelper.clamp((my - listTop()) / view, 0, 1) * maxScroll;
    }

    @Override
    public boolean mouseDragged(Click click, double dx, double dy) {
        if (draggingBar) {
            scrollTo(mouseY());
            return true;
        }
        if (draggingArraylist) {
            Config cfg = Config.get();
            cfg.arraylistCustomPos = true;
            cfg.arraylistX = (int) Math.round(mouseX() - dragArrDx) + 3;
            cfg.arraylistY = (int) Math.round(mouseY() - dragArrDy);
            return true;
        }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (draggingBar) {
            draggingBar = false;
            return true;
        }
        if (draggingArraylist) {
            draggingArraylist = false;
            Config.save();
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        scroll = MathHelper.clamp(scroll - vertical * 20, 0, maxScroll);
        return true;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        Modules.saveAll();
        client.setScreen(parent);
    }
}
