package uz.autoorder;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import uz.autoorder.OrderConfig.Profile;
import uz.autoorder.OrderConfig.Rule;
import uz.spearlunger.KeyCombo;
import uz.spearlunger.Lang;
import uz.spearlunger.gui.KeyCapture;
import uz.spearlunger.gui.Theme;

import java.util.List;

/**
 * Inventar profillarini tahrirlash: tepada profillar, o'rtada inventar. Slotga o'ng tugma - bo'lim tanlash, chap
 * tugma - itemlar tartibi, sudrash - boshqa slotga ko'chirish.
 */
public class OrderScreen extends Screen {
    private static final int W = 300, CELL = 20;

    private final Screen parent;
    private final KeyCapture capture = new KeyCapture();
    private TextFieldWidget name;
    /** Bo'lim menyusi qaysi slot uchun ochiq (-1 = yopiq). */
    private int menuSlot = -1, menuX, menuY;
    private int dragSlot = -1;
    private double pressX, pressY;
    private boolean dragging = false, templates = false, confirmDelete = false;

    public OrderScreen(Screen parent) {
        super(Text.literal("Auto Order"));
        this.parent = parent;
    }

    private static OrderConfig cfg() { return OrderConfig.get(); }

    private Profile profile() {
        OrderConfig c = cfg();
        c.current = Math.max(0, Math.min(c.current, c.profiles.size() - 1));
        return c.profiles.get(c.current);
    }

    private int x0() { return (width - W) / 2; }

    private int y0() { return Math.max(4, height / 2 - 116); }

    @Override
    protected void init() {
        name = new TextFieldWidget(textRenderer, x0() + 8, y0() + 42, 108, 16, Text.literal(Lang.t("Nomi")));
        name.setMaxLength(20);
        name.setText(profile().name);
        name.setChangedListener(s -> profile().name = s);
        addDrawableChild(name);
    }

    private void select(int i) {
        cfg().current = i;
        menuSlot = -1;
        templates = confirmDelete = false;
        capture.cancel();
        name.setText(profile().name);
    }

    // ------------------------------------------------------------ joylashuv
    private int slotX(int i) {
        int x = x0() + 60;
        if (i >= 36 && i < 40) return x + (39 - i) * CELL;
        if (i == 40) return x + 5 * CELL;
        return x + i % 9 * CELL;
    }

    private int slotY(int i) {
        int y = y0() + 88;
        if (i >= 36) return y;
        return i < 9 ? y + 26 + 3 * CELL + 4 : y + 26 + (i / 9 - 1) * CELL;
    }

