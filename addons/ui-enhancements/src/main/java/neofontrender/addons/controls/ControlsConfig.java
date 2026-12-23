package neofontrender.addons.controls;

import neofontrender.addons.ui.UiEnhancementsConfig;
import neofontrender.api.config.NfrConfigFile;

/** Configuration for UIE's modern Controls screen replacement and inline controller column. */
public final class ControlsConfig {
    public static boolean enabled = true;
    public static boolean showControllerColumnInKeyboardTab = true;
    public static boolean wheelEnabled = true;
    public static boolean visualKeyboardEnabled = true;
    public static boolean visualKeyboardExpanded = true;

    private ControlsConfig() {}

    public static void load() {
        NfrConfigFile file = UiEnhancementsConfig.file();
        file.define("controls.enabled", true,
                "Replace vanilla GuiControls with Revo UI's modern tabbed Controls screen.");
        file.define("controls.showControllerColumnInKeyboardTab", true,
                "Show inline controller binding column inside the Keyboard & Mouse tab when controller addon is installed.");
        file.define("controls.wheelEnabled", true,
                "Enable the in-game radial action wheel overlay.");
        file.define("controls.visualKeyboardEnabled", true,
                "Enable the collapsible visual keyboard binding panel in the Keyboard & Mouse tab.");
        file.define("controls.visualKeyboardExpanded", true,
                "Remember whether the visual keyboard binding panel is expanded.");
        enabled = file.getBoolean("controls.enabled", true);
        showControllerColumnInKeyboardTab = file.getBoolean("controls.showControllerColumnInKeyboardTab", true);
        wheelEnabled = file.getBoolean("controls.wheelEnabled", true);
        visualKeyboardEnabled = file.getBoolean("controls.visualKeyboardEnabled", true);
        visualKeyboardExpanded = file.getBoolean("controls.visualKeyboardExpanded", true);
        file.save();
    }

    public static void save() {
        NfrConfigFile file = UiEnhancementsConfig.file();
        file.set("controls.enabled", enabled);
        file.set("controls.showControllerColumnInKeyboardTab", showControllerColumnInKeyboardTab);
        file.set("controls.wheelEnabled", wheelEnabled);
        file.set("controls.visualKeyboardEnabled", visualKeyboardEnabled);
        file.set("controls.visualKeyboardExpanded", visualKeyboardExpanded);
        file.save();
    }
}
