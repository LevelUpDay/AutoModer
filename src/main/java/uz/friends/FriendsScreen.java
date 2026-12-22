package uz.friends;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;
import uz.spearlunger.Lang;
import uz.spearlunger.gui.Theme;

import java.util.List;

/** Do'stlar ro'yxati: nik yozib qo'shish va o'chirish. */
public class FriendsScreen extends Screen {
    private static final int ROW = 20, W = 220;

    private final Screen parent;
    private TextFieldWidget field;
    private int scroll = 0;

    public FriendsScreen(Screen parent) {
        super(Text.literal(Lang.t("Do'stlar")));
        this.parent = parent;
    }

    private int left() { return (width - W) / 2; }

    private int rows() { return Math.max(1, (height - 80) / ROW); }

    @Override
    protected void init() {
        String old = field == null ? "" : field.getText();
        field = new TextFieldWidget(textRenderer, left(), height - 30, W - 74, 20, Text.literal(Lang.t("Nik")));
        field.setMaxLength(32);
        field.setPlaceholder(Text.literal("§8" + Lang.t("Nik")));
        field.setText(old);
        addDrawableChild(field);
        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("Qo'shish")), b -> add()).dimensions(left() + W - 70, height - 30, 70, 20).build());
        setInitialFocus(field);
    }

    private void add() {
        String n = field.getText().trim();
        if (n.isEmpty()) return;
        Friends.add(n);
        field.setText("");
        scroll = Integer.MAX_VALUE / 2;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        List<String> l = FriendsConfig.get().names;
        scroll = MathHelper.clamp(scroll, 0, Math.max(0, l.size() - rows()));
        ctx.drawCenteredTextWithShadow(textRenderer, Lang.t("Do'stlar") + " §7(" + l.size() + ")", width / 2, 14, Theme.TEXT);
        ctx.fill(left(), 32, left() + W, 34 + Math.max(1, Math.min(rows(), l.size())) * ROW, Theme.PANEL_BG);
        if (l.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, Lang.t("Hali do'st yo'q"), width / 2, 39, Theme.TEXT_DIM);
        for (int i = 0; i < rows() && scroll + i < l.size(); i++) {
            int y = 33 + i * ROW;
            if (mouseY >= y && mouseY < y + ROW && mouseX >= left() && mouseX < left() + W) ctx.fill(left(), y, left() + W, y + ROW, Theme.ROW_HOVER);
            ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(l.get(scroll + i), W - 70), left() + 6, y + 6, Theme.TEXT);
            int bx = left() + W - 54;
            ctx.fill(bx, y + 2, bx + 50, y + ROW - 2, Theme.WIDGET_BG);
            ctx.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(Lang.t("O'chirish"), 48), bx + 25, y + 6, Theme.TEXT);
        }
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        List<String> l = FriendsConfig.get().names;
        int i = (int) Math.floor((click.y() - 33) / ROW);
        double x = click.x() - left() - W + 54;
        if (click.button() == 0 && i >= 0 && i < rows() && scroll + i < l.size() && x >= 0 && x < 50) {
            Friends.remove(l.get(scroll + i));
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_ENTER || input.key() == GLFW.GLFW_KEY_KP_ENTER) {
            add();
            return true;
        }
        return super.keyPressed(input);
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
