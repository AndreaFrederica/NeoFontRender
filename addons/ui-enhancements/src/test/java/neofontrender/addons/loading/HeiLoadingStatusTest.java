package neofontrender.addons.loading;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HeiLoadingStatusTest {
    @Test void onlyHeiTasks() {
        assertFalse(HeiLoadingStatus.isHeiBar("Building terrain"));
        assertTrue(HeiLoadingStatus.isHeiBar("Registering item subtypes"));
        assertEquals("HEI: Plugins (2/7): example", HeiLoadingStatus.format("HEI: Plugins", "example", 2, 7));
        assertEquals("HEI", HeiLoadingStatus.format("HEI", null, 0, 0));
    }

    @Test void workerFallback() {
        StackTraceElement other = new StackTraceElement("other.Mod", "load", null, 1);
        StackTraceElement hei = new StackTraceElement("mezz.jei.startup.JeiStarter", "registerPlugins", null, 1);
        assertEquals("", HeiLoadingStatus.stage(new StackTraceElement[]{other}));
        assertEquals("JeiStarter.registerPlugins", HeiLoadingStatus.stage(new StackTraceElement[]{other, hei}));
    }
}
