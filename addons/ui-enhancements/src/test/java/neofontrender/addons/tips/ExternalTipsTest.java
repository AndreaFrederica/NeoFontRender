package neofontrender.addons.tips;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExternalTipsTest {
    @Test void preservesTranslatedTextAndTitle() {
        Tip tip = Tip.fromExternal("100%#SPLIT#Title", 0);
        assertEquals("100%", tip.text());
        assertEquals("Title", tip.title());
    }

    @Test void plainAndEmpty() {
        assertEquals("plain", Tip.fromExternal("plain", 1).text());
        assertNull(Tip.fromExternal("  #SPLIT#unused", 2));
    }
}
