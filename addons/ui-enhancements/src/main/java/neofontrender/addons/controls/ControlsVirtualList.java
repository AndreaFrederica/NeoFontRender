package neofontrender.addons.controls;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.widget.ParentWidget;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrPreferredHeight;
import neofontrender.client.gui.component.base.NfrVirtualWindow;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Single-column vertical list with binary-search viewport windowing (+160px overscan buffer)
 * and category scroll anchors for sidebar jump navigation.
 */
final class ControlsVirtualList extends ParentWidget<ControlsVirtualList>
        implements ILayoutWidget, NfrVirtualWindow {
    private static final int OVERSCAN_PX = 160;
    private final int defaultRowHeight;
    private final int gap;
    private final List<RowSlot> slots = new ArrayList<>();
    private final Map<IWidget, String> widgetAnchors = new IdentityHashMap<>();
    private final Map<String, Integer> anchorOffsets = new LinkedHashMap<>();
    private boolean windowActive;
    private int viewportTop;
    private int viewportBottom;
    private int activeFirst = -1;
    private int activeLast = -1;
    private boolean updatingVisibility;

    ControlsVirtualList(int defaultRowHeight, int gap) {
        this.defaultRowHeight = defaultRowHeight;
        this.gap = gap;
    }

    void setRows(List<? extends IWidget> widgets) {
        setRowsWithAnchors(widgets, null);
    }

    void setRowsWithAnchors(List<? extends IWidget> widgets, Map<IWidget, String> anchors) {
        boolean previousGuard = updatingVisibility;
        updatingVisibility = true;
        try {
            removeAll();
            slots.clear();
            widgetAnchors.clear();
            anchorOffsets.clear();
            if (anchors != null) {
                widgetAnchors.putAll(anchors);
            }
            activeFirst = -1;
            activeLast = -1;
            for (IWidget widget : widgets) {
                child(widget);
            }
        } finally {
            updatingVisibility = previousGuard;
        }
    }

    int anchorY(String key) {
        Integer offset = anchorOffsets.get(key);
        return offset == null ? -1 : offset;
    }

    String activeAnchorAt(int scrollY) {
        String current = null;
        int probe = scrollY + 12;
        for (Map.Entry<String, Integer> entry : anchorOffsets.entrySet()) {
            if (entry.getValue() <= probe) {
                current = entry.getKey();
            } else {
                break;
            }
        }
        return current;
    }

    int preferredHeight() {
        List<IWidget> children = getChildren();
        if (children.isEmpty()) return 0;
        int total = 0;
        for (IWidget child : children) {
            total += rowHeight(child);
        }
        return total + Math.max(0, children.size() - 1) * gap;
    }

    @Override
    public void onChildChangeEnabled(IWidget child, boolean enabled) {
        if (!updatingVisibility) {
            ILayoutWidget.super.onChildChangeEnabled(child, enabled);
        }
    }

    @Override
    public boolean layoutWidgets() {
        int width = Math.max(0, getArea().w());
        List<IWidget> children = getChildren();
        slots.clear();
        anchorOffsets.clear();
        activeFirst = -1;
        activeLast = -1;

        boolean previousGuard = updatingVisibility;
        updatingVisibility = true;
        try {
            int y = 0;
            for (IWidget child : children) {
                String anchor = widgetAnchors.get(child);
                if (anchor != null) {
                    anchorOffsets.put(anchor, y);
                }
                int h = rowHeight(child);
                NfrLayout.place(child, 0, y, width, h);
                if (child.isEnabled()) child.setEnabled(false);
                slots.add(new RowSlot(y, y + h, child));
                y += h + gap;
            }
            if (windowActive) {
                applyWindow(viewportTop, viewportBottom);
            } else {
                for (RowSlot slot : slots) {
                    slot.setEnabled(true);
                }
                if (!slots.isEmpty()) {
                    activeFirst = 0;
                    activeLast = slots.size() - 1;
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
        this.viewportTop = viewportTop;
        this.viewportBottom = viewportBottom;
        boolean previousGuard = updatingVisibility;
        updatingVisibility = true;
        try {
            applyWindow(viewportTop, viewportBottom);
        } finally {
            updatingVisibility = previousGuard;
        }
    }

    private void applyWindow(int top, int bottom) {
        int count = slots.size();
        if (count == 0) {
            activeFirst = -1;
            activeLast = -1;
            return;
        }
        int minY = top - OVERSCAN_PX;
        int maxY = bottom + OVERSCAN_PX;
        int first = findFirst(minY);
        int last = findLast(maxY);
        if (first > last) {
            disableActive();
            return;
        }
        if (first == activeFirst && last == activeLast) return;
        if (activeFirst >= 0 && activeLast >= activeFirst) {
            for (int i = activeFirst; i < Math.min(first, activeLast + 1); i++) {
                slots.get(i).setEnabled(false);
            }
            for (int i = Math.max(last + 1, activeFirst); i <= activeLast; i++) {
                slots.get(i).setEnabled(false);
            }
            for (int i = first; i < Math.min(activeFirst, last + 1); i++) {
                slots.get(i).setEnabled(true);
            }
            for (int i = Math.max(activeLast + 1, first); i <= last; i++) {
                slots.get(i).setEnabled(true);
            }
        } else {
            for (int i = first; i <= last; i++) {
                slots.get(i).setEnabled(true);
            }
        }
        activeFirst = first;
        activeLast = last;
    }

    private void disableActive() {
        if (activeFirst >= 0 && activeLast >= activeFirst) {
            for (int i = activeFirst; i <= activeLast; i++) {
                slots.get(i).setEnabled(false);
            }
        }
        activeFirst = -1;
        activeLast = -1;
    }

    private int findFirst(int minY) {
        int lo = 0;
        int hi = slots.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (slots.get(mid).bottom < minY) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    private int findLast(int maxY) {
        int lo = 0;
        int hi = slots.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (slots.get(mid).top <= maxY) lo = mid + 1;
            else hi = mid;
        }
        return lo - 1;
    }

    private int rowHeight(IWidget widget) {
        return widget instanceof NfrPreferredHeight
                ? Math.max(18, ((NfrPreferredHeight) widget).preferredHeight())
                : defaultRowHeight;
    }

    private static final class RowSlot {
        private final int top;
        private final int bottom;
        private final IWidget widget;

        private RowSlot(int top, int bottom, IWidget widget) {
            this.top = top;
            this.bottom = bottom;
            this.widget = widget;
        }

        private void setEnabled(boolean enabled) {
            if (widget.isEnabled() != enabled) {
                widget.setEnabled(enabled);
            }
        }
    }
}
