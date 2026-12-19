package neofontrender.addons.controls;

import net.minecraftforge.client.settings.KeyModifier;
import org.lwjgl.input.Keyboard;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure geometry and key-code layout for the full ANSI 104-key keyboard plus 5 mouse buttons.
 * Coordinates are expressed in standard 1u key units and projected to screen pixels on demand.
 */
final class VisualKeyboardLayout {
    static final int MOUSE_LEFT = -100;
    static final int MOUSE_RIGHT = -99;
    static final int MOUSE_MIDDLE = -98;
    static final int MOUSE_BUTTON_4 = -97;
    static final int MOUSE_BUTTON_5 = -96;

    static final float TOTAL_UNITS_W = 25.9F;
    static final float TOTAL_UNITS_H = 6.35F;

    private static final List<KeySpec> ALL_KEYS;
    private static final Map<Integer, KeySpec> BY_KEY_CODE;

    static {
        List<KeySpec> list = new ArrayList<>(109);
        // Row 0: Function row (y = 0.0)
        add(list, Keyboard.KEY_ESCAPE, "Esc", 0.0F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F1, "F1", 2.0F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F2, "F2", 3.0F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F3, "F3", 4.0F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F4, "F4", 5.0F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F5, "F5", 6.5F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F6, "F6", 7.5F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F7, "F7", 8.5F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F8, "F8", 9.5F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F9, "F9", 11.0F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F10, "F10", 12.0F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F11, "F11", 13.0F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F12, "F12", 14.0F, 0.0F, 1.0F, 1.0F);

        // Row 1: Number row (y = 1.35)
        float r1 = 1.35F;
        add(list, Keyboard.KEY_GRAVE, "`", 0.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_1, "1", 1.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_2, "2", 2.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_3, "3", 3.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_4, "4", 4.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_5, "5", 5.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_6, "6", 6.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_7, "7", 7.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_8, "8", 8.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_9, "9", 9.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_0, "0", 10.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_MINUS, "-", 11.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_EQUALS, "=", 12.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_BACK, "Bksp", 13.0F, r1, 2.0F, 1.0F);

        // Row 2: QWERTY row (y = 2.35)
        float r2 = 2.35F;
        add(list, Keyboard.KEY_TAB, "Tab", 0.0F, r2, 1.5F, 1.0F);
        add(list, Keyboard.KEY_Q, "Q", 1.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_W, "W", 2.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_E, "E", 3.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_R, "R", 4.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_T, "T", 5.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_Y, "Y", 6.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_U, "U", 7.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_I, "I", 8.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_O, "O", 9.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_P, "P", 10.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_LBRACKET, "[", 11.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_RBRACKET, "]", 12.5F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_BACKSLASH, "\\", 13.5F, r2, 1.5F, 1.0F);

        // Row 3: ASDF row (y = 3.35)
        float r3 = 3.35F;
        add(list, Keyboard.KEY_CAPITAL, "Caps", 0.0F, r3, 1.75F, 1.0F);
        add(list, Keyboard.KEY_A, "A", 1.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_S, "S", 2.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_D, "D", 3.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_F, "F", 4.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_G, "G", 5.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_H, "H", 6.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_J, "J", 7.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_K, "K", 8.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_L, "L", 9.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_SEMICOLON, ";", 10.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_APOSTROPHE, "'", 11.75F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_RETURN, "Enter", 12.75F, r3, 2.25F, 1.0F);

        // Row 4: ZXCV row (y = 4.35)
        float r4 = 4.35F;
        addMod(list, Keyboard.KEY_LSHIFT, "LShift", 0.0F, r4, 2.25F, 1.0F, KeyModifier.SHIFT);
        add(list, Keyboard.KEY_Z, "Z", 2.25F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_X, "X", 3.25F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_C, "C", 4.25F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_V, "V", 5.25F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_B, "B", 6.25F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_N, "N", 7.25F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_M, "M", 8.25F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_COMMA, ",", 9.25F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_PERIOD, ".", 10.25F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_SLASH, "/", 11.25F, r4, 1.0F, 1.0F);
        addMod(list, Keyboard.KEY_RSHIFT, "RShift", 12.25F, r4, 2.75F, 1.0F, KeyModifier.SHIFT);

        // Row 5: Bottom modifier row (y = 5.35)
        float r5 = 5.35F;
        addMod(list, Keyboard.KEY_LCONTROL, "LCtrl", 0.0F, r5, 1.25F, 1.0F, KeyModifier.CONTROL);
        add(list, Keyboard.KEY_LMETA, "Win", 1.25F, r5, 1.25F, 1.0F);
        addMod(list, Keyboard.KEY_LMENU, "LAlt", 2.5F, r5, 1.25F, 1.0F, KeyModifier.ALT);
        add(list, Keyboard.KEY_SPACE, "Space", 3.75F, r5, 6.25F, 1.0F);
        addMod(list, Keyboard.KEY_RMENU, "RAlt", 10.0F, r5, 1.25F, 1.0F, KeyModifier.ALT);
        add(list, Keyboard.KEY_RMETA, "RWin", 11.25F, r5, 1.25F, 1.0F);
        add(list, Keyboard.KEY_APPS, "Menu", 12.5F, r5, 1.25F, 1.0F);
        addMod(list, Keyboard.KEY_RCONTROL, "RCtrl", 13.75F, r5, 1.25F, 1.0F, KeyModifier.CONTROL);

        // Navigation & Arrow cluster (x = 15.4 .. 18.4)
        float navX = 15.4F;
        add(list, Keyboard.KEY_SYSRQ, "Prt", navX, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_SCROLL, "Scr", navX + 1.0F, 0.0F, 1.0F, 1.0F);
        add(list, Keyboard.KEY_PAUSE, "Pau", navX + 2.0F, 0.0F, 1.0F, 1.0F);

        add(list, Keyboard.KEY_INSERT, "Ins", navX, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_HOME, "Hom", navX + 1.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_PRIOR, "PgU", navX + 2.0F, r1, 1.0F, 1.0F);

        add(list, Keyboard.KEY_DELETE, "Del", navX, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_END, "End", navX + 1.0F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_NEXT, "PgD", navX + 2.0F, r2, 1.0F, 1.0F);

        add(list, Keyboard.KEY_UP, "↑", navX + 1.0F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_LEFT, "←", navX, r5, 1.0F, 1.0F);
        add(list, Keyboard.KEY_DOWN, "↓", navX + 1.0F, r5, 1.0F, 1.0F);
        add(list, Keyboard.KEY_RIGHT, "→", navX + 2.0F, r5, 1.0F, 1.0F);

        // Numpad cluster (x = 18.8 .. 22.8)
        float numX = 18.8F;
        add(list, Keyboard.KEY_NUMLOCK, "Num", numX, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_DIVIDE, "/", numX + 1.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_MULTIPLY, "*", numX + 2.0F, r1, 1.0F, 1.0F);
        add(list, Keyboard.KEY_SUBTRACT, "-", numX + 3.0F, r1, 1.0F, 1.0F);

        add(list, Keyboard.KEY_NUMPAD7, "7", numX, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_NUMPAD8, "8", numX + 1.0F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_NUMPAD9, "9", numX + 2.0F, r2, 1.0F, 1.0F);
        add(list, Keyboard.KEY_ADD, "+", numX + 3.0F, r2, 1.0F, 2.0F);

        add(list, Keyboard.KEY_NUMPAD4, "4", numX, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_NUMPAD5, "5", numX + 1.0F, r3, 1.0F, 1.0F);
        add(list, Keyboard.KEY_NUMPAD6, "6", numX + 2.0F, r3, 1.0F, 1.0F);

        add(list, Keyboard.KEY_NUMPAD1, "1", numX, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_NUMPAD2, "2", numX + 1.0F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_NUMPAD3, "3", numX + 2.0F, r4, 1.0F, 1.0F);
        add(list, Keyboard.KEY_NUMPADENTER, "Ent", numX + 3.0F, r4, 1.0F, 2.0F);

        add(list, Keyboard.KEY_NUMPAD0, "0", numX, r5, 2.0F, 1.0F);
        add(list, Keyboard.KEY_DECIMAL, ".", numX + 2.0F, r5, 1.0F, 1.0F);

        // Mouse cluster (x = 23.3 .. 25.9)
        float mouseX = 23.3F;
        addMouse(list, MOUSE_LEFT, "LMB", mouseX, r1, 1.25F, 1.85F);
        addMouse(list, MOUSE_RIGHT, "RMB", mouseX + 1.35F, r1, 1.25F, 1.85F);
        addMouse(list, MOUSE_MIDDLE, "MMB", mouseX, 3.30F, 2.60F, 0.95F);
        addMouse(list, MOUSE_BUTTON_4, "M4", mouseX, 4.35F, 2.60F, 0.95F);
        addMouse(list, MOUSE_BUTTON_5, "M5", mouseX, 5.40F, 2.60F, 0.95F);

        ALL_KEYS = Collections.unmodifiableList(list);
        Map<Integer, KeySpec> map = new HashMap<>(list.size() * 2);
        for (KeySpec spec : list) {
            map.put(spec.keyCode, spec);
        }
        BY_KEY_CODE = Collections.unmodifiableMap(map);
    }

