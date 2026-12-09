package neofontrender.client.gui.component.base;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.widget.ScrollWidget;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.api.navigation.NavigationAction;
import com.cleanroommc.modularui.api.navigation.NavigationAxis;
import com.cleanroommc.modularui.api.navigation.NavigationInfo;
import com.cleanroommc.modularui.api.navigation.NavigationRole;

/** Reusable scroll viewport that restores its initial position exactly once. */
public final class NfrScrollablePane extends ScrollWidget<NfrScrollablePane> implements ILayoutWidget {
    private final IWidget content;
    private int contentWidth;
    private int contentHeight;
    private boolean restored;
    private int lastWindowScrollY = Integer.MIN_VALUE;
    private int lastWindowHeight = Integer.MIN_VALUE;

    public NfrScrollablePane(IWidget content) {
        super(new VerticalScrollData());
        this.content = content;
        navigationInfo(NavigationInfo.builder(NavigationRole.SCROLL_VIEW)
                .actions(NavigationAction.SCROLL_UP, NavigationAction.SCROLL_DOWN)
                .primaryAxis(NavigationAxis.VERTICAL)
                .focusable(false)
                .build());
        child(content);
    }

    public ScrollWidget<?> widget() {
        return this;
    }

    public void layout(int x, int y, int width, int height, int contentWidth, int contentHeight) {
        this.contentWidth = Math.max(0, contentWidth);
        this.contentHeight = Math.max(0, contentHeight);
        NfrLayout.place(this, x, y, width, height);
    }

    @Override
    public boolean layoutWidgets() {
        int width = Math.min(contentWidth, Math.max(0, getArea().w()));
        NfrLayout.place(content, 0, 0, width, contentHeight);
        getScrollArea().getScrollY().setScrollSize(contentHeight);
        syncVisibleWindow(true);
        return true;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        syncVisibleWindow(false);
    }

    @Override
    public void preDraw(ModularGuiContext context, boolean transformed) {
        if (!transformed) {
            syncVisibleWindow(false);
        }
        super.preDraw(context, transformed);
    }

    public void resetScroll() {
        scrollTo(0);
    }

    public void scrollTo(int scrollY) {
        getScrollArea().getScrollY().scrollTo(getScrollArea(), Math.max(0, scrollY));
        syncVisibleWindow(true);
    }

    private void syncVisibleWindow(boolean force) {
        if (!(content instanceof NfrVirtualWindow)) return;
        int scrollY = getScrollY();
        int viewportHeight = Math.max(0, getArea().h());
        if (!force && scrollY == lastWindowScrollY && viewportHeight == lastWindowHeight) {
            return;
        }
        lastWindowScrollY = scrollY;
        lastWindowHeight = viewportHeight;
        ((NfrVirtualWindow) content).updateVisibleWindow(scrollY, scrollY + viewportHeight);
    }

    public void restoreScrollOnce(int scrollY) {
        if (!restored) {
            getScrollArea().getScrollY().scrollTo(getScrollArea(), scrollY);
            restored = true;
            syncVisibleWindow(true);
        }
    }
}
