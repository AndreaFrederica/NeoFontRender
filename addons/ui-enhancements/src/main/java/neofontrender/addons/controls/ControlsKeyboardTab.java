package neofontrender.addons.controls;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Platform;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.KeyModifier;
import neofontrender.addons.api.input.ControlsControllerExtension;
import neofontrender.addons.api.input.ControlsControllerExtensions;
import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrScrollablePane;
import neofontrender.client.gui.component.base.NfrSectionDivider;
import neofontrender.client.gui.component.base.NfrStringValue;
import neofontrender.client.gui.component.base.NfrTextButton;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Keyboard & Mouse bindings tab with search, physical key lookup, conflict filtering,
 * category sidebar, virtualized list, mouse options toggle, and optional inline controller column.
 */
final class ControlsKeyboardTab extends ParentWidget<ControlsKeyboardTab> implements ILayoutWidget {
    private static final int TOOLBAR_HEIGHT = 22;
    private static final int FILTER_HEIGHT = 20;
    private static final int MOUSE_BAR_HEIGHT = 24;
    private static final int GAP = 6;
    private static final int SIDEBAR_WIDTH = 148;
    private static final int ROW_HEIGHT = 24;

    private final ControlsModel model;
    private final Consumer<KeyBinding> onStartKeyCapture;
    private final Runnable onCancelCaptures;

    private final TextFieldWidget searchField;
    private final NfrTextButton keyLookupButton;
    private final NfrTextButton visualKeyboardToggle;
    private final NfrTextButton mouseBarToggle;
    private final ControllerIconToggleButton controllerColumnToggle;

    private final NfrTextButton filterAll;
    private final NfrTextButton filterConflicts;
    private final NfrTextButton filterUnbound;
    private final NfrTextButton filterModified;

    private final ControlsMouseBar mouseBar;
    private final VisualKeyboardPanel visualKeyboardPanel;
    private final ControlsVirtualList categoryList;
    private final NfrScrollablePane categoryPane;
    private final ControlsVirtualList bindingList;
    private final NfrScrollablePane bindingPane;

    private boolean showMouseBar;
    private boolean confirmResetAll;
    private KeyBinding capturingBinding;

