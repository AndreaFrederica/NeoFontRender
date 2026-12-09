package neofontrender.client.gui.component.base;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.widget.ParentWidget;

import java.util.ArrayList;
import java.util.List;

/** Deterministic responsive grid with fixed-width columns, mixed-height rows, and viewport windowing. */
public final class NfrOptionsGrid extends ParentWidget<NfrOptionsGrid> implements ILayoutWidget, NfrVirtualWindow {
    private static final int DEFAULT_OVERSCAN_PX = 160;

    private final int itemWidth;
    private final int itemHeight;
    private final int gap;
    private final boolean expandItems;

    private final List<RowSlot> laidOutRows = new ArrayList<>();
    private boolean windowActive;
    private int windowViewportTop;
    private int windowViewportBottom;
    private int activeFirstRow = -1;
    private int activeLastRow = -1;
    private boolean updatingVisibility;

    public NfrOptionsGrid(int itemWidth, int itemHeight, int gap, boolean expandItems) {
        this.itemWidth = itemWidth;
        this.itemHeight = itemHeight;
        this.gap = gap;
        this.expandItems = expandItems;
    }

    public NfrOptionsGrid add(IWidget widget) {
        child(widget);
        return this;
    }

    public int preferredHeight(int width) {
        int columns = columns(width);
        int height = 0;
        List<List<IWidget>> rows = computeRows(matchedChildren(), columns);
        for (List<IWidget> row : rows) {
            height += rowHeight(row);
        }
        return height + Math.max(0, rows.size() - 1) * gap;
    }

    @Override
    public void onChildChangeEnabled(IWidget child, boolean enabled) {
        if (!updatingVisibility) {
            ILayoutWidget.super.onChildChangeEnabled(child, enabled);
        }
    }

    @Override
    public boolean layoutWidgets() {
        int width = getArea().w();
        int columns = columns(width);
        int laidOutWidth = expandItems ? Math.max(0, (width - gap * (columns - 1)) / columns) : itemWidth;
        List<List<IWidget>> rows = computeRows(matchedChildren(), columns);

        laidOutRows.clear();
        activeFirstRow = -1;
        activeLastRow = -1;

        boolean previousGuard = updatingVisibility;
        updatingVisibility = true;
        try {
            for (IWidget child : getChildren()) {
                if (child.isEnabled()) {
                    child.setEnabled(false);
                }
            }

            int y = 0;
            for (List<IWidget> row : rows) {
                int rowHeight = rowHeight(row);
                if (row.size() == 1 && row.get(0) instanceof NfrFullRowWidget) {
                    NfrLayout.place(row.get(0), 0, y, Math.max(0, width), rowHeight);
                } else {
                    for (int column = 0; column < row.size(); column++) {
                        IWidget widget = row.get(column);
                        int x = column * (laidOutWidth + gap);
                        NfrLayout.place(widget, x, y,
                                Math.min(laidOutWidth, Math.max(0, width - x)), preferredItemHeight(widget));
                    }
                }
                laidOutRows.add(new RowSlot(y, y + rowHeight, row));
                y += rowHeight + gap;
            }

            if (windowActive) {
                applyVisibleWindow(windowViewportTop, windowViewportBottom);
            } else {
                for (RowSlot slot : laidOutRows) {
                    slot.setEnabled(true);
                }
                if (!laidOutRows.isEmpty()) {
                    activeFirstRow = 0;
                    activeLastRow = laidOutRows.size() - 1;
                }
            }
        } finally {
            updatingVisibility = previousGuard;
        }
        return true;
    }

    @Override
    public void updateVisibleWindow(int viewportTop, int viewportBottom) {
        this.windowActive = true;
        this.windowViewportTop = viewportTop;
        this.windowViewportBottom = viewportBottom;
        boolean previousGuard = updatingVisibility;
        updatingVisibility = true;
        try {
            applyVisibleWindow(viewportTop, viewportBottom);
        } finally {
            updatingVisibility = previousGuard;
        }
    }

