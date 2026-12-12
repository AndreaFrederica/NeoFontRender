package neofontrender.client.gui.component.business;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.widget.ParentWidget;
import neofontrender.client.gui.component.base.NfrLabeledTextField;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrSettingsSearch;

/** Complete font-editing form used inside the Font settings view. */
public final class NfrFontForm extends ParentWidget<NfrFontForm> implements ILayoutWidget {
    private static final int FIELD_HEIGHT = 38;
    private static final int GAP = 8;

    private final NfrLabeledTextField fontName;
    private final NfrLabeledTextField fontPath;
    private final NfrLabeledTextField fallbacks;
    private final NfrLabeledTextField shadowMasks;
    private final NfrLabeledTextField[] cosmicFields;
    private final IWidget variantOnly;
    private final IWidget metrics;
    private final IWidget oversample;
    private final IWidget preview;
    private final boolean cosmic;
    private boolean sodium;

    public NfrFontForm(NfrLabeledTextField fontName, NfrLabeledTextField fontPath,
                       NfrLabeledTextField fallbacks, NfrLabeledTextField shadowMasks,
                       NfrLabeledTextField regular, NfrLabeledTextField bold,
                       NfrLabeledTextField italic, NfrLabeledTextField boldItalic,
                       IWidget variantOnly, IWidget metrics, IWidget oversample,
                       IWidget preview, boolean cosmic) {
        this.fontName = fontName;
        this.fontPath = fontPath;
        this.fallbacks = fallbacks;
        this.shadowMasks = shadowMasks;
        this.cosmicFields = new NfrLabeledTextField[]{regular, bold, italic, boldItalic};
        this.variantOnly = variantOnly;
        this.metrics = metrics;
        this.oversample = oversample;
        this.preview = preview;
        this.cosmic = cosmic;

        child(fontName);
        child(fontPath);
        child(fallbacks);
        child(shadowMasks);
        if (cosmic) {
            for (NfrLabeledTextField field : cosmicFields) {
                child(field);
                field.setEnabled(true);
            }
            child(variantOnly);
            variantOnly.setEnabled(true);
        } else {
            for (NfrLabeledTextField field : cosmicFields) field.setEnabled(false);
            variantOnly.setEnabled(false);
        }
        child(metrics);
        child(oversample);
        child(preview);
    }

    public NfrFontForm sodium(boolean enabled) {
        sodium = enabled;
        return this;
    }

    public int preferredHeight(int width) {
        return sodium ? compactRows(width, false) : preferredHeight();
    }

    private int compactRows(int width, boolean place) {
        int y = 0;
        for (IWidget widget : getChildren()) {
            boolean show = visible(widget);
            if (place && widget.isEnabled() != show) widget.setEnabled(show);
            if (!show) continue;
            boolean inline = width >= 210;
            int h = 18;
            if (widget instanceof NfrLabeledTextField) {
                if (place) ((NfrLabeledTextField) widget).inline(inline);
                if (!inline) h = FIELD_HEIGHT;
            } else if (widget == metrics) h = FIELD_HEIGHT;
            else if (widget == preview) h = 150;
            if (place) NfrLayout.place(widget, 0, y, width, h);
            y += h + 4;
        }
        return Math.max(0, y - 4);
    }

    public int preferredHeight() {
        int rows = 0;
        if (visible(fontName)) rows++;
        if (visible(fontPath)) rows++;
        if (visible(fallbacks)) rows++;
        if (visible(shadowMasks)) rows++;
        if (cosmic) for (IWidget field : cosmicFields) if (visible(field)) rows++;
        if (cosmic && visible(variantOnly)) rows++;
        if (visible(metrics)) rows++;
        if (visible(oversample)) rows++;
        if (visible(preview)) rows++;
        return rows == 0 ? 0 : rows * (FIELD_HEIGHT + GAP) + 150;
    }

    @Override
    public boolean layoutWidgets() {
        int width = getArea().w();
        if (sodium) {
            compactRows(width, true);
            return true;
        }
        int height = getArea().h();
        int y = 0;
        y = placeIfVisible(fontName, width, y);
        y = placeIfVisible(fontPath, width, y);
        y = placeIfVisible(fallbacks, width, y);
        y = placeIfVisible(shadowMasks, width, y);
        if (cosmic) {
            for (IWidget field : cosmicFields) y = placeIfVisible(field, width, y);
            if (visible(variantOnly)) {
                NfrLayout.place(variantOnly, 0, y, width, 24);
                y += 24 + GAP;
            }
        }
        y = placeIfVisible(metrics, width, y);
        if (visible(oversample)) {
            int sliderHeight = 24;
            NfrLayout.place(oversample, 0, y, width, sliderHeight);
            y += sliderHeight + GAP;
        }
        if (visible(preview)) NfrLayout.place(preview, 0, y, width, Math.max(0, height - y));
        return true;
    }

    private static int placeIfVisible(IWidget field, int width, int y) {
        if (!visible(field)) return y;
        return placeField(field, width, y);
    }

    private static boolean visible(IWidget widget) {
        return NfrSettingsSearch.matches(widget);
    }

    private static int placeField(IWidget field, int width, int y) {
        NfrLayout.place(field, 0, y, width, FIELD_HEIGHT);
        return y + FIELD_HEIGHT + GAP;
    }
}
