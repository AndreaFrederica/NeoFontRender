package neofontrender.addons.loading;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SpawnPreviewFadeTest {
    @Test void firstTileStartsFadeAndHandoffDoesNotRestartIt() {
        SpawnPreviewFade fade = new SpawnPreviewFade();
        SpawnPreview map = new SpawnPreview(0, 0, 1, "hybrid");
        assertEquals(0F, fade.opacity(map, 0, true));
        map.loaded(1);
        assertEquals(0F, fade.opacity(map, 1000000000L, true));
        assertEquals(.5F, fade.opacity(map, 1110000000L, true));
        assertEquals(1F, fade.opacity(map, 1300000000L, true));
        assertEquals(1F, fade.opacity(map, 1400000000L, false));
        assertEquals(.5F, fade.opacity(map, 1520000000L, false));
        assertEquals(0F, fade.opacity(map, 1640000000L, false));
        SpawnPreview next = new SpawnPreview(0, 0, 1, "terrain");
        next.loaded(1);
        assertEquals(0F, fade.opacity(next, 2000000000L, true));
    }

    @Test void fastLoadReversesAtCurrentOpacity() {
        SpawnPreviewFade fade = new SpawnPreviewFade();
        SpawnPreview map = new SpawnPreview(0, 0, 1, "status");
        map.loaded(0);
        assertEquals(0F, fade.opacity(map, 0, true));
        assertEquals(.5F, fade.opacity(map, 110000000, false));
        assertEquals(.25F, fade.opacity(map, 230000000, false));
    }
}
