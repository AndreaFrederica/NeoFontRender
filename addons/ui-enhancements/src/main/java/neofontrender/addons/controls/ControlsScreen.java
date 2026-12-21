package neofontrender.addons.controls;

import cc.sirrus.modernconfig.ui.widget.SettingsTheme;
import cc.sirrus.modernconfig.ui.widget.SettingsActions;
import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.factory.ClientGUI;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.api.event.InputModifiers;
import com.cleanroommc.modularui.widget.ParentWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.KeyModifier;
import neofontrender.addons.api.input.ControlsControllerExtension;
import neofontrender.addons.api.input.ControlsControllerExtensions;
import neofontrender.addons.controls.wheel.ActionWheelConfig;
import neofontrender.addons.controls.wheel.ActionWheelProfile;
import neofontrender.addons.mixin.AccessorGuiControls;
import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrTextButton;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.input.Keyboard;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * Modern tabbed Controls screen replacing vanilla GuiControls.
 * Provides top tabs for Keyboard & Mouse, Controller (when addon present), and Action Wheel.
 */
public final class ControlsScreen {
    private static final String OWNER = "neofontrender_ui_enhancements";
    private static boolean vanillaBypassOnce;

    public enum Tab { KEYBOARD, CONTROLLER, WHEEL }

    private ControlsScreen() {}

    public static boolean consumeVanillaBypass() {
        if (!vanillaBypassOnce) return false;
        vanillaBypassOnce = false;
        return true;
    }

    public static void open(GuiControls host) {
        AccessorGuiControls access = (AccessorGuiControls) host;
        open(access.nfrUi$getParentScreen(), access.nfrUi$getOptions(), Tab.KEYBOARD, true);
    }

    public static void open(@Nullable GuiScreen parentScreen, GameSettings options, Tab initialTab) {
        open(parentScreen, options, initialTab, true);
    }

    public static void open(@Nullable GuiScreen parentScreen, GameSettings options,
                            Tab initialTab, boolean pausesGame) {
        open(parentScreen, options, initialTab, pausesGame, SettingsTheme.sodium());
    }

    public static void open(@Nullable GuiScreen parentScreen, GameSettings options,
                            Tab initialTab, boolean pausesGame, boolean sodium) {
        ControlsModel model = new ControlsModel(options);
        ModularPanel panel = new ModularPanel("revo_controls").relativeToScreen().full();
        if (sodium || Minecraft.getMinecraft().world == null) {
            panel.disableThemeBackground(true).disableHoverThemeBackground(true);
        }
        RootLayout root = new RootLayout(parentScreen, options, model, initialTab, sodium);
        panel.child(root.relativeToParent().full());
        ClientGUI.open(new ControlsModularScreen(parentScreen, model, root, panel)
                .useTheme(SettingsTheme.id(sodium))
                .pausesGame(pausesGame));
    }

    private static final class ControlsModularScreen extends ModularScreen {
        @Nullable
        private final GuiScreen parentScreen;
        private final ControlsModel model;
        private final RootLayout root;

        private ControlsModularScreen(@Nullable GuiScreen parentScreen, ControlsModel model,
                                      RootLayout root, ModularPanel panel) {
            super(OWNER, panel);
            this.parentScreen = parentScreen;
            this.model = model;
            this.root = root;
        }

        @Override
        public void onClose() {
            root.cancelAllCaptures();
            if (!root.cancelled) {
                model.saveOptions();
                ActionWheelConfig.save();
            }
            super.onClose();
        }

        @Override
        public boolean onKeyPressed(char typedChar, int keyCode, InputModifiers modifiers) {
            if (root.isItemPickerOpen()) {
                if (keyCode == Keyboard.KEY_ESCAPE) {
                    root.closeItemPicker();
                    return true;
                }
                return super.onKeyPressed(typedChar, keyCode, modifiers);
            }
            if (root.handleCapturedKey(keyCode)) {
                return true;
            }
            if (keyCode == Keyboard.KEY_ESCAPE) {
                root.closeAndSave();
                return true;
            }
            return super.onKeyPressed(typedChar, keyCode, modifiers);
        }

        @Override
        public boolean onKeyRelease(char typedChar, int keyCode, InputModifiers modifiers) {
            if (!root.isItemPickerOpen() && root.handleCapturedKeyRelease(keyCode)) {
                return true;
            }
            return super.onKeyRelease(typedChar, keyCode, modifiers);
        }

