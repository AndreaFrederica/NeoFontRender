package neofontrender.client.gui.component.business;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import net.minecraft.client.resources.I18n;
import neofontrender.api.client.settings.NfrFeature;
import neofontrender.client.gui.component.base.NfrContentButton;
import neofontrender.client.gui.component.base.NfrColorPickerButton;
import neofontrender.client.gui.component.base.NfrDoubleValue;
import neofontrender.client.gui.component.base.NfrDecimalSlider;
import neofontrender.client.gui.component.base.NfrLabeledTextField;
import neofontrender.client.gui.component.base.NfrOptionsGrid;
import neofontrender.client.gui.component.base.NfrOptionDropdown;
import neofontrender.client.gui.component.base.NfrStringValue;
import neofontrender.client.gui.component.base.NfrTextButton;
import neofontrender.client.gui.component.base.NfrToggleIndicator;
import neofontrender.client.gui.component.base.NfrSettingsSearch;
import neofontrender.client.gui.model.NfrSettingsDraft;
import neofontrender.core.config.NeofontrenderConfig;
import neofontrender.core.font.support.ShadowColorPolicy;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static neofontrender.core.util.ConfigValueParser.parseFloat;

/** Shared settings-control factory. Route views own composition; this class owns repeated controls. */
public final class NfrSettingsControls {
    private static final String[] AA_MODES = {
        "off", "on", "gasp", "lcd_hrgb", "lcd_hbgr", "lcd_vrgb", "lcd_vbgr"
    };

    private final NfrSettingsDraft draft;
    private final Runnable preview;
    private final IntConsumer reloadRoute;
    private String extension;
    private NfrFeature reveal;

    public void revealFeature(NfrFeature feature) {
        reveal = feature;
    }

    public NfrSettingsControls trackExtension(String id) {
        extension = id;
        return this;
    }

    private void track(String name, Supplier<?> getter) {
        if (extension != null) draft.trackSetting(extension + ":" + name, getter);
    }

    public NfrSettingsControls(NfrSettingsDraft draft, Runnable preview, IntConsumer reloadRoute) {
        this.draft = draft;
        this.preview = preview;
        this.reloadRoute = reloadRoute;
    }

    public NfrOptionsGrid grid() {
        return NfrOptionsGrid.settings(draft.sodiumSettings);
    }

    public NfrSettingsDraft draft() {
        return draft;
    }

    public void reload(int route) {
        reloadRoute.accept(route);
    }

    public IWidget toggle(String labelKey, String tooltipKey, Supplier<Boolean> getter,
                          Consumer<Boolean> setter) {
        return toggle(labelKey, tooltipKey, getter, setter, preview);
    }

    public IWidget toggle(String labelKey, String tooltipKey, Supplier<Boolean> getter,
                          Consumer<Boolean> setter, Runnable afterChange) {
        return toggleText(() -> tr(labelKey),
            () -> tooltipKey == null || tooltipKey.isEmpty() ? "" : tr(tooltipKey),
            getter, setter, afterChange);
    }

    /** Localized-text overload for extension pages that own their translation lifecycle. */
    public IWidget toggleText(Supplier<String> label, Supplier<String> tooltipText,
                              Supplier<Boolean> getter, Consumer<Boolean> setter) {
        return toggleText(label, tooltipText, getter, setter, preview);
    }

    public IWidget toggleText(Supplier<String> label, Supplier<String> tooltipText,
                              Supplier<Boolean> getter, Consumer<Boolean> setter, Runnable afterChange) {
        if (extension != null) track(label.get(), getter);
        var button = new NfrContentButton(label, false, new NfrToggleIndicator(getter));
        String help = tooltipText == null ? "" : tooltipText.get();
        // Addons supply localized text. When a matching control exists, reveal it without filtering its siblings.
        if (reveal != null && (tr(reveal.labelKey()).equals(label.get())
                || (help != null && !help.isBlank() && help.equals(tr(reveal.tooltipKey()))))) {
            button.revealOnOpen();
            reveal = null;
        }
        IWidget control = tooltipText(button.size(260, 24)
            .onMousePressed(mouseButton -> {
                setter.accept(!getter.get());
                afterChange.run();
                return true;
            }), tooltipText);
        return NfrSettingsSearch.register(control, label, "toggle", "enabled", help);
    }

