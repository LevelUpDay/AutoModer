package uz.autoorder;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import uz.autoorder.OrderConfig.Rule;
import uz.spearlunger.Lang;
import uz.spearlunger.gui.Theme;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Bitta slot uchun itemlar: pastdan bosib ketma-ket tanlanadi, tepadagi qatorda sudrab tartibi o'zgartiriladi. */
public class OrderPickScreen extends Screen {
    private static final int CELL = 20;

    private final Rule rule;
    private final Screen parent;
    private TextFieldWidget search;
    private List<Item> shown = new ArrayList<>();
    private int gridX, gridY, cols, rows, drag = -1;
    private double scroll = 0, rowScroll = 0;

    public OrderPickScreen(Rule rule, Screen parent) {
        super(Text.literal(Lang.t(rule.kind().title)));
        this.rule = rule;
        this.parent = parent;
    }

    @Override
    protected void init() {
        cols = Math.min(width - 20, 360) / CELL;
        gridX = (width - cols * CELL) / 2;
        gridY = 78;
        rows = Math.max(1, (height - gridY - 22) / CELL);
        search = new TextFieldWidget(textRenderer, gridX, 58, 150, 16, Text.literal(Lang.t("Qidirish")));
        search.setPlaceholder(Text.literal(Lang.t("§7Qidirish...")));
        search.setChangedListener(s -> scroll = 0);
        addDrawableChild(search);
        // shaxsiy statistika (Statistics oynasidagidek) - ko'p ishlatganlaringiz boshida turadi
        if (client.getNetworkHandler() != null) {
            client.getNetworkHandler().sendPacket(new ClientStatusC2SPacket(ClientStatusC2SPacket.Mode.REQUEST_STATS));
        }
    }

    private double mx() { return client.mouse.getScaledX(client.getWindow()); }

    private double my() { return client.mouse.getScaledY(client.getWindow()); }

    private static Item item(String id) { return Registries.ITEM.get(Identifier.of(id)); }

    private int maxScroll() { return Math.max(0, (shown.size() + cols - 1) / cols - rows); }

    private int rowX(int i) { return gridX + (i - (int) rowScroll) * CELL; }

