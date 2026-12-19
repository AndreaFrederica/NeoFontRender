package neofontrender.addons.ui;

import net.minecraftforge.fml.common.Loader;

public final class UiExtras {
    private UiExtras() {}

    public static boolean available() {
        return Loader.isModLoaded("neofontrender_ui_enhancements_extras");
    }
}