    ControlsKeyboardTab(ControlsModel model, Consumer<KeyBinding> onStartKeyCapture,
                        Runnable onCancelCaptures, boolean sodium) {
        this.model = model;
        this.onStartKeyCapture = onStartKeyCapture;
        this.onCancelCaptures = onCancelCaptures;

        this.searchField = new TextFieldWidget()
                .setMaxLength(128)
                .hintText(AddonI18n.tr("neofontrender_ui_enhancements.controls.search_hint"))
                .value(new NfrStringValue(model::searchQuery, value -> {
                    model.searchQuery(value);
                    rebuildRows(true);
                }));

        this.keyLookupButton = new NfrTextButton(this::keyLookupLabel, true)
                .active(model::isKeyLookupActive)
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    onCancelCaptures.run();
                    model.setKeyLookupActive(!model.isKeyLookupActive());
                    rebuildRows(true);
                    return true;
                });

        this.visualKeyboardToggle = new NfrTextButton(
                () -> AddonI18n.tr(ControlsConfig.visualKeyboardExpanded
                        ? "neofontrender_ui_enhancements.controls.visual.toggle_hide"
                        : "neofontrender_ui_enhancements.controls.visual.toggle_show"),
                true)
                .active(this::isVisualKeyboardVisible)
                .onMousePressed(button -> {
                    if (button != 0 || !ControlsConfig.visualKeyboardEnabled) return false;
                    ControlsConfig.visualKeyboardExpanded = !ControlsConfig.visualKeyboardExpanded;
                    ControlsConfig.save();
                    if (!ControlsConfig.visualKeyboardExpanded && model.hasVisualSelectedKey()) {
                        model.clearVisualSelectedKey();
                        rebuildRows(true);
                    } else {
                        layoutWidgets();
                    }
                    return true;
                });

        this.mouseBarToggle = new NfrTextButton(
                () -> AddonI18n.tr(showMouseBar
                        ? "neofontrender_ui_enhancements.controls.general_options_hide"
                        : "neofontrender_ui_enhancements.controls.general_options_show"),
                true)
                .active(() -> showMouseBar)
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    showMouseBar = !showMouseBar;
                    layoutWidgets();
                    return true;
                });

        this.controllerColumnToggle = new ControllerIconToggleButton();

        this.filterAll = filterButton(ControlsModel.FilterMode.ALL,
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.filter.all"));
        this.filterConflicts = filterButton(ControlsModel.FilterMode.CONFLICTS,
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.filter.conflicts",
                        model.totalConflictCount()));
        this.filterUnbound = filterButton(ControlsModel.FilterMode.UNBOUND,
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.filter.unbound"));
        this.filterModified = filterButton(ControlsModel.FilterMode.MODIFIED,
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.filter.modified"));

        this.mouseBar = new ControlsMouseBar(model.options());
        this.visualKeyboardPanel = new VisualKeyboardPanel(
                model,
                () -> capturingBinding,
                this::applyVirtualKeyBinding,
                () -> {
                    rebuildCategories();
                    rebuildRows(true);
                });
        this.categoryList = new ControlsVirtualList(sodium ? 18 : 22, sodium ? 1 : 2);
        this.categoryPane = new NfrScrollablePane(categoryList);
        this.bindingList = new ControlsVirtualList(sodium ? 18 : ROW_HEIGHT, sodium ? 1 : 3);
        this.bindingPane = new NfrScrollablePane(bindingList);

        child(searchField);
        child(keyLookupButton);
        child(visualKeyboardToggle);
        child(mouseBarToggle);
        child(controllerColumnToggle);
        child(filterAll);
        child(filterConflicts);
        child(filterUnbound);
        child(filterModified);
        child(mouseBar);
        child(visualKeyboardPanel);
        child(categoryPane.widget());
        child(bindingPane.widget());

        rebuildCategories();
        rebuildRows(false);
    }

    void setCapturingBinding(@Nullable KeyBinding binding) {
        this.capturingBinding = binding;
    }

    boolean isVisualKeyboardVisible() {
        return ControlsConfig.visualKeyboardEnabled && ControlsConfig.visualKeyboardExpanded;
    }

    boolean isSearchFocused() {
        return searchField.isValid() && searchField.isFocused();
    }

    boolean handleCapturedMouseClick(int mouseButton) {
        return isVisualKeyboardVisible() && visualKeyboardPanel.handleCapturedMouseClick(mouseButton);
    }

    boolean handlePhysicalKeyHighlight(int keyCode, KeyModifier activeModifier) {
        if (!isVisualKeyboardVisible() || isSearchFocused()) return false;
        return visualKeyboardPanel.onPhysicalKeyPressed(keyCode, activeModifier);
    }

    boolean clearVisualSelectionIfActive() {
        if (!model.hasVisualSelectedKey()) return false;
        model.clearVisualSelectedKey();
        rebuildRows(true);
        return true;
    }

    void highlightVisualKey(int keyCode, KeyModifier modifier) {
        visualKeyboardPanel.highlightKey(keyCode, modifier);
    }

    boolean isConfirmResetAll() {
        return confirmResetAll;
    }

    void resetActiveCategory() {
        confirmResetAll = false;
        String activeCat = bindingList.activeAnchorAt(bindingPane.getScrollY());
        model.resetCategory(activeCat == null ? ControlsModel.ALL_CATEGORIES : activeCat);
        rebuildCategories();
        rebuildRows(false);
    }

    void triggerResetAll() {
        if (!confirmResetAll) {
            confirmResetAll = true;
            return;
        }
        confirmResetAll = false;
        model.resetAll();
        rebuildCategories();
        rebuildRows(false);
    }

    private void applyVirtualKeyBinding(int keyCode, KeyModifier modifier) {
        KeyBinding target = capturingBinding;
        if (target == null) return;
        model.setBinding(target, keyCode, modifier);
        onCancelCaptures.run();
        refreshAfterMutation();
    }

    void refreshAfterMutation() {
        confirmResetAll = false;
        rebuildCategories();
        rebuildRows(false);
    }

    private NfrTextButton filterButton(ControlsModel.FilterMode mode,
                                       java.util.function.Supplier<String> label) {
        return new NfrTextButton(label, true)
                .active(() -> model.filterMode() == mode)
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    model.filterMode(mode);
                    rebuildRows(true);
                    return true;
                });
    }

    private String keyLookupLabel() {
        if (!model.isKeyLookupActive()) {
            return AddonI18n.tr("neofontrender_ui_enhancements.controls.key_lookup");
        }
        if (model.lookupKeyCode() == 0) {
            return AddonI18n.tr("neofontrender_ui_enhancements.controls.key_lookup_waiting");
        }
        return AddonI18n.tr("neofontrender_ui_enhancements.controls.key_lookup_value",
                formatKeyCombo(model.lookupKeyCode(), model.lookupModifier()));
    }

    private String controllerToggleLabel() {
        return AddonI18n.tr(ControlsConfig.showControllerColumnInKeyboardTab
                ? "neofontrender_ui_enhancements.controls.inline_controller_on"
                : "neofontrender_ui_enhancements.controls.inline_controller_off");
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
            String label = cat.conflictCount() > 0
                    ? cat.displayName() + " (" + cat.totalCount() + " !" + cat.conflictCount() + ")"
                    : cat.displayName() + " (" + cat.totalCount() + ")";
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
        if (isValid()) layoutWidgets();
    }

    private void rebuildRows(boolean resetScroll) {
        model.selectedCategory(ControlsModel.ALL_CATEGORIES);
        List<KeyBinding> filtered = model.filteredBindings();
        boolean showController = ControlsControllerExtensions.isAvailable()
                && ControlsConfig.showControllerColumnInKeyboardTab;
        List<IWidget> rows = new ArrayList<>(filtered.size() + 16);
        Map<IWidget, String> anchors = new IdentityHashMap<>();
        String currentCategory = null;
        for (KeyBinding binding : filtered) {
            if (!binding.getKeyCategory().equals(currentCategory)) {
                currentCategory = binding.getKeyCategory();
                NfrSectionDivider divider = new NfrSectionDivider(ControlsModel.translate(currentCategory));
                rows.add(divider);
                anchors.put(divider, currentCategory);
            }
            rows.add(new KeyboardBindingRow(binding, showController));
        }
        bindingList.setRowsWithAnchors(rows, anchors);
        if (resetScroll) {
            bindingPane.resetScroll();
        }
        if (isValid()) layoutWidgets();
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        ControlsControllerExtension controller = ControlsControllerExtensions.current();
        if (controller != null && controller.isCapturingAny()) {
            String captured = controller.pollKeyBindingCapture();
            if (captured != null) {
                rebuildRows(false);
            }
        }
        super.draw(context, widgetTheme);
    }

    @Override
    public boolean layoutWidgets() {
        int width = Math.max(0, getArea().w());
        int height = Math.max(0, getArea().h());
        boolean hasController = ControlsControllerExtensions.isAvailable();
        controllerColumnToggle.setEnabled(hasController);

        int y = 0;
        boolean visualEnabled = ControlsConfig.visualKeyboardEnabled;
        visualKeyboardToggle.setEnabled(visualEnabled);

        int lookupW = 92;
        int visualToggleW = visualEnabled ? 82 : 0;
        int mouseToggleW = 80;
        int ctrlToggleW = hasController ? 28 : 0;
        int rightButtonsW = lookupW
                + (visualEnabled ? GAP + visualToggleW : 0)
                + GAP + mouseToggleW
                + (hasController ? GAP + ctrlToggleW : 0);
        int searchW = Math.max(80, width - rightButtonsW - GAP);

        NfrLayout.place(searchField, 0, y, searchW, TOOLBAR_HEIGHT);
        int bx = searchW + GAP;
        NfrLayout.place(keyLookupButton, bx, y, lookupW, TOOLBAR_HEIGHT);
        bx += lookupW + GAP;
        if (visualEnabled) {
            NfrLayout.place(visualKeyboardToggle, bx, y, visualToggleW, TOOLBAR_HEIGHT);
            bx += visualToggleW + GAP;
        } else {
            NfrLayout.place(visualKeyboardToggle, 0, 0, 0, 0);
        }
        NfrLayout.place(mouseBarToggle, bx, y, mouseToggleW, TOOLBAR_HEIGHT);
        if (hasController) {
            bx += mouseToggleW + GAP;
            NfrLayout.place(controllerColumnToggle, bx, y, Math.max(0, width - bx), TOOLBAR_HEIGHT);
        } else {
            NfrLayout.place(controllerColumnToggle, 0, 0, 0, 0);
        }
        y += TOOLBAR_HEIGHT + GAP;

        // Filter row
        int filterW = Math.max(60, Math.min(110, (width - GAP * 3) / 4));
        NfrLayout.place(filterAll, 0, y, filterW, FILTER_HEIGHT);
        NfrLayout.place(filterConflicts, filterW + GAP, y, filterW, FILTER_HEIGHT);
        NfrLayout.place(filterUnbound, (filterW + GAP) * 2, y, filterW, FILTER_HEIGHT);
        NfrLayout.place(filterModified, (filterW + GAP) * 3, y, filterW, FILTER_HEIGHT);
        y += FILTER_HEIGHT + GAP;

        mouseBar.setEnabled(showMouseBar);
        if (showMouseBar) {
            NfrLayout.place(mouseBar, 0, y, width, MOUSE_BAR_HEIGHT);
            y += MOUSE_BAR_HEIGHT + GAP;
        } else {
            NfrLayout.place(mouseBar, 0, 0, 0, 0);
        }

        boolean showVisual = isVisualKeyboardVisible();
        visualKeyboardPanel.setEnabled(showVisual);
        if (showVisual) {
            int availableForBody = Math.max(0, height - y);
            int visualH = visualKeyboardPanel.preferredHeight(availableForBody);
            NfrLayout.place(visualKeyboardPanel, 0, y, width, visualH);
            y += visualH + GAP;
        } else {
            NfrLayout.place(visualKeyboardPanel, 0, 0, 0, 0);
        }

        int bodyHeight = Math.max(0, height - y);
        int sidebarW = Math.min(SIDEBAR_WIDTH, Math.max(110, width / 4));
        int listX = sidebarW + GAP;
        int listW = Math.max(0, width - listX);

        int catContentH = Math.max(bodyHeight, categoryList.preferredHeight());
        categoryPane.layout(0, y, sidebarW, bodyHeight, Math.max(0, sidebarW - 6), catContentH);

        int bindContentH = Math.max(bodyHeight, bindingList.preferredHeight());
        bindingPane.layout(listX, y, listW, bodyHeight, Math.max(0, listW - 6), bindContentH);
        return true;
    }

    static String formatKeyCombo(int keyCode, KeyModifier modifier) {
        if (keyCode == 0) {
            return AddonI18n.tr("neofontrender_ui_enhancements.controls.unbound");
        }
        String keyName;
        if (keyCode < 0) {
            int mouseBtn = keyCode + 100;
            String raw = Mouse.getButtonName(mouseBtn);
            keyName = raw == null ? ("Mouse " + mouseBtn) : raw;
        } else {
            String raw = Keyboard.getKeyName(keyCode);
            keyName = raw == null ? ("Key " + keyCode) : raw;
        }
        if (modifier != null && modifier != KeyModifier.NONE) {
            return modifier.name() + " + " + keyName;
        }
        return keyName;
    }

    private final class ControllerIconToggleButton extends Widget<ControllerIconToggleButton>
            implements Interactable {
        private ControllerIconToggleButton() {
            background(new Rectangle().color(0xB0000000));
            hoverBackground(new Rectangle().color(0xB8333333));
            tooltipDynamic(rich -> rich.addLine(AddonI18n.tr(
                    ControlsConfig.showControllerColumnInKeyboardTab
                            ? "neofontrender_ui_enhancements.controls.inline_controller_on"
                            : "neofontrender_ui_enhancements.controls.inline_controller_off")));
        }

        @Override
        public @org.jetbrains.annotations.NotNull Result onMousePressed(int mouseButton) {
            if (mouseButton != 0) return Result.IGNORE;
            ControlsConfig.showControllerColumnInKeyboardTab =
                    !ControlsConfig.showControllerColumnInKeyboardTab;
            ControlsConfig.save();
            rebuildRows(false);
            return Result.SUCCESS;
        }

        @Override
        public void drawBackground(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
            if (ControlsConfig.showControllerColumnInKeyboardTab) {
                NfrTextButton.drawSelectedBackground(getArea().w(), getArea().h());
            } else {
                super.drawBackground(context, widgetTheme);
            }
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
            int w = getArea().w();
            int h = getArea().h();
            boolean on = ControlsConfig.showControllerColumnInKeyboardTab;
            int cx = w / 2;
            int cy = h / 2;
            int body = on ? 0xFFE2F2FE : 0xFF94A3B8;
            int accent = on ? 0xFF38BDF8 : 0xFF475569;
            // Compact gamepad icon: bridge, left/right grips, D-pad, ABXY dots
            Gui.drawRect(cx - 6, cy - 3, cx + 6, cy + 2, body);
            Gui.drawRect(cx - 8, cy - 1, cx - 5, cy + 4, body);
            Gui.drawRect(cx + 5, cy - 1, cx + 8, cy + 4, body);
            Gui.drawRect(cx - 5, cy - 1, cx - 2, cy, accent);
            Gui.drawRect(cx - 4, cy - 2, cx - 3, cy + 1, accent);
            Gui.drawRect(cx + 3, cy - 2, cx + 4, cy - 1, accent);
            Gui.drawRect(cx + 4, cy, cx + 5, cy + 1, accent);
        }
    }

    private final class KeyboardBindingRow extends ParentWidget<KeyboardBindingRow> implements ILayoutWidget {
        private final KeyBinding binding;
        private final boolean showController;
        private final NfrTextButton keyButton;
        private final NfrTextButton unbindButton;
        private final NfrTextButton resetButton;
        @Nullable
        private final NfrTextButton controllerBindButton;
        @Nullable
        private final NfrTextButton controllerClearButton;

        private KeyboardBindingRow(KeyBinding binding, boolean showController) {
            this.binding = binding;
            this.showController = showController;
            background(new Rectangle().color(0x88000000));
            hoverBackground(new Rectangle().color(0xA8242424));

            this.keyButton = new NfrTextButton(this::keyButtonLabel, true)
                    .active(() -> capturingBinding == binding)
                    .onMousePressed(button -> {
                        if (button != 0) return false;
                        onStartKeyCapture.accept(binding);
                        return true;
                    });
            this.unbindButton = new NfrTextButton(() -> "×", true)
                    .onMousePressed(button -> {
                        if (button != 0) return false;
                        if (capturingBinding == binding) onCancelCaptures.run();
                        model.unbind(binding);
                        refreshAfterMutation();
                        return true;
                    });
            this.resetButton = new NfrTextButton(
                    () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.reset_short"), true)
                    .onMousePressed(button -> {
                        if (button != 0) return false;
                        if (capturingBinding == binding) onCancelCaptures.run();
                        model.resetBinding(binding);
                        refreshAfterMutation();
                        return true;
                    });

            child(keyButton);
            child(unbindButton);
            child(resetButton);

            if (showController) {
                String desc = binding.getKeyDescription();
                this.controllerBindButton = new NfrTextButton(() -> controllerButtonLabel(desc), true)
                        .active(() -> {
                            ControlsControllerExtension ext = ControlsControllerExtensions.current();
                            return ext != null && ext.isCapturing(desc);
                        })
                        .onMousePressed(button -> {
                            if (button != 0) return false;
                            ControlsControllerExtension ext = ControlsControllerExtensions.current();
                            if (ext == null) return false;
                            onCancelCaptures.run();
                            if (ext.isCapturing(desc)) ext.cancelCapture();
                            else ext.beginCapture(desc);
                            return true;
                        });
                this.controllerClearButton = new NfrTextButton(() -> "×", true)
                        .onMousePressed(button -> {
                            if (button != 0) return false;
                            ControlsControllerExtension ext = ControlsControllerExtensions.current();
                            if (ext == null) return false;
                            ext.clearBinding(desc);
                            rebuildRows(false);
                            return true;
                        });
                child(controllerBindButton);
                child(controllerClearButton);
            } else {
                this.controllerBindButton = null;
                this.controllerClearButton = null;
            }
        }

        private String keyButtonLabel() {
            if (capturingBinding == binding) {
                return "> " + AddonI18n.tr("neofontrender_ui_enhancements.controls.press_key") + " <";
            }
            if (binding.getKeyCode() == 0) {
                return AddonI18n.tr("neofontrender_ui_enhancements.controls.unbound");
            }
            String name = binding.getDisplayName();
            return model.hasConflict(binding) ? ("! " + name) : name;
        }

        private String controllerButtonLabel(String description) {
            ControlsControllerExtension ext = ControlsControllerExtensions.current();
            if (ext == null) return "-";
            if (ext.isCapturing(description)) {
                return ext.isCaptureArmed()
                        ? AddonI18n.tr("neofontrender_ui_enhancements.controls.controller_press")
                        : AddonI18n.tr("neofontrender_ui_enhancements.controls.controller_release");
            }
            String label = ext.bindingLabel(description);
            if (label.isEmpty()) {
                return AddonI18n.tr("neofontrender_ui_enhancements.controls.unbound");
            }
            int uses = ext.bindingUseCount(description);
            return uses > 1 ? (label + " (×" + uses + ")") : label;
        }

        @Override
        public boolean layoutWidgets() {
            int w = Math.max(0, getArea().w());
            int h = Math.max(0, getArea().h());
            int bh = Math.max(16, h - 4);
            int by = (h - bh) / 2;

            int clearW = 20;
            int resetW = 40;
            int ctrlW = showController ? Math.min(116, Math.max(82, w / 5)) : 0;
            int ctrlTotal = showController ? (ctrlW + 2 + clearW + 6) : 0;
            int keyW = Math.min(124, Math.max(84, w / 4));
            int rightBlock = keyW + 2 + clearW + 2 + resetW + ctrlTotal + 4;

            int x = Math.max(100, w - rightBlock);
            NfrLayout.place(keyButton, x, by, keyW, bh);
            x += keyW + 2;
            NfrLayout.place(unbindButton, x, by, clearW, bh);
            x += clearW + 2;
            NfrLayout.place(resetButton, x, by, resetW, bh);
            if (showController && controllerBindButton != null && controllerClearButton != null) {
                x += resetW + 6;
                NfrLayout.place(controllerBindButton, x, by, ctrlW, bh);
                x += ctrlW + 2;
                NfrLayout.place(controllerClearButton, x, by, clearW, bh);
            }
            return true;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
            boolean conflict = model.hasConflict(binding);
            boolean modified = model.isModified(binding);
            if (conflict) {
                Gui.drawRect(0, 0, 3, getArea().h(), 0xFFEF4444);
            } else if (modified) {
                Gui.drawRect(0, 0, 3, getArea().h(), 0xFF38BDF8);
            }
            Platform.setupDrawFont();
            Minecraft mc = Minecraft.getMinecraft();
            int maxLabelW = Math.max(40, keyButton.getArea().rx - 10);
            String title = ControlsModel.translate(binding.getKeyDescription());
            String trimmed = mc.fontRenderer.trimStringToWidth(title, maxLabelW);
            int textY = Math.max(0, (getArea().h() - mc.fontRenderer.FONT_HEIGHT) / 2);
            int color = conflict ? 0xFFFCA5A5 : (modified ? 0xFFE0F2FE : 0xFFE2E8F0);
            mc.fontRenderer.drawStringWithShadow(trimmed, 8, textY, color);
            super.draw(context, widgetTheme);
        }
    }
}
