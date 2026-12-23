package neofontrender.addons.hud;

import neofontrender.addons.nutrition.NutritionNetwork.Sample;
import neofontrender.addons.nutrition.NutritionNetwork.Update;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NutritionTest {
    @Test void debugFormatReplacesMaxExhaustionBeforeItsPrefix() {
        String original = NutritionOptions.waterFormat;
        try {
            NutritionOptions.waterFormat = "%t:%s %e/%eM";
            assertEquals("15:2.50 1.25/4.00", NutritionClient.stats("waterStats", 15, 2.5f, 1.25f, 4));
        } finally { NutritionOptions.waterFormat = original; }
    }
    @Test void sampleRoundTripAndInvalidValues() {
        var original = new Sample(43, 6.125f, 2.4375f, 0.875f);
        var buffer = Unpooled.buffer();
        try {
            new Update(original).toBytes(buffer);
            assertEquals(16, buffer.readableBytes());
            Update decoded = new Update();
            decoded.fromBytes(buffer);
            assertEquals(original, decoded.sample());
            assertTrue(decoded.sample().valid());
            assertFalse(buffer.isReadable());
        } finally { buffer.release(); }
        assertTrue(new Sample(0, 1, 2, -1).valid());
        assertFalse(new Sample(0, 1, Float.NaN, 0).valid());
        assertFalse(new Sample(0, Float.POSITIVE_INFINITY, 0, 0).valid());
        assertFalse(new Sample(0, 1, 2, -2).valid());
    }
    @Test void regenHandlesThresholdsExhaustionAndTinySaturation() {
        assertEquals(0, FoodValues.estimatedRegen(17, 12, 0, 4));
        assertEquals(1, FoodValues.estimatedRegen(18, 0, 0, 4));
        assertEquals(0, FoodValues.estimatedRegen(18, 0, 5, 4));
        assertEquals(0, FoodValues.estimatedRegen(20, Float.NaN, 0, 4));
        assertTrue(Float.isFinite(FoodValues.estimatedRegen(20, Float.MIN_VALUE, 0, 4)));
    }
    @Test void nutritionAndBarsAreIndependentAndCancelRestoresHiddenFlags() {
        boolean master = HudBarsConfig.enabled;
        var page = new NutritionSettingsPage().createSession();
        try {
            NutritionOptions.ENABLED.enabled = true;
            NutritionOptions.ICON_OVERLAYS.enabled = true;
            NutritionOptions.FOOD_TOOLTIP.enabled = true;
            NutritionOptions.FOOD_SHIFT.enabled = false;
            for (boolean bars : new boolean[]{true, false}) {
                HudBarsConfig.enabled = bars;
                assertTrue(NutritionOptions.tooltip(false));
                assertTrue(NutritionOptions.ICON_OVERLAYS.on());
                NutritionOptions.ENABLED.enabled = false;
                assertFalse(NutritionOptions.tooltip(false));
                assertFalse(NutritionOptions.ICON_OVERLAYS.on());
                assertEquals(bars, HudBarsConfig.enabled);
                NutritionOptions.ENABLED.enabled = true;
            }
            NutritionOptions.ENABLED.enabled = false;
            var disabled = new NutritionSettingsPage().createSession();
            NutritionOptions.ICON_OVERLAYS.enabled = false;
            disabled.cancel();
            assertTrue(NutritionOptions.ICON_OVERLAYS.enabled);
            assertFalse(NutritionOptions.ICON_OVERLAYS.on());
        } finally { page.cancel(); HudBarsConfig.enabled = master; }
    }

    @Test void innerOutlineIsOptInAndCancelRestoresIt() {
        assertFalse(NutritionOptions.BAR_INNER_OUTLINE.initial);
        var page = new NutritionSettingsPage().createSession();
        boolean original = NutritionOptions.BAR_INNER_OUTLINE.enabled;
        NutritionOptions.BAR_INNER_OUTLINE.enabled = !original;
        page.cancel();
        assertEquals(original, NutritionOptions.BAR_INNER_OUTLINE.enabled);
    }

    @Test void sharedPaletteTracksHudEditsAndRestoresCancelledPreviews() {
        var page = new NutritionSettingsPage().createSession();
        int food = HudBarsConfig.foodColor, sat = HudBarsConfig.saturationColor;
        int foodGain = NutritionOptions.foodPreviewColor, waterGain = NutritionOptions.waterPreviewColor;
        int danger = NutritionOptions.dangerColor;
        try {
            HudBarsConfig.foodColor = 0xFF123456;
            HudBarsConfig.saturationColor = 0xFFABCDEF;
            NutritionOptions.waterColor = 0xFF206090;
            NutritionOptions.hydrationColor = 0xFF00AAFF;
            NutritionOptions.dangerColor = 0xFFCC3322;
            NutritionOptions.foodPreviewColor = NutritionOptions.waterPreviewColor = 0;
            assertEquals(0xFF123456, NutritionOptions.primaryColor(false, false));
            assertEquals(0xFFABCDEF, NutritionOptions.accentColor(false));
            assertEquals(0xFF206090, NutritionOptions.primaryColor(true, false));
            assertEquals(0xFF00AAFF, NutritionOptions.accentColor(true));
            assertEquals(0xFFCC3322, NutritionOptions.primaryColor(false, true));
            assertEquals(0xFFCC3322, NutritionOptions.primaryColor(true, true));
        } finally {
            page.cancel();
            HudBarsConfig.foodColor = food;
            HudBarsConfig.saturationColor = sat;
        }
        assertEquals(foodGain, NutritionOptions.foodPreviewColor);
        assertEquals(waterGain, NutritionOptions.waterPreviewColor);
        assertEquals(danger, NutritionOptions.dangerColor);
    }
}