    public NfrOptionDropdown dropdown(String name, String labelKey, Supplier<String> getter,
                                      Consumer<String> setter, Iterable<String> values,
                                      Function<String, String> display) {
        return NfrSettingsSearch.register(new NfrOptionDropdown(name, () -> tr(labelKey), getter, setter, values, display, false),
            () -> tr(labelKey), name, labelKey);
    }

    /** Localized-text overload for extension pages that own their translation lifecycle. */
    public NfrOptionDropdown dropdownText(String name, Supplier<String> label, Supplier<String> getter,
                                          Consumer<String> setter, Iterable<String> values,
                                          Function<String, String> display) {
        track(name, getter);
        return NfrSettingsSearch.register(new NfrOptionDropdown(name, label, getter, setter, values, display, false),
            label, name);
    }

    public NfrOptionDropdown compactDropdown(String name, Supplier<String> getter, Consumer<String> setter,
                                             Iterable<String> values,
                                             Function<String, String> display) {
        return NfrSettingsSearch.register(new NfrOptionDropdown(name, () -> "", getter, setter, values, display, true),
            () -> name, name);
    }

    /** Opens ModularUI's native RGB/HSV/hex picker in an NFR-styled dialog. */
    public NfrColorPickerButton colorText(String name, Supplier<String> label, IntSupplier getter,
                                          IntConsumer setter, boolean alpha) {
        return colorText(name, label, getter, setter, alpha, preview);
    }

    public NfrColorPickerButton colorText(String name, Supplier<String> label, IntSupplier getter,
                                          IntConsumer setter, boolean alpha, Runnable afterChange) {
        track(name, getter::getAsInt);
        return NfrSettingsSearch.register(new NfrColorPickerButton(name, label, getter, setter, alpha, afterChange),
            label, name, "color");
    }

    public NfrTextButton action(String labelKey, int width, int height, Runnable action) {
        return action(() -> tr(labelKey), width, height, action);
    }

    /** Addon-safe overload for namespaces that provide their own translation fallback. */
    public NfrTextButton action(Supplier<String> label, int width, int height, Runnable action) {
        return NfrSettingsSearch.register(new NfrTextButton(label, true)
            .size(width, height)
            .onMousePressed(mouseButton -> {
                action.run();
                return true;
            }), label, "action");
    }

    public IWidget engine(int route) {
        List<String> engines = Arrays.asList("sfr", "cosmic", "compat", "vanilla");
        return tooltip(dropdown("engine", "neofontrender.gui.option.engine",
                () -> normalizeEngine(draft.engine), value -> {
                    draft.engine = value;
                    draft.enabled = !"vanilla".equals(value);
                    reloadRoute.accept(route);
                }, engines, NfrSettingsControls::engineName).size(260, 24),
            "neofontrender.tooltip.engine");
    }

    public IWidget compatRasterBackend(int route) {
        // Cosmic page rasterization is not selectable until the page pipeline is verified.
        List<String> backends = Collections.singletonList("awt");
        return tooltip(dropdown("compat_raster", "neofontrender.gui.option.compat_raster",
                () -> normalizeCompatBackend(draft.compatRasterBackend), value -> {
                    draft.compatRasterBackend = value;
                    reloadRoute.accept(route);
                }, backends, NfrSettingsControls::compatRasterName).size(260, 24),
            "neofontrender.tooltip.compat_raster");
    }