    private void applyVisibleWindow(int viewportTop, int viewportBottom) {
        int rowCount = laidOutRows.size();
        if (rowCount == 0) {
            activeFirstRow = -1;
            activeLastRow = -1;
            return;
        }
        int minY = viewportTop - DEFAULT_OVERSCAN_PX;
        int maxY = viewportBottom + DEFAULT_OVERSCAN_PX;
        int first = findFirstIntersectingRow(minY);
        int last = findLastIntersectingRow(maxY);
        if (first > last) {
            disableActiveRange();
            return;
        }
        if (first == activeFirstRow && last == activeLastRow) {
            return;
        }
        if (activeFirstRow >= 0 && activeLastRow >= activeFirstRow) {
            for (int i = activeFirstRow; i < Math.min(first, activeLastRow + 1); i++) {
                laidOutRows.get(i).setEnabled(false);
            }
            for (int i = Math.max(last + 1, activeFirstRow); i <= activeLastRow; i++) {
                laidOutRows.get(i).setEnabled(false);
            }
            for (int i = first; i < Math.min(activeFirstRow, last + 1); i++) {
                laidOutRows.get(i).setEnabled(true);
            }
            for (int i = Math.max(activeLastRow + 1, first); i <= last; i++) {
                laidOutRows.get(i).setEnabled(true);
            }
        } else {
            for (int i = first; i <= last; i++) {
                laidOutRows.get(i).setEnabled(true);
            }
        }
        activeFirstRow = first;
        activeLastRow = last;
    }

    private void disableActiveRange() {
        if (activeFirstRow >= 0 && activeLastRow >= activeFirstRow) {
            for (int i = activeFirstRow; i <= activeLastRow; i++) {
                laidOutRows.get(i).setEnabled(false);
            }
        }
        activeFirstRow = -1;
        activeLastRow = -1;
    }

    private int findFirstIntersectingRow(int minY) {
        int lo = 0;
        int hi = laidOutRows.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (laidOutRows.get(mid).bottom < minY) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private int findLastIntersectingRow(int maxY) {
        int lo = 0;
        int hi = laidOutRows.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (laidOutRows.get(mid).top <= maxY) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo - 1;
    }

    private List<List<IWidget>> computeRows(List<IWidget> active, int columns) {
        List<List<IWidget>> rows = new ArrayList<>();
        List<IWidget> current = new ArrayList<>();
        for (IWidget widget : active) {
            if (widget instanceof NfrFullRowWidget) {
                if (!current.isEmpty()) {
                    rows.add(current);
                    current = new ArrayList<>();
                }
                List<IWidget> fullRow = new ArrayList<>();
                fullRow.add(widget);
                rows.add(fullRow);
            } else {
                current.add(widget);
                if (current.size() == columns) {
                    rows.add(current);
                    current = new ArrayList<>();
                }
            }
        }
        if (!current.isEmpty()) rows.add(current);
        return rows;
    }

    private int rowHeight(List<IWidget> children) {
        int height = itemHeight;
        for (IWidget child : children) {
            height = Math.max(height, preferredItemHeight(child));
        }
        return height;
    }

    private List<IWidget> matchedChildren() {
        List<IWidget> children = getChildren();
        if (NfrSettingsSearch.query().trim().isEmpty()) {
            return children;
        }
        List<IWidget> matched = new ArrayList<>();
        IWidget pendingDivider = null;
        for (IWidget child : children) {
            if (child instanceof NfrSectionDivider) {
                pendingDivider = child;
            } else if (NfrSettingsSearch.matches(child)) {
                if (pendingDivider != null) {
                    matched.add(pendingDivider);
                    pendingDivider = null;
                }
                matched.add(child);
            }
        }
        return matched;
    }

    private static final class RowSlot {
        private final int top;
        private final int bottom;
        private final List<IWidget> widgets;

        private RowSlot(int top, int bottom, List<IWidget> widgets) {
            this.top = top;
            this.bottom = bottom;
            this.widgets = widgets;
        }

        private void setEnabled(boolean enabled) {
            for (IWidget widget : widgets) {
                if (widget.isEnabled() != enabled) {
                    widget.setEnabled(enabled);
                }
            }
        }
    }

    private int preferredItemHeight(IWidget widget) {
        return widget instanceof NfrPreferredHeight
                ? Math.max(itemHeight, ((NfrPreferredHeight) widget).preferredHeight())
                : itemHeight;
    }

    private int columns(int width) {
        return Math.max(1, (Math.max(0, width) + gap) / (itemWidth + gap));
    }
}
