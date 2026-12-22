package uz.waypoints;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import uz.spearlunger.Lang;
import uz.spearlunger.gui.Theme;
import uz.waypoints.WaypointsConfig.Point;

import java.util.List;

/** Shu serverdagi belgilar ro'yxati: ko'rsatish/yashirish, tahrirlash, o'chirish. */
public class WaypointsScreen extends Screen {
    private static final int ROW = 20, W = 320;

    private final Screen parent;
    private int scroll = 0;
    /** O'chirish ikki marta bosiladi - tasodifan ketib qolmasin. */
    private Point sure = null;

    public WaypointsScreen(Screen parent) {
        super(Text.literal("Waypoints"));
        this.parent = parent;
    }

    private int left() { return (width - Math.min(W, width - 10)) / 2; }

    private int right() { return width - left(); }

    private int rows() { return Math.max(1, (height - 80) / ROW); }

    @Override
    protected void init() {
        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("+ Shu joyni qo'shish")),
                b -> client.setScreen(new WaypointEditScreen(Waypoints.create(client), true, this))).dimensions(width / 2 - 75, height - 28, 150, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        if (client.player == null) return;
        List<Point> l = Waypoints.here(client);
        scroll = MathHelper.clamp(scroll, 0, Math.max(0, l.size() - rows()));
        ctx.drawCenteredTextWithShadow(textRenderer, "Waypoints §7(" + l.size() + ")", width / 2, 14, Theme.TEXT);
        ctx.fill(left(), 32, right(), 34 + Math.max(1, Math.min(rows(), l.size())) * ROW, Theme.PANEL_BG);
        if (l.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, Lang.t("Hali joy saqlanmagan"), width / 2, 39, Theme.TEXT_DIM);
        String dim = Waypoints.dim(client);
        for (int i = 0; i < rows() && scroll + i < l.size(); i++) {
            Point q = l.get(scroll + i);
            int y = 33 + i * ROW;
            if (mouseY >= y && mouseY < y + ROW && mouseX >= left() && mouseX < right()) ctx.fill(left(), y, right(), y + ROW, Theme.ROW_HOVER);
            int color = Waypoints.COLORS[Math.floorMod(q.color, Waypoints.COLORS.length)];
            ctx.fill(left() + 5, y + 5, left() + 15, y + 15, q.visible ? color : 0x50808080);
            int bx = right() - 98;
            String where = q.dim.equals(dim)
                    ? Math.round(Math.sqrt(client.player.squaredDistanceTo(q.x + 0.5, q.y, q.z + 0.5))) + " m" : q.dim.substring(q.dim.indexOf(':') + 1);
            String info = q.x + " " + q.y + " " + q.z + "  " + where;
            int iw = textRenderer.getWidth(info);
            ctx.drawTextWithShadow(textRenderer, info, bx - 6 - iw, y + 6, Theme.TEXT_DIM);
            ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(q.name, Math.max(20, bx - 14 - iw - left() - 20)), left() + 20, y + 6,
                    q.visible ? Theme.TEXT : Theme.TEXT_OFF);
            button(ctx, bx, y, Lang.t("Tahrir"), Theme.WIDGET_BG);
            button(ctx, bx + 48, y, Lang.t(sure == q ? "Aniqmi?" : "O'chirish"), sure == q ? 0xFFB02020 : Theme.WIDGET_BG);
        }
        ctx.drawCenteredTextWithShadow(textRenderer, Lang.t("Qatorni bosing - ko'rsatish/yashirish"), width / 2, height - 40, Theme.TEXT_DIM);
    }

    private void button(DrawContext ctx, int x, int y, String t, int bg) {
        ctx.fill(x, y + 2, x + 46, y + ROW - 2, bg);
        ctx.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(t, 44), x + 23, y + 6, Theme.TEXT);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        List<Point> l = Waypoints.here(client);
        int i = (int) Math.floor((click.y() - 33) / ROW);
        if (click.button() == 0 && i >= 0 && i < rows() && scroll + i < l.size() && click.x() >= left() && click.x() < right()) {
            Point q = l.get(scroll + i);
            double x = click.x() - (right() - 98);
            if (x >= 48) {
                if (sure == q) {
                    WaypointsConfig.get().points.remove(q);
                    WaypointsConfig.save();
                    sure = null;
                } else sure = q;
                return true;
            }
            sure = null;
            if (x >= 0) client.setScreen(new WaypointEditScreen(q, false, this));
            else {
                q.visible = !q.visible;
                WaypointsConfig.save();
            }
            return true;
        }
        sure = null;
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        scroll -= (int) Math.signum(vertical);
        return true;
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() { client.setScreen(parent); }
}
