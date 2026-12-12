package neofontrender.client.gui.component.base;

import cc.sirrus.modernconfig.ui.widget.ToggleIndicator;
import java.util.function.Supplier;
import cc.sirrus.modernconfig.ui.widget.SettingsTheme;

/** Compatibility adapter for the shared ModernConfig widget. */
public final class NfrToggleIndicator extends ToggleIndicator implements NfrButtonContent {
    public NfrToggleIndicator(Supplier<Boolean> selected) {
        super(selected);
    }

    @Override public void draw(NfrTextButton button) {
        draw(button.getArea().w(), button.getArea().h(), SettingsTheme.isSodium(button.getContext()));
    }
}