    /** Tanlanganlar qatorida sichqoncha ostidagi o'rin (-1 = tashqarida). */
    private int rowAt(double mx, double my) {
        if (my < 32 || my >= 54 || mx < gridX || mx >= gridX + cols * CELL) return -1;
        return (int) ((mx - gridX) / CELL) + (int) rowScroll;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        String q = search.getText().toLowerCase(Locale.ROOT).trim();
        shown = new ArrayList<>();
        for (Item it : rule.kind().sorted()) {
            if (q.isEmpty() || Registries.ITEM.getId(it).getPath().contains(q)
                    || it.getName().getString().toLowerCase(Locale.ROOT).contains(q)) shown.add(it);
        }
        scroll = MathHelper.clamp(scroll, 0, maxScroll());
        rowScroll = MathHelper.clamp(rowScroll, 0, Math.max(0, rule.items.size() - cols));
        ctx.fill(gridX - 6, 4, gridX + cols * CELL + 6, gridY + rows * CELL + 4, 0xF0141418);
        ctx.fill(gridX - 6, 4, gridX + cols * CELL + 6, 20, Theme.accent());
        ctx.drawTextWithShadow(textRenderer, Lang.t("‹ Orqaga"), gridX, 8, Theme.TEXT);
        ctx.drawCenteredTextWithShadow(textRenderer, title, width / 2, 8, Theme.TEXT);
        String clear = Lang.t("Tozalash");
        ctx.drawTextWithShadow(textRenderer, clear, gridX + cols * CELL - textRenderer.getWidth(clear), 8, Theme.TEXT);

        String hint = null;
        ctx.fill(gridX, 32, gridX + cols * CELL, 54, 0xFF1F1F26);
        ctx.drawTextWithShadow(textRenderer, Lang.t(rule.items.isEmpty() ? "Hech narsa tanlanmagan - eng yaxshisi o'zi tanlanadi"
                : "Tartib (birinchisi eng ma'qul, sudrab almashtiring):"), gridX, 22, Theme.TEXT_OFF);
        int over = rowAt(mouseX, mouseY);
        ctx.enableScissor(gridX, 32, gridX + cols * CELL, 54);
        for (int i = 0; i < rule.items.size(); i++) {
            int x = rowX(i);
            boolean hover = over == i;
            if (hover || i == drag) ctx.fill(x, 32, x + CELL, 54, i == drag ? Theme.accent(0x90) : Theme.ROW_HOVER);
            ctx.drawItem(new ItemStack(item(rule.items.get(i))), x + 2, 35);
            ctx.createNewRootLayer();
            ctx.drawTextWithShadow(textRenderer, "" + (i + 1), x + 1, 45, Theme.TEXT);
            if (hover) hint = item(rule.items.get(i)).getName().getString() + Lang.t(" §7- sudrang yoki o'ng tugma: olib tashlash");
        }
        ctx.disableScissor();

        int start = (int) scroll * cols;
        for (int i = 0; i < rows * cols && start + i < shown.size(); i++) {
            Item it = shown.get(start + i);
            int cx = gridX + i % cols * CELL, cy = gridY + i / cols * CELL;
            int n = rule.items.indexOf(Registries.ITEM.getId(it).toString());
            if (n >= 0) ctx.fill(cx, cy, cx + CELL, cy + CELL, Theme.accent(0x90));
            if (mouseX >= cx && mouseX < cx + CELL && mouseY >= cy && mouseY < cy + CELL) {
                ctx.fill(cx, cy, cx + CELL, cy + CELL, Theme.ROW_HOVER);
                hint = it.getName().getString();
            }
            ctx.drawItem(new ItemStack(it), cx + 2, cy + 2);
            if (n >= 0) {
                ctx.createNewRootLayer();
                ctx.drawTextWithShadow(textRenderer, "" + (n + 1), cx + 1, cy + 11, Theme.TEXT);
            }
        }
        if (maxScroll() > 0) {
            int h = rows * CELL, bar = Math.max(12, h * rows / (rows + maxScroll())), y = gridY + (int) ((h - bar) * scroll / maxScroll());
            ctx.fill(gridX + cols * CELL + 2, y, gridX + cols * CELL + 4, y + bar, Theme.accent());
        }
        if (hint == null) hint = Lang.t("§7Ma'qul ko'rganingizni ketma-ket bosing  •  G'ildirak - aylantirish");
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(hint), width / 2, height - 14, Theme.TEXT);
        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = mx(), my = my();
        if (my < 20) {
            if (mx < gridX + 60) close();
            else if (mx > gridX + cols * CELL - 60) rule.items.clear();
            return true;
        }
        int r = rowAt(mx, my);
        if (r >= 0) {
            if (r < rule.items.size()) {
                if (click.button() == 1) rule.items.remove(r);
                else drag = r;
            }
            return true;
        }
        if (mx >= gridX && mx < gridX + cols * CELL && my >= gridY && my < gridY + rows * CELL) {
            int i = ((int) scroll + (int) ((my - gridY) / CELL)) * cols + (int) ((mx - gridX) / CELL);
            if (i < shown.size()) {
                String id = Registries.ITEM.getId(shown.get(i)).toString();
                if (!rule.items.remove(id)) rule.items.add(id);
            }
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double dx, double dy) {
        if (drag < 0) return super.mouseDragged(click, dx, dy);
        int to = MathHelper.clamp((int) Math.floor((mx() - gridX) / CELL) + (int) rowScroll, 0, rule.items.size() - 1);
        if (to != drag) {
            rule.items.add(to, rule.items.remove(drag));
            drag = to;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        drag = -1;
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (rowAt(mouseX, mouseY) >= 0) rowScroll -= Math.signum(vertical);
        else scroll = MathHelper.clamp(scroll - Math.signum(vertical), 0, maxScroll());
        return true;
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() {
        OrderConfig.save();
        client.setScreen(parent);
    }
}