    private int slotAt(double mx, double my) {
        for (int i = 0; i <= 40; i++) if (inside(mx, my, slotX(i), slotY(i), CELL, CELL)) return i;
        return -1;
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private double mx() { return client.mouse.getScaledX(client.getWindow()); }

    private double my() { return client.mouse.getScaledY(client.getWindow()); }

    private int tabW() { return Math.min(90, (W - 16 - 18) / cfg().profiles.size()); }

    /** Tugmalar qatori: {x, kenglik}. */
    private int[] button(int i) {
        return switch (i) {
            case 0 -> new int[] {x0() + 122, 170};              // tugma tanlash
            case 1 -> new int[] {x0() + 8, 90};                 // hozirgi inventardan
            case 2 -> new int[] {x0() + 101, 62};               // tayyor shablon
            case 3 -> new int[] {x0() + 166, 62};               // sinab ko'rish
            default -> new int[] {x0() + 231, 61};              // o'chirish
        };
    }

    private int buttonY(int i) { return y0() + (i == 0 ? 42 : 62); }

    // ------------------------------------------------------------ chizish
    static ItemStack icon(Rule r, int slot) {
        Item[] worn = {Items.DIAMOND_BOOTS, Items.DIAMOND_LEGGINGS, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_HELMET};
        Item it = r.items.isEmpty() ? slot >= 36 && slot < 40 && r.kind() == ItemKind.ARMOR ? worn[slot - 36] : r.kind().icon : Registries.ITEM.get(Identifier.of(r.items.get(0)));
        return new ItemStack(it);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int x = x0(), y = y0();
        Profile pr = profile();
        ctx.fill(x, y, x + W, y + 18, Theme.accent());
        ctx.drawTextWithShadow(textRenderer, Lang.t("‹ Orqaga"), x + 6, y + 5, Theme.TEXT);
        ctx.drawCenteredTextWithShadow(textRenderer, title, x + W / 2, y + 5, Theme.TEXT);
        ctx.fill(x, y + 18, x + W, y + 206, 0xF0141418);

        // profillar
        List<Profile> list = cfg().profiles;
        for (int i = 0; i < list.size(); i++) {
            int tx = x + 8 + i * tabW();
            boolean on = i == cfg().current;
            ctx.fill(tx, y + 22, tx + tabW() - 2, y + 37, on ? Theme.accent() : Theme.WIDGET_BG);
            String s = textRenderer.trimToWidth((i + 1) + " " + list.get(i).name, tabW() - 5);
            ctx.drawTextWithShadow(textRenderer, s, tx + 3, y + 26, on ? Theme.TEXT : Theme.TEXT_OFF);
        }
        if (list.size() < OrderConfig.MAX_PROFILES) drawButton(ctx, x + 8 + list.size() * tabW(), y + 22, 15, 15, "+", false, mouseX, mouseY);

        var kb = AutoOrderClient.KEYS[cfg().current];
        String key = capture.active() ? capture.text() : kb.isUnbound() ? Lang.t("Yo'q") : kb.getBoundKeyLocalizedText().getString();
        drawButton(ctx, 0, Lang.t("Tugma: ") + key, capture.active(), mouseX, mouseY);
        drawButton(ctx, 1, Lang.t("Hozirgi inventar"), false, mouseX, mouseY);
        drawButton(ctx, 2, Lang.t("Shablon"), templates, mouseX, mouseY);
        drawButton(ctx, 3, Lang.t("Sinash"), false, mouseX, mouseY);
        drawButton(ctx, 4, Lang.t(confirmDelete ? "Aniqmi?" : "O'chirish"), confirmDelete, mouseX, mouseY);

        int hovered = menuSlot >= 0 || templates ? -1 : slotAt(mouseX, mouseY);
        for (int i = 0; i <= 40; i++) {
            int sx = slotX(i), sy = slotY(i);
            Rule r = pr.slots.get(i);
            ctx.fill(sx, sy, sx + CELL - 1, sy + CELL - 1, i == menuSlot ? Theme.accent() : 0xFF3A3A44);
            ctx.fill(sx + 1, sy + 1, sx + CELL - 2, sy + CELL - 2, r != null ? 0xFF26262E : 0xFF1A1A20);
            if (r != null && !(dragging && i == dragSlot)) drawRule(ctx, r, i, sx + 1, sy + 1);
            if (i == hovered) ctx.fill(sx + 1, sy + 1, sx + CELL - 2, sy + CELL - 2, 0x40FFFFFF);
        }
        ctx.drawTextWithShadow(textRenderer, Lang.t("Zirh"), x + 8, slotY(39) + 6, Theme.TEXT_DIM);
        ctx.drawTextWithShadow(textRenderer, Lang.t("chap qo'l"), slotX(40) + CELL + 4, slotY(40) + 6, Theme.TEXT_DIM);
        ctx.drawTextWithShadow(textRenderer, Lang.t("Inventar"), x + 8, slotY(9) + 26, Theme.TEXT_DIM);
        ctx.drawTextWithShadow(textRenderer, "Hotbar", x + 8, slotY(0) + 6, Theme.TEXT_DIM);

        String hint = Lang.t("O'ng tugma - bo'lim tanlash  •  Chap - tartib  •  Sudrash - ko'chirish");
        if (capture.active()) hint = Lang.t("§eTugma(lar)ni bosing, masalan Shift+1 §7• Esc - bekor, Backspace - o'chirish");
        else if (hovered >= 0 && pr.slots.get(hovered) != null) hint = describe(pr.slots.get(hovered));
        else if (inside(mouseX, mouseY, button(1)[0], buttonY(1), button(1)[1], 16)) hint = Lang.t("Inventaringiz hozir qanday tursa, shu profilga yoziladi");
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(hint, width - 8)), width / 2, y + 210, Theme.TEXT_OFF);