    public IWidget glyphBatching() {
        return tooltip(dropdown("glyph_batching", "neofontrender.gui.option.glyph_batching",
                () -> draft.glyphBatchingMode,
                value -> draft.glyphBatchingMode = value,
                Arrays.asList("auto", "off", "force"),
                value -> tr("neofontrender.gui.glyph_batching." + value)).size(260, 24),
            "neofontrender.tooltip.glyph_batching");
    }

    public IWidget glyphBatchBuffer() {
        return tooltip(dropdown("glyph_batch_buffer", "neofontrender.gui.option.glyph_batch_buffer",
                () -> draft.glyphBatchBufferMode,
                value -> draft.glyphBatchBufferMode = value,
                Arrays.asList("adaptive", "exact", "fixed"),
                value -> tr("neofontrender.gui.glyph_batch_buffer." + value)).size(260, 24),
            "neofontrender.tooltip.glyph_batch_buffer");
    }

    public IWidget debugOverlayEngine(int route) {
        List<String> modes = Arrays.asList("inherit", "vanilla", "cosmic", "compat");
        return tooltip(dropdown("overlay_engine", "neofontrender.gui.option.overlay_engine",
                () -> normalizeOverlayEngine(draft.debugOverlayEngine), value -> {
                    draft.debugOverlayEngine = value;
                    // Preview only this override; do not reload or change the global font engine.
                    // Apply persists it and the existing Cancel path restores the original value.
                    NeofontrenderConfig.setDebugOverlayEngine(value);
                }, modes, NfrSettingsControls::overlayEngineName).size(260, 24),
            "neofontrender.tooltip.overlay_engine");
    }

    public static String normalizeOverlayEngine(String value) {
        if (value == null) return "inherit";
        String mode = value.trim().toLowerCase(Locale.ROOT);
        return "vanilla".equals(mode) || "cosmic".equals(mode) || "compat".equals(mode)
            ? mode : "inherit";
    }

    public IWidget debugOverlayRefreshRate() {
        List<String> rates = java.util.stream.IntStream.rangeClosed(0, 60).mapToObj(Integer::toString).toList();
        return tooltip(dropdown("overlay_refresh", "neofontrender.gui.option.overlay_refresh",
                () -> Integer.toString(draft.debugOverlayRefreshHz),
                value -> draft.debugOverlayRefreshHz = Integer.parseInt(value),
                rates, value -> "0".equals(value) ? tr("neofontrender.gui.overlay_refresh.every_frame") : value + " Hz")
                .size(260, 24), "neofontrender.tooltip.overlay_refresh");
    }

    public IWidget obfuscationRefreshRate() {
        List<String> rates = Arrays.asList("0", "10", "15", "20", "30", "45", "60", "90", "120", "144", "165", "240");
        return tooltip(dropdown("obfuscation_refresh", "neofontrender.gui.option.obfuscation_refresh",
                () -> Integer.toString(draft.obfuscationRefreshHz),
                value -> draft.obfuscationRefreshHz = Integer.parseInt(value),
                rates, value -> "0".equals(value) ? tr("neofontrender.gui.overlay_refresh.every_frame") : value + " Hz")
                .size(260, 24), "neofontrender.tooltip.obfuscation_refresh");
    }

    public IWidget debugOverlayStyle() {
        List<String> styles = Arrays.asList("panel", "vanilla", "cards", "minimal");
        return tooltip(dropdown("overlay_style", "neofontrender.gui.option.overlay_style",
                () -> NeofontrenderConfig.normalizeDebugOverlayStyle(draft.debugOverlayStyle), value -> {
                    draft.debugOverlayStyle = value;
                    NeofontrenderConfig.setDebugOverlayStyle(value);
                }, styles, NfrSettingsControls::overlayStyleName).size(260, 24),
                "neofontrender.tooltip.overlay_style");
    }

