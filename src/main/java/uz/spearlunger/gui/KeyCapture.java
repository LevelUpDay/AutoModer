package uz.spearlunger.gui;

import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import uz.spearlunger.KeyCombo;

import java.util.ArrayList;
import java.util.List;

/** Tugma (yoki birga bosilgan bir nechta tugma) tanlash: hammasi bosiladi, birinchisi qo'yib yuborilganda saqlanadi. */
public final class KeyCapture {
    private static final int MAX = 4;

    private KeyBinding target = null;
    private final List<InputUtil.Key> keys = new ArrayList<>();

    public void start(KeyBinding kb) {
        target = kb;
        keys.clear();
    }

    public void cancel() { target = null; }

    public boolean active() { return target != null; }

    public boolean active(KeyBinding kb) { return target == kb && kb != null; }

    /** Hozircha bosilganlar: "Shift + ...". */
    public String text() {
        return keys.isEmpty() ? "..." : KeyCombo.name(keys) + " + ...";
    }

    /** true = bosish shu yerda ishlatildi. */
    public boolean keyPressed(KeyInput input) {
        if (target == null) return false;
        int code = input.getKeycode();
        if (code == GLFW.GLFW_KEY_ESCAPE) {
            cancel();
        } else if (keys.isEmpty() && (code == GLFW.GLFW_KEY_BACKSPACE || code == GLFW.GLFW_KEY_DELETE)) {
            KeyCombo.bind(target, List.of());
            cancel();
        } else {
            add(InputUtil.fromKeyCode(input));
        }
        return true;
    }

    public boolean keyReleased(KeyInput input) {
        return released(InputUtil.fromKeyCode(input));
    }

    /** Yolg'iz chap/o'ng tugma - bekor qilish (o'yinning asosiy tugmalari band bo'lib qolmasin); boshqalari bog'lanadi. */
    public boolean mousePressed(int button) {
        if (target == null) return false;
        if (button < 2 && keys.isEmpty()) cancel();
        else add(InputUtil.Type.MOUSE.createFromCode(button));
        return true;
    }

    public boolean mouseReleased(int button) {
        return released(InputUtil.Type.MOUSE.createFromCode(button));
    }

    private void add(InputUtil.Key k) {
        if (!keys.contains(k) && keys.size() < MAX) keys.add(k);
    }

    private boolean released(InputUtil.Key k) {
        if (target == null || !keys.contains(k)) return false;
        KeyCombo.bind(target, new ArrayList<>(keys));
        cancel();
        return true;
    }
}
