package neofontrender.client.gui.views;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrOptionsGrid;
import neofontrender.client.gui.component.base.NfrScrollablePane;
import neofontrender.client.gui.component.base.NfrSectionDivider;
import neofontrender.client.gui.component.base.NfrSettingsSearch;
import neofontrender.client.gui.component.base.NfrStringValue;
import net.minecraft.client.resources.I18n;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Dedicated global search view indexing controls across all built-in and extension settings pages. */
public final class NfrGlobalSearchView extends ParentWidget<NfrGlobalSearchView> implements ILayoutWidget {
    public static final class PageSource {
        public final String title;
        public final IWidget view;

        public PageSource(String title, IWidget view) {
            this.title = title;
            this.view = view;
        }
    }

    private static final int HEADER_HEIGHT = 24;
    private static final int HEADER_GAP = 10;

    private final TextFieldWidget searchField;
    private final TextWidget statusLabel;
    private final NfrOptionsGrid resultsGrid;
    private final NfrScrollablePane pane;
    private final List<IWidget> indexedControls = new ArrayList<>();
    private String lastStatusQuery;
    private String cachedStatusText = "";

    public NfrGlobalSearchView(List<PageSource> sources) {
        this(sources, false);
    }

    public NfrGlobalSearchView(List<PageSource> sources, boolean sodium) {
        this.resultsGrid = NfrOptionsGrid.settings(sodium);
        this.pane = new NfrScrollablePane(resultsGrid);
        populateIndex(sources);
        refreshStatusText();

        this.searchField = new TextFieldWidget()
                .setMaxLength(128)
                .hintText(tr("neofontrender.gui.search.placeholder", "Search all NFR & UIE settings..."))
                .value(new NfrStringValue(
                        NfrSettingsSearch::query,
                        value -> {
                            NfrSettingsSearch.query(value);
                            refreshStatusText();
                            pane.resetScroll();
                            layoutWidgets();
                        }));
        this.statusLabel = new TextWidget(IKey.dynamic(() -> cachedStatusText))
                .alignment(Alignment.CenterRight)
                .color(0x9FB4C8);

        if (!sodium) child(searchField);
        child(statusLabel);
        child(pane.widget());
    }

    private void populateIndex(List<PageSource> sources) {
        Set<IWidget> seen = new LinkedHashSet<>();
        for (PageSource source : sources) {
            if (source == null || source.view == null) continue;
            List<IWidget> extracted = new ArrayList<>();
            collectControls(source.view, seen, extracted);
            if (extracted.isEmpty()) continue;
            resultsGrid.add(new NfrSectionDivider(source.title));
            for (IWidget control : extracted) {
                NfrSettingsSearch.appendKeywords(control, source.title);
                resultsGrid.add(control);
                indexedControls.add(control);
            }
        }
    }

    private static void collectControls(IWidget widget, Set<IWidget> seen, List<IWidget> out) {
        collectControls(widget, null, seen, out);
    }

    private static void collectControls(IWidget widget, IWidget parent, Set<IWidget> seen, List<IWidget> out) {
        if (widget == null) return;
        if (NfrSettingsSearch.isRegistered(widget)) {
            if (seen.add(widget)) {
                if (parent instanceof ParentWidget<?>) {
                    ((ParentWidget<?>) parent).remove(widget);
                }
                out.add(widget);
            }
            return;
        }
        List<IWidget> children = new ArrayList<>(widget.getChildren());
        for (IWidget child : children) {
            collectControls(child, widget, seen, out);
        }
    }

    private void refreshStatusText() {
        String q = NfrSettingsSearch.query().trim();
        if (q.equals(lastStatusQuery)) {
            return;
        }
        lastStatusQuery = q;
        int total = indexedControls.size();
        if (q.isEmpty()) {
            cachedStatusText = format("neofontrender.gui.search.total", "%d settings", total);
            return;
        }
        int matched = 0;
        for (IWidget control : indexedControls) {
            if (NfrSettingsSearch.matches(control)) {
                matched++;
            }
        }
        cachedStatusText = format("neofontrender.gui.search.matches", "%d / %d matches", matched, total);
    }

    @Override
    public boolean layoutWidgets() {
        refreshStatusText();
        int width = getArea().w();
        int height = getArea().h();
        int statusW = Math.min(140, Math.max(90, width / 4));
        int fieldW = Math.max(80, width - statusW - 8);
        if (searchField.hasParent()) NfrLayout.place(searchField, 0, 0, fieldW, HEADER_HEIGHT);
        NfrLayout.place(statusLabel, fieldW + 8, 0, statusW, HEADER_HEIGHT);

        int contentTop = searchField.hasParent() ? HEADER_HEIGHT + HEADER_GAP : HEADER_HEIGHT;
        int contentHeight = Math.max(0, height - contentTop);
        int innerWidth = Math.max(0, width - 6);
        int gridHeight = resultsGrid.preferredHeight(innerWidth);
        pane.layout(0, contentTop, width, contentHeight, innerWidth, Math.max(contentHeight, gridHeight));
        return true;
    }

    private static String tr(String key, String fallback) {
        String translated = I18n.format(key);
        return key.equals(translated) ? fallback : translated;
    }

    private static String format(String key, String fallback, Object... args) {
        String translated = I18n.format(key, args);
        return key.equals(translated) ? String.format(fallback, args) : translated;
    }
}
