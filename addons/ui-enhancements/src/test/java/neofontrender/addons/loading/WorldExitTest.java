package neofontrender.addons.loading;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorldExitTest {
    @Test void requiresAnActualUnload() {
        assertTrue(WorldLoadingRenderer.shouldExit(true, true, false));
        assertFalse(WorldLoadingRenderer.shouldExit(true, false, false));
        assertFalse(WorldLoadingRenderer.shouldExit(true, true, true));
        assertFalse(WorldLoadingRenderer.shouldExit(true, false, true));
        assertFalse(WorldLoadingRenderer.shouldExit(false, true, false));
    }
}
