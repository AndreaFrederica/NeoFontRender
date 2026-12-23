package neofontrender.addons.loading;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

class ExitSnapshotRequestTest {
    private final Object world = new Object();
    private final Object menu = new Object();
    private final BufferedImage frame = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
    private final ExitSnapshotRequest request = new ExitSnapshotRequest(world, menu, 0, "save", null);

    @Test
    void skippedFramesAndNestedPassesCannotConsumeRequest() {
        assertFalse(request.claimPass());
        assertTrue(request.beginFrame());
        assertFalse(request.claimPass());
        request.endFrame();
        assertTrue(request.beginFrame());
        request.enterPass(2);
        request.enterPass(2);
        assertFalse(request.claimPass());
        request.leavePass();
        assertTrue(request.claimPass());
        assertFalse(request.claimPass());
        request.complete(frame);
        request.endFrame();
        request.beginFrame();
        request.enterPass(2);
        assertFalse(request.claimPass());
        assertSame(frame, request.result("save", null));
        assertNull(request.result("other", null));
    }

    @Test
    void partialStereoAndFailedCopiesExpireWithoutFallback() {
        for (int i = 0; i < 3; i++) {
            assertTrue(request.beginFrame());
            request.enterPass(i);
            assertEquals(i == 2, request.claimPass());
            request.leavePass();
            request.endFrame();
        }
        assertFalse(request.beginFrame());
        assertNull(request.result("save", null));
    }

    @Test
    void reopeningMenuOrChangingWorldCannotReuseImage() {
        request.complete(frame);
        assertFalse(request.matches(world, new Object(), 0));
        assertFalse(request.matches(new Object(), menu, 0));
        assertFalse(request.matches(world, menu, 1));
        assertNull(new ExitSnapshotRequest(world, menu, 0, "save", null).result("save", null));
    }

    @Test
    void remoteAndLocalNamesAreIsolatedAndVersioned() {
        ExitSnapshotRequest remote = new ExitSnapshotRequest(world, menu, 0, null, "Host");
        remote.complete(frame);
        assertSame(frame, remote.result(null, "host"));
        assertNull(remote.result(null, "other"));
        assertNull(remote.result("Host", "Host"));
        assertNotEquals("last-exit.png", WorldLoadingSnapshotManager.SNAPSHOT_FILE);
        assertTrue(WorldLoadingSnapshotManager.serverSnapshotName("Host").endsWith("-last-exit-v2.png"));
    }
}
