package neofontrender.core.font.awt;

import neofontrender.core.font.support.ShadowRenderSpec;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AwtShadowCompositionTest {
    @Test
    void composesColoredShadowsBelowAllForegroundRuns() {
        BufferedImage white = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        white.setRGB(0, 0, 0xFFFFFFFF);
        BufferedImage orange = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        orange.setRGB(0, 0, 0xFFFFAA00);
        var settings = ShadowRenderSpec.of(1, 0, 0, 0, "vanilla", 0.25F, "srgb", null, 1);
        var raster = AwtShadowComposition.compose(List.of(
                new AwtShadowComposition.Layer(orange, 0, 0, 0xFF2A2A00),
                new AwtShadowComposition.Layer(white, 1, 0, 0xFF3F3F3F)), 1, 1, settings);
        int[] pixels = raster.image().argb();
        assertEquals(0xFFFFAA00, pixels[0]);
        assertEquals(0xFFFFFFFF, pixels[1]);
        assertEquals(0xFF3F3F3F, pixels[2]);
    }
}
