package neofontrender.addons.controls;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Platform;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.settings.KeyBinding;
import neofontrender.addons.api.input.ControlsControllerExtension;
import neofontrender.addons.api.input.ControlsControllerExtensions;
import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrScrollablePane;
import neofontrender.client.gui.component.base.NfrSectionDivider;
import neofontrender.client.gui.component.base.NfrStringValue;
import neofontrender.client.gui.component.base.NfrTextButton;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Dedicated Controller bindings tab powered by the optional ControlsControllerExtension. */
final class ControlsControllerTab extends ParentWidget<ControlsControllerTab> implements ILayoutWidget {
    private static final int STATUS_HEIGHT = 22;
    private static final int TOOLBAR_HEIGHT = 22;
    private static final int FILTER_HEIGHT = 20;
    private static final int FOOTER_HEIGHT = 22;
    private static final int GAP = 6;
    private static final int SIDEBAR_WIDTH = 148;
    private static final int ROW_HEIGHT = 24;

    private enum ControllerFilter { ALL, BOUND, UNBOUND, SHARED }

    private final ControlsModel model;
    private final TextFieldWidget searchField;
    private final NfrTextButton workbenchButton;
    private final NfrTextButton filterAll;
    private final NfrTextButton filterBound;
    private final NfrTextButton filterUnbound;
    private final NfrTextButton filterShared;
    private final ControlsVirtualList categoryList;
    private final NfrScrollablePane categoryPane;
    private final ControlsVirtualList bindingList;
    private final NfrScrollablePane bindingPane;
    private final NfrTextButton clearAllButton;

    private String selectedCategory = ControlsModel.ALL_CATEGORIES;
    private String searchQuery = "";
    private ControllerFilter filter = ControllerFilter.ALL;
    private boolean confirmClearAll;

