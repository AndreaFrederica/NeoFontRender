package neofontrender.client.gui.component.base;

import cc.sirrus.modernconfig.ui.widget.DecimalSlider;
import java.util.function.Supplier;

/** Compatibility adapter for the shared ModernConfig widget. */
public final class NfrDecimalSlider extends DecimalSlider {
    public NfrDecimalSlider(Supplier<String> label, Supplier<String> displayValue) {
        super(label, displayValue);
    }
}
