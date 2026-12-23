package neofontrender.addons.controls;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.value.DoubleValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import neofontrender.client.gui.component.base.NfrDecimalSlider;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrTextButton;

/** Compact bar exposing vanilla GuiControls mouse and auto-jump options. */
final class ControlsMouseBar extends ParentWidget<ControlsMouseBar> implements ILayoutWidget {
    private static final int GAP = 6;
    private final GameSettings options;
    private final NfrDecimalSlider sensitivity;
    private final NfrTextButton invertMouse;
    private final NfrTextButton touchscreen;
    private final NfrTextButton autoJump;

    ControlsMouseBar(GameSettings options) {
        this.options = options;
        this.sensitivity = new NfrDecimalSlider(
                () -> I18n.format("options.sensitivity"),
                this::sensitivityText);
        this.sensitivity.bounds(0.0D, 1.0D);
        this.sensitivity.value(new DoubleValue.Dynamic(
                () -> options == null ? 0.5D : options.mouseSensitivity,
                value -> {
                    if (options != null) {
                        options.mouseSensitivity = (float) Math.max(0.0D, Math.min(1.0D, value));
                    }
                }));

        this.invertMouse = new NfrTextButton(
                () -> I18n.format("options.invertMouse") + ": " + onOff(options != null && options.invertMouse),
                true)
                .onMousePressed(button -> {
                    if (button != 0 || options == null) return false;
                    options.invertMouse = !options.invertMouse;
                    return true;
                });

        this.touchscreen = new NfrTextButton(
                () -> I18n.format("options.touchscreen") + ": " + onOff(options != null && options.touchscreen),
                true)
                .onMousePressed(button -> {
                    if (button != 0 || options == null) return false;
                    options.touchscreen = !options.touchscreen;
                    return true;
                });

        this.autoJump = new NfrTextButton(
                () -> I18n.format("options.autoJump") + ": " + onOff(options != null && options.autoJump),
                true)
                .onMousePressed(button -> {
                    if (button != 0 || options == null) return false;
                    options.autoJump = !options.autoJump;
                    return true;
                });

        child(sensitivity);
        child(invertMouse);
        child(touchscreen);
        child(autoJump);
    }

    private String sensitivityText() {
        float value = options == null ? 0.5F : options.mouseSensitivity;
        if (value <= 0.001F) return I18n.format("options.sensitivity.min");
        if (value >= 0.999F) return I18n.format("options.sensitivity.max");
        return Math.round(value * 200.0F) + "%";
    }

    private static String onOff(boolean enabled) {
        return I18n.format(enabled ? "options.on" : "options.off");
    }

    @Override
    public boolean layoutWidgets() {
        int width = Math.max(0, getArea().w());
        int height = Math.max(0, getArea().h());
        int toggleW = Math.max(84, (width - GAP * 3) / 4);
        int sliderW = Math.max(100, width - toggleW * 3 - GAP * 3);
        int x = 0;
        NfrLayout.place(sensitivity, x, 0, sliderW, height);
        x += sliderW + GAP;
        NfrLayout.place(invertMouse, x, 0, toggleW, height);
        x += toggleW + GAP;
        NfrLayout.place(touchscreen, x, 0, toggleW, height);
        x += toggleW + GAP;
        NfrLayout.place(autoJump, x, 0, Math.max(0, width - x), height);
        return true;
    }
}
