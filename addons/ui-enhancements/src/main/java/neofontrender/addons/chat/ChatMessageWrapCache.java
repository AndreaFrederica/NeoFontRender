package neofontrender.addons.chat;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Reuses wrapped rows of unchanged message objects within one layout context.
 */
public final class ChatMessageWrapCache<M, R> {
    private Reference2ObjectOpenHashMap<M, Entry<R>> entries = new Reference2ObjectOpenHashMap<>();

    public void clear() {
        entries.clear();
    }

    /**
     * Rows and source messages are both ordered newest first.
     */
    public List<R> update(List<M> source, int rowLimit,
                          Function<? super M, ? extends List<R>> wrapper) {
        if (rowLimit < 0) throw new IllegalArgumentException("Negative chat row limit");
        Reference2ObjectOpenHashMap<M, Entry<R>> retained = new Reference2ObjectOpenHashMap<>();
        List<R> result = new ObjectArrayList<>(Math.min(rowLimit, source.size()));
        synchronized (source) {
            for (M message : source) {
                if (result.size() >= rowLimit) break;
                int remaining = rowLimit - result.size();
                Entry<R> cached = entries.get(message);
                boolean rebuild = cached == null || !cached.complete && cached.rows.size() < remaining;
                List<R> rows = rebuild ? Objects.requireNonNull(wrapper.apply(message), "wrapped rows") : cached.rows;
                int count = Math.min(rows.size(), remaining);
                for (int index = 0; index < count; index++) result.add(rows.get(index));
                if (count < rows.size()) {
                    // Copy only a truncated boundary message; a subList would retain its hidden rows.
                    List<R> visibleRows = new ObjectArrayList<>(count);
                    for (int index = 0; index < count; index++) visibleRows.add(rows.get(index));
                    retained.put(message, new Entry<>(visibleRows, false));
                } else {
                    retained.put(message, new Entry<>(rows, rebuild || cached.complete));
                }
            }
        }
        // Release removed messages and history outside the displayed row budget.
        entries = retained;
        return result;
    }

    private record Entry<R>(List<R> rows, boolean complete) {}
}
