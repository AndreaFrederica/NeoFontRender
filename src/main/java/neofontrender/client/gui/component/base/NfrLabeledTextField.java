package neofontrender.client.gui.component.base;

import cc.sirrus.modernconfig.ui.widget.LabeledTextField;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;

/** Compatibility adapter for the shared ModernConfig widget. */
public final class NfrLabeledTextField extends LabeledTextField implements NfrPreferredHeight {
    public NfrLabeledTextField(String text, TextFieldWidget field) {
        super(text, field);
    }

    @Override public NfrLabeledTextField size(int width, int height) {
        super.size(width, height);
        return this;
    }

    @Override public NfrLabeledTextField tooltip(com.cleanroommc.modularui.screen.RichTooltip tooltip) {
        super.tooltip(tooltip);
        return this;
    }
}
