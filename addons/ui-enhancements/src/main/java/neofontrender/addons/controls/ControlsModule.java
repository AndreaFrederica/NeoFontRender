package neofontrender.addons.controls;

import net.minecraftforge.common.MinecraftForge;
import neofontrender.addons.controls.wheel.ActionWheelConfig;
import neofontrender.addons.controls.wheel.ActionWheelExecutor;
import neofontrender.addons.controls.wheel.ActionWheelOverlay;
import neofontrender.addons.controls.wheel.BuiltInWheelActions;
import neofontrender.addons.ui.UiEnhancementModule;
import neofontrender.api.client.settings.NfrSettingsPageRegistry;

/** Registers UIE's modern Controls replacement, radial action wheel runtime, and settings page. */
public final class ControlsModule implements UiEnhancementModule {
    @Override
    public void preInit() {
        ControlsConfig.load();
        ActionWheelConfig.load();
    }

    @Override
    public void init() {
        BuiltInWheelActions.registerAll();
        MinecraftForge.EVENT_BUS.register(ActionWheelExecutor.INSTANCE);
        MinecraftForge.EVENT_BUS.register(ActionWheelOverlay.INSTANCE);
        NfrSettingsPageRegistry.register(new ControlsSettingsPage());
    }
}
