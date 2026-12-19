package neofontrender.client.gui.component.base;

/**
 * Scrollable content view that enables only rows intersecting the visible viewport
 * plus an overscan buffer above and below.
 */
public interface NfrVirtualWindow extends cc.sirrus.modernconfig.ui.widget.VirtualWindow {
    /**
     * Updates which child rows are active for the given viewport vertical bounds
     * in content-local pixel coordinates.
     *
     * @param viewportTop    top Y offset of the visible scroll viewport
     * @param viewportBottom bottom Y offset of the visible scroll viewport
     */
    void updateVisibleWindow(int viewportTop, int viewportBottom);
}
