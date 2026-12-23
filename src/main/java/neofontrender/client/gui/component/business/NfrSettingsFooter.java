package neofontrender.client.gui.component.business;

import cc.sirrus.modernconfig.ui.widget.SettingsActions;
import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.widget.ParentWidget;
import neofontrender.client.gui.component.base.NfrLayout;

/** Shared settings-page footer: auxiliary action left, Apply/Cancel grouped on the right. */
public final class NfrSettingsFooter extends ParentWidget<NfrSettingsFooter> implements ILayoutWidget {
    private static final int GAP = 12;
    private final IWidget auxiliary, theme, apply, cancel;
    private final boolean sodium;

    public NfrSettingsFooter(IWidget auxiliary, IWidget apply, IWidget cancel) {
        this(false, auxiliary, null, apply, cancel);
    }

    public NfrSettingsFooter(boolean sodium, IWidget auxiliary, IWidget theme, IWidget apply, IWidget cancel) {
        this.sodium = sodium;
        this.theme = theme;
        if (theme != null) child(theme);
        this.auxiliary = auxiliary; this.apply = apply; this.cancel = cancel;
        child(auxiliary); child(apply); if (cancel != null) child(cancel);
    }

    public int preferredHeight() { return sodium ? 20 : 24; }

    @Override public boolean layoutWidgets() {
        int width = getArea().w(), buttonWidth = Math.min(160, Math.max(90, (width - GAP * 2) / 3));
        if (apply instanceof SettingsActions) {
            int actionWidth = SettingsActions.preferredWidth(width - Math.min(165, width / 2));
            int themeWidth = Math.min(108, (width - actionWidth - 8) * 3 / 5);
            int backWidth = Math.min(65, width - actionWidth - themeWidth - 8);
            NfrLayout.place(theme, 0, 0, themeWidth, preferredHeight());
            NfrLayout.place(auxiliary, themeWidth + 4, 0, backWidth, preferredHeight());
            NfrLayout.place(apply, width - actionWidth, 0, actionWidth, preferredHeight());
            return true;
        }
        if (theme != null) {
            int gap = sodium ? 4 : 8;
            int themeWidth = Math.min(108, width / 3);
            buttonWidth = Math.min(sodium ? 65 : 140, (width - themeWidth - 3 * gap) / 3);
            NfrLayout.place(theme, 0, 0, themeWidth, preferredHeight());
            NfrLayout.place(auxiliary, themeWidth + gap, 0, buttonWidth, preferredHeight());
            NfrLayout.place(apply, width - buttonWidth * 2 - gap, 0, buttonWidth, preferredHeight());
            NfrLayout.place(cancel, width - buttonWidth, 0, buttonWidth, preferredHeight());
            return true;
        }
        NfrLayout.place(auxiliary, 0, 0, buttonWidth, preferredHeight());
        NfrLayout.place(cancel, width - buttonWidth, 0, buttonWidth, preferredHeight());
        NfrLayout.place(apply, Math.max(0, width - buttonWidth * 2 - GAP), 0, buttonWidth, preferredHeight());
        return true;
    }
}
