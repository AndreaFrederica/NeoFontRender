package neofontrender.client.gui.component.base;

/** Supplies a widget's natural height to layouts that support mixed-height rows. */
public interface NfrPreferredHeight extends cc.sirrus.modernconfig.ui.widget.PreferredHeight {
    int preferredHeight();
}
