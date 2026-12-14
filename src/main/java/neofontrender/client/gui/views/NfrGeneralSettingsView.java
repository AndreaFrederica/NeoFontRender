package neofontrender.client.gui.views;

import net.minecraft.client.resources.I18n;
import neofontrender.client.NeofontrenderBranding;
import neofontrender.client.gui.component.base.NfrOptionsGrid;
import neofontrender.client.gui.component.business.NfrSettingsControls;
import neofontrender.client.gui.model.NfrSettingsDraft;

/** General route: engine, shaping and font-rendering behavior. */
public final class NfrGeneralSettingsView extends NfrContentView<NfrGeneralSettingsView> {
    public NfrGeneralSettingsView(NfrSettingsDraft draft, NfrSettingsControls controls, int route) {
        this(options(draft, controls, route));
    }

    private NfrGeneralSettingsView(NfrOptionsGrid options) {
        super(section(options, options::preferredHeight));
    }

    private static NfrOptionsGrid options(NfrSettingsDraft d, NfrSettingsControls c, int route) {
        return c.grid()
                .add(c.engine(route))
                .add(c.compatRasterBackend(route))
                .add(c.debugOverlayEngine(route))
                .add(c.toggle("neofontrender.gui.option.optimize_overlay", "neofontrender.tooltip.optimize_overlay",
                        () -> d.optimizeDebugOverlay, value -> d.optimizeDebugOverlay = value))
                .add(c.debugOverlayRefreshRate())
                .add(c.debugOverlayStyle())
                .add(c.antialias())
                .add(c.style())
                .add(c.toggleText(() -> I18n.format("neofontrender.gui.option.enabled"),
                        () -> I18n.format("neofontrender.tooltip.enabled", NeofontrenderBranding.displayName()),
                        () -> d.enabled, value -> d.enabled = value, () -> c.reload(route)))
                .add(c.toggle("options.forceUnicodeFont", "neofontrender.tooltip.force_unicode_font",
                        () -> d.forceUnicodeFont, value -> d.forceUnicodeFont = value,
                        () -> c.reload(route)))
                .add(c.toggle("neofontrender.gui.option.string_mode", "neofontrender.tooltip.string_mode",
                        () -> d.advancedStringMode, value -> d.advancedStringMode = value))
                .add(c.toggle("neofontrender.gui.option.autobase", "neofontrender.tooltip.autobase",
                        () -> d.autoBaseline, value -> d.autoBaseline = value))
                .add(c.toggle("neofontrender.gui.option.fractional", "neofontrender.tooltip.fractional",
                        () -> d.fractionalMetrics, value -> d.fractionalMetrics = value))
                .add(c.toggle("neofontrender.gui.option.builtins", "neofontrender.tooltip.builtins",
                        () -> d.builtinFallbacks, value -> d.builtinFallbacks = value))
                .add(c.toggle("neofontrender.gui.option.relaxed_obfuscation", "neofontrender.tooltip.relaxed_obfuscation",
                        () -> d.relaxedObfuscation, value -> d.relaxedObfuscation = value))
                .add(c.obfuscationRefreshRate())
                .add(c.toggle("neofontrender.gui.option.show_main_menu_branding",
                        "neofontrender.tooltip.show_main_menu_branding",
                        () -> d.showMainMenuBranding, value -> d.showMainMenuBranding = value))
                .add(c.toggle("neofontrender.gui.option.easter_egg", "neofontrender.tooltip.easter_egg",
                        () -> d.enableEasterEgg, value -> d.enableEasterEgg = value));
    }
}
