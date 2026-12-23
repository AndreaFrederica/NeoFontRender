package neofontrender.client.gui.component.base;

import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;

import java.util.function.Supplier;

/** Text button with a reusable right-side indicator. */
public final class NfrContentButton extends NfrTextButton {
    private final NfrButtonContent content;
    private boolean reveal;

    public NfrContentButton(Supplier<String> label, boolean centered, NfrButtonContent content) {
        super(label, centered);
        this.content = content;
    }

    public void revealOnOpen() { reveal = true; }

    @Override public void onUpdate() {
        super.onUpdate();
        if (!reveal || getArea().h() <= 0) return;
        reveal = false;
        for (var parent = getParent(); parent != null && parent != getPanel(); parent = parent.getParent()) {
            if (parent instanceof NfrScrollablePane pane) {
                int top = getArea().y() - pane.getArea().y();
                if (top + getArea().h() > pane.getArea().h()) pane.scrollTo(top - 4);
                return;
            }
        }
    }

    @Override protected int rightInset() { return 22; }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        super.draw(context, widgetTheme);
        content.draw(this);
    }
}
