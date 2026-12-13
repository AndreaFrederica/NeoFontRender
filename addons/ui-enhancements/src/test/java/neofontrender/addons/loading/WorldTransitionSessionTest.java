package neofontrender.addons.loading;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static neofontrender.addons.loading.WorldTransitionSession.Phase.*;

class WorldTransitionSessionTest {
    @Test void repeatedHandoffDoesNotRestartTimeline() {
        WorldTransitionSession s = new WorldTransitionSession();
        s.move(SERVER, 1);
        s.move(HANDOFF, 2);
        s.move(HANDOFF, 3);
        assertEquals(2, s.started);
        s.move(RENDERER, 4);
        s.move(TERRAIN, 5);
        s.move(ENTER_FADE, 6);
        assertTrue(s.integrated);
        s.move(IDLE, 7);
        assertFalse(s.integrated);
        s.move(SAVING, 8);
        s.move(MENU_FADE, 9);
        assertFalse(s.integrated);
    }
    @Test void animationClampsAndSupportsDisabledDuration() {
        assertEquals(0F, WorldTransitionSession.ease(-1, 280));
        assertEquals(.5F, WorldTransitionSession.ease(140000000, 280));
        assertEquals(1F, WorldTransitionSession.ease(300000000, 280));
        assertEquals(1F, WorldTransitionSession.ease(0, 0));
    }
    @Test void gpuOnlyCaptureDoesNotRetryOrCreateDiskImage() {
        Object world = new Object(), menu = new Object();
        ExitSnapshotRequest request = new ExitSnapshotRequest(world, menu, 0, "save", null);
        assertTrue(request.beginFrame());
        request.enterPass(2);
        assertTrue(request.claimPass());
        request.complete(null, true);
        request.endFrame();
        assertTrue(request.beginFrame());
        request.enterPass(2);
        assertFalse(request.claimPass());
        assertNull(request.result("save", null));
    }
}
