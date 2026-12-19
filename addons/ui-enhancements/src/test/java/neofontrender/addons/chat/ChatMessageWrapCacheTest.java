package neofontrender.addons.chat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatMessageWrapCacheTest {
    @Test
    void replacingDuplicateHeadOnlyWrapsTheReplacementAndPreservesHistoryRows() {
        ChatMessageWrapCache<Source, Object> cache = new ChatMessageWrapCache<>();
        Source oldHead = new Source("warning [4x]");
        Source history = new Source("old clickable message");
        AtomicInteger wraps = new AtomicInteger();
        java.util.function.Function<Source, List<Object>> wrap = source -> {
            wraps.incrementAndGet();
            return List.of(new Object(), new Object());
        };
        List<Object> before = cache.update(List.of(oldHead, history), 4096, wrap);
        Source replacement = new Source("warning [5x]");
        List<Object> after = cache.update(List.of(replacement, history), 4096, wrap);
        assertEquals(3, wraps.get());
        assertNotSame(before.getFirst(), after.getFirst());
        assertSame(before.get(2), after.get(2));
        assertSame(before.get(3), after.get(3));
    }

    @Test
    void additionsDeletionsAndHistoryTrimmingReuseSurvivingMessages() {
        ChatMessageWrapCache<Source, Source> cache = new ChatMessageWrapCache<>();
        Source a = new Source("a"), b = new Source("b"), c = new Source("c");
        AtomicInteger wraps = new AtomicInteger();
        java.util.function.Function<Source, List<Source>> wrap = source -> {
            wraps.incrementAndGet();
            return List.of(source);
        };
        cache.update(List.of(b, c), 4096, wrap);
        assertEquals(List.of(a, b), cache.update(List.of(a, b), 4096, wrap));
        assertEquals(3, wraps.get());
        assertEquals(List.of(b), cache.update(List.of(b), 4096, wrap));
        assertEquals(3, wraps.get());
        cache.clear(); // Width, timestamp, font and settings changes use this same invalidation.
        cache.update(List.of(b), 4096, wrap);
        assertEquals(4, wraps.get());
    }

    @Test
    void stopsAtTheRowBudgetWithoutWrappingHiddenMessages() {
        ChatMessageWrapCache<Source, String> cache = new ChatMessageWrapCache<>();
        Source head = new Source("head"), hidden = new Source("hidden");
        List<Source> visited = new ArrayList<>();
        assertEquals(List.of("bottom", "middle"), cache.update(List.of(head, hidden), 2, source -> {
            visited.add(source);
            return List.of("bottom", "middle", "top");
        }));
        assertEquals(List.of(head), visited);
    }

    @Test
    void equalMessageContentsRemainDistinctObjects() {
        ChatMessageWrapCache<Source, Source> cache = new ChatMessageWrapCache<>();
        Source a = new Source("same text"), b = new Source("same text");
        List<Source> rows = cache.update(List.of(a, b), 4096, List::of);
        assertSame(a, rows.get(0));
        assertSame(b, rows.get(1));
    }

    @Test
    void revealingRowsBeyondATruncatedMessageRebuildsOnlyTheMissingBoundary() {
        ChatMessageWrapCache<Source, String> cache = new ChatMessageWrapCache<>();
        Source head = new Source("head"), hidden = new Source("hidden");
        List<Source> visited = new ArrayList<>();
        java.util.function.Function<Source, List<String>> wrapper = source -> {
            visited.add(source);
            return source == head ? List.of("bottom", "middle", "top") : List.of("hidden");
        };
        assertEquals(List.of("bottom", "middle"), cache.update(List.of(head, hidden), 2, wrapper));
        assertEquals(List.of("bottom", "middle"), cache.update(List.of(head, hidden), 2, wrapper));
        assertEquals(List.of(head), visited);
        assertEquals(List.of("bottom", "middle", "top", "hidden"),
                cache.update(List.of(head, hidden), 4, wrapper));
        assertEquals(List.of(head, head, hidden), visited);
    }

    @Test
    void repeatedResizeFramesOnlyWrapVisibleMessagesAndReleaseCompletesAtTheSameWidth() {
        ChatMessageWrapCache<Integer, Integer> cache = new ChatMessageWrapCache<>();
        List<Integer> history = java.util.stream.IntStream.range(0, 1000).boxed().toList();
        cache.updateLayout(history, 4096, 300, 0, 90, false, row -> 9, List::of);
        List<Integer> visited = new ArrayList<>();
        for (int width : List.of(301, 302, 303)) {
            visited.clear();
            var preview = cache.updateLayout(history, 4096, width, 0, 90, true, row -> 9, message -> {
                visited.add(message);
                return List.of(message);
            });
            assertEquals(history.subList(0, 10), visited);
            assertEquals(history, preview.rows());
        }
        visited.clear();
        cache.updateLayout(history, 4096, 303, 0, 90, false, row -> 9, message -> {
            visited.add(message);
            return List.of(message);
        });
        assertEquals(history.subList(10, 1000), visited);
    }

    @Test
    void scrolledResizeSkipsNewerHistoryAndKeepsItsBottomMessageAnchored() {
        ChatMessageWrapCache<Integer, Integer> cache = new ChatMessageWrapCache<>();
        List<Integer> history = java.util.stream.IntStream.range(0, 1000).boxed().toList();
        cache.updateLayout(history, 4096, 300, 0, 90, false, row -> 9, List::of);
        List<Integer> visited = new ArrayList<>();
        var preview = cache.updateLayout(history, 4096, 150, 4502, 90, true, row -> 9, message -> {
            visited.add(message);
            return List.of(message, message);
        });
        assertEquals(List.of(500, 501, 502, 503, 504, 505), visited);
        assertEquals(4502, preview.scrollOffset());
        assertEquals(500, preview.rows().get((int) preview.scrollOffset() / 9));
        var full = cache.updateLayout(history, 4096, 150, preview.scrollOffset(), 90, false,
            row -> 9, message -> List.of(message, message));
        assertEquals(9002, full.scrollOffset());
        assertEquals(500, full.rows().get((int) full.scrollOffset() / 9));
        assertEquals(2000, full.rows().size());
    }

    @Test
    void tallerPreviewReflowsNewlyExposedRowsAndMeasuresVariableHeights() {
        ChatMessageWrapCache<Integer, Integer> cache = new ChatMessageWrapCache<>();
        List<Integer> history = List.of(1, 2, 3, 4, 5);
        cache.updateLayout(history, 4096, 300, 0, 20, false, row -> row * 10, List::of);
        List<Integer> visited = new ArrayList<>();
        java.util.function.Function<Integer, List<Integer>> wrap = message -> {
            visited.add(message);
            return List.of(message);
        };
        cache.updateLayout(history, 4096, 200, 0, 20, true, row -> row * 10, wrap);
        assertEquals(List.of(1, 2), visited);
        visited.clear();
        cache.updateLayout(history, 4096, 200, 0, 65, true, row -> row * 10, wrap);
        assertEquals(List.of(3, 4), visited);
    }

    @Test
    void newMessagesDuringPreviewAreIncludedAndMissingOffscreenHistoryWaitsForRelease() {
        ChatMessageWrapCache<Integer, Integer> cache = new ChatMessageWrapCache<>();
        cache.updateLayout(List.of(1, 2, 3, 4), 4, 300, 0, 18, false,
            row -> 9, message -> List.of(message, message));
        List<Integer> visited = new ArrayList<>();
        var preview = cache.updateLayout(List.of(0, 1, 2, 3, 4), 4, 400, 0, 18, true,
            row -> 9, message -> {
                visited.add(message);
                return List.of(message);
            });
        assertEquals(List.of(0, 1), visited);
        assertEquals(List.of(0, 1, 2, 2), preview.rows());
        assertEquals(0, preview.scrollOffset());
        var full = cache.updateLayout(List.of(0, 1, 2, 3, 4), 4, 400, 0, 18, false,
            row -> 9, List::of);
        assertEquals(List.of(0, 1, 2, 3), full.rows());
        assertTrue(full.rows().size() <= 4);
    }

    @Test
    void scrollingWithinPreviewReflowsOnlyTheNewViewport() {
        ChatMessageWrapCache<Integer, Integer> cache = new ChatMessageWrapCache<>();
        List<Integer> history = java.util.stream.IntStream.range(0, 1000).boxed().toList();
        cache.updateLayout(history, 4096, 300, 0, 90, false, row -> 9, List::of);
        cache.updateLayout(history, 4096, 200, 0, 90, true, row -> 9, List::of);
        List<Integer> visited = new ArrayList<>();
        cache.updateLayout(history, 4096, 200, 900, 90, true, row -> 9, message -> {
            visited.add(message);
            return List.of(message);
        });
        assertEquals(history.subList(100, 110), visited);
    }

    @Test
    void releasingMixedWidthsMatchesFreshWrappingIncludingTheHistoryBoundary() {
        ChatMessageWrapCache<Integer, Integer> cache = new ChatMessageWrapCache<>();
        List<Integer> history = java.util.stream.IntStream.range(0, 1000).boxed().toList();
        int limit = 230;
        cache.updateLayout(history, limit, 300, 0, 90, false, row -> 9,
            message -> java.util.Collections.nCopies(3, message));
        for (int width : List.of(2, 5, 1, 4, 2)) {
            cache.updateLayout(history, limit, width, 400, 90, true, row -> 9,
                message -> java.util.Collections.nCopies(width, message));
        }
        var full = cache.updateLayout(history, limit, 2, 400, 90, false, row -> 9,
            message -> java.util.Collections.nCopies(2, message));
        var expected = history.stream().flatMap(message -> java.util.stream.Stream.of(message, message))
            .limit(limit).toList();
        assertEquals(expected, full.rows());
    }

    private record Source(String text) {
    }
}