    public static String overlayStyleName(String value) {
        switch (NeofontrenderConfig.normalizeDebugOverlayStyle(value)) {
            case "vanilla": return tr("neofontrender.gui.overlay_style.vanilla");
            case "cards": return tr("neofontrender.gui.overlay_style.cards");
            case "minimal": return tr("neofontrender.gui.overlay_style.minimal");
            default: return tr("neofontrender.gui.overlay_style.panel");
        }
    }

    public static String overlayEngineName(String value) {
        return switch (normalizeOverlayEngine(value)) {
            case "vanilla" -> tr("neofontrender.gui.overlay_engine.vanilla");
            case "cosmic" -> tr("neofontrender.gui.overlay_engine.cosmic");
            case "compat" -> tr("neofontrender.gui.overlay_engine.compat");
            default -> tr("neofontrender.gui.overlay_engine.inherit");
        };
    }

    public IWidget antialias() {
        return tooltip(dropdown("antialias", "neofontrender.gui.option.antialias",
                () -> draft.antialiasMode, value -> {
                    draft.antialiasMode = value;
                    draft.antialias = !"off".equals(value);
                    preview.run();
                }, Arrays.asList(AA_MODES), NfrSettingsControls::aaModeName).size(260, 24),
            "neofontrender.tooltip.antialias");
    }

    public IWidget style() {
        return tooltip(dropdown("font_style", "neofontrender.gui.option.style",
            () -> Integer.toString(draft.fontStyle), value -> {
                draft.fontStyle = Integer.parseInt(value);
                preview.run();
            }, Arrays.asList("0", "1", "2", "3"), value -> styleName(Integer.parseInt(value)))
            .size(260, 24), "neofontrender.tooltip.style");
    }

    public IWidget shadowMode() {
        return shadowMode(preview);
    }

    public IWidget shadowMode(Runnable afterChange) {
        return tooltip(dropdown("shadow_mode", "neofontrender.gui.option.shadow_mode",
                () -> draft.shadowMode, value -> {
                    draft.shadowMode = value;
                    afterChange.run();
                }, Arrays.asList("mask", "emoji", "all", "none"),
                value -> tr("neofontrender.gui.shadow_mode." + value)).size(260, 24),
            "neofontrender.tooltip.shadow_mode");
    }

    public IWidget shadowBlurBackend() {
        return tooltip(dropdown("shadow_blur_backend", "neofontrender.gui.option.shadow_blur_backend",
                () -> draft.shadowBlurBackend, value -> draft.shadowBlurBackend = value,
                Arrays.asList("cpu", "gpu"), value -> value.toUpperCase(Locale.ROOT)).size(260, 24),
                "neofontrender.tooltip.shadow_blur_backend");
    }

    public IWidget shadowValue(boolean opacity) {
        List<String> values = opacity
            ? Arrays.asList("0.0", "0.1", "0.2", "0.3", "0.4", "0.5", "0.6", "0.7", "0.8", "0.9", "1.0")
            : Arrays.asList("0.0", "0.5", "1.0", "1.5", "2.0", "2.5", "3.0", "3.5", "4.0");
        return dropdown("shadow_" + (opacity ? "opacity" : "length"),
                opacity ? "neofontrender.gui.option.shadow_opacity" : "neofontrender.gui.option.shadow_length",
                () -> String.format(Locale.ROOT, "%.1f", opacity ? draft.shadowOpacity : draft.shadowLength),
                value -> {
                    if (opacity) draft.shadowOpacity = Float.parseFloat(value);
                    else draft.shadowLength = Float.parseFloat(value);
                    preview.run();
                }, values, value -> value).size(260, 24);
    }

    public IWidget decimalSlider(String labelKey, Supplier<Float> getter, Consumer<Float> setter,
                                 float min, float max, float step) {
        return decimalSlider(labelKey, getter, setter, min, max, step, preview);
    }

