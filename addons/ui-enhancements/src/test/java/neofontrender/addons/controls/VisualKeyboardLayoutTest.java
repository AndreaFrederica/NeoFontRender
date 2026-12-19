package neofontrender.addons.controls;

import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisualKeyboardLayoutTest {
    @Test
    void layoutContainsFullAnsi104KeysAndFiveMouseButtonsWithUniqueCodes() {
        List<VisualKeyboardLayout.KeySpec> keys = VisualKeyboardLayout.allKeys();
        assertEquals(109, keys.size());

        Set<Integer> seenCodes = new HashSet<>();
        for (VisualKeyboardLayout.KeySpec spec : keys) {
            assertTrue(seenCodes.add(spec.keyCode), "Duplicate key code in layout: " + spec.keyCode);
        }

        assertNotNull(VisualKeyboardLayout.findByKeyCode(Keyboard.KEY_ESCAPE));
        assertNotNull(VisualKeyboardLayout.findByKeyCode(Keyboard.KEY_F12));
        assertNotNull(VisualKeyboardLayout.findByKeyCode(Keyboard.KEY_SPACE));
        assertNotNull(VisualKeyboardLayout.findByKeyCode(Keyboard.KEY_NUMPADENTER));
        assertNotNull(VisualKeyboardLayout.findByKeyCode(VisualKeyboardLayout.MOUSE_LEFT));
        assertNotNull(VisualKeyboardLayout.findByKeyCode(VisualKeyboardLayout.MOUSE_RIGHT));
        assertNotNull(VisualKeyboardLayout.findByKeyCode(VisualKeyboardLayout.MOUSE_MIDDLE));
        assertNotNull(VisualKeyboardLayout.findByKeyCode(VisualKeyboardLayout.MOUSE_BUTTON_4));
        assertNotNull(VisualKeyboardLayout.findByKeyCode(VisualKeyboardLayout.MOUSE_BUTTON_5));
    }

    @Test
    void computedRectsFitBoundsAndDoNotOverlap() {
        int areaX = 4;
        int areaY = 4;
        int areaW = 520;
        int areaH = 136;
        List<VisualKeyboardLayout.KeyRect> rects = VisualKeyboardLayout.computeRects(areaX, areaY, areaW, areaH);
        assertEquals(VisualKeyboardLayout.allKeys().size(), rects.size());

        for (int i = 0; i < rects.size(); i++) {
            VisualKeyboardLayout.KeyRect a = rects.get(i);
            assertTrue(a.x >= areaX, "Key left out of bounds: " + a.spec.label);
            assertTrue(a.y >= areaY, "Key top out of bounds: " + a.spec.label);
            assertTrue(a.x + a.w <= areaX + areaW, "Key right out of bounds: " + a.spec.label);
            assertTrue(a.y + a.h <= areaY + areaH, "Key bottom out of bounds: " + a.spec.label);

            for (int j = i + 1; j < rects.size(); j++) {
                VisualKeyboardLayout.KeyRect b = rects.get(j);
                boolean overlaps = a.x < b.x + b.w && a.x + a.w > b.x
                        && a.y < b.y + b.h && a.y + a.h > b.y;
                assertFalse(overlaps, "Overlapping keys: " + a.spec.label + " and " + b.spec.label);
            }
        }
    }

    @Test
    void hitTestResolvesKeyCenterAndHandlesEmptyArea() {
        assertTrue(VisualKeyboardLayout.computeRects(0, 0, 0, 100).isEmpty());
        assertTrue(VisualKeyboardLayout.computeRects(0, 0, 100, 0).isEmpty());

        List<VisualKeyboardLayout.KeyRect> rects = VisualKeyboardLayout.computeRects(0, 0, 520, 136);
        for (VisualKeyboardLayout.KeyRect rect : rects) {
            VisualKeyboardLayout.KeyRect hit = VisualKeyboardLayout.hitTest(
                    rects, rect.x + rect.w / 2, rect.y + rect.h / 2);
            assertSame(rect, hit);
        }
        assertNull(VisualKeyboardLayout.hitTest(rects, -5, -5));
    }
}
