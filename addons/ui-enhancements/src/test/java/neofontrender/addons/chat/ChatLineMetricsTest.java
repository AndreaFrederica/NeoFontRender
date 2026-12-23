package neofontrender.addons.chat;

import neofontrender.api.text.TextVisualBounds;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatLineMetricsTest {
    @Test void reservesInkOutsideBothEdgesWithoutApplyingBaselineTwice() {
        assertEquals(new ChatLineMetrics(0, 15), ChatLineMetrics.fit(9, 9, new TextVisualBounds(0, 3.344f, 100, 14.094f)));
        assertEquals(new ChatLineMetrics(2, 12), ChatLineMetrics.fit(9, 9, new TextVisualBounds(0, -1.2f, 100, 9.4f)));
        assertEquals(new ChatLineMetrics(0, 9), ChatLineMetrics.fit(9, 9, TextVisualBounds.EMPTY));
        assertEquals(new ChatLineMetrics(0, 20), ChatLineMetrics.fit(9, 19.5f, new TextVisualBounds(0, 2, 30, 12)));
    }

    @Test void tabCentersVisibleInkRatherThanNominalLine() {
        assertEquals(-1, ChatLineMetrics.centeredOrigin(14, 9, new TextVisualBounds(0, 3, 50, 13)));
        assertEquals(2, ChatLineMetrics.centeredOrigin(14, 9, TextVisualBounds.EMPTY));
    }
}
