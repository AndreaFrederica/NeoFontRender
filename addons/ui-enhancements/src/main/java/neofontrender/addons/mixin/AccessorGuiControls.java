package neofontrender.addons.mixin;

import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.GameSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiControls.class)
public interface AccessorGuiControls {
    @Accessor("parentScreen")
    GuiScreen nfrUi$getParentScreen();

    @Accessor("options")
    GameSettings nfrUi$getOptions();
}
