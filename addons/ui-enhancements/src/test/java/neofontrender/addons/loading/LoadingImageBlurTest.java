package neofontrender.addons.loading;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LoadingImageBlurTest {
    @Test void sharpensMonotonicallyAndClamps() {
        assertEquals(1.35F, LoadingImageBlur.spread(-1));
        float previous = LoadingImageBlur.spread(0);
        for (int i = 1; i <= 100; i++) {
            float level = LoadingImageBlur.spread(i / 100F);
            assertTrue(level < previous);
            previous = level;
        }
        assertEquals(0F, previous);
        assertEquals(0F, LoadingImageBlur.spread(2));
    }
}