    ControlsControllerTab(ControlsModel model, boolean sodium) {
        this.model = model;

        this.searchField = new TextFieldWidget()
                .setMaxLength(128)
                .hintText(AddonI18n.tr("neofontrender_ui_enhancements.controls.controller_search_hint"))
                .value(new NfrStringValue(() -> searchQuery, value -> {
                    searchQuery = value == null ? "" : value;
                    rebuildRows(true);
                }));

        this.workbenchButton = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.open_controller_workbench"), true)
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    ControlsControllerExtension ext = ControlsControllerExtensions.current();
                    if (ext != null) ext.openWorkbench();
                    return true;
                });

        this.filterAll = filterButton(ControllerFilter.ALL, "neofontrender_ui_enhancements.controls.filter.all");
        this.filterBound = filterButton(ControllerFilter.BOUND, "neofontrender_ui_enhancements.controls.filter.controller_bound");
        this.filterUnbound = filterButton(ControllerFilter.UNBOUND, "neofontrender_ui_enhancements.controls.filter.unbound");
        this.filterShared = filterButton(ControllerFilter.SHARED, "neofontrender_ui_enhancements.controls.filter.controller_shared");

        this.categoryList = new ControlsVirtualList(sodium ? 18 : 22, sodium ? 1 : 2);
        this.categoryPane = new NfrScrollablePane(categoryList);
        this.bindingList = new ControlsVirtualList(sodium ? 18 : ROW_HEIGHT, sodium ? 1 : 3);
        this.bindingPane = new NfrScrollablePane(bindingList);

        this.clearAllButton = new NfrTextButton(
                () -> AddonI18n.tr(confirmClearAll
                        ? "neofontrender_ui_enhancements.controls.clear_all_controller_confirm"
                        : "neofontrender_ui_enhancements.controls.clear_all_controller"), true)
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    ControlsControllerExtension ext = ControlsControllerExtensions.current();
                    if (ext == null) return false;
                    if (!confirmClearAll) {
                        confirmClearAll = true;
                        return true;
                    }
                    confirmClearAll = false;
                    ext.clearAllBindings();
                    rebuildRows(false);
                    return true;
                });

        child(searchField);
        child(workbenchButton);
        child(filterAll);
        child(filterBound);
        child(filterUnbound);
        child(filterShared);
        child(categoryPane.widget());
        child(bindingPane.widget());
        child(clearAllButton);

        rebuildCategories();
        rebuildRows(false);
    }

    void refresh() {
        confirmClearAll = false;
        rebuildRows(false);
    }

    private NfrTextButton filterButton(ControllerFilter target, String key) {
        return new NfrTextButton(() -> AddonI18n.tr(key), true)
                .active(() -> filter == target)
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    filter = target;
                    rebuildRows(true);
                    return true;
                });
    }

    private void rebuildCategories() {
        List<IWidget> items = new ArrayList<>();
        items.add(new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.category_all",
                        model.allBindings().size()), false)
                .active(() -> bindingPane.getScrollY() <= 2)
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    bindingPane.scrollTo(0);
                    return true;
                }));
        for (ControlsModel.CategorySummary cat : model.categories()) {
            String catId = cat.id();
            String label = cat.displayName() + " (" + cat.totalCount() + ")";
            items.add(new NfrTextButton(() -> label, false)
                    .active(() -> bindingPane.getScrollY() > 2
                            && catId.equals(bindingList.activeAnchorAt(bindingPane.getScrollY())))
                    .onMousePressed(button -> {
                        if (button != 0) return false;
                        int y = bindingList.anchorY(catId);
                        if (y >= 0) {
                            bindingPane.scrollTo(y);
                        }
                        return true;
                    }));
        }
        categoryList.setRows(items);
    }

    private void rebuildRows(boolean resetScroll) {
        ControlsControllerExtension ext = ControlsControllerExtensions.current();
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        List<IWidget> rows = new ArrayList<>();
        Map<IWidget, String> anchors = new IdentityHashMap<>();
        String currentCategory = null;
        for (KeyBinding binding : model.allBindings()) {
            String desc = binding.getKeyDescription();
            boolean has = ext != null && ext.hasBinding(desc);
            int uses = ext == null ? 0 : ext.bindingUseCount(desc);
            if (filter == ControllerFilter.BOUND && !has) continue;
            if (filter == ControllerFilter.UNBOUND && has) continue;
            if (filter == ControllerFilter.SHARED && uses <= 1) continue;
            if (!q.isEmpty()) {
                String title = ControlsModel.translate(desc).toLowerCase(Locale.ROOT);
                String cat = ControlsModel.translate(binding.getKeyCategory()).toLowerCase(Locale.ROOT);
                String ctrl = ext == null ? "" : ext.bindingLabel(desc).toLowerCase(Locale.ROOT);
                if (!title.contains(q) && !cat.contains(q) && !ctrl.contains(q)
                        && !desc.toLowerCase(Locale.ROOT).contains(q)) {
                    continue;
                }
            }
            if (!binding.getKeyCategory().equals(currentCategory)) {
                currentCategory = binding.getKeyCategory();
                NfrSectionDivider divider = new NfrSectionDivider(ControlsModel.translate(currentCategory));
                rows.add(divider);
                anchors.put(divider, currentCategory);
            }
            rows.add(new ControllerBindingRow(binding));
        }
        bindingList.setRowsWithAnchors(rows, anchors);
        if (resetScroll) bindingPane.resetScroll();
        if (isValid()) layoutWidgets();
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        ControlsControllerExtension ext = ControlsControllerExtensions.current();
        if (ext != null && ext.isCapturingAny()) {
            String captured = ext.pollKeyBindingCapture();
            if (captured != null) {
                rebuildRows(false);
            }
        }
        Platform.setupDrawFont();
        Minecraft mc = Minecraft.getMinecraft();
        boolean connected = ext != null && ext.isConnected();
        String statusText;
        int color;
        if (ext == null) {
            statusText = AddonI18n.tr("neofontrender_ui_enhancements.controls.controller_missing");
            color = 0xFFFCA5A5;
        } else if (ext.isCapturingAny()) {
            statusText = AddonI18n.tr(ext.isCaptureArmed()
                    ? "neofontrender_ui_enhancements.controls.controller_capture_prompt"
                    : "neofontrender_ui_enhancements.controls.controller_release_prompt");
            color = 0xFFFDE047;
        } else if (connected) {
            statusText = AddonI18n.tr("neofontrender_ui_enhancements.controls.controller_connected",
                    ext.activeDeviceName());
            color = 0xFF86EFAC;
        } else {
            statusText = AddonI18n.tr("neofontrender_ui_enhancements.controls.controller_disconnected");
            color = 0xFF94A3B8;
        }
        int statusY = Math.max(0, (STATUS_HEIGHT - mc.fontRenderer.FONT_HEIGHT) / 2);
        mc.fontRenderer.drawStringWithShadow(statusText, 2, statusY, color);
        super.draw(context, widgetTheme);
    }

    @Override
    public boolean layoutWidgets() {
        int width = Math.max(0, getArea().w());
        int height = Math.max(0, getArea().h());
        int wbW = Math.min(168, Math.max(120, width / 4));
        NfrLayout.place(workbenchButton, Math.max(0, width - wbW), 0, wbW, STATUS_HEIGHT);

        int y = STATUS_HEIGHT + GAP;
        NfrLayout.place(searchField, 0, y, width, TOOLBAR_HEIGHT);
        y += TOOLBAR_HEIGHT + GAP;

        int filterW = Math.max(60, Math.min(110, (width - GAP * 3) / 4));
        NfrLayout.place(filterAll, 0, y, filterW, FILTER_HEIGHT);
        NfrLayout.place(filterBound, filterW + GAP, y, filterW, FILTER_HEIGHT);
        NfrLayout.place(filterUnbound, (filterW + GAP) * 2, y, filterW, FILTER_HEIGHT);
        NfrLayout.place(filterShared, (filterW + GAP) * 3, y, filterW, FILTER_HEIGHT);
        y += FILTER_HEIGHT + GAP;

        int footerTop = Math.max(y, height - FOOTER_HEIGHT);
        int bodyHeight = Math.max(0, footerTop - y - GAP);
        int sidebarW = Math.min(SIDEBAR_WIDTH, Math.max(110, width / 4));
        int listX = sidebarW + GAP;
        int listW = Math.max(0, width - listX);

        categoryPane.layout(0, y, sidebarW, bodyHeight, Math.max(0, sidebarW - 6),
                Math.max(bodyHeight, categoryList.preferredHeight()));
        bindingPane.layout(listX, y, listW, bodyHeight, Math.max(0, listW - 6),
                Math.max(bodyHeight, bindingList.preferredHeight()));

        NfrLayout.place(clearAllButton, 0, footerTop, Math.min(180, Math.max(120, width / 3)), FOOTER_HEIGHT);
        return true;
    }

    private final class ControllerBindingRow extends ParentWidget<ControllerBindingRow> implements ILayoutWidget {
        private final KeyBinding binding;
        private final NfrTextButton bindButton;
        private final NfrTextButton clearButton;

        private ControllerBindingRow(KeyBinding binding) {
            this.binding = binding;
            String desc = binding.getKeyDescription();
            background(new Rectangle().color(0x88000000));
            hoverBackground(new Rectangle().color(0xA8242424));

            this.bindButton = new NfrTextButton(() -> buttonLabel(desc), true)
                    .active(() -> {
                        ControlsControllerExtension ext = ControlsControllerExtensions.current();
                        return ext != null && ext.isCapturing(desc);
                    })
                    .onMousePressed(button -> {
                        if (button != 0) return false;
                        ControlsControllerExtension ext = ControlsControllerExtensions.current();
                        if (ext == null) return false;
                        if (ext.isCapturing(desc)) ext.cancelCapture();
                        else ext.beginCapture(desc);
                        return true;
                    });
            this.clearButton = new NfrTextButton(() -> "×", true)
                    .onMousePressed(button -> {
                        if (button != 0) return false;
                        ControlsControllerExtension ext = ControlsControllerExtensions.current();
                        if (ext == null) return false;
                        ext.clearBinding(desc);
                        rebuildRows(false);
                        return true;
                    });

            child(bindButton);
            child(clearButton);
        }

        private String buttonLabel(String desc) {
            ControlsControllerExtension ext = ControlsControllerExtensions.current();
            if (ext == null) return "-";
            if (ext.isCapturing(desc)) {
                return ext.isCaptureArmed()
                        ? AddonI18n.tr("neofontrender_ui_enhancements.controls.controller_press")
                        : AddonI18n.tr("neofontrender_ui_enhancements.controls.controller_release");
            }
            String label = ext.bindingLabel(desc);
            if (label.isEmpty()) {
                return AddonI18n.tr("neofontrender_ui_enhancements.controls.unbound");
            }
            int uses = ext.bindingUseCount(desc);
            return uses > 1 ? (label + " (×" + uses + ")") : label;
        }

        @Override
        public boolean layoutWidgets() {
            int w = Math.max(0, getArea().w());
            int h = Math.max(0, getArea().h());
            int bh = Math.max(16, h - 4);
            int by = (h - bh) / 2;
            int clearW = 22;
            int bindW = Math.min(160, Math.max(110, w / 3));
            NfrLayout.place(bindButton, Math.max(100, w - bindW - clearW - 6), by, bindW, bh);
            NfrLayout.place(clearButton, Math.max(0, w - clearW - 2), by, clearW, bh);
            return true;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
            ControlsControllerExtension ext = ControlsControllerExtensions.current();
            String desc = binding.getKeyDescription();
            int uses = ext == null ? 0 : ext.bindingUseCount(desc);
            boolean bound = ext != null && ext.hasBinding(desc);
            if (uses > 1) {
                Gui.drawRect(0, 0, 3, getArea().h(), 0xFFF59E0B);
            } else if (bound) {
                Gui.drawRect(0, 0, 3, getArea().h(), 0xFF34D399);
            }
            Platform.setupDrawFont();
            Minecraft mc = Minecraft.getMinecraft();
            int maxW = Math.max(40, bindButton.getArea().rx - 10);
            String kbRef = binding.getKeyCode() == 0 ? "" : (" [" + binding.getDisplayName() + "]");
            String title = ControlsModel.translate(desc) + kbRef;
            int textY = Math.max(0, (getArea().h() - mc.fontRenderer.FONT_HEIGHT) / 2);
            mc.fontRenderer.drawStringWithShadow(mc.fontRenderer.trimStringToWidth(title, maxW),
                    8, textY, bound ? 0xFFE2E8F0 : 0xFF94A3B8);
            super.draw(context, widgetTheme);
        }
    }
}
