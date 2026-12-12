package neofontrender.client.gui.component.base;

import cc.sirrus.modernconfig.ui.widget.SectionDivider;

/** Compatibility adapter for the shared ModernConfig widget. */
public final class NfrSectionDivider extends SectionDivider implements NfrPreferredHeight, NfrFullRowWidget {
    public NfrSectionDivider(String title, int level) {
        super(title, level);
    }

    public NfrSectionDivider(String title) { this(title, 1); }
}