    private VisualKeyboardLayout() {}

    static List<KeySpec> allKeys() {
        return ALL_KEYS;
    }

    @Nullable
    static KeySpec findByKeyCode(int keyCode) {
        return BY_KEY_CODE.get(keyCode);
    }

    static List<KeyRect> computeRects(int areaX, int areaY, int areaW, int areaH) {
        if (areaW <= 0 || areaH <= 0) {
            return Collections.emptyList();
        }
        float unit = Math.min(areaW / TOTAL_UNITS_W, areaH / TOTAL_UNITS_H);
        if (unit <= 1.0F) {
            return Collections.emptyList();
        }
        float usedW = TOTAL_UNITS_W * unit;
        float usedH = TOTAL_UNITS_H * unit;
        float originX = areaX + (areaW - usedW) * 0.5F;
        float originY = areaY + (areaH - usedH) * 0.5F;
        int gap = unit >= 16.0F ? 2 : 1;

        List<KeyRect> rects = new ArrayList<>(ALL_KEYS.size());
        for (KeySpec spec : ALL_KEYS) {
            int x1 = Math.round(originX + spec.x * unit);
            int y1 = Math.round(originY + spec.y * unit);
            int x2 = Math.round(originX + (spec.x + spec.w) * unit) - gap;
            int y2 = Math.round(originY + (spec.y + spec.h) * unit) - gap;
            int rw = Math.max(4, x2 - x1);
            int rh = Math.max(4, y2 - y1);
            rects.add(new KeyRect(spec, x1, y1, rw, rh));
        }
        return rects;
    }

