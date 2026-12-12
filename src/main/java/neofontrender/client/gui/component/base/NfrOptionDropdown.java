package neofontrender.client.gui.component.base;

import cc.sirrus.modernconfig.ui.widget.OptionDropdown;
import java.util.function.Supplier;
import java.util.function.Consumer;
import java.util.function.Function;

/** Compatibility adapter for the shared ModernConfig widget. */
public final class NfrOptionDropdown extends OptionDropdown {
    public NfrOptionDropdown(String name, Supplier<String> label, Supplier<String> getter,
                             Consumer<String> setter, Iterable<String> values,
                             Function<String, String> display, boolean compact) {
        super(name, label, getter, setter, values, display, compact);
    }
}
