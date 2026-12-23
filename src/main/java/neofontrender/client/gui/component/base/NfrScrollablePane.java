package neofontrender.client.gui.component.base;

import cc.sirrus.modernconfig.ui.widget.ScrollablePane;
import com.cleanroommc.modularui.api.widget.IWidget;

/** Compatibility adapter for the shared ModernConfig widget. */
public final class NfrScrollablePane extends ScrollablePane {
    public NfrScrollablePane(IWidget content) {
        super(content);
    }
}
