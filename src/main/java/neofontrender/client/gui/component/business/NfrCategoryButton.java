package neofontrender.client.gui.component.business;

import neofontrender.client.gui.component.base.NfrTextButton;

import com.cleanroommc.modularui.api.navigation.NavigationAction;
import com.cleanroommc.modularui.api.navigation.NavigationAxis;
import com.cleanroommc.modularui.api.navigation.NavigationInfo;
import com.cleanroommc.modularui.api.navigation.NavigationRole;

import java.util.function.Supplier;

/** Navigation-rail button with the shared selected-page treatment. */
public final class NfrCategoryButton extends NfrTextButton {
    public NfrCategoryButton(Supplier<String> label, boolean selected) {
        super(label, false);
        active(() -> selected);
        navigationInfo(NavigationInfo.builder(NavigationRole.TAB)
                .label(label)
                .actions(NavigationAction.ACTIVATE)
                .group("settings.tabs")
                .primaryAxis(NavigationAxis.VERTICAL)
                .build());
    }

    @Override
    protected int textInset() {
        return 12;
    }
}
