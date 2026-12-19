package neofontrender.client.gui.component.base;

import cc.sirrus.modernconfig.ui.widget.SettingsLayout;
import com.cleanroommc.modularui.api.widget.IWidget;

public final class NfrLayout {
    private NfrLayout() {}
    public static void place(IWidget child, int x, int y, int width, int height) {
        SettingsLayout.place(child, x, y, width, height);
        if (child instanceof com.cleanroommc.modularui.api.layout.ILayoutWidget) {
            child.resizer().updateResized();
        }
    }
}
