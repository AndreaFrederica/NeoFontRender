package neofontrender.client.gui.component.business;

import cc.sirrus.modernconfig.ui.widget.SettingsTabs;
import java.util.List;
import java.util.function.IntConsumer;

public final class NfrSettingsTabs extends SettingsTabs {
    public NfrSettingsTabs(List<Tab> tabs, IntConsumer scrollListener, java.util.Set<String> collapsed) {
        super(tabs, scrollListener, collapsed);
    }

    public NfrSettingsTabs(List<Tab> tabs, IntConsumer scrollListener) {
        super(tabs, scrollListener);
    }
}
