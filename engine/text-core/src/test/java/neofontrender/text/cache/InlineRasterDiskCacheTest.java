package neofontrender.text.cache;

import neofontrender.text.InlineRaster;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InlineRasterDiskCacheTest {
    @TempDir Path tempDir;

    @Test
    void roundTripsArgbPixelsAcrossInstances() {
        int[] pixels = {
                0x00000000, 0x80FF0000, 0xFF00FF00,
                0xC00000FF, 0xFFFFFFFF, 0x40123456
        };
        InlineRaster original = new InlineRaster(3, 2, pixels);
        InlineRasterDiskCache writer = new InlineRasterDiskCache(
                () -> tempDir, () -> true, () -> 1024L * 1024L);
        writer.write("formula:x^2", original);

        InlineRasterDiskCache reader = new InlineRasterDiskCache(
                () -> tempDir, () -> true, () -> 1024L * 1024L);
        InlineRaster restored = reader.read("formula:x^2");
        assertEquals(original, restored);
        assertEquals(1, reader.stats().fileCount());
        assertTrue(reader.stats().totalBytes() > 0L);
    }

    @Test
    void respectsEnabledFlag() {
        AtomicBoolean enabled = new AtomicBoolean(false);
        InlineRasterDiskCache cache = new InlineRasterDiskCache(
                () -> tempDir, enabled::get, () -> 1024L * 1024L);
        InlineRaster raster = new InlineRaster(2, 2, new int[]{1, 2, 3, 4});

        cache.write("disabled-key", raster);
        assertEquals(0, cache.stats().fileCount());
        assertNull(cache.read("disabled-key"));

        enabled.set(true);
        cache.write("enabled-key", raster);
        assertNotNull(cache.read("enabled-key"));

        enabled.set(false);
        assertNull(cache.read("enabled-key"));
    }

    @Test
    void evictsLeastRecentlyUsedEntriesWhenByteBudgetIsExceeded() throws Exception {
        AtomicLong budget = new AtomicLong(10L * 1024L * 1024L);
        InlineRasterDiskCache cache = new InlineRasterDiskCache(
                () -> tempDir, () -> true, budget::get);
        InlineRaster first = patternRaster(64, 64, 1);
        InlineRaster second = patternRaster(64, 64, 2);
        InlineRaster third = patternRaster(64, 64, 3);

        cache.write("k1", first);
        cache.write("k2", second);
        long twoEntryBytes = cache.stats().totalBytes();
        assertEquals(2, cache.stats().fileCount());

        // Set explicit timestamps so k1 is oldest, then read k1 to promote it above k2.
        for (Path file : Files.list(tempDir).toList()) {
            Files.setLastModifiedTime(file, FileTime.from(Instant.now().minusSeconds(120)));
        }
        assertNotNull(cache.read("k1"));

        // Budget allows roughly two entries, so writing k3 should evict k2 and keep k1 + k3.
        budget.set(twoEntryBytes);
        cache.write("k3", third);

        assertNotNull(cache.read("k1"));
        assertNull(cache.read("k2"));
        assertNotNull(cache.read("k3"));
        assertTrue(cache.stats().totalBytes() <= twoEntryBytes);
    }

    @Test
    void deletesCorruptCacheEntryOnReadAndClearsDirectory() throws Exception {
        InlineRasterDiskCache cache = new InlineRasterDiskCache(
                () -> tempDir, () -> true, () -> 1024L * 1024L);
        cache.write("valid", patternRaster(8, 8, 7));
        Path entry = Files.list(tempDir).findFirst().orElseThrow();
        Files.write(entry, "not-a-png".getBytes(StandardCharsets.UTF_8));

        assertNull(cache.read("valid"));
        assertEquals(0, cache.stats().fileCount());

        cache.write("another", patternRaster(8, 8, 9));
        assertEquals(1, cache.stats().fileCount());
        cache.clear();
        assertEquals(0, cache.stats().fileCount());
    }

    private static InlineRaster patternRaster(int width, int height, int seed) {
        int[] argb = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int r = (x * 13 + y * 7 + seed * 31) & 0xFF;
                int g = (x * 5 + y * 19 + seed * 17) & 0xFF;
                int b = (x * 23 + y * 3 + seed * 11) & 0xFF;
                argb[y * width + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return new InlineRaster(width, height, argb);
    }
}
