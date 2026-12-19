package neofontrender.addons.loading;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SpawnPreviewTest {
    @Test void negativeSpawnAndOutsideChunks() {
        SpawnPreview map = new SpawnPreview(-40, 22, 1, "hybrid");
        assertEquals(0, map.index(-52, 10));
        assertEquals(624, map.index(-28, 34));
        assertEquals(312, map.index(-40, 22));
        for (int x = -60; x <= 0; x++) for (int z = 0; z <= 50; z++) {
            map.add(map.index(x, z), null, 1);
        }
        assertEquals(625, map.count());
    }

    @Test void duplicateEventsAndLateLoadsDoNotChangeMap() {
        SpawnPreview map = new SpawnPreview(0, 0, 1, "terrain");
        map.add(42, new int[]{123}, 100);
        map.add(42, null, 200);
        map.close();
        map.add(43, null, 300);
        SpawnPreview.Tile[] snapshot = new SpawnPreview.Tile[625];
        map.copyTo(snapshot);
        assertEquals(1, map.count());
        assertEquals(123, snapshot[42].colors[0]);
        assertNull(snapshot[43]);
        assertEquals(0, new SpawnPreview(0, 0, 0, "status").count());
    }

    @Test void colorTransitionPreservesChannels() {
        assertEquals(0xff808080, SpawnPreview.mix(0xff00ff00, 0xffff00ff, .5F));
        assertEquals(0xff123456, SpawnPreview.mix(0xff123456, 0xffabcdef, 0));
        assertEquals(0xffabcdef, SpawnPreview.mix(0xff123456, 0xffabcdef, 1));
    }
    @Test void pixelsFollowCompletion() {
        SpawnPreviewRenderer renderer = new SpawnPreviewRenderer();
        for (int scale : new int[]{1, 2, 4}) {
            SpawnPreview map = new SpawnPreview(0, 0, scale, "hybrid");
            int[] pixels = new int[625 * scale * scale];
            map.loaded(624);
            renderer.rasterize(map, pixels, 0, 250);
            assertEquals(0xff607f9d, pixels[pixels.length - 1]);
            int[] colors = new int[scale * scale];
            colors[colors.length - 1] = 0xff3489bc;
            map.add(624, colors, 1);
            assertEquals(1, map.count());
            assertTrue(renderer.rasterize(map, pixels, 1, 250));
            assertEquals(0xffefba66, pixels[pixels.length - 1]);
            assertTrue(renderer.rasterize(map, pixels, 250000001L, 250));
            assertEquals(0xff3489bc, pixels[pixels.length - 1]);
            assertEquals(0xff171b22, pixels[0]);
            assertFalse(renderer.rasterize(map, pixels, 300000001L, 250));
        }
    }
}
