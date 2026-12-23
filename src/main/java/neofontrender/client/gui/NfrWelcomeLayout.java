package neofontrender.client.gui;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrSettingsSearch;
import neofontrender.client.gui.component.base.NfrStringValue;
import neofontrender.client.gui.component.base.NfrTextButton;
import neofontrender.client.gui.views.NfrFeaturesView;
import net.minecraft.client.resources.I18n;

final class NfrWelcomeLayout extends ParentWidget<NfrWelcomeLayout> implements ILayoutWidget {
    private final TextWidget title = text("title", 0xFFFFFF);
    private final TextWidget hint = text("hint", 0xB9CDE2);
    private final TextFieldWidget search;
    private final NfrFeaturesView view;
    private final NfrTextButton keep, save;

    NfrWelcomeLayout(NfrFeaturesView view, Runnable cancel, Runnable confirm) {
        this.view = view;
        search = new TextFieldWidget().setMaxLength(100).autoUpdateOnChange(true)
                .hintText(I18n.format("neofontrender.gui.filter_hint"))
                .value(new NfrStringValue(NfrSettingsSearch::query, value -> {
                    NfrSettingsSearch.query(value);
                    view.scheduleResize();
                }));
        keep = button("keep", cancel);
        save = button("save", confirm).active(() -> true);
        child(title);
        child(hint);
        child(search);
        child(view);
        child(keep);
        child(save);
    }

    private static TextWidget text(String key, int color) {
        return new TextWidget(IKey.str(I18n.format("neofontrender.feature." + key)))
                .alignment(Alignment.CenterLeft).color(color);
    }

    private static NfrTextButton button(String key, Runnable action) {
        return new NfrTextButton(() -> I18n.format("neofontrender.feature." + key), true)
                .onMousePressed(mouse -> {
                    if (mouse != 0) return false;
                    action.run();
                    return true;
                });
    }

    @Override public boolean layoutWidgets() {
        int width = Math.min(600, getArea().w() - 20);
        int left = (getArea().w() - width) / 2;
        int top = Math.max(8, (getArea().h() - 410) / 2);
        int bottom = getArea().h() - top - 22;
        int field = Math.min(154, width / 3);
        int button = Math.min(132, (width - 6) / 2);
        NfrLayout.place(title, left, top, width - field - 6, 18);
        NfrLayout.place(search, left + width - field, top, field, 18);
        NfrLayout.place(hint, left, top + 20, width, 16);
        NfrLayout.place(view, left, top + 40, width, Math.max(0, bottom - top - 46));
        NfrLayout.place(keep, left + width / 2 - button - 3, bottom, button, 22);
        NfrLayout.place(save, left + width / 2 + 3, bottom, button, 22);
        return true;
    }
}