    public IWidget shadowColorMode(Runnable afterChange) {
        return tooltip(dropdown("shadow_color_mode", "neofontrender.gui.option.shadow_color_mode",
                () -> draft.shadowColorMode, value -> {
                    draft.shadowColorMode = ShadowColorPolicy.normalizeMode(value);
                    afterChange.run();
                }, Arrays.asList(ShadowColorPolicy.VANILLA, ShadowColorPolicy.COLORED,
                    ShadowColorPolicy.SOLID),
                value -> tr("neofontrender.gui.shadow_color_mode." + value)).size(260, 24),
            "neofontrender.tooltip.shadow_color_mode");
    }

    public IWidget shadowColoredFunction(Runnable afterChange) {
        return tooltip(dropdown("shadow_colored_function",
                "neofontrender.gui.option.shadow_colored_function",
                () -> draft.shadowColoredFunction, value -> {
                    draft.shadowColoredFunction = ShadowColorPolicy.normalizeColoredFunction(value);
                    afterChange.run();
                }, Arrays.asList(ShadowColorPolicy.COLORED_FUNCTION_SRGB,
                    ShadowColorPolicy.COLORED_FUNCTION_LINEAR_LIGHT),
                value -> tr("neofontrender.gui.shadow_colored_function." + value)).size(260, 24),
            "neofontrender.tooltip.shadow_colored_function");
    }

    /** Addon-safe overload for namespaces that provide their own translation fallback. */
    public IWidget decimalSlider(Supplier<String> label, Supplier<Float> getter, Consumer<Float> setter,
                                 float min, float max, float step) {
        return decimalSlider(label, getter, setter, min, max, step, preview);
    }

    public IWidget decimalSlider(String labelKey, Supplier<Float> getter, Consumer<Float> setter,
                                 float min, float max, float step, Runnable afterChange) {
        return decimalSlider(() -> tr(labelKey), getter, setter, min, max, step, afterChange);
    }

    public IWidget decimalSlider(String labelKey, String tooltipKey, Supplier<Float> getter,
                                 Consumer<Float> setter, float min, float max, float step,
                                 Runnable afterChange) {
        IWidget slider = decimalSlider(labelKey, getter, setter, min, max, step, afterChange);
        if (slider instanceof Widget<?>) {
            tooltip((Widget<?>) slider, tooltipKey);
        }
        return slider;
    }

    /** Addon-safe overload for namespaces that provide their own translation fallback. */
    public IWidget decimalSlider(Supplier<String> label, Supplier<Float> getter, Consumer<Float> setter,
                                 float min, float max, float step, Runnable afterChange) {
        if (extension != null) track(label.get(), getter);
        NfrDecimalSlider slider = new NfrDecimalSlider(label,
            () -> String.format(Locale.ROOT, step < 0.1F ? "%.2f" : "%.1f", getter.get()));
        slider.value(new NfrDoubleValue(() -> (double) getter.get(), value -> {
                  double clipped = Math.clamp(value, min, max);
                  float rounded = Math.round(clipped / step) * step;
                  setter.accept(rounded);
                  afterChange.run();
              }))
              .bounds(min, max);
        return NfrSettingsSearch.register(slider.size(260, 24), label, "slider");
    }

    public IWidget shadowColor() {
        return shadowColor(preview);
    }

    public IWidget shadowColor(Runnable afterChange) {
        return colorText("shadow_color", () -> tr("neofontrender.gui.option.shadow_color"),
            () -> draft.shadowColor, value -> draft.shadowColor = value, true, afterChange).size(260, 24);
    }

    public IWidget brightness() {
        return decimalSlider("neofontrender.gui.label.brightness",
            "neofontrender.tooltip.brightness",
            () -> parseFloat(draft.brightness, 3.0F, 0.0F, 12.0F),
            value -> draft.brightness = String.format(Locale.ROOT, "%.1f",
                Math.clamp(value, 0.0F, 12.0F)),
            0.0F, 12.0F, 0.1F, preview);
    }

