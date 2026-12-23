package neofontrender.addons.chat;

import org.junit.jupiter.api.Test;
import static neofontrender.addons.chat.ChatBackendPolicy.Action.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatBackendPolicyTest {
    @Test void switchesOnceAndReplacesStaleEmbeddedInstance() {
        assertEquals(INSTALL, ChatBackendPolicy.choose(true, false, true, false));
        assertEquals(INSTALL, ChatBackendPolicy.choose(true, false, false, true));
        assertEquals(KEEP, ChatBackendPolicy.choose(true, true, false, true));
        assertEquals(DETACH, ChatBackendPolicy.choose(false, true, false, true));
        assertEquals(KEEP, ChatBackendPolicy.choose(false, false, true, false));
    }

    @Test void leavesUnknownWrappersAloneInBothModes() {
        assertEquals(EXTERNAL, ChatBackendPolicy.choose(true, false, false, false));
        assertEquals(EXTERNAL, ChatBackendPolicy.choose(false, false, false, false));
    }
}
