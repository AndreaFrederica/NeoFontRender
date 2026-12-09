package neofontrender.addons.mixin;

import net.minecraft.client.gui.GuiControls;
import neofontrender.addons.controls.ControlsConfig;
import neofontrender.addons.controls.ControlsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opens UIE's modern tabbed Controls screen when vanilla GuiControls initializes. */
@Mixin(GuiControls.class)
public abstract class MixinGuiControlsModularBridge {
    @Unique private boolean nfrUi$openingModularView;

    @Inject(method = "initGui", at = @At("TAIL"))
    private void nfrUi$openModularControls(CallbackInfo ci) {
        if (nfrUi$openingModularView || !ControlsConfig.enabled
                || ((Object) this).getClass() != GuiControls.class) {
            return;
        }
        if (ControlsScreen.consumeVanillaBypass()) {
            return;
        }
        nfrUi$openingModularView = true;
        ControlsScreen.open((GuiControls) (Object) this);
        nfrUi$openingModularView = false;
    }
}
