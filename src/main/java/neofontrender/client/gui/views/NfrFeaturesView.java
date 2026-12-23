package neofontrender.client.gui.views;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.navigation.NavigationAction;
import com.cleanroommc.modularui.api.navigation.NavigationInfo;
import com.cleanroommc.modularui.api.navigation.NavigationRole;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import neofontrender.api.client.settings.NfrFeature;
import neofontrender.client.gui.component.base.NfrContentButton;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrOptionsGrid;
import neofontrender.client.gui.component.base.NfrScrollablePane;
import neofontrender.client.gui.component.base.NfrSectionDivider;
import neofontrender.client.gui.component.base.NfrSettingsSearch;
import neofontrender.client.gui.component.base.NfrToggleIndicator;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;

import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Function;

public final class NfrFeaturesView extends ParentWidget<NfrFeaturesView> implements ILayoutWidget {
    private final NfrOptionsGrid grid;
    private final NfrScrollablePane pane;
    private final int initialScroll;
    private String filter = NfrSettingsSearch.query();

    public NfrFeaturesView(List<NfrFeature> features, Function<NfrFeature, String> destination,
                           BiConsumer<NfrFeature, Integer> open, int initialScroll) {
        this.initialScroll = initialScroll;
        grid = new NfrOptionsGrid(142, 22, 4, true);
        pane = new NfrScrollablePane(grid);
        child(pane);
        populate(features, destination, open);
    }

    @Override public boolean layoutWidgets() {
        int width = getArea().w(), height = getArea().h();
        int inner = Math.max(0, width - 6);
        if (!filter.equals(NfrSettingsSearch.query())) {
            filter = NfrSettingsSearch.query();
            pane.resetScroll();
        }
        pane.layout(0, 0, width, height, inner, Math.max(height, grid.preferredHeight(inner)));
        pane.restoreScrollOnce(initialScroll);
        return true;
    }

    private void populate(List<NfrFeature> features, Function<NfrFeature, String> destination,
                          BiConsumer<NfrFeature, Integer> open) {
        for (var group : NfrFeature.Group.values()) {
            String title = I18n.format("neofontrender.feature.group." + group.name().toLowerCase(Locale.ROOT));
            boolean first = true;
            for (NfrFeature feature : features) {
                if (feature.group() != group) continue;
                if (first) grid.add(new NfrSectionDivider(title));
                first = false;
                String label = I18n.format(feature.labelKey());
                String help = I18n.format(feature.tooltipKey());
                var button = new NfrContentButton(() -> label, false, new NfrToggleIndicator(feature.read()));
                button.active(feature.read()::get)
                        .onMousePressed(mouse -> {
                            if (mouse != 0) return false;
                            feature.write().accept(!feature.read().get());
                            return true;
                        });
                button.tooltip(new RichTooltip().showUpTimer(6).addLine(label).addLine(help));
                String target = destination.apply(feature);
                var link = new DetailsButton(I18n.format("neofontrender.feature.details", target),
                        () -> open.accept(feature, pane.getScrollY()));
                var row = new FeatureRow(button, link);
                grid.add(NfrSettingsSearch.register(row, () -> label, title, help, feature.labelKey(), target));
            }
        }
    }

    /** Keep the switch and its link in one grid cell so filtering never separates them. */
    private static final class FeatureRow extends ParentWidget<FeatureRow> implements ILayoutWidget {
        private final NfrContentButton toggle;
        private final DetailsButton link;

        FeatureRow(NfrContentButton toggle, DetailsButton link) {
            this.toggle = toggle;
            this.link = link;
            child(toggle);
            child(link);
        }

        @Override public boolean layoutWidgets() {
            int w = getArea().w(), h = getArea().h();
            int side = Math.min(20, w);
            NfrLayout.place(toggle, 0, 0, Math.max(0, w - side - 1), h);
            NfrLayout.place(link, w - side, 0, side, h);
            return true;
        }
    }

    private static final class DetailsButton extends ButtonWidget<DetailsButton> {
        DetailsButton(String title, Runnable open) {
            navigationInfo(NavigationInfo.builder(NavigationRole.BUTTON).label(() -> title)
                    .actions(NavigationAction.ACTIVATE).build());
            tooltip(new RichTooltip().showUpTimer(4).addLine(title));
            onMousePressed(mouse -> {
                if (mouse != 0) return false;
                open.run();
                return true;
            });
        }

        @Override public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            super.draw(context, theme);
            // Pixel arrow remains legible with vanilla fonts and custom font packs.
            int x = (getArea().w() - 8) / 2, y = (getArea().h() - 8) / 2;
            int color = isHovering() ? 0xFFFFFFFF : 0xFFC4D8EA;
            Gui.drawRect(x + 2, y, x + 8, y + 2, color);
            Gui.drawRect(x + 6, y + 2, x + 8, y + 6, color);
            for (int i = 0; i < 6; i++) Gui.drawRect(x + i, y + 6 - i, x + i + 2, y + 8 - i, color);
        }
    }
}
