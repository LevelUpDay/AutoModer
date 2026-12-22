package uz.waypoints;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import uz.spearlunger.Lang;
import uz.spearlunger.gui.Theme;
import uz.waypoints.WaypointsConfig.Point;

/** Belgi nomi, koordinatasi va rangi. Enter - saqlash, Esc - bekor. */
public class WaypointEditScreen extends Screen {
    private final Point point;
    private final boolean fresh;
    private final Screen parent;
    private final TextFieldWidget[] fields = new TextFieldWidget[4];
    private int color;

    public WaypointEditScreen(Point point, boolean fresh, Screen parent) {
        super(Text.literal(Lang.t(fresh ? "Yangi joy" : "Joyni tahrirlash")));
        this.point = point;
        this.fresh = fresh;
        this.parent = parent;
        this.color = point.color;
    }

    private int left() { return width / 2 - 100; }

    private int top() { return height / 2 - 50; }

    @Override
    protected void init() {
        String[] v = {point.name, "" + point.x, "" + point.y, "" + point.z};
        String[] label = {Lang.t("Nomi"), "X", "Y", "Z"};
        for (int i = 0; i < 4; i++) {
            String old = fields[i] == null ? v[i] : fields[i].getText();
            fields[i] = i == 0 ? new TextFieldWidget(textRenderer, left(), top(), 200, 20, Text.literal(label[i]))
                    : new TextFieldWidget(textRenderer, left() + (i - 1) * 68 + 10, top() + 28, 54, 18, Text.literal(label[i]));
            fields[i].setMaxLength(i == 0 ? 32 : 9);
            if (i > 0) fields[i].setTextPredicate(s -> s.matches("-?\\d*"));
            fields[i].setText(old);
            addDrawableChild(fields[i]);
        }
        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("Saqlash")), b -> save()).dimensions(left(), top() + 76, 98, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("Bekor qilish")), b -> close()).dimensions(left() + 102, top() + 76, 98, 20).build());
        setInitialFocus(fields[0]);
        fields[0].setSelectionStart(0);
        fields[0].setSelectionEnd(fields[0].getText().length());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, title, width / 2, top() - 16, Theme.TEXT);
        for (int i = 0; i < 3; i++) ctx.drawTextWithShadow(textRenderer, "XYZ".substring(i, i + 1), left() + i * 68 + 1, top() + 33, Theme.TEXT_DIM);
        for (int i = 0; i < Waypoints.COLORS.length; i++) {
            int x = left() + i * 25;
            if (i == color) ctx.fill(x - 2, top() + 52, x + 22, top() + 70, Theme.TEXT);
            ctx.fill(x, top() + 54, x + 20, top() + 68, Waypoints.COLORS[i]);
        }
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double x = click.x() - left(), y = click.y() - top();
        if (y >= 54 && y < 68 && x >= 0 && x < 200) {
            color = Math.min(Waypoints.COLORS.length - 1, (int) (x / 25));
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int code = input.getKeycode();
        if (code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        return super.keyPressed(input);
    }

    private static int number(String s, int old) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return old;
        }
    }

    private void save() {
        String name = fields[0].getText().trim();
        if (!name.isEmpty()) point.name = name;
        point.x = number(fields[1].getText(), point.x);
        point.y = number(fields[2].getText(), point.y);
        point.z = number(fields[3].getText(), point.z);
        point.color = color;
        if (fresh) WaypointsConfig.get().points.add(point);
        WaypointsConfig.save();
        close();
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() { client.setScreen(parent); }
}