        @Override
        public void drawScreen() {
            Minecraft minecraft = Minecraft.getMinecraft();
            if (minecraft.world == null && parentScreen != null) {
                syncParentBackgroundSize(minecraft);
                parentScreen.drawDefaultBackground();
            }
            super.drawScreen();
        }

        @Override
        public void onResize(int width, int height) {
            super.onResize(width, height);
            syncParentBackgroundSize(Minecraft.getMinecraft());
        }

        private void syncParentBackgroundSize(Minecraft minecraft) {
            if (parentScreen == null || minecraft.world != null) return;
            ScaledResolution resolution = new ScaledResolution(minecraft);
            int width = resolution.getScaledWidth();
            int height = resolution.getScaledHeight();
            if (parentScreen.width != width || parentScreen.height != height) {
                parentScreen.setWorldAndResolution(minecraft, width, height);
            }
        }

        @Override
        public boolean onMousePressed(int mouseButton, InputModifiers modifiers) {
            if (root.handleCapturedMouse(mouseButton)) {
                return true;
            }
            return super.onMousePressed(mouseButton, modifiers);
        }
    }

    private static final class RootLayout extends ParentWidget<RootLayout> implements ILayoutWidget {
        private static final int PAD = 12;
        private static final int TOP_BAR_H = 26;
        private static final int BOTTOM_BAR_H = 24;
        private static final int GAP = 8;

        @Nullable
        private final GuiScreen parentScreen;
        private final GameSettings options;
        private final ControlsModel model;

        private final NfrTextButton keyboardTabBtn;
        private final NfrTextButton controllerTabBtn;
        private final NfrTextButton wheelTabBtn;
        private final NfrTextButton vanillaBtn;
        private final NfrTextButton resetCategoryBtn;
        private final NfrTextButton resetAllBtn;
        private final SettingsActions actions;
        private String wheelSnapshot = ActionWheelConfig.snapshot();

        private final ControlsKeyboardTab keyboardTab;
        @Nullable
        private final ControlsControllerTab controllerTab;
        private final ControlsWheelTab wheelTab;

        private Tab activeTab;
        private boolean cancelled;
        @Nullable
        private KeyBinding capturingKeyBinding;
        @Nullable
        private ActionWheelProfile capturingWheelProfile;
        private int pendingModifierKeyCode;
        @Nullable
        private ItemPickerOverlay itemPickerOverlay;

