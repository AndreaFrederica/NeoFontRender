package neofontrender.client.gui;

import neofontrender.api.client.settings.NfrFeature;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class NfrFeatureDraftTest {
    @Test void firstLaunchIsPerInstanceAndSurvivesRestart(@TempDir Path root) {
        var setup = new NfrFirstRun(root);
        assertTrue(setup.needed());
        setup.markShown();
        assertFalse(new NfrFirstRun(root).needed());
        assertTrue(new NfrFirstRun(root.resolve("other")).needed());
    }

    @Test void skipAndRoundTripLeaveLiveValuesAlone() {
        var enabled = new AtomicBoolean(true);
        var draft = new NfrFeatureDraft();
        draft.add(List.of(toggle(enabled)), () -> fail("unchanged page saved"));
        var feature = draft.switches().getFirst();
        assertTrue(feature.read().get());
        feature.write().accept(false);
        assertFalse(feature.read().get());
        assertTrue(enabled.get());
        feature.write().accept(true);
        draft.apply();
        assertTrue(enabled.get());
    }

    @Test void commitsOnlyChangedPagesOnceAfterAllTheirValuesAreSet() {
        var first = new AtomicBoolean(true);
        var second = new AtomicBoolean(false);
        var saves = new AtomicInteger();
        var draft = new NfrFeatureDraft();
        draft.add(List.of(toggle(first), toggle(second)), () -> {
            assertFalse(first.get());
            assertTrue(second.get());
            saves.incrementAndGet();
        });
        draft.add(List.of(toggle(new AtomicBoolean())), () -> fail("unrelated page saved"));
        draft.switches().get(0).write().accept(false);
        draft.switches().get(1).write().accept(true);
        draft.apply();
        assertEquals(1, saves.get());
    }

    @Test void openingDetailsTransfersPendingChoicesWithoutSaving() {
        var value = new AtomicBoolean(true);
        var draft = new NfrFeatureDraft();
        var feature = draft.add(List.of(toggle(value)), () -> fail("opening settings saved the page")).getFirst();
        feature.write().accept(false);
        assertTrue(value.get());
        draft.editDetails();
        assertFalse(value.get());
    }

    private static NfrFeature toggle(AtomicBoolean value) {
        return new NfrFeature(NfrFeature.Group.HUD, "label", "help", value::get, value::set);
    }
}