        super.render(ctx, mouseX, mouseY, delta);
        ctx.createNewRootLayer();
        if (dragging && dragSlot >= 0 && pr.slots.get(dragSlot) != null) ctx.drawItem(icon(pr.slots.get(dragSlot), dragSlot), mouseX - 8, mouseY - 8);
        if (menuSlot >= 0) drawMenu(ctx, mouseX, mouseY);
        if (templates) {
            int bx = button(2)[0], by = buttonY(2) + 17;
            for (int i = 0; i < Templates.NAMES.length; i++) {
                drawButton(ctx, bx, by + i * 16, 90, 15, Templates.NAMES[i], false, mouseX, mouseY);
            }
        }
    }

    private void drawRule(DrawContext ctx, Rule r, int slot, int x, int y) {
        ctx.drawItem(icon(r, slot), x + 1, y + 1);
        // nechta variant: "3" - uchta item tartib bilan, "*" - butun bo'lim
        String n = r.items.isEmpty() ? "*" : r.items.size() > 1 ? "" + r.items.size() : "";
        ctx.createNewRootLayer();
        ctx.drawTextWithShadow(textRenderer, n, x + 18 - textRenderer.getWidth(n), y + 10, r.items.isEmpty() ? 0xFFFFDD55 : Theme.TEXT);
    }

    private static String describe(Rule r) {
        if (r.items.isEmpty()) return "§f" + Lang.t(r.kind().title) + Lang.t(" §7- eng yaxshisi o'zi tanlanadi");
        StringBuilder sb = new StringBuilder("§f");
        for (String id : r.items) {
            sb.append(sb.length() > 2 ? " §7> §f" : "").append(Registries.ITEM.get(Identifier.of(id)).getName().getString());
        }
        return sb.toString();
    }

    private void drawButton(DrawContext ctx, int i, String s, boolean on, int mouseX, int mouseY) {
        drawButton(ctx, button(i)[0], buttonY(i), button(i)[1], 16, s, on, mouseX, mouseY);
    }

    private void drawButton(DrawContext ctx, int x, int y, int w, int h, String s, boolean on, int mouseX, int mouseY) {
        boolean hover = inside(mouseX, mouseY, x, y, w, h);
        ctx.fill(x, y, x + w, y + h, on || hover ? Theme.accent() : Theme.WIDGET_BG);
        ctx.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(s, w - 4), x + w / 2, y + (h - 8) / 2, Theme.TEXT);
    }

    // ---- bo'lim menyusi: 2 ustun, oxirida "Bo'shatish"
    private static final int MENU_W = 96, MENU_H = 18;

    private int menuRows() { return (ItemKind.values().length + 2) / 2; }

    private void openMenu(int slot) {
        menuSlot = slot;
        menuX = Math.min(slotX(slot) + CELL, width - MENU_W * 2 - 4);
        menuY = Math.min(slotY(slot), height - menuRows() * MENU_H - 4);
    }

    private int menuAt(double mx, double my) {
        if (!inside(mx, my, menuX, menuY, MENU_W * 2, menuRows() * MENU_H)) return -1;
        int i = (int) ((my - menuY) / MENU_H) * 2 + (int) ((mx - menuX) / MENU_W);
        return i <= ItemKind.values().length ? i : -1;
    }

    private void drawMenu(DrawContext ctx, int mouseX, int mouseY) {
        ctx.fill(menuX - 1, menuY - 1, menuX + MENU_W * 2 + 1, menuY + menuRows() * MENU_H + 1, Theme.accent());
        ctx.fill(menuX, menuY, menuX + MENU_W * 2, menuY + menuRows() * MENU_H, 0xFF141418);
        int hover = menuAt(mouseX, mouseY);
        for (int i = 0; i <= ItemKind.values().length; i++) {
            int x = menuX + i % 2 * MENU_W, y = menuY + i / 2 * MENU_H;
            if (i == hover) ctx.fill(x, y, x + MENU_W, y + MENU_H, Theme.accent(0x90));
            boolean clear = i == ItemKind.values().length;
            ctx.drawItem(new ItemStack(clear ? Items.BARRIER : ItemKind.values()[i].icon), x + 1, y + 1);
            ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(Lang.t(clear ? "Bo'shatish" : ItemKind.values()[i].title), MENU_W - 21),
                    x + 20, y + 5, Theme.TEXT);
        }
    }

    // ------------------------------------------------------------ bosish
    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = mx(), my = my();
        int b = click.button(), x = x0(), y = y0();
        if (capture.mousePressed(b)) return true;
        if (menuSlot >= 0) {
            int i = menuAt(mx, my), slot = menuSlot;
            menuSlot = -1;
            if (i == ItemKind.values().length) profile().slots.remove(slot);
            else if (i >= 0) {
                ItemKind k = ItemKind.values()[i];
                Rule r = profile().slots.get(slot);
                if (r == null || r.kind() != k) {
                    r = new Rule(k);
                    profile().slots.put(slot, r);
                }
                client.setScreen(new OrderPickScreen(r, this));
            }
            OrderConfig.save();
            return true;
        }
        if (templates) {
            templates = false;
            int bx = button(2)[0], by = buttonY(2) + 17;
            for (int i = 0; i < Templates.NAMES.length; i++) {
                if (inside(mx, my, bx, by + i * 16, 90, 16)) {
                    profile().slots = Templates.create(i).slots;
                    OrderConfig.save();
                }
            }
            return true;
        }
        boolean sure = confirmDelete;
        confirmDelete = false;
        if (inside(mx, my, x, y, 60, 18)) {
            close();
            return true;
        }
        List<Profile> list = cfg().profiles;
        for (int i = 0; i < list.size(); i++) {
            if (inside(mx, my, x + 8 + i * tabW(), y + 22, tabW() - 2, 15)) {
                select(i);
                return true;
            }
        }
        if (list.size() < OrderConfig.MAX_PROFILES && inside(mx, my, x + 8 + list.size() * tabW(), y + 22, 15, 15)) {
            list.add(new Profile(Lang.t("Profil") + " " + (list.size() + 1)));
            select(list.size() - 1);
            return true;
        }
        for (int i = 0; i < 5; i++) {
            if (!inside(mx, my, button(i)[0], buttonY(i), button(i)[1], 16)) continue;
            switch (i) {
                case 0 -> capture.start(AutoOrderClient.KEYS[cfg().current]);
                case 1 -> fromInventory();
                case 2 -> templates = true;
                case 3 -> {
                    OrderConfig.save();
                    if (client.player != null) {
                        client.setScreen(null);
                        AutoOrderClient.CONTROLLER.start(profile());
                    }
                }
                default -> {
                    if (list.size() < 2) profile().slots.clear();   // oxirgisi - faqat tozalanadi
                    else if (!sure) confirmDelete = true;
                    else {
                        AutoOrderClient.deleteProfile(cfg().current);
                        select(Math.max(0, cfg().current - 1));
                    }
                }
            }
            return true;
        }
        int slot = slotAt(mx, my);
        if (slot >= 0) {
            if (b == 1) openMenu(slot);
            else if (b == 2) profile().slots.remove(slot);
            else {
                dragSlot = slot;
                pressX = mx;
                pressY = my;
            }
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    /** Hozir inventarda nima qayerda tursa - shu tartib profil bo'ladi. */
    private void fromInventory() {
        if (client.player == null) return;
        profile().slots.clear();
        for (int i = 0; i <= 40; i++) {
            ItemStack s = client.player.getInventory().getStack(i);
            if (s.isEmpty()) continue;
            Rule r = new Rule();
            for (ItemKind k : ItemKind.values()) {
                if (k.has(s.getItem())) {
                    r.kind = k.name();
                    break;
                }
            }
            r.items.add(Registries.ITEM.getId(s.getItem()).toString());
            profile().slots.put(i, r);
        }
        OrderConfig.save();
    }

    @Override
    public boolean mouseDragged(Click click, double dx, double dy) {
        if (dragSlot >= 0 && Math.hypot(mx() - pressX, my() - pressY) > 4) dragging = true;
        return dragSlot >= 0 || super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (capture.mouseReleased(click.button())) return true;
        if (dragSlot < 0) return super.mouseReleased(click);
        int from = dragSlot, to = slotAt(mx(), my());
        boolean moved = dragging;
        dragSlot = -1;
        dragging = false;
        Rule a = profile().slots.get(from);
        if (!moved) {
            if (a == null) openMenu(from);
            else client.setScreen(new OrderPickScreen(a, this));
        } else if (to >= 0 && to != from && a != null) {
            Rule b = profile().slots.remove(to);
            profile().slots.put(to, a);
            if (b == null) profile().slots.remove(from);
            else profile().slots.put(from, b);
            OrderConfig.save();
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        return capture.keyPressed(input) || super.keyPressed(input);
    }

    @Override
    public boolean keyReleased(KeyInput input) {
        return capture.keyReleased(input) || super.keyReleased(input);
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() {
        OrderConfig.save();
        client.setScreen(parent);
    }
}
