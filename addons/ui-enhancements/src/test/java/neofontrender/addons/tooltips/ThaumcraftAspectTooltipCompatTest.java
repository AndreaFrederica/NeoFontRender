package neofontrender.addons.tooltips;

import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.fail;

class ThaumcraftAspectTooltipCompatTest {
    @Test
    void cachesEmptyResultsAcrossDifferentItemsAndKeepsAnIndependentTag() {
        ThaumcraftAspectTooltipCompat.ChartCache cache = new ThaumcraftAspectTooltipCompat.ChartCache();
        NBTTagCompound stack = new NBTTagCompound();
        stack.setString("id", "example:first");
        NBTTagCompound original = stack.copy();
        List<ThaumcraftAspectTooltipCompat.Entry> empty = List.of();

        assertSame(empty, cache.getOrLoad(stack, () -> empty));
        stack.setString("id", "example:second");
        assertSame(empty, cache.getOrLoad(stack, () -> empty));
        assertSame(empty, cache.getOrLoad(original, () -> fail("empty result was lost")));
    }

    @Test
    void retriesAnUnavailableLookup() {
        ThaumcraftAspectTooltipCompat.ChartCache cache = new ThaumcraftAspectTooltipCompat.ChartCache();
        NBTTagCompound stack = new NBTTagCompound();
        List<ThaumcraftAspectTooltipCompat.Entry> empty = List.of();

        assertNull(cache.getOrLoad(stack, () -> null));
        assertSame(empty, cache.getOrLoad(stack, () -> empty));
    }

    @Test
    void sixRealAspectsOccupyOneExplicitVisualRow() {
        assertArrayEquals(new int[]{108, 18},
                ThaumcraftAspectTooltipCompat.dimensionsFor(6, 240));
    }

    @Test
    void visualBlockWrapsByAvailablePixelWidth() {
        assertArrayEquals(new int[]{54, 36},
                ThaumcraftAspectTooltipCompat.dimensionsFor(6, 70));
        assertArrayEquals(new int[]{18, 108},
                ThaumcraftAspectTooltipCompat.dimensionsFor(6, 17));
    }

    @Test
    void guiScaleNeverChangesLogicalAspectDimensions() {
        int[] logical = ThaumcraftAspectTooltipCompat.dimensionsFor(6, 240);
        for (int guiScale = 1; guiScale <= 4; guiScale++) {
            assertArrayEquals(new int[]{108 * guiScale, 18 * guiScale},
                    new int[]{logical[0] * guiScale, logical[1] * guiScale});
        }
    }

    @Test
    void emptyAspectDataCreatesNoVisualBlock() {
        assertArrayEquals(new int[]{0, 0},
                ThaumcraftAspectTooltipCompat.dimensionsFor(0, 240));
    }
}
