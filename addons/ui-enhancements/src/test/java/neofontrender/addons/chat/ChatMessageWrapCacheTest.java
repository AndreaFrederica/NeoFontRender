package neofontrender.addons.chat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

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

    private record Source(String text) {
    }
}
