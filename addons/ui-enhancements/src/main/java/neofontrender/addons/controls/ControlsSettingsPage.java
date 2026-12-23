package neofontrender.addons.controls;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.widget.ParentWidget;
import net.minecraft.client.Minecraft;
import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.addons.ui.NfrUiEnhancements;
import neofontrender.addons.ui.UiFeatures;
import neofontrender.api.client.settings.NfrFeature;
import neofontrender.api.client.settings.NfrSettingsPage;
import neofontrender.api.client.settings.NfrSettingsPageContext;
import neofontrender.api.client.settings.NfrSettingsPageSession;
import neofontrender.client.gui.component.base.NfrOptionsGrid;
import neofontrender.client.gui.component.base.NfrScrollablePane;
import neofontrender.client.gui.component.base.NfrTextButton;
import neofontrender.client.gui.component.business.NfrSettingsControls;

/** UIE settings page for modern Controls replacement and radial action wheel options. */
final class ControlsSettingsPage implements NfrSettingsPage {
    @Override
    public String id() {
        return NfrUiEnhancements.MOD_ID + ":controls";
    }

    @Override
    public String titleKey() {
        return "neofontrender_ui_enhancements.controls.settings_title";
    }

    @Override
    public String title() {
        return AddonI18n.tr(titleKey());
    }

    @Override
    public int order() {
        return 1005;
    }

    @Override
    public NfrSettingsPageSession createSession() {
        return new Session();
    }

    private static final class Session implements NfrSettingsPageSession {
        private final boolean originalEnabled = ControlsConfig.enabled;
        private final boolean originalInlineController = ControlsConfig.showControllerColumnInKeyboardTab;
        private final boolean originalWheelEnabled = ControlsConfig.wheelEnabled;
        private final boolean originalVisualKeyboardEnabled = ControlsConfig.visualKeyboardEnabled;

        @Override public java.util.List<NfrFeature> features() {
            return java.util.List.of(
                    UiFeatures.toggle(NfrFeature.Group.CONTROLS, "feature.controls", "feature.controls.help",
                            () -> ControlsConfig.enabled, value -> ControlsConfig.enabled = value),
                    UiFeatures.toggle(NfrFeature.Group.CONTROLS, "feature.wheel", "feature.wheel.help",
                            () -> ControlsConfig.wheelEnabled, value -> ControlsConfig.wheelEnabled = value));
        }

        @Override
        public IWidget createView(NfrSettingsPageContext context) {
            NfrSettingsControls c = context.controls();
            NfrOptionsGrid grid = c.grid()
                    .add(c.toggleText(
                            () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.opt.enabled"),
                            () -> "",
                            () -> ControlsConfig.enabled,
                            value -> ControlsConfig.enabled = value))
                    .add(c.toggleText(
                            () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.opt.inline_controller"),
                            () -> "",
                            () -> ControlsConfig.showControllerColumnInKeyboardTab,
                            value -> ControlsConfig.showControllerColumnInKeyboardTab = value))
                    .add(c.toggleText(
                            () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.opt.wheel_enabled"),
                            () -> "",
                            () -> ControlsConfig.wheelEnabled,
                            value -> ControlsConfig.wheelEnabled = value))
                    .add(c.toggleText(
                            () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.opt.visual_keyboard_enabled"),
                            () -> "",
                            () -> ControlsConfig.visualKeyboardEnabled,
                            value -> ControlsConfig.visualKeyboardEnabled = value))
                    .add(new NfrTextButton(
                            () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.opt.open_controls"), true)
                            .onMousePressed(button -> {
                                if (button != 0) return false;
                                ControlsConfig.save();
                                Minecraft mc = Minecraft.getMinecraft();
                                ControlsScreen.open(mc.currentScreen, mc.gameSettings, ControlsScreen.Tab.KEYBOARD, true, c.draft().sodiumSettings);
                                return true;
                            }))
                    .add(new NfrTextButton(
                            () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.opt.open_wheel_editor"), true)
                            .onMousePressed(button -> {
                                if (button != 0) return false;
                                ControlsConfig.save();
                                Minecraft mc = Minecraft.getMinecraft();
                                ControlsScreen.open(mc.currentScreen, mc.gameSettings, ControlsScreen.Tab.WHEEL, true, c.draft().sodiumSettings);
                                return true;
                            }));
            return new PageView(grid);
        }

        @Override
        public void apply() {
            ControlsConfig.save();
        }

        @Override
        public void cancel() {
            ControlsConfig.enabled = originalEnabled;
            ControlsConfig.showControllerColumnInKeyboardTab = originalInlineController;
            ControlsConfig.wheelEnabled = originalWheelEnabled;
            ControlsConfig.visualKeyboardEnabled = originalVisualKeyboardEnabled;
        }
    }

    private static final class PageView extends ParentWidget<PageView> implements ILayoutWidget {
        private final NfrOptionsGrid grid;
        private final NfrScrollablePane pane;

        private PageView(NfrOptionsGrid grid) {
            this.grid = grid;
            this.pane = new NfrScrollablePane(grid);
            child(pane.widget());
        }

        @Override
        public boolean layoutWidgets() {
            int width = Math.max(0, getArea().w());
            int height = Math.max(0, getArea().h());
            int innerW = Math.max(0, width - 6);
            int contentH = Math.max(height, grid.preferredHeight(innerW));
            pane.layout(0, 0, width, height, innerW, contentH);
            return true;
        }
    }
}
