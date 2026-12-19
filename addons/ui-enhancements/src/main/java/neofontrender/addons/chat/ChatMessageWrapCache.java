package neofontrender.addons.chat;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.ToIntFunction;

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
        return updateLayout(source, rowLimit, 0, 0, 0, false, row -> 1, wrapper).rows();
    }

    /**
     * During resize, keeps offscreen messages at their last width and only wraps messages
     * intersecting the pixel viewport. Cached heights locate a scrolled viewport without
     * wrapping all newer history first. A subsequent full update refreshes every stale width.
     * The returned offset keeps the same source message and row at the viewport bottom.
     */
    public Layout<R> updateLayout(List<M> source, int rowLimit, int width,
                                  float scrollOffset, int viewportHeight, boolean visibleOnly,
                                  ToIntFunction<? super R> height,
                                  Function<? super M, ? extends List<R>> wrapper) {
        if (rowLimit < 0) throw new IllegalArgumentException("Negative chat row limit");
        Reference2ObjectOpenHashMap<M, Entry<R>> retained = new Reference2ObjectOpenHashMap<>();
        List<R> result = new ObjectArrayList<>(Math.min(rowLimit, source.size()));
        float offset = Math.max(0, scrollOffset);
        int oldPixels = 0;
        int pixels = 0;
        boolean anchored = offset == 0;
        synchronized (source) {
            for (M message : source) {
                if (result.size() >= rowLimit) break;
                int remaining = rowLimit - result.size();
                Entry<R> cached = entries.get(message);
                int oldHeight = cached == null ? 0 : pixelHeight(cached.rows, height);
                boolean visible = pixels < offset + Math.max(1, viewportHeight)
                    && (cached == null || pixels + oldHeight > offset);
                boolean stale = cached == null || cached.width != width
                    || !cached.complete && cached.rows.size() < remaining;
                boolean rebuild = stale && (!visibleOnly || visible || cached == null);
                // History outside the retained row budget has no preview to reuse. Do not
                // expand into unmeasured, offscreen history just because wrapping got shorter.
                if (cached == null && visibleOnly && pixels >= offset + Math.max(1, viewportHeight)) break;
                List<R> rows = rebuild ? Objects.requireNonNull(wrapper.apply(message), "wrapped rows") : cached.rows;
                int count = Math.min(rows.size(), remaining);
                if (!anchored && cached != null && oldPixels + oldHeight > scrollOffset) {
                    float within = Math.max(0, scrollOffset - oldPixels);
                    int row = 0;
                    while (row < cached.rows.size() - 1 && within >= rowHeight(cached.rows.get(row), height)) {
                        within -= rowHeight(cached.rows.get(row++), height);
                    }
                    int newRow = Math.min(row, count - 1);
                    offset = pixels;
                    for (int index = 0; index < newRow; index++) offset += rowHeight(rows.get(index), height);
                    if (newRow >= 0) offset += Math.min(within, rowHeight(rows.get(newRow), height) - 1);
                    anchored = true;
                }
                for (int index = 0; index < count; index++) result.add(rows.get(index));
                for (int index = 0; index < count; index++) pixels += rowHeight(rows.get(index), height);
                oldPixels += cached == null ? pixelHeight(rows.subList(0, count), height) : oldHeight;
                int rowWidth = rebuild ? width : cached.width;
                if (count < rows.size()) {
                    // Copy only a truncated boundary message; a subList would retain its hidden rows.
                    List<R> visibleRows = new ObjectArrayList<>(count);
                    for (int index = 0; index < count; index++) visibleRows.add(rows.get(index));
                    retained.put(message, new Entry<>(visibleRows, false, rowWidth));
                } else {
                    retained.put(message, new Entry<>(rows, rebuild || cached.complete, rowWidth));
                }
            }
        }
        // Release removed messages and history outside the displayed row budget.
        entries = retained;
        return new Layout<>(result, offset);
    }

    private static <R> int pixelHeight(List<R> rows, ToIntFunction<? super R> height) {
        int pixels = 0;
        for (R row : rows) pixels += rowHeight(row, height);
        return pixels;
    }

    private static <R> int rowHeight(R row, ToIntFunction<? super R> height) {
        return Math.max(1, height.applyAsInt(row));
    }

    public record Layout<R>(List<R> rows, float scrollOffset) {}

    private record Entry<R>(List<R> rows, boolean complete, int width) {}
}