    @Nullable
    static KeyRect hitTest(List<KeyRect> rects, int x, int y) {
        for (KeyRect rect : rects) {
            if (rect.contains(x, y)) {
                return rect;
            }
        }
        return null;
    }

    private static void add(List<KeySpec> list, int keyCode, String label,
                            float x, float y, float w, float h) {
        list.add(new KeySpec(keyCode, label, x, y, w, h, false, null));
    }

    private static void addMod(List<KeySpec> list, int keyCode, String label,
                               float x, float y, float w, float h, KeyModifier modifier) {
        list.add(new KeySpec(keyCode, label, x, y, w, h, false, modifier));
    }

    private static void addMouse(List<KeySpec> list, int keyCode, String label,
                                 float x, float y, float w, float h) {
        list.add(new KeySpec(keyCode, label, x, y, w, h, true, null));
    }

    static final class KeySpec {
        final int keyCode;
        final String label;
        final float x;
        final float y;
        final float w;
        final float h;
        final boolean mouse;
        @Nullable
        final KeyModifier modifier;

        KeySpec(int keyCode, String label, float x, float y, float w, float h,
                boolean mouse, @Nullable KeyModifier modifier) {
            this.keyCode = keyCode;
            this.label = label;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.mouse = mouse;
            this.modifier = modifier;
        }
    }

    static final class KeyRect {
        final KeySpec spec;
        final int x;
        final int y;
        final int w;
        final int h;

        KeyRect(KeySpec spec, int x, int y, int w, int h) {
            this.spec = spec;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        boolean contains(int px, int py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }
}
