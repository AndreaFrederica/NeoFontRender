package neofontrender.client.gui.component.base;

import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Platform;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.api.navigation.NavigationAction;
import com.cleanroommc.modularui.api.navigation.NavigationInfo;
import com.cleanroommc.modularui.api.navigation.NavigationRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Shared text button with stable font drawing for ModularUI screens. */
public class NfrTextButton extends ButtonWidget<NfrTextButton> {
    private final Supplier<String> label;
    private final boolean centered;
    private BooleanSupplier active;

    public NfrTextButton(Supplier<String> label, boolean centered) {
        this.label = label;
        this.centered = centered;
        navigationInfo(NavigationInfo.builder(NavigationRole.BUTTON)
                .label(label)
                .actions(NavigationAction.ACTIVATE, NavigationAction.SECONDARY)
                .build());
        NfrSettingsSearch.register(this, label, "button", "action");
    }

    public NfrTextButton active(BooleanSupplier active) {
        this.active = active;
        return this;
    }

    @Override
    public void drawBackground(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        if (active != null && active.getAsBoolean()) {
            drawSelectedBackground(getArea().w(), getArea().h());
        } else {
            super.drawBackground(context, widgetTheme);
        }
    }

    public static void drawSelectedBackground(int width, int height) {
        Gui.drawRect(0, 0, width, height, 0xB0003438);
        Gui.drawRect(0, 0, Math.min(2, width), height, 0xFF00DCE8);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        super.draw(context, widgetTheme);
        Platform.setupDrawFont();
        Minecraft mc = Minecraft.getMinecraft();
        String text = label.get();
        int inset = textInset();
        String visible = mc.fontRenderer.trimStringToWidth(text, Math.max(1, getArea().w() - inset - 4));
        int x = centered ? Math.max(inset, (getArea().w() - mc.fontRenderer.getStringWidth(visible)) / 2) : inset;
        int y = Math.max(0, (getArea().h() - mc.fontRenderer.FONT_HEIGHT) / 2);
        mc.fontRenderer.drawString(visible, x, y, 0xFFFFFF);
    }

    protected int textInset() {
        return 4;
    }
}
