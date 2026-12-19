package neofontrender.client;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class TypeMetalTest {
    @Test void coreOnlyDoesNotClaimOtherModules() {
        TypeMetal core = new TypeMetal(false, false, true, id -> false);
        assertEquals(List.of("Pb"), core.active);
        assertEquals(" [Pb-82]", core.suffix);
        assertEquals(List.of("[Pb-82 // Plumbum] Typesetting & font rendering pipeline ready."), core.messages);
    }

    @Test void installedButDisabledRenderersStayDark() {
        TypeMetal table = new TypeMetal(true, false, false, id -> true);
        assertFalse(table.active.contains("W"));
        assertFalse(table.active.contains("Bi"));
        assertEquals(" [Pb-82 + Sb-51 :: Ac-89]", table.suffix);
        assertEquals(3, table.messages.size());
        assertFalse(table.messages.toString().contains("W-74"));
        assertFalse(table.messages.toString().contains("Bi-83"));
    }

    @Test void eitherActIdProducesOneSyncMessage() {
        for (String id : List.of("act", "actinium")) {
            TypeMetal table = new TypeMetal(true, true, true, Set.of(id, "vintagefix")::contains);
            assertEquals(List.of("Pb", "W", "Sb", "Bi", "Ac", "V"), table.active);
            assertTrue(table.messages.get(0).contains("W-74"));
            assertTrue(table.messages.get(1).contains("Bi-83"));
            assertEquals("[Pb-82 + Sb-51 :: Ac-89] Type-metal & UI polish synced with Ac/ACT.", table.messages.get(2));
        }
    }
}