    public IWidget sdfDistanceRange(Runnable afterChange) {
        return decimalSlider("neofontrender.gui.option.sdf_distance_range",
            "neofontrender.tooltip.sdf_distance_range",
            () -> parseFloat(draft.sdfDistanceRange, 4.0F, 2.0F, 8.0F),
            value -> draft.sdfDistanceRange = Integer.toString(Math.clamp(
                Math.round(value), 2, 8)), 2.0F, 8.0F, 1.0F, afterChange);
    }

    public IWidget sdfEdgeSoftness(Runnable afterChange) {
        return decimalSlider("neofontrender.gui.option.sdf_edge_softness",
            "neofontrender.tooltip.sdf_edge_softness",
            () -> parseFloat(draft.sdfEdgeSoftness, 1.0F, 0.5F, 2.0F),
            value -> draft.sdfEdgeSoftness = String.format(Locale.ROOT, "%.1f",
                Math.clamp(value, 0.5F, 2.0F)),
            0.5F, 2.0F, 0.1F, afterChange);
    }

    public NfrLabeledTextField cacheField(String key, Supplier<String> getter, Consumer<String> setter) {
        return NfrSettingsSearch.register(new NfrLabeledTextField(tr(key), new TextFieldWidget().setMaxLength(10)
                                                                                                .value(new NfrStringValue(getter, setter))), () -> tr(key), key, "text");
    }

    private static <T extends Widget<?>> T tooltip(T widget, String key) {
        if (key != null && !key.isEmpty()) {
            widget.tooltip(new RichTooltip().showUpTimer(8).addLine(tr(key)));
        }
        return widget;
    }

    private static <T extends Widget<?>> T tooltipText(T widget, Supplier<String> text) {
        String value = text == null ? "" : text.get();
        if (value != null && !value.isEmpty()) {
            widget.tooltip(new RichTooltip().showUpTimer(8).addLine(value));
        }
        return widget;
    }

    public static String engineName(String engine) {
        return switch (normalizeEngine(engine)) {
            case "cosmic" -> tr("neofontrender.gui.engine.cosmic");
            case "vanilla" -> tr("neofontrender.gui.engine.vanilla");
            case "compat" -> tr("neofontrender.gui.engine.compat");
            case "sfr" -> tr("neofontrender.gui.engine.sfr");
            default -> tr("neofontrender.gui.engine.cosmic");
        };
    }

    public static String compatRasterName(String backend) {
        return "cosmic".equals(normalizeCompatBackend(backend))
            ? tr("neofontrender.gui.compat_raster.cosmic")
            : tr("neofontrender.gui.compat_raster.awt");
    }

    public static String normalizeCompatBackend(String backend) {
        if (backend == null) return "awt";
        String value = backend.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return "cosmic".equals(value) || "native".equals(value) ? "cosmic" : "awt";
    }

    public static String normalizeEngine(String engine) {
        if (engine == null) return "cosmic";
        String value = engine.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return switch (value) {
            case "cosmic_text", "cosmic" -> "cosmic";
            case "compat", "compatibility" -> "compat";
            case "vanilla", "original", "minecraft" -> "vanilla";
            case "sfr", "awt" -> "sfr";
            default -> "cosmic";
        };
    }

    private static String aaModeName(String mode) {
        String value = mode == null ? "on" : mode.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        for (String allowed : AA_MODES) if (allowed.equals(value)) return tr("neofontrender.gui.aa." + value);
        return tr("neofontrender.gui.aa.on");
    }

    private static String styleName(int style) {
        return switch (style & 3) {
            case 1 -> tr("neofontrender.gui.style.bold");
            case 2 -> tr("neofontrender.gui.style.italic");
            case 3 -> tr("neofontrender.gui.style.bold_italic");
            default -> tr("neofontrender.gui.style.plain");
        };
    }

    private static String tr(String key) {
        return I18n.format(key);
    }
}
