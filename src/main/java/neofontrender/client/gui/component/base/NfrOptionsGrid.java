package neofontrender.client.gui.component.base;

import cc.sirrus.modernconfig.ui.widget.OptionsGrid;
import com.cleanroommc.modularui.api.widget.IWidget;

/** Compatibility adapter for the shared ModernConfig widget. */
public final class NfrOptionsGrid extends OptionsGrid implements NfrVirtualWindow {
    public NfrOptionsGrid(int itemWidth, int itemHeight, int gap, boolean expandItems) {
        super(itemWidth, itemHeight, gap, expandItems);
        filterBySearch(true);
    }

    public static NfrOptionsGrid settings(boolean sodium) {
        return sodium ? new NfrOptionsGrid(0, 18, 0, true) : new NfrOptionsGrid(260, 24, 8, true);
    }

    @Override public NfrOptionsGrid add(IWidget widget) {
        super.add(widget);
        return this;
    }
}