        private RootLayout(@Nullable GuiScreen parentScreen, GameSettings options,
                           ControlsModel model, Tab initialTab, boolean sodium) {
            this.parentScreen = parentScreen;
            this.options = options;
            this.model = model;
            boolean hasController = ControlsControllerExtensions.isAvailable();
            this.activeTab = (initialTab == Tab.CONTROLLER && !hasController) ? Tab.KEYBOARD : initialTab;

            this.keyboardTabBtn = new NfrTextButton(
                    () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.tab.keyboard"), true)
                    .active(() -> activeTab == Tab.KEYBOARD)
                    .onMousePressed(b -> b == 0 && selectTab(Tab.KEYBOARD));

            this.controllerTabBtn = new NfrTextButton(
                    () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.tab.controller"), true)
                    .active(() -> activeTab == Tab.CONTROLLER)
                    .onMousePressed(b -> b == 0 && selectTab(Tab.CONTROLLER));

            this.wheelTabBtn = new NfrTextButton(
                    () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.tab.wheel"), true)
                    .active(() -> activeTab == Tab.WHEEL)
                    .onMousePressed(b -> b == 0 && selectTab(Tab.WHEEL));

            this.vanillaBtn = new NfrTextButton(
                    () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.open_vanilla"), true)
                    .onMousePressed(b -> {
                        if (b != 0) return false;
                        cancelAllCaptures();
                        model.saveOptions();
                        vanillaBypassOnce = true;
                        Minecraft.getMinecraft().displayGuiScreen(new GuiControls(parentScreen, options));
                        return true;
                    });

            this.actions = new SettingsActions(this::closeAndCancel, () -> {
                cancelAllCaptures();
                model.saveOptions();
                model.captureSnapshot();
                ActionWheelConfig.save();
                wheelSnapshot = ActionWheelConfig.snapshot();
            }, this::closeAndSave, () -> model.hasChanges() || !wheelSnapshot.equals(ActionWheelConfig.lastSaved()));

            this.keyboardTab = new ControlsKeyboardTab(model, this::startKeyCapture, this::cancelAllCaptures, sodium);
            this.controllerTab = hasController ? new ControlsControllerTab(model, sodium) : null;
            this.wheelTab = new ControlsWheelTab(model, this::startWheelKeyCapture,
                    this::cancelAllCaptures, this::openItemPicker);

            this.resetCategoryBtn = new NfrTextButton(
                    () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.reset_category"), true)
                    .onMousePressed(b -> {
                        if (b != 0) return false;
                        keyboardTab.resetActiveCategory();
                        return true;
                    });
            this.resetAllBtn = new NfrTextButton(
                    () -> AddonI18n.tr(keyboardTab.isConfirmResetAll()
                            ? "neofontrender_ui_enhancements.controls.reset_all_confirm"
                            : "neofontrender_ui_enhancements.controls.reset_all"), true)
                    .onMousePressed(b -> {
                        if (b != 0) return false;
                        keyboardTab.triggerResetAll();
                        return true;
                    });

            child(keyboardTabBtn);
            child(controllerTabBtn);
            child(wheelTabBtn);
            child(vanillaBtn);
            child(resetCategoryBtn);
            child(resetAllBtn);
            child(actions);
            child(keyboardTab);
            if (controllerTab != null) child(controllerTab);
            child(wheelTab);
        }

        private boolean selectTab(Tab tab) {
            if (tab == Tab.CONTROLLER && controllerTab == null) return false;
            cancelAllCaptures();
            this.activeTab = tab;
            if (tab == Tab.KEYBOARD) {
                keyboardTab.refreshAfterMutation();
            } else if (tab == Tab.CONTROLLER && controllerTab != null) {
                controllerTab.refresh();
            }
            layoutWidgets();
            return true;
        }

        private void startKeyCapture(KeyBinding binding) {
            cancelAllCaptures();
            this.capturingKeyBinding = binding;
            keyboardTab.setCapturingBinding(binding);
        }

        private void startWheelKeyCapture(ActionWheelProfile profile) {
            cancelAllCaptures();
            this.capturingWheelProfile = profile;
            wheelTab.setCapturingTriggerKey(true);
        }

        boolean isItemPickerOpen() {
            return itemPickerOverlay != null;
        }

        private void openItemPicker(Consumer<String> onSelect) {
            closeItemPicker();
            itemPickerOverlay = new ItemPickerOverlay(onSelect, this::closeItemPicker);
            child(itemPickerOverlay);
            itemPickerOverlay.initialise(this, false);
            layoutWidgets();
        }

        void closeItemPicker() {
            if (itemPickerOverlay != null) {
                remove(itemPickerOverlay);
                itemPickerOverlay = null;
                layoutWidgets();
            }
        }

        void cancelAllCaptures() {
            this.capturingKeyBinding = null;
            this.capturingWheelProfile = null;
            this.pendingModifierKeyCode = 0;
            keyboardTab.setCapturingBinding(null);
            wheelTab.setCapturingTriggerKey(false);
            ControlsControllerExtension ext = ControlsControllerExtensions.current();
            if (ext != null) ext.cancelCapture();
        }

        void closeAndSave() {
            cancelled = false;
            cancelAllCaptures();
            model.saveOptions();
            ActionWheelConfig.save();
            Minecraft.getMinecraft().displayGuiScreen(parentScreen);
        }

        void closeAndCancel() {
            cancelled = true;
            cancelAllCaptures();
            model.restoreInitialSnapshot();
            ActionWheelConfig.restore(wheelSnapshot);
            Minecraft.getMinecraft().displayGuiScreen(parentScreen);
        }

        boolean handleCapturedKey(int keyCode) {
            if (capturingKeyBinding != null) {
                if (keyCode == Keyboard.KEY_NONE) {
                    return true;
                }
                if (keyCode == Keyboard.KEY_ESCAPE) {
                    cancelAllCaptures();
                    return true;
                }
                if (KeyModifier.isKeyCodeModifier(keyCode)) {
                    // Defer binding until release so standalone modifier keys and combos both work.
                    this.pendingModifierKeyCode = keyCode;
                    return true;
                }
                this.pendingModifierKeyCode = 0;
                KeyModifier mod = KeyModifier.getActiveModifier();
                model.setBinding(capturingKeyBinding, keyCode, mod);
                keyboardTab.highlightVisualKey(keyCode, mod);
                cancelAllCaptures();
                keyboardTab.refreshAfterMutation();
                return true;
            }
            if (capturingWheelProfile != null) {
                if (keyCode == Keyboard.KEY_NONE) {
                    return true;
                }
                if (keyCode == Keyboard.KEY_ESCAPE) {
                    cancelAllCaptures();
                    return true;
                }
                if (KeyModifier.isKeyCodeModifier(keyCode)) {
                    this.pendingModifierKeyCode = keyCode;
                    return true;
                }
                this.pendingModifierKeyCode = 0;
                KeyModifier mod = KeyModifier.getActiveModifier();
                capturingWheelProfile.triggerKeyCode = keyCode;
                capturingWheelProfile.triggerModifier = mod == null ? "NONE" : mod.name();
                ActionWheelConfig.save();
                cancelAllCaptures();
                return true;
            }
            if (activeTab == Tab.KEYBOARD && model.isKeyLookupActive()) {
                if (keyCode == Keyboard.KEY_NONE) {
                    return true;
                }
                if (keyCode == Keyboard.KEY_ESCAPE) {
                    this.pendingModifierKeyCode = 0;
                    model.setKeyLookupActive(false);
                    keyboardTab.refreshAfterMutation();
                    return true;
                }
                if (KeyModifier.isKeyCodeModifier(keyCode)) {
                    this.pendingModifierKeyCode = keyCode;
                    return true;
                }
                this.pendingModifierKeyCode = 0;
                KeyModifier activeMod = KeyModifier.getActiveModifier();
                model.setLookupKey(keyCode, activeMod);
                keyboardTab.highlightVisualKey(keyCode, activeMod);
                keyboardTab.refreshAfterMutation();
                return true;
            }
            if (activeTab == Tab.KEYBOARD) {
                if (keyCode == Keyboard.KEY_ESCAPE && keyboardTab.clearVisualSelectionIfActive()) {
                    return true;
                }
                if (keyboardTab.handlePhysicalKeyHighlight(keyCode, KeyModifier.getActiveModifier())) {
                    return true;
                }
            }
            return false;
        }

        boolean handleCapturedKeyRelease(int keyCode) {
            if (pendingModifierKeyCode == 0 || keyCode != pendingModifierKeyCode) {
                return false;
            }
            pendingModifierKeyCode = 0;
            if (capturingKeyBinding != null) {
                model.setBinding(capturingKeyBinding, keyCode, KeyModifier.NONE);
                keyboardTab.highlightVisualKey(keyCode, KeyModifier.NONE);
                cancelAllCaptures();
                keyboardTab.refreshAfterMutation();
                return true;
            }
            if (capturingWheelProfile != null) {
                capturingWheelProfile.triggerKeyCode = keyCode;
                capturingWheelProfile.triggerModifier = KeyModifier.NONE.name();
                ActionWheelConfig.save();
                cancelAllCaptures();
                return true;
            }
            if (activeTab == Tab.KEYBOARD && model.isKeyLookupActive()) {
                model.setLookupKey(keyCode, KeyModifier.NONE);
                keyboardTab.highlightVisualKey(keyCode, KeyModifier.NONE);
                keyboardTab.refreshAfterMutation();
                return true;
            }
            return false;
        }

        boolean handleCapturedMouse(int mouseButton) {
            int encoded = mouseButton - 100;
            if (capturingKeyBinding != null) {
                if (activeTab == Tab.KEYBOARD && keyboardTab.handleCapturedMouseClick(mouseButton)) {
                    this.pendingModifierKeyCode = 0;
                    return true;
                }
                KeyModifier mod = KeyModifier.getActiveModifier();
                model.setBinding(capturingKeyBinding, encoded, mod);
                keyboardTab.highlightVisualKey(encoded, mod);
                cancelAllCaptures();
                keyboardTab.refreshAfterMutation();
                return true;
            }
            if (capturingWheelProfile != null) {
                KeyModifier mod = KeyModifier.getActiveModifier();
                capturingWheelProfile.triggerKeyCode = encoded;
                capturingWheelProfile.triggerModifier = mod == null ? "NONE" : mod.name();
                ActionWheelConfig.save();
                cancelAllCaptures();
                return true;
            }
            if (activeTab == Tab.KEYBOARD && model.isKeyLookupActive() && model.lookupKeyCode() == 0) {
                if (mouseButton != 0) {
                    this.pendingModifierKeyCode = 0;
                    model.setLookupKey(encoded, KeyModifier.getActiveModifier());
                    keyboardTab.refreshAfterMutation();
                    return true;
                }
            }
            return false;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
            Gui.drawRect(PAD, PAD + TOP_BAR_H + 3,
                    Math.max(PAD, getArea().w() - PAD), PAD + TOP_BAR_H + 4, 0x55404040);
            int bottomLineY = Math.max(PAD + TOP_BAR_H + 8, getArea().h() - PAD - BOTTOM_BAR_H - 4);
            Gui.drawRect(PAD, bottomLineY,
                    Math.max(PAD, getArea().w() - PAD), bottomLineY + 1, 0x55404040);
            super.draw(context, widgetTheme);
        }

        @Override
        public boolean layoutWidgets() {
            int w = Math.max(0, getArea().w());
            int h = Math.max(0, getArea().h());
            int innerW = Math.max(0, w - PAD * 2);
            boolean hasCtrl = controllerTab != null;
            controllerTabBtn.setEnabled(hasCtrl);

            int tabW = Math.min(116, Math.min(Math.max(82, innerW / 6), (innerW - 96) / (hasCtrl ? 3 : 2)));
            int x = PAD;
            NfrLayout.place(keyboardTabBtn, x, PAD, tabW, TOP_BAR_H);
            x += tabW + 4;
            if (hasCtrl) {
                NfrLayout.place(controllerTabBtn, x, PAD, tabW, TOP_BAR_H);
                x += tabW + 4;
            } else {
                NfrLayout.place(controllerTabBtn, 0, 0, 0, 0);
            }
            NfrLayout.place(wheelTabBtn, x, PAD, tabW, TOP_BAR_H);

            int vanillaW = 84;
            NfrLayout.place(vanillaBtn, w - PAD - vanillaW, PAD, vanillaW, TOP_BAR_H);

            int bottomY = Math.max(PAD + TOP_BAR_H + GAP, h - PAD - BOTTOM_BAR_H);
            int actionW = SettingsActions.preferredWidth(innerW);
            NfrLayout.place(actions, w - PAD - actionW, bottomY, actionW, 20);

            boolean showKeyboardResets = activeTab == Tab.KEYBOARD;
            resetCategoryBtn.setEnabled(showKeyboardResets);
            resetAllBtn.setEnabled(showKeyboardResets);
            if (showKeyboardResets) {
                int leftAvail = Math.max(0, innerW - actionW - GAP);
                int resetW = Math.min(126, Math.max(72, (leftAvail - 6) / 2));
                NfrLayout.place(resetCategoryBtn, PAD, bottomY, resetW, 20);
                NfrLayout.place(resetAllBtn, PAD + resetW + 6, bottomY, resetW, 20);
            } else {
                NfrLayout.place(resetCategoryBtn, 0, 0, 0, 0);
                NfrLayout.place(resetAllBtn, 0, 0, 0, 0);
            }

            int contentY = PAD + TOP_BAR_H + GAP;
            int contentH = Math.max(0, bottomY - contentY - GAP);

            keyboardTab.setEnabled(activeTab == Tab.KEYBOARD);
            if (activeTab == Tab.KEYBOARD) {
                NfrLayout.place(keyboardTab, PAD, contentY, innerW, contentH);
            } else {
                NfrLayout.place(keyboardTab, 0, 0, 0, 0);
            }

            if (controllerTab != null) {
                controllerTab.setEnabled(activeTab == Tab.CONTROLLER);
                if (activeTab == Tab.CONTROLLER) {
                    NfrLayout.place(controllerTab, PAD, contentY, innerW, contentH);
                } else {
                    NfrLayout.place(controllerTab, 0, 0, 0, 0);
                }
            }

            wheelTab.setEnabled(activeTab == Tab.WHEEL);
            if (activeTab == Tab.WHEEL) {
                NfrLayout.place(wheelTab, PAD, contentY, innerW, contentH);
            } else {
                NfrLayout.place(wheelTab, 0, 0, 0, 0);
            }
            if (itemPickerOverlay != null) {
                NfrLayout.place(itemPickerOverlay, 0, 0, w, h);
            }
            return true;
        }
    }
}
