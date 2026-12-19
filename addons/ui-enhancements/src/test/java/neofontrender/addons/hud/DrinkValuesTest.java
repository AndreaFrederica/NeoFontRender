package neofontrender.addons.hud;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class DrinkValuesTest {
    @Test void capHydrationAtResultingWaterAndNeverApplyFoodMultiplier() {
        DrinkValues drink = new DrinkValues(3, 1.5F, 0);
        assertEquals(1.5F, drink.hydrationGain(10, 4));
        assertEquals(1, drink.waterGain(19));
        assertEquals(1, drink.hydrationGain(19, 19));
        assertEquals(0, drink.hydrationGain(20, 2));
        assertEquals(0, drink.waterGain(20));
        assertEquals(0, drink.hydrationGain(10, 14));
    }
}
