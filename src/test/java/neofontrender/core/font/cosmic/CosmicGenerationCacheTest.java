package neofontrender.core.font.cosmic;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CosmicGenerationCacheTest {
    @Test
    void repeatedScanFitsWhenMatureGenerationHasSpareCapacity() {
        var cache = new CosmicTextRenderer.GenerationCache<Integer, Integer>();
        List<Integer> evicted = new ArrayList<>();
        for (int key = 0; key < 8; key++) {
            cache.put(key, key);
            cache.trim(8, evicted::add);
        }
        assertEquals(8, cache.size());
        for (int key = 0; key < 8; key++) assertEquals(key, cache.get(key));
        assertEquals(List.of(), evicted);
    }

    @Test
    void singleEntryLimitStillHoldsAfterPromotion() {
        var cache = new CosmicTextRenderer.GenerationCache<Integer, Integer>();
        List<Integer> evicted = new ArrayList<>();
        cache.put(1, 1);
        assertEquals(1, cache.get(1));
        cache.put(2, 2);
        cache.trim(1, evicted::add);
        assertEquals(1, cache.size());
        assertNull(cache.get(1));
        assertEquals(2, cache.get(2));
        assertEquals(List.of(1), evicted);
    }
}
