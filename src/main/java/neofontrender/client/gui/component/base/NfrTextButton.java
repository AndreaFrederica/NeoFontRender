package neofontrender.client.gui.component.base;

import cc.sirrus.modernconfig.ui.widget.SettingsButton;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;

/** Compatibility adapter for the shared ModernConfig widget. */
public class NfrTextButton extends SettingsButton<NfrTextButton> {
    public NfrTextButton(Supplier<String> label, boolean centered) {
        super(label, centered);
    }

    @Override public NfrTextButton active(BooleanSupplier active) {
        return super.active(active);
    }
}
