package neofontrender.core.config;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import neofontrender.build.BuildFeatures;

import cc.sirrus.modernconfig.internal.nightconfig.core.file.CommentedFileConfig;
import cc.sirrus.modernconfig.internal.nightconfig.toml.TomlFormat;
import net.minecraft.client.Minecraft;
import neofontrender.NeoFontRender;
import neofontrender.api.color.TextColorPaletteCodec;
import neofontrender.api.color.TextColorPaletteRegistry;
import neofontrender.api.client.font.BuiltinFontRegistry;
import neofontrender.core.font.support.FontFileResolver;
import neofontrender.core.font.support.ShadowColorRemapRules;
import neofontrender.core.font.support.ShadowColorPolicy;
import neofontrender.text.animation.TextAnimationFrame;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * TOML-based configuration manager using NightConfig.
 */
public final class NeofontrenderConfig {

    private static final String CONFIG_NAME = "neofontrender.toml";
    private static final String DEFAULT_FONT_NAME = "Noto Sans SC";
    private static final String DEFAULT_FONT = "neofontrender:fonts/noto_sans_sc-regular.otf";
    private static final String ENCHANTMENT_FONT = "neofontrender:fonts/sric_minecraft_words.ttf";
    private static final String DEFAULT_TEXT_COLOR_PALETTE =
        "000000,0000AA,00AA00,00AAAA,AA0000,AA00AA,FFAA00,AAAAAA,"
            + "555555,5555FF,55FF55,55FFFF,FF5555,FF55FF,FFFF55,FFFFFF";
    private static final List<String> DEFAULT_BRILLIANT_BINDINGS = List.of("g=FF986B31|FFFCE670|FFFCE670|neofontrender:textures/particles/glow.png|FFFCE670|100|200|2-4|1-360|0-1", "s=FF4C5E6F|FFD5EAF8|00000000|neofontrender:textures/particles/glow.png|FFD5EAF8|100|200|2-4|1-360|0-1", "q=FF60241E|FFE77B49|00000000", "v=FFFFFFFF|00000000|00000000|neofontrender:textures/particles/glow_2.png|FFFF4433|20|200|1-2|0-360|0-1");
    private static Path configPath;
    private static volatile CommentedFileConfig config;
    private static volatile boolean loaded;
    private static volatile boolean earlyLoadFailed;
    private static volatile Snapshot cached = Snapshot.defaults();
    private static volatile boolean cachedDebugRenderStats;
    static {
        BuiltinFontRegistry.register("neofontrender:noto_sans_sc", "Noto Sans SC",
            DEFAULT_FONT, true);
        BuiltinFontRegistry.register("neofontrender:noto_color_emoji", "Noto Color Emoji",
            "neofontrender:fonts/noto_color_emoji_regular.ttf", true);
    }

    public static boolean isLoaded() {
        return loaded;
    }

    /**
     * Loads the real configuration for renderers that can run before Forge mod initialization.
     * A failed early load leaves the immutable default snapshot active so startup rendering can
     * continue safely; the normal client lifecycle may still retry through {@link #load()}.
     */
    public static boolean ensureLoadedForEarlyRendering() {
        if (loaded) {
            return true;
        }
        if (earlyLoadFailed) {
            return false;
        }
        synchronized (NeofontrenderConfig.class) {
            if (loaded) {
                return true;
            }
            if (earlyLoadFailed) {
                return false;
            }
            try {
                load();
                return loaded;
            } catch (Throwable t) {
                config = null;
                loaded = false;
                earlyLoadFailed = true;
                NeoFontRender.LOGGER.error(
                    "Failed to load configuration during early rendering; using defaults", t);
                return false;
            }
        }
    }

    // ===================== Font =====================
    public static String fontName() {
        String name = config.getOrElse("font.name", DEFAULT_FONT_NAME);
        name = name == null ? "" : name.trim();
        return name.isEmpty() ? DEFAULT_FONT_NAME : name;
    }

    /** Optional byte source for the primary font. The family name is always kept separately. */
    public static String fontPath() {
        return normalizeFontLocation(config.getOrElse("font.path", ""));
    }

    /** Selector used by byte-loading backends. */
    public static String primaryFontLocation() {
        String path = fontPath();
        return path.isEmpty() ? fontName() : path;
    }

    public static List<String> fontFamily() {
        Set<String> fonts = new ObjectLinkedOpenHashSet<>();
        addFontNames(fonts, primaryFontLocation());
        fonts.addAll(fontFallbacks());
        if (builtinFallbacksEnabled()) {
            for (BuiltinFontRegistry.Entry font : builtinFonts()) {
                if (font.defaultFallback()) fonts.add(font.location());
            }
        }
        if (fonts.isEmpty()) {
            fonts.add(DEFAULT_FONT);
        }
        return List.copyOf(fonts);
    }

    public static List<String> fontFallbacks() {
        Set<String> fonts = new ObjectLinkedOpenHashSet<>();
        Object fallbackValue = config.get("font.fallbacks");
        if (fallbackValue instanceof List) {
            for (Object value : (List<?>) fallbackValue) {
                if (value != null) {
                    addFontNames(fonts, value.toString());
                }
            }
        } else if (fallbackValue != null) {
            addFontNames(fonts, fallbackValue.toString());
        }
        String primaryName = fontName();
        fonts.removeIf(font -> font.equalsIgnoreCase(primaryName));
        return List.copyOf(fonts);
    }

    public static int fontStyle() {
        return cached.fontStyle;
    }

    public static int fontVariableWeight() {
        return cached.fontVariableWeight;
    }

    public static String cosmicRegularFont() {
        return normalizeFontLocation(config.getOrElse("font.cosmic.regular", ""));
    }

    public static String cosmicBoldFont() {
        return normalizeFontLocation(config.getOrElse("font.cosmic.bold", ""));
    }

    public static String cosmicItalicFont() {
        return normalizeFontLocation(config.getOrElse("font.cosmic.italic", ""));
    }

    public static String cosmicBoldItalicFont() {
        return normalizeFontLocation(config.getOrElse("font.cosmic.boldItalic", ""));
    }

    public static boolean cosmicVariantOverridesOnlySwitchFont() {
        return cached.cosmicVariantOverridesOnlySwitchFont;
    }

    public static List<String> cosmicFaceOverrides() {
        return Collections.unmodifiableList(Arrays.asList(
            cosmicRegularFont(), cosmicBoldFont(), cosmicItalicFont(), cosmicBoldItalicFont()));
    }

    public static float fontSize() {
        return cached.fontSize;
    }

    public static boolean adaptiveFontSizeEnabled() {
        return cached.adaptiveFontSize;
    }

    /**
     * Compute the effective font size considering the current GUI scale.
     * When adaptiveFontSize is enabled, the font size is multiplied by the GUI scale factor
     * to ensure consistent visual size across different GUI scale settings.
     *
     * @return the effective font size in pixels
     */
    public static float adaptiveFontSize() {
        float baseSize = cached.fontSize;
        if (!cached.adaptiveFontSize) {
            return baseSize;
        }
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc != null && mc.gameSettings != null) {
                int guiScale = mc.gameSettings.guiScale;
                if (guiScale <= 0) {
                    guiScale = 2; // default when auto
                }
                // Scale factor: guiScale 1 = 1x, guiScale 2 = 1.5x, guiScale 3 = 2x, guiScale 4 = 2.5x
                float scaleFactor = 1.0F + (guiScale - 1) * 0.5F;
                return baseSize * scaleFactor;
            }
        } catch (Exception ignored) {
        }
        return baseSize;
    }

    public static float fontOversample() {
        return cached.fontOversample;
    }

    public static boolean fontAutoBaseline() {
        return cached.fontAutoBaseline;
    }

    public static float fontBaselineShift() {
        return cached.fontBaselineShift;
    }

    public static float fontReferenceBaseline() {
        return cached.fontReferenceBaseline;
    }

    public static boolean fontAntialias() {
        return cached.fontAntialias;
    }

    public static String fontAntialiasMode() {
        return cached.fontAntialiasMode;
    }

    public static boolean fontFractionalMetrics() {
        return cached.fontFractionalMetrics;
    }

    public static boolean fontLcdSubpixel() {
        return cached.fontLcdSubpixel;
    }

    public static boolean builtinFallbacksEnabled() {
        return cached.builtinFallbacks;
    }

    public static List<BuiltinFontRegistry.Entry> builtinFonts() {
        return BuiltinFontRegistry.entries();
    }

    // ===================== Shadow =====================
    public static float shadowLength() {
        return cached.shadowLength;
    }

    public static boolean modernShadowEnabled() { return cached.modernShadow; }
    public static float shadowOffsetX() { return cached.shadowOffsetX; }
    public static float shadowOffsetY() { return cached.shadowOffsetY; }
    public static String shadowBlurBackend() { return cached.shadowBlurBackend; }

    public static float shadowBlurRadius() { return cached.shadowBlurRadius; }
    public static int shadowColor() { return cached.shadowColor; }
    public static String shadowColorMode() { return cached.shadowColorMode; }
    public static float shadowColoredRatio() { return cached.shadowColoredRatio; }
    public static String shadowColoredFunction() { return cached.shadowColoredFunction; }
    public static ShadowColorRemapRules shadowColorOverrides() { return cached.shadowColorOverrides; }
    public static String shadowColorOverridesConfig() {
        return cached.shadowColorOverrides.toConfigString();
    }

    public static float shadowOpacity() {
        return cached.shadowOpacity;
    }

    /** all, mask, emoji, or none. */
    public static String shadowMode() {
        return cached.shadowMode;
    }

    public static String shadowMaskFonts() { return cached.shadowMaskFonts; }
    public static String shadowMaskCodepoints() { return cached.shadowMaskCodepoints; }

    // ===================== Rendering =====================
    public static String renderingEngine() {
        return cached.renderingEngine;
    }

    public static boolean useSfrEngine() {
        return enabled() && "sfr".equals(renderingEngine());
    }

    public static boolean useAwtEngine() {
        return enabled() && ("sfr".equals(renderingEngine()) || "awt".equals(renderingEngine()));
    }

    public static boolean useCosmicEngine() {
        return enabled() && "cosmic".equals(renderingEngine());
    }

    public static boolean advancedStringMode() {
        return cached.advancedStringMode;
    }

    /** Opt-in SDF path for monochrome/tintable Cosmic glyph rasters. */
    public static boolean sdfEnabled() {
        return cached.sdfEnabled;
    }

    public static int sdfDistanceRange() {
        return cached.sdfDistanceRange;
    }

    /** Experimental multi-channel outline field; disabled until the active font is benchmarked. */
    public static boolean msdfEnabled() {
        return cached.msdfEnabled;
    }

    public static float sdfEdgeSoftness() {
        return cached.sdfEdgeSoftness;
    }

    /** Use the experimental shared Cosmic glyph atlas for SDF text. */
    public static boolean cosmicRgbaAtlas() { return cached.cosmicRgbaAtlas; }

    public static void setCosmicRgbaAtlas(boolean value) {
        setValue("rendering.cosmicRgbaAtlas", value);
    }

    public static boolean gpuGlyphRasterization() { return cached.gpuGlyphRasterization; }

    public static boolean glyphAtlasEnabled() {
        return cached.glyphAtlasEnabled;
    }

    public static boolean segmentCache() {
        return cached.segmentCache;
    }

    public static int segmentCacheMinRunLength() {
        return cached.segmentCacheMinRunLength;
    }

    public static int segmentCacheMaxRunCodePoints() {
        return cached.segmentCacheMaxRunCodePoints;
    }

    public static int segmentCacheMaxSegments() {
        return cached.segmentCacheMaxSegments;
    }

    public static boolean useVanillaEngine() {
        return !enabled() || "vanilla".equals(renderingEngine());
    }

    /** Vanilla-layout compatibility engine: only supplies glyph pages and width tables. */
    public static boolean useCompatEngine() {
        return enabled() && "compat".equals(renderingEngine());
    }

    public static String compatRasterBackend() {
        return cached.compatRasterBackend;
    }

    /** Text engine used by the F3 debug overlay only. */
    public static String debugOverlayEngine() {
        return cached.debugOverlayEngine;
    }

    public static boolean optimizeDebugOverlay() {
        return cached.optimizeDebugOverlay;
    }

    public static int debugOverlayRefreshHz() {
        return cached.debugOverlayRefreshHz;
    }

    public static String debugOverlayStyle() {
        return cached.debugOverlayStyle;
    }

    public static float compatRasterScale() {
        return cached.compatRasterScale;
    }

    public static int compatGutter() {
        return cached.compatGutter;
    }

    public static String compatFilter() {
        return cached.compatFilter;
    }

    /** Compat glyph page texture format: auto, alpha, or swizzle (R8 + texture swizzle). */
    public static String compatRasterFormat() {
        return cached.compatRasterFormat;
    }

    public static int compatPageCachePages() {
        return cached.compatPageCachePages;
    }

    public static boolean compatDiskCache() {
        return cached.compatDiskCache;
    }

    public static int compatDiskMaxBytes() {
        return cached.compatDiskMaxBytes;
    }

    public static boolean compatPrefetchBasicLatin() {
        return cached.compatPrefetchBasicLatin;
    }

    public static boolean renderingInterpolation() {
        return cached.renderingInterpolation;
    }

    public static boolean renderingMipmap() {
        return cached.renderingMipmap;
    }

    public static boolean adaptiveRasterScale() {
        return cached.adaptiveRasterScale;
    }

    public static float adaptiveRasterMin() {
        return cached.adaptiveRasterMin;
    }

    public static float adaptiveRasterMax() {
        return cached.adaptiveRasterMax;
    }

    public static float adaptiveRasterStep() {
        return cached.adaptiveRasterStep;
    }

    public static boolean excludeIntegerScale() {
        return cached.excludeIntegerScale;
    }

    public static boolean excludeHighMagnification() {
        return cached.excludeHighMagnification;
    }

    public static float limitMagnification() {
        return cached.limitMagnification;
    }

    public static float scaleRoundingToleranceRate() {
        return cached.scaleRoundingToleranceRate;
    }

    public static float mipmapLodBias() {
        return cached.mipmapLodBias;
    }

    public static float overlayMipmapLodBias() {
        return cached.overlayMipmapLodBias;
    }

    public static boolean anisotropicFiltering() {
        return cached.anisotropicFiltering;
    }

    public static float blurReductionThreshold() {
        return cached.blurReductionThreshold;
    }

    public static float smoothShadowThreshold() {
        return cached.smoothShadowThreshold;
    }

    public static boolean enhancedTextPipeline() {
        return cached.enhancedTextPipeline;
    }

    public static boolean shaderTextPipeline() {
        return cached.shaderTextPipeline;
    }

    /**
     * Controls the modern AWT glyph submission path.  {@code auto} keeps the legacy
     * per-glyph path unless Actinium's generic streaming renderer is present; {@code off}
     * always keeps the legacy path and {@code force} enables NFR's own batcher for comparison.
     */
    public static String glyphBatchingMode() {
        return cached.glyphBatchingMode;
    }

    /** CPU storage strategy used by NFR's optional glyph batcher. */
    public static String glyphBatchBufferMode() {
        return cached.glyphBatchBufferMode;
    }

    public static boolean vanillaFormattingCompatibility() {
        return cached.vanillaFormattingCompatibility;
    }

    /** Enables the source-compatible Brilliant Text effect layer on modern renderers. */
    public static boolean brilliantTextEnabled() {
        return cached.brilliantTextEnabled;
    }

    /** Configured Brilliant Text bindings in the original char=color|outline|glow|particle form. */
    public static List<String> brilliantTextBindings() {
        if (config == null) return DEFAULT_BRILLIANT_BINDINGS;
        Object value = config.get("brilliant.bindings");
        if (!(value instanceof List)) return DEFAULT_BRILLIANT_BINDINGS;
        List<String> result = new ObjectArrayList<>();
        for (Object entry : (List<?>) value) if (entry != null && !entry.toString().trim().isEmpty()) result.add(entry.toString());
        return result.isEmpty() ? DEFAULT_BRILLIANT_BINDINGS : Collections.unmodifiableList(result);
    }

    public static float renderingBrightness() {
        return cached.renderingBrightness;
    }

    public static boolean renderingBrightnessAuto() {
        return cached.renderingBrightnessAuto;
    }

    /**
     * Force GL_BLEND enabled for anti-aliased replacement text. Minecraft disables blending in
     * several bitmap-font paths even though replacement glyph edges contain fractional alpha.
     */
    public static boolean forceBlendForText() {
        return cached.forceBlendForText;
    }

    // ===================== Performance =====================
    public static boolean performanceAsyncInit() {
        return cached.performanceAsyncInit;
    }

    public static boolean performancePrewarmBasicLatin() {
        return cached.performancePrewarmBasicLatin;
    }

    public static boolean signTextLodCulling() {
        return cached.signTextLodCulling;
    }

    public static float signTextMinPixelHeight() {
        return cached.signTextMinPixelHeight;
    }

    public static boolean signTextFrustumCulling() {
        return cached.signTextFrustumCulling;
    }

    public static boolean signModelLod() {
        return cached.signModelLod;
    }

    public static float signModelLodDistance() {
        return cached.signModelLodDistance;
    }

    public static boolean signBlockOcclusionCulling() {
        return cached.signBlockOcclusionCulling;
    }

    public static int signOcclusionChecksPerFrame() {
        return cached.signOcclusionChecksPerFrame;
    }

    public static long signOcclusionCacheMillis() {
        return cached.signOcclusionCacheMillis;
    }

    public static float signOcclusionMinDistance() {
        return cached.signOcclusionMinDistance;
    }

    public static int textCacheMinEntries() {
        return cached.textCacheMinEntries;
    }

    public static int textCacheMaxEntries() {
        return cached.textCacheMaxEntries;
    }

    public static float textCacheTtlSeconds() {
        return cached.textCacheTtlSeconds;
    }

    public static boolean generationalTextCache() {
        return cached.generationalTextCache;
    }

    public static boolean adaptiveTextTemplateCache() {
        return cached.adaptiveTextTemplateCache;
    }

    public static int monospaceCharacterCacheMaxEntries() {
        return cached.monospaceCharacterCacheMaxEntries;
    }

    public static boolean asyncFontRendering() {
        return cached.asyncFontRendering;
    }

    public static int asyncFallbackGlyphMaxEntries() {
        return cached.asyncFallbackGlyphMaxEntries;
    }

    public static int asyncWorkerThreads() {
        return cached.asyncWorkerThreads;
    }

    public static boolean monospaceCharacterCache() {
        return cached.monospaceCharacterCache;
    }

    public static int measureCacheMaxEntries() {
        return cached.measureCacheMaxEntries;
    }

    // ===================== General =====================
    public static boolean enabled() {
        return cached.enabled;
    }

    public static boolean fixImeInput() {
        return cached.fixImeInput;
    }

    public static boolean debugImeInput() {
        return cached.debugImeInput;
    }

    public static boolean debugRenderStats() {
        return BuildFeatures.RENDER_STATS && cachedDebugRenderStats;
    }

    public static boolean debugCacheOverlay() {
        return cached.debugCacheOverlay;
    }

    public static boolean cacheOverlayPinned() { return cached.cacheOverlayPinned; }
    public static int cacheOverlayX() { return cached.cacheOverlayX; }
    public static int cacheOverlayY() { return cached.cacheOverlayY; }
    public static float cacheOverlayOpacity() { return cached.cacheOverlayOpacity; }
    public static boolean cacheOverlayFps() { return cached.cacheOverlayFps; }

    public static boolean allowSignPaste() {
        return cached.allowSignPaste;
    }

    public static boolean fixUnicodeTextDeletion() {
        return cached.fixUnicodeTextDeletion;
    }

    public static boolean fixCjkLineBreak() {
        return cached.fixCjkLineBreak;
    }

    public static boolean relaxedObfuscation() {
        return cached.relaxedObfuscation;
    }

    public static int obfuscationRefreshHz() {
        return cached.obfuscationRefreshHz;
    }

    /** Master switch for the protocol-aware wrapping system (color tokens are never split). */
    public static boolean protocolWrapEnabled() {
        return cached.protocolWrapEnabled;
    }

    /** Protocol-aware wrapping inside chat, books and component-based chat text. */
    public static boolean protocolWrapChat() {
        return cached.protocolWrapChat;
    }

    /** Protocol-aware wrapping for tooltips and their inline content. */
    public static boolean protocolWrapTooltip() {
        return cached.protocolWrapTooltip;
    }

    /** Protocol-aware distribution of pasted text across the four sign lines. */
    public static boolean protocolWrapSign() {
        return cached.protocolWrapSign;
    }

    /** Protocol-aware wrapping for third-party callers of the legacy string API. */
    public static boolean protocolWrapOther() {
        return cached.protocolWrapOther;
    }

    public static boolean laboratoryHexChat() {
        return cached.laboratoryHexChat;
    }

    public static boolean laboratoryHexChatResetStyles() {
        return cached.laboratoryHexChatResetStyles;
    }

    public static boolean laboratoryTextUndoRedo() {
        return cached.laboratoryTextUndoRedo;
    }
    public static boolean laboratoryBrilliantAnyPosition() { return cached.laboratoryBrilliantAnyPosition; }

    /** Allow TextAnimator tags, including typewriter, to start after a chat prefix. */
    public static boolean laboratoryTextAnimatorAnyPosition() {
        return cached.laboratoryTextAnimatorAnyPosition;
    }

    /** Enables the standalone TextAnimator compatibility provider. */
    public static boolean laboratoryTextAnimatorEnabled() { return cached.laboratoryTextAnimatorEnabled; }

    /** TextAnimator effect filter: all, none, or no_rainbow. */
    public static String laboratoryTextAnimatorEffects() { return cached.laboratoryTextAnimatorEffects; }

    /** Typewriter characters per second, clamped to the original 1..9 option range. */
    public static int laboratoryTextAnimatorTypewriterSpeed() { return cached.laboratoryTextAnimatorTypewriterSpeed; }

    /** Typewriter progression mode: by_char or by_word. */
    public static String laboratoryTextAnimatorTypewriterMode() { return cached.laboratoryTextAnimatorTypewriterMode; }

    /** Default minimum pulse brightness used when a pulse tag omits base/a or min/max. */
    public static float laboratoryTextAnimatorPulseMinimum() {
        return cached.laboratoryTextAnimatorPulseMinimum;
    }

    /** Default maximum pulse brightness used when a pulse tag omits base/a or min/max. */
    public static float laboratoryTextAnimatorPulseMaximum() {
        return cached.laboratoryTextAnimatorPulseMaximum;
    }

    public static boolean compatModernSplash() {
        return cached.compatModernSplash;
    }

    public static boolean compatTinkersAntique() {
        return cached.compatTinkersAntique;
    }

    public static boolean compatThaumcraftTooltip() {
        return cached.compatThaumcraftTooltip;
    }

    /** Allow the global nova easter egg when FancyMenu is installed (on by default). */
    public static boolean compatFancyMenu() {
        return cached.compatFancyMenu;
    }

    /** Whether to draw NFR's own label on vanilla and supported custom title screens. */
    public static boolean enableEasterEgg() { return cached.enableEasterEgg; }

    public static boolean showMainMenuBranding() {
        return cached.showMainMenuBranding;
    }

    /** Allow the global nova easter egg when Custom Main Menu is installed (on by default). */
    public static boolean compatCustomMainMenu() {
        return cached.compatCustomMainMenu;
    }

    /** auto, vanilla, runtime, custom, or an API-registered provider id. */
    public static String textColorPaletteProvider() {
        CommentedFileConfig current = config;
        if (!loaded || current == null) {
            return TextColorPaletteRegistry.AUTO;
        }
        return TextColorPaletteRegistry.normalizeSelection(
            current.getOrElse("compat.colorPalette.provider", TextColorPaletteRegistry.AUTO));
    }

    /** Editable comma-separated 16/32-entry RRGGBB palette. */
    public static String customTextColorPalette() {
        String value = config.getOrElse("compat.colorPalette.custom", DEFAULT_TEXT_COLOR_PALETTE);
        return value == null || value.trim().isEmpty() ? DEFAULT_TEXT_COLOR_PALETTE : value.trim();
    }

    public static int[] customTextColorCodes() {
        return TextColorPaletteCodec.parse(customTextColorPalette());
    }

    /** vanilla, auto, awt, or cosmic. Only the enchanting-table magic text consumes this. */
    public static String enchantmentFontBackend() {
        String value = config.getOrElse("enchantment.backend", "awt");
        value = value == null ? "awt" : value.trim().toLowerCase(Locale.ROOT);
        return Arrays.asList("vanilla", "auto", "awt", "cosmic").contains(value) ? value : "awt";
    }

    public static List<String> enchantmentFonts() {
        Set<String> fonts = new ObjectLinkedOpenHashSet<>();
        Object value = config.get("enchantment.fonts");
        if (value instanceof List) for (Object entry : (List<?>) value) {
            if (entry != null) addFontNames(fonts, entry.toString());
        } else if (value != null) addFontNames(fonts, value.toString());
        if (fonts.isEmpty()) fonts.add(ENCHANTMENT_FONT);
        return List.copyOf(fonts);
    }

    public static boolean splashFontOverrideEnabled() {
        return cached.splashFontOverrideEnabled;
    }

    public static void setEnabled(boolean value) {
        setValue("enabled", value);
    }

    public static void setFontName(String value) {
        String name = value == null ? "" : value.trim();
        if (isFontFileLocation(name)) {
            File file = resolveFontFile(name);
            setValue("font.path", normalizeSingleFont(name));
            name = inferFontFamily(file, name);
        } else {
            // The legacy setter selects a complete primary font. A family-only selection must not
            // accidentally retain the byte source belonging to the previously selected font.
            setValue("font.path", "");
        }
        setValue("font.name", name.isEmpty() ? DEFAULT_FONT_NAME : name);
    }

    public static void setFontPath(String value) {
        setValue("font.path", normalizeSingleFont(value));
    }

    public static void setFontFallbacks(List<String> value) {
        List<String> fallbacks = value == null
            ? new ArrayList<>()
            : new ArrayList<>(normalizeFontValues(value));
        String primaryName = fontName();
        fallbacks.removeIf(font -> font.equalsIgnoreCase(primaryName));
        setValue("font.fallbacks", fallbacks);
    }

    public static void setFontStyle(int value) {
        setValue("font.style", value);
    }

    public static void setFontVariableWeight(int value) {
        setValue("font.variableWeight", Math.clamp(value, 0, 1000));
    }

    public static void setCosmicRegularFont(String value) {
        setValue("font.cosmic.regular", normalizeSingleFont(value));
    }

    public static void setCosmicBoldFont(String value) {
        setValue("font.cosmic.bold", normalizeSingleFont(value));
    }

    public static void setCosmicItalicFont(String value) {
        setValue("font.cosmic.italic", normalizeSingleFont(value));
    }

    public static void setCosmicBoldItalicFont(String value) {
        setValue("font.cosmic.boldItalic", normalizeSingleFont(value));
    }

    public static void setCosmicVariantOverridesOnlySwitchFont(boolean value) {
        setValue("font.cosmic.variantOverridesOnlySwitchFont", value);
    }

    public static void setFontSize(float value) {
        setValue("font.size", value);
    }

    public static void setAdaptiveFontSize(boolean value) {
        setValue("font.adaptiveSize", value);
    }

    public static void setFontOversample(float value) {
        setValue("font.oversample", value);
    }

    public static void setFontAutoBaseline(boolean value) {
        setValue("font.autoBaseline", value);
    }

    public static void setFontBaselineShift(float value) {
        setValue("font.baselineShift", value);
    }

    public static void setFontReferenceBaseline(float value) {
        setValue("font.referenceBaseline", value);
    }

    public static void setFontAntialias(boolean value) {
        setValue("font.antialias", value);
    }

    public static void setFontAntialiasMode(String value) {
        String mode = normalizeAntialiasMode(value);
        setValue("font.antialiasMode", mode);
        setValue("font.antialias", !"off".equals(mode));
    }

    public static void setFontFractionalMetrics(boolean value) {
        setValue("font.fractionalMetrics", value);
    }

    public static void setFontLcdSubpixel(boolean value) {
        setValue("font.lcdSubpixel", value);
    }

    public static void setBuiltinFallbacksEnabled(boolean value) {
        setValue("font.builtinFallbacks", value);
    }

    public static void setShadowLength(float value) {
        setValue("shadow.length", value);
    }

    public static void setModernShadowEnabled(boolean value) { setValue("shadow.modern", value); }
    public static void setShadowOffsetX(float value) { setValue("shadow.offsetX", Math.clamp(value, -8.0F, 8.0F)); }
    public static void setShadowOffsetY(float value) { setValue("shadow.offsetY", Math.clamp(value, -8.0F, 8.0F)); }
    public static void setShadowBlurRadius(float value) { setValue("shadow.blurRadius", Math.clamp(value, 0.0F, 6.0F)); }
    public static void setShadowBlurBackend(String value) {
        setValue("shadow.blurBackend", "gpu".equalsIgnoreCase(value) ? "gpu" : "cpu");
    }
    public static void setShadowColor(int value) { setValue("shadow.color", value); }
    public static void setShadowColorMode(String value) {
        setValue("shadow.colorMode", normalizeShadowColorMode(value));
    }
    public static void setShadowColoredRatio(float value) {
        setValue("shadow.coloredRatio", ShadowColorPolicy.clampRatio(value));
    }
    public static void setShadowColoredFunction(String value) {
        setValue("shadow.coloredFunction", ShadowColorPolicy.normalizeColoredFunction(value));
    }
    public static void setShadowColorOverrides(String value) {
        setValue("shadow.colorOverrides", ShadowColorRemapRules.parse(value).toConfigString());
    }

    public static void setShadowOpacity(float value) {
        setValue("shadow.opacity", value);
    }

    public static void setShadowMode(String value) {
        setValue("shadow.mode", normalizeShadowMode(value));
    }
    public static void setShadowMaskFonts(String value) {
        setValue("shadow.maskFonts", joinFontLocations(normalizeFontValues(
            value == null ? Collections.emptyList() : Collections.singletonList(value))));
    }
    public static void setShadowMaskCodepoints(String value) { setValue("shadow.maskCodepoints", value == null ? "" : value.trim()); }

    public static void setFixImeInput(boolean value) {
        setValue("fixImeInput", value);
    }

    public static void setAllowSignPaste(boolean value) {
        setValue("input.allowSignPaste", value);
    }

    public static void setFixUnicodeTextDeletion(boolean value) {
        setValue("input.fixUnicodeTextDeletion", value);
    }

    public static void setFixCjkLineBreak(boolean value) {
        setValue("fix.cjkLineBreak", value);
    }

    public static void setRelaxedObfuscation(boolean value) {
        setValue("fix.relaxedObfuscation", value);
    }

    public static void setObfuscationRefreshHz(int hz) {
        int clamped = hz <= 0 ? 0 : Math.max(10, Math.min(240, hz));
        setValue("fix.obfuscationRefreshHz", clamped);
    }

    public static void setProtocolWrapEnabled(boolean value) {
        setValue("fix.protocolWrap", value);
    }

    public static void setProtocolWrapChat(boolean value) {
        setValue("fix.protocolWrapScopes.chat", value);
    }

    public static void setProtocolWrapTooltip(boolean value) {
        setValue("fix.protocolWrapScopes.tooltip", value);
    }

    public static void setProtocolWrapSign(boolean value) {
        setValue("fix.protocolWrapScopes.sign", value);
    }

    public static void setProtocolWrapOther(boolean value) {
        setValue("fix.protocolWrapScopes.other", value);
    }

    public static void setLaboratoryHexChat(boolean value) {
        setValue("laboratory.hexChat", value);
    }

    public static void setLaboratoryHexChatResetStyles(boolean value) {
        setValue("laboratory.hexChatResetStyles", value);
    }

    public static void setLaboratoryTextUndoRedo(boolean value) {
        setValue("laboratory.textUndoRedo", value);
    }
    public static void setLaboratoryBrilliantAnyPosition(boolean value) {
        setValue("laboratory.brilliantAnyPosition", value);
    }

    public static void setLaboratoryTextAnimatorAnyPosition(boolean value) {
        setValue("laboratory.textAnimator.anyPosition", value);
    }

    public static void setLaboratoryTextAnimatorEnabled(boolean value) {
        setValue("laboratory.textAnimator.enabled", value);
    }

    public static void setLaboratoryTextAnimatorEffects(String value) {
        String normalized = value == null ? "all" : value.trim().toLowerCase(Locale.ROOT);
        if (!"none".equals(normalized) && !"no_rainbow".equals(normalized)) normalized = "all";
        setValue("laboratory.textAnimator.effects", normalized);
    }

    public static void setLaboratoryTextAnimatorTypewriterSpeed(int value) {
        setValue("laboratory.textAnimator.typewriterSpeed", Math.clamp(value, 1, 9));
    }

    public static void setLaboratoryTextAnimatorTypewriterMode(String value) {
        String normalized = value == null ? "by_char" : value.trim().toLowerCase(Locale.ROOT);
        if (!"by_word".equals(normalized)) normalized = "by_char";
        setValue("laboratory.textAnimator.typewriterMode", normalized);
    }

    public static void setLaboratoryTextAnimatorPulseMinimum(float value) {
        setValue("laboratory.textAnimator.pulseMinimum", clampBrightness(value, 0.0F, 1.0F));
    }

    public static void setLaboratoryTextAnimatorPulseMaximum(float value) {
        setValue("laboratory.textAnimator.pulseMaximum", clampBrightness(value, 0.0F, 1.0F));
    }

    private static float clampBrightness(float value, float minimum, float maximum) {
        if (!Float.isFinite(value)) return minimum;
        return Math.clamp(value, minimum, maximum);
    }

    public static void setCompatModernSplash(boolean value) {
        setValue("compat.modernsplash.enabled", value);
    }

    public static void setCompatTinkersAntique(boolean value) {
        setValue("compat.tinkersantique.enabled", value);
    }

    public static void setCompatThaumcraftTooltip(boolean value) {
        setValue("compat.thaumcraft.tooltip.enabled", value);
    }

    public static void setCompatFancyMenu(boolean value) {
        setValue("compat.fancymenu.novaBranding", value);
    }

    public static void setEnableEasterEgg(boolean value) {
        setValue("ui.enableEasterEgg", value);
    }

    public static void setShowMainMenuBranding(boolean value) {
        setValue("ui.showMainMenuBranding", value);
    }

    public static void setCompatCustomMainMenu(boolean value) {
        setValue("compat.custommainmenu.novaBranding", value);
    }

    public static void setTextColorPaletteProvider(String value) {
        setValue("compat.colorPalette.provider",
            TextColorPaletteRegistry.normalizeSelection(value));
    }

    public static void setCustomTextColorPalette(String value) {
        setValue("compat.colorPalette.custom", TextColorPaletteCodec.format(
            TextColorPaletteCodec.parse(value)));
    }

    public static void setCustomTextColorCodes(int[] colorCodes) {
        if (colorCodes == null || (colorCodes.length != 16 && colorCodes.length != 32)) {
            throw new IllegalArgumentException("Custom palette must contain 16 or 32 colors");
        }
        setValue("compat.colorPalette.custom", TextColorPaletteCodec.format(colorCodes));
    }

    public static void setEnchantmentFontBackend(String value) {
        String backend = value == null ? "vanilla" : value.trim().toLowerCase(Locale.ROOT);
        setValue("enchantment.backend", Arrays.asList("vanilla", "auto", "awt", "cosmic").contains(backend)
            ? backend : "vanilla");
    }

    public static void setEnchantmentFonts(List<String> value) {
        List<String> fonts = value == null ? new ArrayList<>() : new ArrayList<>(normalizeFontValues(value));
        if (fonts.isEmpty()) fonts.add(ENCHANTMENT_FONT);
        setValue("enchantment.fonts", fonts);
    }

    public static void setSplashFontOverrideEnabled(boolean value) {
        setValue("splash.enabled", value);
    }

    public static void setRenderingInterpolation(boolean value) {
        setValue("rendering.interpolation", value);
    }

    public static void setRenderingMipmap(boolean value) {
        setValue("rendering.mipmap", value);
    }

    public static void setAdaptiveRasterScale(boolean value) {
        setValue("rendering.adaptiveRasterScale", value);
    }

    public static void setAdaptiveRasterMin(float value) {
        setValue("rendering.adaptiveRasterMin", value);
    }

    public static void setAdaptiveRasterMax(float value) {
        setValue("rendering.adaptiveRasterMax", value);
    }

    public static void setAdaptiveRasterStep(float value) {
        setValue("rendering.adaptiveRasterStep", value);
    }

    public static void setExcludeIntegerScale(boolean value) {
        setValue("rendering.excludeIntegerScale", value);
    }

    public static void setExcludeHighMagnification(boolean value) {
        setValue("rendering.excludeHighMagnification", value);
    }

    public static void setLimitMagnification(float value) {
        setValue("rendering.limitMagnification", value);
    }

    public static void setScaleRoundingTolerance(float value) {
        setValue("rendering.scaleRoundingTolerance", value);
    }

    public static void setMipmapLodBias(float value) {
        setValue("rendering.mipmapLodBias", value);
    }

    public static void setOverlayMipmapLodBias(float value) {
        setValue("rendering.overlayMipmapLodBias", value);
    }

    public static void setAnisotropicFiltering(boolean value) {
        setValue("rendering.anisotropicFiltering", value);
    }

    public static void setBlurReductionThreshold(float value) {
        setValue("rendering.blurReduction", value);
    }

    public static void setSmoothShadowThreshold(float value) {
        setValue("rendering.smoothShadowThreshold", value);
    }

    public static void setEnhancedTextPipeline(boolean value) {
        setValue("rendering.enhancedTextPipeline", value);
    }

    public static void setShaderTextPipeline(boolean value) {
        setValue("rendering.shaderTextPipeline", value);
    }

    public static void setGlyphBatchingMode(String value) {
        setValue("rendering.glyphBatching", normalizeGlyphBatchingMode(value));
    }

    public static void setGlyphBatchBufferMode(String value) {
        setValue("rendering.glyphBatchBuffer", normalizeGlyphBatchBufferMode(value));
    }

    public static void setVanillaFormattingCompatibility(boolean value) {
        setValue("rendering.vanillaFormattingCompatibility", value);
    }

    public static void setBrilliantTextEnabled(boolean value) {
        setValue("brilliant.enabled", value);
    }

    public static void setRenderingBrightness(float value) {
        setValue("rendering.brightness", value);
    }

    public static void setRenderingBrightnessAuto(boolean value) {
        setValue("rendering.brightnessAuto", value);
    }

    public static void setForceBlendForText(boolean value) {
        setValue("rendering.forceBlendForText", value);
    }

    public static void setRenderingEngine(String value) {
        setValue("rendering.engine", normalizeRenderingEngine(value));
    }

    public static void setCompatRasterBackend(String value) {
        setValue("compat.rasterBackend", normalizeCompatRasterBackend(value));
    }

    public static void setDebugOverlayEngine(String value) {
        setValue("debug.overlayEngine", normalizeDebugOverlayEngine(value));
    }

    public static void setOptimizeDebugOverlay(boolean value) {
        setValue("debug.optimizeOverlay", value);
    }

    public static void setDebugOverlayRefreshHz(int value) {
        setValue("debug.overlayRefreshHz", Math.clamp(value, 0, 60));
    }

    public static void setDebugOverlayStyle(String value) {
        setValue("debug.overlayStyle", normalizeDebugOverlayStyle(value));
    }

    public static String normalizeDebugOverlayStyle(String value) {
        if (value == null) return "panel";
        String style = value.trim().toLowerCase(Locale.ROOT);
        return "vanilla".equals(style) || "panel".equals(style) || "cards".equals(style) || "minimal".equals(style)
                ? style : "panel";
    }

    public static void setCompatRasterScale(float value) {
        setValue("compat.rasterScale", Math.clamp(value, 1.0F, 8.0F));
    }

    public static void setCompatRasterFormat(String value) {
        setValue("compat.rasterFormat", normalizeCompatRasterFormat(value));
    }

    public static void setAdvancedStringMode(boolean value) {
        setValue("rendering.advancedStringMode", value);
    }

    public static void setSdfEnabled(boolean value) {
        setValue("rendering.sdf", value);
    }

    public static void setSdfDistanceRange(int value) {
        setValue("rendering.sdfDistanceRange", Math.clamp(value, 2, 8));
    }

    public static void setMsdfEnabled(boolean value) {
        setValue("rendering.msdf", value);
    }

    public static void setSdfEdgeSoftness(float value) {
        setValue("rendering.sdfEdgeSoftness", Math.clamp(value, 0.5F, 2.0F));
    }

    public static void setGpuGlyphRasterization(boolean value) {
        setValue("rendering.gpuGlyphRasterization", value);
    }

    public static void setGlyphAtlasEnabled(boolean value) {
        setValue("rendering.glyphAtlas", value);
    }

    public static void setSegmentCache(boolean value) {
        setValue("rendering.segmentCache", value);
    }

    public static void setSegmentCacheMinRunLength(int value) {
        setValue("rendering.segmentCacheMinRunLength", value);
    }

    public static void setSegmentCacheMaxRunCodePoints(int value) {
        setValue("rendering.segmentCacheMaxRunCodePoints", value);
    }

    public static void setSegmentCacheMaxSegments(int value) {
        setValue("rendering.segmentCacheMaxSegments", value);
    }

    public static void setPerformanceAsyncInit(boolean value) {
        setValue("performance.asyncInit", value);
    }

    public static void setPerformancePrewarmBasicLatin(boolean value) {
        setValue("performance.prewarmBasicLatin", value);
    }

    public static void setSignModelLod(boolean value) {
        setValue("performance.signModelLod", value);
    }

    public static void setSignBlockOcclusionCulling(boolean value) {
        setValue("performance.signBlockOcclusionCulling", value);
    }

    public static void setTextCacheMinEntries(int value) {
        setValue("performance.textCacheMinEntries", value);
    }

    public static void setTextCacheMaxEntries(int value) {
        setValue("performance.textCacheMaxEntries", value);
    }

    public static void setTextCacheTtlSeconds(float value) {
        setValue("performance.textCacheTtlSeconds", value);
    }

    public static void setGenerationalTextCache(boolean value) {
        setValue("performance.generationalTextCache", value);
    }

    public static void setAdaptiveTextTemplateCache(boolean value) {
        setValue("performance.adaptiveTextTemplateCache", value);
    }

    public static void setMonospaceCharacterCacheMaxEntries(int value) {
        setValue("performance.monospaceCharacterCacheMaxEntries", Math.clamp(value, 1, 262144));
    }

    public static void setAsyncFontRendering(boolean value) {
        setValue("performance.asyncFontRendering", value);
    }

    public static void setAsyncFallbackGlyphMaxEntries(int value) {
        setValue("performance.asyncFallbackGlyphMaxEntries", Math.clamp(value, 1, 65536));
    }

    public static void setAsyncWorkerThreads(int value) {
        setValue("performance.asyncWorkerThreads", Math.clamp(value, 1, 8));
    }

    public static void setMonospaceCharacterCache(boolean value) {
        setValue("performance.monospaceCharacterCache", value);
    }

    public static void setMeasureCacheMaxEntries(int value) {
        setValue("performance.measureCacheMaxEntries", value);
    }

    public static void setDebugRenderStats(boolean value) {
        cachedDebugRenderStats = BuildFeatures.RENDER_STATS && value;
        setValue("debug.renderStats", cachedDebugRenderStats);
    }

    public static void setDebugCacheOverlay(boolean value) {
        setValue("debug.cacheOverlay", value);
    }

    public static void setCacheOverlayPinned(boolean value) { setValue("debug.cacheOverlayPinned", value); }
    public static void setCacheOverlayPosition(int x, int y) {
        setValue("debug.cacheOverlayX", Math.clamp(x, 0, 16384));
        setValue("debug.cacheOverlayY", Math.clamp(y, 0, 16384));
    }
    public static void setCacheOverlayOpacity(float value) {
        setValue("debug.cacheOverlayOpacity", Math.clamp(value, 0.15F, 1.0F));
    }
    public static void setCacheOverlayFps(boolean value) { setValue("debug.cacheOverlayFps", value); }

    public static void save() {
        if (config != null) {
            config.save();
        }
    }

    /** Internal bridge used by the public extension-config API. */
    public static synchronized Object getExtensionValue(String key, Object defaultValue) {
        ensureLoadedForExtensionApi();
        return config.getOrElse(key, defaultValue);
    }

    public static synchronized boolean hasExtensionValue(String key) {
        ensureLoadedForExtensionApi();
        return config.contains(key);
    }

    public static synchronized Object removeExtensionValue(String key) {
        ensureLoadedForExtensionApi();
        return config.remove(key);
    }

    /** Internal bridge used by the public extension-config API. */
    public static synchronized void setExtensionValue(String key, Object value) {
        ensureLoadedForExtensionApi();
        config.set(key, value);
    }

    /** Internal bridge used by the public extension-config API. */
    public static synchronized void setExtensionComment(String key, String comment) {
        ensureLoadedForExtensionApi();
        config.setComment(key, comment);
    }

    /** Internal bridge used by the public extension-config API. */
    public static synchronized void saveExtensionValues() {
        ensureLoadedForExtensionApi();
        config.save();
    }

    private static void ensureLoadedForExtensionApi() {
        if (!loaded) load();
    }

    public static synchronized void load() {
        if (loaded) {
            return;
        }
        if (configPath == null) {
            configPath = new File(Minecraft.getMinecraft().gameDir, "config" + File.separator + CONFIG_NAME).toPath();
        }

        File configFile = configPath.toFile();
        boolean needsDefault = !configFile.exists();

        if (needsDefault) {
            try {
                Files.createDirectories(configPath.getParent());
                writeDefaultConfig(configFile);
            } catch (IOException e) {
                NeoFontRender.LOGGER.error("Failed to create default config", e);
            }
        }

        // 0.8.0 accidentally emitted two [compat] tables. Repair that file before
        // NightConfig parses it so upgrading does not require deleting user settings.
        repairDuplicateCompatTables(configPath);

        CommentedFileConfig loadedConfig = CommentedFileConfig.builder(configPath, TomlFormat.instance())
                                                              .preserveInsertionOrder()
                                                              .build();
        loadedConfig.load();
        config = loadedConfig;

        boolean migratedFontLocations = migratePortableFontLocations();
        if (needsDefault) {
            addComments();
        }
        if (needsDefault || migratedFontLocations) {
            config.save();
        }
        refreshCachedOptions();
        ensureFontDirectory();
        earlyLoadFailed = false;
        loaded = true;
    }

    private static void repairDuplicateCompatTables(Path path) {
        if (!Files.isRegularFile(path)) {
            return;
        }
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            List<Integer> compatHeaders = new ArrayList<>();
            for (int i = 0; i < lines.size(); i++) {
                if ("[compat]".equals(lines.get(i).trim())) {
                    compatHeaders.add(i);
                }
            }
            if (compatHeaders.size() < 2) {
                return;
            }

            int firstHeader = compatHeaders.getFirst();
            int firstEnd = lines.size();
            for (int i = firstHeader + 1; i < lines.size(); i++) {
                if (isTomlTableHeader(lines.get(i))) {
                    firstEnd = i;
                    break;
                }
            }

            List<String> movedEntries = new ArrayList<>();
            List<int[]> duplicateRanges = new ArrayList<>();
            for (int headerIndex : compatHeaders.subList(1, compatHeaders.size())) {
                int end = lines.size();
                for (int i = headerIndex + 1; i < lines.size(); i++) {
                    if (isTomlTableHeader(lines.get(i))) {
                        end = i;
                        break;
                    }
                }
                movedEntries.addAll(lines.subList(headerIndex + 1, end));
                duplicateRanges.add(new int[] {headerIndex, end});
            }

            List<String> repaired = new ArrayList<>(lines.size());
            for (int i = 0; i < lines.size();) {
                if (i == firstEnd) {
                    repaired.addAll(movedEntries);
                }
                boolean duplicate = false;
                for (int[] range : duplicateRanges) {
                    if (i >= range[0] && i < range[1]) {
                        duplicate = true;
                        i = range[1];
                        break;
                    }
                }
                if (!duplicate) {
                    repaired.add(lines.get(i));
                    i++;
                }
            }
            if (firstEnd == lines.size()) {
                repaired.addAll(movedEntries);
            }
            Files.write(path, repaired, StandardCharsets.UTF_8);
            NeoFontRender.LOGGER.warn("Repaired duplicate [compat] tables in {}", path);
        } catch (IOException e) {
            NeoFontRender.LOGGER.warn("Failed to repair duplicate [compat] tables in {}", path, e);
        }
    }

    private static boolean isTomlTableHeader(String line) {
        String trimmed = line.trim();
        return trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length() > 2;
    }

    private static void refreshCachedOptions() {
        cached = Snapshot.from(config);
        cachedDebugRenderStats = BuildFeatures.RENDER_STATS && cached.debugRenderStats;
        TextAnimationFrame.setObfuscationRefreshHz(cached.obfuscationRefreshHz);
        TextColorPaletteRegistry.setCustomColorCodes(TextColorPaletteCodec.parse(
            config.getOrElse("compat.colorPalette.custom", DEFAULT_TEXT_COLOR_PALETTE)));
    }

    private static void setValue(String key, Object value) {
        config.set(key, value);
        refreshCachedOptions();
    }

    public static File fontDirectory() {
        return new File(Minecraft.getMinecraft().gameDir, "neofontrender" + File.separator + "fonts");
    }

    public static File ensureFontDirectory() {
        File dir = fontDirectory();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            NeoFontRender.LOGGER.warn("Failed to create font directory '{}'", dir);
        }
        return dir;
    }

    public static String portableFontLocation(File file) {
        return FontFileResolver.portableLocation(Minecraft.getMinecraft().gameDir, file);
    }

    public static File resolveFontFile(String location) {
        return FontFileResolver.resolve(Minecraft.getMinecraft().gameDir, location);
    }

    public static List<File> primaryFamilyFiles() {
        return fontFamilyFiles(fontName());
    }

    /** Finds every local face belonging to a configured font family. */
    public static List<File> fontFamilyFiles(String family) {
        return FontFileResolver.familyFiles(Minecraft.getMinecraft().gameDir, family);
    }

    public static String fontFamilyName(File file) {
        return FontFileResolver.familyName(file);
    }

    public static String fontFaceName(File file) {
        return FontFileResolver.faceName(file);
    }

    private static void writeDefaultConfig(File file) throws IOException {
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), "UTF-8"))) {
            w.write("# Revo Font Configuration\n");
            w.write("\n");
            w.write("enabled = true\n");
            w.write("\n");
            w.write("[font]\n");
            w.write("name = \"" + DEFAULT_FONT_NAME + "\"\n");
            w.write("path = \"" + DEFAULT_FONT + "\"\n");
            w.write("fallbacks = [\"Serif\", \"Monospaced\"]\n");
            w.write("style = 0\n");
            w.write("variableWeight = 0\n");
            w.write("size = 8.5\n");
            w.write("oversample = 12.0\n");
            w.write("autoBaseline = true\n");
            w.write("baselineShift = 0.0\n");
            w.write("referenceBaseline = 7.0\n");
            w.write("antialias = true\n");
            w.write("antialiasMode = \"on\"\n");
            w.write("fractionalMetrics = true\n");
            w.write("lcdSubpixel = false\n");
            w.write("builtinFallbacks = true\n");
            w.write("\n");
            w.write("[font.cosmic]\n");
            w.write("regular = \"\"\n");
            w.write("bold = \"\"\n");
            w.write("italic = \"\"\n");
            w.write("boldItalic = \"\"\n");
            w.write("variantOverridesOnlySwitchFont = false\n");
            w.write("\n");
            w.write("[shadow]\n");
            w.write("modern = true\n");
            w.write("length = 1.0\n");
            w.write("offsetX = 1.0\n");
            w.write("offsetY = 1.0\n");
            w.write("blurRadius = 0.5\n");
            w.write("blurBackend = \"cpu\"\n");
            w.write("color = -16777216\n");
            w.write("colorMode = \"colored\"\n");
            w.write("coloredRatio = 0.25\n");
            w.write("coloredFunction = \"srgb\"\n");
            w.write("colorOverrides = \"\"\n");
            w.write("opacity = 0.25\n");
            w.write("mode = \"mask\"\n");
            w.write("maskFonts = \"\"\n");
            w.write("maskCodepoints = \"\"\n");
            w.write("\n");
            w.write("[rendering]\n");
            w.write("engine = \"cosmic\"\n");
            w.write("advancedStringMode = true\n");
            w.write("sdf = false\n");
            w.write("msdf = false\n");
            w.write("sdfDistanceRange = 4\n");
            w.write("sdfEdgeSoftness = 1.0\n");
            w.write("glyphAtlas = false\n");
            w.write("cosmicRgbaAtlas = false\n");
            w.write("segmentCache = true\n");
            w.write("segmentCacheMinRunLength = 8\n");
            w.write("segmentCacheMaxRunCodePoints = 24\n");
            w.write("segmentCacheMaxSegments = 96\n");
            w.write("interpolation = true\n");
            w.write("mipmap = true\n");
            w.write("adaptiveRasterScale = true\n");
            w.write("adaptiveRasterMin = 1.5\n");
            w.write("adaptiveRasterMax = 14.0\n");
            w.write("adaptiveRasterStep = 0.5\n");
            w.write("excludeIntegerScale = true\n");
            w.write("excludeHighMagnification = true\n");
            w.write("limitMagnification = 3.0\n");
            w.write("scaleRoundingTolerance = 0.5\n");
            w.write("mipmapLodBias = -0.3\n");
            w.write("overlayMipmapLodBias = -0.5\n");
            w.write("anisotropicFiltering = true\n");
            w.write("blurReduction = 10.0\n");
            w.write("smoothShadowThreshold = 24.0\n");
            w.write("enhancedTextPipeline = false\n");
            w.write("shaderTextPipeline = false\n");
            w.write("glyphBatching = \"auto\"\n");
            w.write("glyphBatchBuffer = \"adaptive\"\n");
            w.write("vanillaFormattingCompatibility = true\n");
            w.write("brightness = 0.0\n");
            w.write("brightnessAuto = true\n");
            w.write("forceBlendForText = true\n");
            w.write("\n");
            w.write("[compat]\n");
            w.write("rasterBackend = \"awt\"\n");
            w.write("rasterScale = 0.0\n");
            w.write("gutter = 2\n");
            w.write("filter = \"linear\"\n");
            w.write("pageCachePages = 257\n");
            w.write("diskCache = true\n");
            w.write("diskMaxBytes = 67108864\n");
            w.write("prefetchBasicLatin = true\n");
            w.write("modernsplash.enabled = true\n");
            w.write("tinkersantique.enabled = true\n");
            w.write("custommainmenu.novaBranding = true\n");
            w.write("fancymenu.novaBranding = true\n");
            w.write("colorPalette.provider = \"auto\"\n");
            w.write("colorPalette.custom = \"" + DEFAULT_TEXT_COLOR_PALETTE + "\"\n");
            w.write("\n");
            w.write("[brilliant]\n");
            w.write("enabled = true\n");
            w.write("bindings = [\"g=FF986B31|FFFCE670|FFFCE670|neofontrender:textures/particles/glow.png|FFFCE670|100|200|2-4|1-360|0-1\", \"s=FF4C5E6F|FFD5EAF8|00000000|neofontrender:textures/particles/glow.png|FFD5EAF8|100|200|2-4|1-360|0-1\", \"q=FF60241E|FFE77B49|00000000\", \"v=FFFFFFFF|00000000|00000000|neofontrender:textures/particles/glow_2.png|FFFF4433|20|200|1-2|0-360|0-1\"]\n");
            w.write("\n");
            w.write("[performance]\n");
            w.write("asyncInit = true\n");
            w.write("prewarmBasicLatin = true\n");
            w.write("signTextLodCulling = true\n");
            w.write("signTextMinPixelHeight = 4.0\n");
            w.write("signTextFrustumCulling = true\n");
            w.write("signModelLod = false\n");
            w.write("signModelLodDistance = 24.0\n");
            w.write("signBlockOcclusionCulling = true\n");
            w.write("signOcclusionChecksPerFrame = 48\n");
            w.write("signOcclusionCacheMillis = 250\n");
            w.write("signOcclusionMinDistance = 8.0\n");
            w.write("textCacheMinEntries = 256\n");
            w.write("textCacheMaxEntries = 2048\n");
            w.write("textCacheTtlSeconds = 300.0\n");
            w.write("generationalTextCache = false\n");
            w.write("adaptiveTextTemplateCache = false\n");
            w.write("asyncFontRendering = false\n");
            w.write("asyncFallbackGlyphMaxEntries = 512\n");
            w.write("asyncWorkerThreads = 1\n");
            w.write("monospaceCharacterCache = false\n");
            w.write("monospaceCharacterCacheMaxEntries = 16384\n");
            w.write("measureCacheMaxEntries = 4096\n");
            w.write("\n");
            w.write("[input]\n");
            w.write("allowSignPaste = true\n");
            w.write("fixUnicodeTextDeletion = true\n");
            w.write("\n");
            w.write("[fix]\n");
            w.write("cjkLineBreak = true\n");
            w.write("relaxedObfuscation = false\n");
            w.write("obfuscationRefreshHz = 60\n");
            w.write("\n");
            w.write("[laboratory]\n");
            w.write("brilliantAnyPosition = false\n");
            w.write("hexChat = false\n");
            w.write("hexChatResetStyles = true\n");
            w.write("textUndoRedo = false\n");
            w.write("[laboratory.textAnimator]\n");
            w.write("enabled = true\n");
            w.write("anyPosition = true\n");
            w.write("effects = \"all\"\n");
            w.write("typewriterSpeed = 5\n");
            w.write("typewriterMode = \"by_char\"\n");
            w.write("pulseMinimum = 0.6\n");
            w.write("pulseMaximum = 1.0\n");
            w.write("\n");
            w.write("[ui]\n");
            w.write("enableEasterEgg = false\n");
            w.write("showMainMenuBranding = true\n\n");
            w.write("[enchantment]\n");
            w.write("backend = \"awt\"\n");
            w.write("fonts = [\"" + ENCHANTMENT_FONT + "\"]\n");
            w.write("\n");
            w.write("[splash]\n");
            w.write("enabled = true\n");
            w.write("\n");
            w.write("[debug]\n");
            w.write("imeInput = false\n");
            w.write("renderStats = false\n");
            w.write("cacheOverlay = false\n");
            w.write("cacheOverlayPinned = false\n");
            w.write("cacheOverlayX = 0\n");
            w.write("cacheOverlayY = 0\n");
            w.write("cacheOverlayOpacity = 0.78\n");
            w.write("cacheOverlayFps = false\n");
        }
    }

    private static void addComments() {
        config.setComment("enabled", "Enable/disable the entire font replacement pipeline.");
        config.setComment("font", "Font selection and rasterization settings.");
        config.setComment("font.name", "Primary font family/display name. This field never stores a file path.");
        config.setComment("font.path", "Optional primary TTF/OTF/TTC source. Game-folder fonts use a portable neofontrender/fonts/... path.");
        config.setComment("font.fallbacks", "Fallback font names or TTF file paths queried after font.name when a glyph is missing.");
        config.setComment("font.style", "Font style: 0=Plain, 1=Bold, 2=Italic, 3=Bold+Italic.");
        config.setComment("font.variableWeight", "Variable font wght axis for regular text. 0=auto, otherwise 1-1000.");
        config.setComment("font.size", "Font size in pixels. 8.5 is the default.");
        config.setComment("font.adaptiveSize", "Scale font size with GUI scale factor for consistent visual size across different GUI scale settings.");
        config.setComment("font.oversample", "Rasterization oversampling factor. Raster resolution is size * oversample; 8.0 at size 8.0 is a 64px glyph raster.");
        config.setComment("font.autoBaseline", "Align each font's measured AWT baseline to the Minecraft reference baseline before manual shift.");
        config.setComment("font.baselineShift", "Additional vertical glyph shift in Minecraft pixels after automatic baseline alignment. Positive moves glyphs down.");
        config.setComment("font.referenceBaseline", "Minecraft-space baseline used by autoBaseline. Vanilla 8px UI text is approximately 7.0.");
        config.setComment("font.antialias", "Enable AWT anti-aliasing during glyph rasterization.");
        config.setComment("font.antialiasMode", "AWT text anti-aliasing mode: off, on, gasp, lcd_hrgb, lcd_hbgr, lcd_vrgb, lcd_vbgr.");
        config.setComment("font.fractionalMetrics", "Enable fractional font metrics for more precise positioning.");
        config.setComment("font.lcdSubpixel", "Enable LCD subpixel anti-aliasing for compatible AWT rasterization paths. It may show color fringes on unsupported display layouts.");
        config.setComment("font.builtinFallbacks", "Always append bundled fonts, such as Noto Color Emoji, to the fallback family.");
        config.setComment("font.cosmic", "Optional Cosmic face overrides. Empty values use family and variable-weight auto matching.");
        config.setComment("font.cosmic.regular", "Cosmic regular face override: system face name, local font path, or resource location.");
        config.setComment("font.cosmic.bold", "Cosmic bold face override: system face name, local font path, or resource location.");
        config.setComment("font.cosmic.italic", "Cosmic italic face override: system face name, local font path, or resource location.");
        config.setComment("font.cosmic.boldItalic", "Cosmic bold-italic face override: system face name, local font path, or resource location.");
        config.setComment("font.cosmic.variantOverridesOnlySwitchFont", "For non-regular overrides, select the configured font without additionally requesting bold or italic styling. Empty overrides still use automatic family style matching.");
        config.setComment("enchantment", "Scoped rendering for the three magic-name lines in the enchanting table only.");
        config.setComment("enchantment.backend", "Backend for enchanting-table magic names: vanilla, auto, awt, or cosmic.");
        config.setComment("enchantment.fonts", "Editable ordered font list used only by non-vanilla enchanting-table magic names.");
        config.setComment("shadow", "Text shadow rendering options.");
        config.setComment("shadow.length", "Shadow offset distance in pixels.");
        config.setComment("shadow.modern", "Bake a colored soft shadow into the modern backend texture for a single foreground submission.");
        config.setComment("shadow.offsetX", "Modern shadow horizontal offset in pixels.");
        config.setComment("shadow.offsetY", "Modern shadow vertical offset in pixels.");
        config.setComment("shadow.blurBackend", "Cosmic modern shadow blur backend: cpu or gpu.");
        config.setComment("shadow.blurRadius", "Modern shadow blur radius in pixels.");
        config.setComment("shadow.color", "Modern shadow ARGB color stored as a signed 32-bit integer.");
        config.setComment("shadow.colorMode", "Shadow color mode: vanilla (Minecraft palette), colored (darken each run), or solid (one configured color).");
        config.setComment("shadow.coloredRatio", "Colored-shadow brightness ratio from 0.0 (black) to 1.0 (unchanged foreground).");
        config.setComment("shadow.coloredFunction", "Colored-shadow function: srgb (per-channel multiplier) or linear_light (scale in linear light).");
        config.setComment("shadow.colorOverrides", "Optional foreground-to-shadow overrides, e.g. rgb:FFFFFF=000000;slot:e=6A5200. Empty by default.");
        config.setComment("shadow.opacity", "Shadow opacity multiplier (0.0-1.0).");
        config.setComment("shadow.mode", "Shadow mode: all, mask (skip color glyphs), emoji (skip Unicode emoji), or none.");
        config.setComment("shadow.maskFonts", "Comma-separated font families whose displayable code points skip shadows in mask mode.");
        config.setComment("shadow.maskCodepoints", "Comma-separated Unicode code points/ranges whose shadows are skipped, e.g. 1F300-1FAFF,2600-27BF.");
        config.setComment("input.fixUnicodeTextDeletion", "Delete a whole Unicode code point in text fields instead of half of an emoji surrogate pair.");
        config.setComment("fix", "Compatibility and text-behavior fixes.");
        config.setComment("fix.cjkLineBreak", "Allow CJK wrapping opportunities while enforcing basic line-start and line-end punctuation rules.");
        config.setComment("fix.relaxedObfuscation", "Use the vanilla obfuscation character set without filtering by width in the Cosmic and AWT renderers.");
        config.setComment("fix.obfuscationRefreshHz", "Refresh rate in Hz for §k obfuscated text (0 = every frame, 10-240 Hz; default 60).");
        config.setComment("fix.protocolWrap", "Master switch for protocol-aware wrapping: every wrapped line is rebuilt from the parsed draw state, so color tokens (#RRGGBB gradients, TiC PUA) are never split and gradients keep their phase.");
        config.setComment("fix.protocolWrapScopes.chat", "Use protocol-aware wrapping for chat, books and component-based text.");
        config.setComment("fix.protocolWrapScopes.tooltip", "Use protocol-aware wrapping for tooltips and their inline content.");
        config.setComment("fix.protocolWrapScopes.sign", "Use protocol-aware distribution when pasting text into signs. Disabled means pasted lines are written as-is without automatic wrapping.");
        config.setComment("fix.protocolWrapScopes.other", "Use protocol-aware wrapping for third-party callers of FontRenderer#listFormattedStringToWidth.");
        config.setComment("laboratory.textUndoRedo", "Enable per-field undo/redo history in vanilla and ModularUI text inputs (Ctrl+Z, Ctrl+Y, Ctrl+Shift+Z).");
        config.setComment("laboratory.hexChat", "Experimental #RRGGBB chat rendering for the Cosmic text backend.");
        config.setComment("laboratory.hexChatResetStyles", "Match RGB Chat Vintage by clearing bold/italic/etc. when a #RGB marker starts a new color run.");
        config.setComment("laboratory.brilliantAnyPosition", "Allow Brilliant Text format codes to start in the middle of a line.");
        config.setComment("laboratory.textAnimator", "TextAnimator compatibility settings.");
        config.setComment("laboratory.textAnimator.enabled", "Enable the independent TextAnimator compatibility provider.");
        config.setComment("laboratory.textAnimator.anyPosition", "Allow TextAnimator tags to start in the middle of a line, such as after a chat sender prefix.");
        config.setComment("laboratory.textAnimator.effects", "TextAnimator effect filter: all, none, or no_rainbow.");
        config.setComment("laboratory.textAnimator.typewriterSpeed", "Typewriter speed option from the original mod (1-9).");
        config.setComment("laboratory.textAnimator.typewriterMode", "Typewriter progression mode: by_char or by_word.");
        config.setComment("laboratory.textAnimator.pulseMinimum", "Default minimum brightness for pulse tags without explicit parameters (0.0-1.0).");
        config.setComment("laboratory.textAnimator.pulseMaximum", "Default maximum brightness for pulse tags without explicit parameters (0.0-1.0).");
        config.setComment("compat", "Compatibility options for third-party mods.");
        config.setComment("ui.enableEasterEgg", "Show element codes on the title screen, the About table and startup logs.");
        config.setComment("ui.showMainMenuBranding", "Show NFR's main-menu brand label on vanilla, CMM and FancyMenu title screens. Independent of the nova name switches; no restart required.");
        config.setComment("compat.modernsplash.enabled", "Allow the loading-screen font override to patch ModernSplash when it is installed. Requires splash.enabled and a restart.");
        config.setComment("compat.tinkersantique.enabled", "Handle Tinkers' Construct / TinkersAntique custom PUA color markers (\\uE700-\\uE7FF) as invisible color-change characters instead of rendering them as glyphs.");
        config.setComment("compat.thaumcraft.tooltip.enabled", "Use UIE's modern tooltip renderer for Thaumcraft 6 custom tooltips and decode its @@ compact lines.");
        config.setComment("compat.custommainmenu.novaBranding", "Keep the nova brand easter egg when Custom Main Menu is installed. On by default; custom menu layout is independent of the brand name. Requires a restart for the mod-list name and keybind labels.");
        config.setComment("compat.fancymenu.novaBranding", "Keep the nova brand easter egg when FancyMenu is installed. On by default; custom menu layout is independent of the brand name. Requires a restart for the mod-list name and keybind labels.");
        config.setComment("compat.colorPalette.provider", "Legacy text color palette: auto, vanilla, runtime, custom, or an API-registered provider id. Runtime reads the final FontRenderer.colorCode modified by other mods.");
        config.setComment("compat.colorPalette.custom", "Custom palette as 16 or 32 comma-separated RRGGBB values. Sixteen entries derive Minecraft-style shadow colors; 32 entries set them explicitly.");
        config.setComment("splash", "Forge loading-screen font replacement options.");
        config.setComment("splash.enabled", "Replace the Forge loading-screen bitmap font with the configured TTF font. Restart required.");
        config.setComment("rendering", "OpenGL texture rendering options.");
        config.setComment("rendering.engine", "Text renderer engine: vanilla, sfr, cosmic, or compat.");
        config.setComment("rendering.advancedStringMode", "Render complete formatted strings through the shaped-text backend so ligatures, kerning, emoji ZWJ, and BiDi can span the full text. Disable to use per-format-run rendering.");
        config.setComment("rendering.sdf", "Use the opt-in Cosmic signed-distance-field path for monochrome and flat tintable glyphs. Color gradients and unsupported shader paths fall back to RGBA.");
        config.setComment("rendering.msdf", "Experimental three-channel outline distance field. Requires rendering.sdf and is disabled by default; enable only after benchmarking the active font.");
        config.setComment("rendering.sdfDistanceRange", "SDF distance range in source pixels. Higher values preserve smoother contours at larger scaling but use more raster work (2-8).");
        config.setComment("rendering.sdfEdgeSoftness", "Multiplier for screen-space SDF edge smoothing. Lower values are crisper; higher values are softer (0.5-2.0).");
        config.setComment("rendering.glyphAtlas", "Experimental Cosmic glyph atlas. Rasterizes eligible glyphs once into a shared R8 SDF texture. Disabled by default until benchmarked.");
        config.setComment("rendering.segmentCache", "When advancedStringMode=false, split safe text runs into reusable render-cache tokens. Complex shaping text stays on the full-run path.");
        config.setComment("rendering.segmentCacheMinRunLength", "Minimum formatted run length before reusable token segmentation is attempted.");
        config.setComment("rendering.segmentCacheMaxRunCodePoints", "Maximum code points kept in one reusable segment before forcing another token boundary.");
        config.setComment("rendering.segmentCacheMaxSegments", "Maximum reusable segments produced from one formatted run.");
        config.setComment("rendering.interpolation", "Use GL_LINEAR texture filtering instead of GL_NEAREST.");
        config.setComment("rendering.mipmap", "Enable mipmapping for font textures (may help at small sizes).");
        config.setComment("rendering.adaptiveRasterScale", "Use a 1.5x-14x adaptive raster scale based on the current framebuffer text scale, and use nearest filtering for 1:1/integer pixel output to avoid over-downsample blur.");
        config.setComment("rendering.adaptiveRasterMin", "Minimum adaptive raster scale bucket.");
        config.setComment("rendering.adaptiveRasterMax", "Maximum adaptive raster scale bucket.");
        config.setComment("rendering.adaptiveRasterStep", "Adaptive raster scale bucket step.");
        config.setComment("rendering.excludeIntegerScale", "When adaptiveRasterScale is enabled, use nearest filtering for near-integer raster/screen scale ratios.");
        config.setComment("rendering.excludeHighMagnification", "When adaptiveRasterScale is enabled, use nearest filtering when text is magnified far beyond the font texture resolution.");
        config.setComment("rendering.limitMagnification", "Magnification threshold used by excludeHighMagnification.");
        config.setComment("rendering.scaleRoundingTolerance", "Percent tolerance used when rounding the measured framebuffer text scale.");
        config.setComment("rendering.mipmapLodBias", "Mipmap LOD bias for perspective/world text while adaptiveRasterScale is enabled.");
        config.setComment("rendering.overlayMipmapLodBias", "Mipmap LOD bias for orthographic GUI text while adaptiveRasterScale is enabled.");
        config.setComment("rendering.anisotropicFiltering", "Enable anisotropic filtering for perspective/world text while adaptiveRasterScale is enabled.");
        config.setComment("rendering.blurReduction", "If the effective font resolution is at or below this value, upload a 2x nearest-neighbor texture to reduce blur.");
        config.setComment("rendering.smoothShadowThreshold", "Minimum effective font resolution where shadow text is allowed to use smooth filtering.");
        config.setComment("rendering.enhancedTextPipeline", "Use a dedicated text draw pipeline that forces straight-alpha blending and restores previous GL state after rendering. Keep this OFF for color emoji; it can alter emoji colors.");
        config.setComment("rendering.shaderTextPipeline", "Use a tiny fixed-pipeline-compatible shader to compensate thin anti-aliased glyph edges. Automatically falls back if shader compilation fails.");
        config.setComment("rendering.glyphBatching", "Modern AWT glyph submission: auto uses Actinium batching only for sufficiently long simple runs, while short/effect-heavy runs keep the legacy per-glyph path; off always keeps legacy; force enables NFR batching for comparison.");
        config.setComment("rendering.glyphBatchBuffer", "NFR batch CPU storage: adaptive starts small and grows, exact sizes the array from the prepared glyph count, fixed restores the old maximum allocation for comparison.");
        config.setComment("rendering.vanillaFormattingCompatibility", "Match Minecraft FontRenderer behavior for unknown section-sign formatting codes, including consuming the code pair and resetting styles.");
        config.setComment("rendering.brightness", "Text edge compensation strength used by the enhanced shader pipeline. 0 disables extra alpha boost; 3 is close to SmoothFont-style defaults.");
        config.setComment("rendering.brightnessAuto", "Automatically detect brightness compensation from sample glyph rasterization. When true, rendering.brightness is ignored.");
        config.setComment("rendering.forceBlendForText", "Force GL_BLEND on for anti-aliased replacement text when Minecraft disables it for bitmap-font rendering.");
        config.setComment("compat", "Vanilla-layout compatibility engine options (engine = \"compat\").");
        config.setComment("compat.rasterBackend", "Glyph rasterizer for engine=compat: awt only for now. The cosmic page pipeline is implemented but not selectable until it is verified.");
        config.setComment("compat.rasterScale", "Compat raster texels per GUI pixel. 0 = match GUI scale, capped by font.oversample (1.0-8.0).");
        config.setComment("compat.gutter", "Gutter around each glyph cell in texels (0-8), used to avoid atlas bleeding.");
        config.setComment("compat.filter", "Compat page texture filtering: linear or nearest.");
        config.setComment("compat.rasterFormat", "Compat glyph page texture format: auto (R8 + texture swizzle when OpenGL 3.3 is available, otherwise GL_ALPHA), alpha (legacy single-channel; unavailable in a core profile), or swizzle (force R8 + swizzle).");
        config.setComment("compat.pageCachePages", "Maximum compat glyph pages kept in memory (1-512, default 257: one per BMP high byte, same working-set budget as SmoothFont).");
        config.setComment("compat.diskCache", "Persist compat glyph pages to disk so restarts do not rasterize them again.");
        config.setComment("compat.diskMaxBytes", "Maximum compat page cache size on disk in bytes.");
        config.setComment("compat.prefetchBasicLatin", "Rasterize the Basic Latin page when the compat engine loads.");
        config.setComment("performance", "Performance tuning options.");
        config.setComment("performance.asyncInit", "Initialize font rasterization on a background thread.");
        config.setComment("performance.prewarmBasicLatin", "Pre-bake common Basic Latin and Latin-1 glyphs before enabling replacement rendering.");
        config.setComment("performance.signTextLodCulling", "Use projected-size LOD and screen culling for sign text. The sign model is still rendered.");
        config.setComment("performance.signTextMinPixelHeight", "Do not submit a sign text line when its projected height is below this many physical framebuffer pixels.");
        config.setComment("performance.signTextFrustumCulling", "Skip the complete sign renderer when its model bounds are outside the camera frustum.");
        config.setComment("performance.signModelLod", "Replace distant sign board/stick boxes with flat textured geometry using the currently bound sign texture.");
        config.setComment("performance.signModelLodDistance", "Distance in blocks where the low-poly sign model starts.");
        config.setComment("performance.signBlockOcclusionCulling", "Skip the complete sign TESR when cached multi-point rays are all blocked by opaque full cubes.");
        config.setComment("performance.signOcclusionChecksPerFrame", "Maximum signs whose block occlusion is refreshed per frame; remaining signs use safe cached results or stay visible.");
        config.setComment("performance.signOcclusionCacheMillis", "How long a sign occlusion result remains fresh while the camera stays within half a block.");
        config.setComment("performance.signOcclusionMinDistance", "Never block-occlusion-cull signs closer than this many blocks to avoid near-camera popping.");
        config.setComment("performance.textCacheMinEntries", "Minimum number of rendered Cosmic text textures kept when TTL cleanup runs.");
        config.setComment("performance.textCacheMaxEntries", "Maximum number of rendered Cosmic text textures kept in the LRU cache.");
        config.setComment("performance.textCacheTtlSeconds", "Seconds before an unused Cosmic text texture can be evicted. 0 disables TTL cleanup.");
        config.setComment("performance.generationalTextCache", "Split rendered and measurement caches into young and old generations. New or changing text stays cheap to evict; repeated stable text is promoted. Disabled keeps the single LRU behavior.");
        config.setComment("performance.adaptiveTextTemplateCache", "Experimental Cosmic template specialization. Observe repeated short numeric text shapes, reuse invariant pieces, and deoptimize safely when the shape changes.");
        config.setComment("performance.monospaceCharacterCacheMaxEntries", "Separate LRU limit for character textures and character measurements (each). Allocated on demand; font/style/color/size variants count separately. Larger limits can use substantial GPU memory at high oversampling.");
        config.setComment("performance.asyncFontRendering", "Opt-in Cosmic background shaping, rasterization, shadows/SDF and character probes. Exact width measurement and GL uploads remain on the render thread. Pending text uses the configured font's lazy glyph atlas. Queue: 128 jobs, ready data: 32 MiB.");
        config.setComment("performance.asyncFallbackGlyphMaxEntries", "Maximum number of glyph-info and baked-glyph entries retained by the lazy configured-font atlas used while Cosmic results are pending. Glyphs are baked only when drawn.");
        config.setComment("performance.asyncWorkerThreads", "Number of background Cosmic workers used for asynchronous shaping/rasterization. Each worker owns a native font context; higher values improve throughput at the cost of memory.");
        config.setComment("performance.monospaceCharacterCache", "Opt-in Cosmic character caching for text whose actual font profile proves fixed-width and independently shaped characters. Supports ASCII, tabular digits, CJK and other safe single-code-point runs; complex text keeps full-run shaping.");
        config.setComment("performance.measureCacheMaxEntries", "Maximum number of Cosmic text measurements kept in memory.");
        config.setComment("input", "Input behavior tweaks.");
        config.setComment("input.allowSignPaste", "Allow Ctrl+V paste in the vanilla sign editor. This is intentionally config-file only.");
        config.setComment("debug", "Debug logging options.");
        config.setComment("debug.imeInput", "Log IME input fix details to game log (for diagnosing emoji input issues).");
        config.setComment("debug.overlayEngine", "Text engine for the F3 debug overlay only: inherit (follow the main engine), vanilla, cosmic, or compat.");
        config.setComment("debug.optimizeOverlay", "Use the optimized F3 text and background renderer.");
        config.setComment("debug.overlayRefreshHz", "F3 text updates per second with the optimized renderer enabled. 0 updates every frame.");
        config.setComment("debug.overlayStyle", "Visual style for the optimized F3 overlay: panel, vanilla, cards, or minimal.");
        config.setComment("debug.renderStats", "Collect high-frequency font renderer hit/miss/eviction counters, segment counters, and expensive raster pixel statistics for F3/commands. Disable for normal gameplay.");
        config.setComment("debug.cacheOverlay", "Draw an optional Arc3D cache panel while F3 is open, showing young/old generation occupancy, adaptive templates, and capacities.");
        config.setComment("debug.cacheOverlayPinned", "Keep the cache panel visible as a draggable HUD surface after F3 is closed. Hold Alt and click the title bar to drag or use the PIN button.");
        config.setComment("debug.cacheOverlayX", "Saved left position of the pinned cache panel in scaled screen pixels.");
        config.setComment("debug.cacheOverlayY", "Saved top position of the pinned cache panel in scaled screen pixels.");
        config.setComment("debug.cacheOverlayOpacity", "Cache panel background opacity from 0.15 (transparent) to 1.0 (opaque).");
        config.setComment("debug.cacheOverlayFps", "Show the current Minecraft FPS in the cache panel title.");
    }

    private static float getFloat(String key, float defaultValue) {
        return getFloat(config, key, defaultValue);
    }

    private static float getFloat(CommentedFileConfig source, String key, float defaultValue) {
        if (source == null) {
            return defaultValue;
        }
        Object val = source.get(key);
        if (val instanceof Number) {
            return ((Number) val).floatValue();
        }
        return defaultValue;
    }

    private static int getInt(String key, int defaultValue) {
        return getInt(config, key, defaultValue);
    }

    private static int getInt(CommentedFileConfig source, String key, int defaultValue) {
        if (source == null) {
            return defaultValue;
        }
        Object val = source.get(key);
        if (val instanceof Number) {
            return ((Number) val).intValue();
        }
        return defaultValue;
    }

    private static final class Snapshot {
        private final boolean enabled;
        private final boolean fixImeInput;
        private final boolean debugImeInput;
        private final boolean debugRenderStats;
        private final boolean allowSignPaste;
        private final boolean fixUnicodeTextDeletion;
        private final boolean fixCjkLineBreak;
        private final boolean relaxedObfuscation;
        private final int obfuscationRefreshHz;
        private final boolean protocolWrapEnabled;
        private final boolean protocolWrapChat;
        private final boolean protocolWrapTooltip;
        private final boolean protocolWrapSign;
        private final boolean protocolWrapOther;
        private final boolean laboratoryHexChat;
        private final boolean laboratoryHexChatResetStyles;
        private final boolean laboratoryTextUndoRedo;
        private final boolean laboratoryBrilliantAnyPosition;
        private final boolean laboratoryTextAnimatorEnabled;
        private final boolean laboratoryTextAnimatorAnyPosition;
        private final String laboratoryTextAnimatorEffects;
        private final int laboratoryTextAnimatorTypewriterSpeed;
        private final String laboratoryTextAnimatorTypewriterMode;
        private final float laboratoryTextAnimatorPulseMinimum;
        private final float laboratoryTextAnimatorPulseMaximum;
        private final boolean compatModernSplash;
        private final boolean compatTinkersAntique;
        private final boolean compatThaumcraftTooltip;
        private final boolean compatCustomMainMenu;
        private final boolean compatFancyMenu;
        private final boolean enableEasterEgg;
        private final boolean showMainMenuBranding;
        private final boolean splashFontOverrideEnabled;
        private final int fontStyle;
        private final int fontVariableWeight;
        private final boolean cosmicVariantOverridesOnlySwitchFont;
        private final float fontSize;
        private final boolean adaptiveFontSize;
        private final float fontOversample;
        private final boolean fontAutoBaseline;
        private final float fontBaselineShift;
        private final float fontReferenceBaseline;
        private final boolean fontAntialias;
        private final String fontAntialiasMode;
        private final boolean fontFractionalMetrics;
        private final boolean fontLcdSubpixel;
        private final boolean builtinFallbacks;
        private final float shadowLength;
        private final boolean modernShadow;
        private final float shadowOffsetX;
        private final float shadowOffsetY;
        private final float shadowBlurRadius;
        private final String shadowBlurBackend;
        private final int shadowColor;
        private final String shadowColorMode;
        private final float shadowColoredRatio;
        private final String shadowColoredFunction;
        private final ShadowColorRemapRules shadowColorOverrides;
        private final float shadowOpacity;
        private final String shadowMode;
        private final String shadowMaskFonts;
        private final String shadowMaskCodepoints;
        private final String renderingEngine;
        private final boolean advancedStringMode;
        private final boolean sdfEnabled;
        private final boolean msdfEnabled;
        private final int sdfDistanceRange;
        private final float sdfEdgeSoftness;
        private final boolean glyphAtlasEnabled;
        private final boolean gpuGlyphRasterization;
        private final boolean cosmicRgbaAtlas;
        private final boolean segmentCache;
        private final int segmentCacheMinRunLength;
        private final int segmentCacheMaxRunCodePoints;
        private final int segmentCacheMaxSegments;
        private final boolean renderingInterpolation;
        private final boolean renderingMipmap;
        private final boolean adaptiveRasterScale;
        private final float adaptiveRasterMin;
        private final float adaptiveRasterMax;
        private final float adaptiveRasterStep;
        private final boolean excludeIntegerScale;
        private final boolean excludeHighMagnification;
        private final float limitMagnification;
        private final float scaleRoundingToleranceRate;
        private final float mipmapLodBias;
        private final float overlayMipmapLodBias;
        private final boolean anisotropicFiltering;
        private final float blurReductionThreshold;
        private final float smoothShadowThreshold;
        private final boolean enhancedTextPipeline;
        private final boolean shaderTextPipeline;
        private final String glyphBatchingMode;
        private final String glyphBatchBufferMode;
        private final boolean vanillaFormattingCompatibility;
        private final boolean brilliantTextEnabled;
        private final boolean debugCacheOverlay;
        private final boolean cacheOverlayPinned;
        private final int cacheOverlayX;
        private final int cacheOverlayY;
        private final float cacheOverlayOpacity;
        private final boolean cacheOverlayFps;
        private final float renderingBrightness;
        private final boolean renderingBrightnessAuto;
        private final boolean forceBlendForText;
        private final boolean performanceAsyncInit;
        private final boolean performancePrewarmBasicLatin;
        private final boolean signTextLodCulling;
        private final float signTextMinPixelHeight;
        private final boolean signTextFrustumCulling;
        private final boolean signModelLod;
        private final float signModelLodDistance;
        private final boolean signBlockOcclusionCulling;
        private final int signOcclusionChecksPerFrame;
        private final long signOcclusionCacheMillis;
        private final float signOcclusionMinDistance;
        private final int textCacheMinEntries;
        private final int textCacheMaxEntries;
        private final float textCacheTtlSeconds;
        private final boolean generationalTextCache;
        private final boolean adaptiveTextTemplateCache;
        private final int monospaceCharacterCacheMaxEntries;
        private final boolean asyncFontRendering;
        private final int asyncFallbackGlyphMaxEntries;
        private final int asyncWorkerThreads;
        private final boolean monospaceCharacterCache;
        private final int measureCacheMaxEntries;
        private final String compatRasterBackend;
        private final String debugOverlayEngine;
        private final boolean optimizeDebugOverlay;
        private final int debugOverlayRefreshHz;
        private final String debugOverlayStyle;
        private final float compatRasterScale;
        private final int compatGutter;
        private final String compatFilter;
        private final String compatRasterFormat;
        private final int compatPageCachePages;
        private final boolean compatDiskCache;
        private final int compatDiskMaxBytes;
        private final boolean compatPrefetchBasicLatin;

        private Snapshot() {
            enabled = true;
            fixImeInput = true;
            debugImeInput = false;
            debugRenderStats = false;
            allowSignPaste = true;
            fixUnicodeTextDeletion = true;
            fixCjkLineBreak = true;
            relaxedObfuscation = false;
            obfuscationRefreshHz = 60;
            protocolWrapEnabled = true;
            protocolWrapChat = true;
            protocolWrapTooltip = true;
            protocolWrapSign = true;
            protocolWrapOther = true;
            laboratoryHexChat = false;
            laboratoryHexChatResetStyles = true;
            laboratoryTextUndoRedo = false;
            laboratoryBrilliantAnyPosition = false;
            laboratoryTextAnimatorEnabled = true;
            laboratoryTextAnimatorAnyPosition = true;
            laboratoryTextAnimatorEffects = "all";
            laboratoryTextAnimatorTypewriterSpeed = 5;
            laboratoryTextAnimatorTypewriterMode = "by_char";
            laboratoryTextAnimatorPulseMinimum = 0.6F;
            laboratoryTextAnimatorPulseMaximum = 1.0F;
            compatModernSplash = true;
            compatTinkersAntique = true;
            compatThaumcraftTooltip = true;
            compatCustomMainMenu = true;
            compatFancyMenu = true;
            enableEasterEgg = false;
            showMainMenuBranding = true;
            splashFontOverrideEnabled = true;
            fontStyle = 0;
            fontVariableWeight = 0;
            cosmicVariantOverridesOnlySwitchFont = false;
            fontSize = 8.5F;
            adaptiveFontSize = false;
            fontOversample = 12.0F;
            fontAutoBaseline = true;
            fontBaselineShift = 0.0F;
            fontReferenceBaseline = 7.0F;
            fontAntialias = true;
            fontAntialiasMode = "on";
            fontFractionalMetrics = true;
            fontLcdSubpixel = false;
            builtinFallbacks = true;
            shadowLength = 1.0F;
            modernShadow = true;
            shadowOffsetX = 1.0F;
            shadowOffsetY = 1.0F;
            shadowBlurRadius = 0.5F;
            shadowBlurBackend = "cpu";
            shadowColor = 0xFF000000;
            shadowColorMode = ShadowColorPolicy.COLORED;
            shadowColoredRatio = ShadowColorPolicy.DEFAULT_COLORED_RATIO;
            shadowColoredFunction = ShadowColorPolicy.COLORED_FUNCTION_SRGB;
            shadowColorOverrides = ShadowColorRemapRules.parse("");
            shadowOpacity = 0.25F;
            shadowMode = "mask";
            shadowMaskFonts = "";
            shadowMaskCodepoints = "";
            renderingEngine = "cosmic";
            advancedStringMode = true;
            sdfEnabled = false;
            msdfEnabled = false;
            sdfDistanceRange = 4;
            sdfEdgeSoftness = 1.0F;
            glyphAtlasEnabled = false;
            gpuGlyphRasterization = false;
            cosmicRgbaAtlas = false;
            segmentCache = true;
            segmentCacheMinRunLength = 8;
            segmentCacheMaxRunCodePoints = 24;
            segmentCacheMaxSegments = 96;
            renderingInterpolation = false;
            renderingMipmap = true;
            adaptiveRasterScale = true;
            adaptiveRasterMin = 1.5F;
            adaptiveRasterMax = 14.0F;
            adaptiveRasterStep = 0.5F;
            excludeIntegerScale = true;
            excludeHighMagnification = true;
            limitMagnification = 3.0F;
            scaleRoundingToleranceRate = 0.005F;
            mipmapLodBias = -0.3F;
            overlayMipmapLodBias = -0.5F;
            anisotropicFiltering = true;
            blurReductionThreshold = 10.0F;
            smoothShadowThreshold = 24.0F;
            enhancedTextPipeline = false;
            shaderTextPipeline = false;
            glyphBatchingMode = "auto";
            glyphBatchBufferMode = "adaptive";
            vanillaFormattingCompatibility = true;
            brilliantTextEnabled = true;
            debugCacheOverlay = false;
            cacheOverlayPinned = false;
            cacheOverlayX = 0;
            cacheOverlayY = 0;
            cacheOverlayOpacity = 0.78F;
            cacheOverlayFps = false;
            renderingBrightness = 0.0F;
            renderingBrightnessAuto = true;
            forceBlendForText = true;
            performanceAsyncInit = true;
            performancePrewarmBasicLatin = true;
            signTextLodCulling = true;
            signTextMinPixelHeight = 4.0F;
            signTextFrustumCulling = true;
            signModelLod = false;
            signModelLodDistance = 24.0F;
            signBlockOcclusionCulling = true;
            signOcclusionChecksPerFrame = 48;
            signOcclusionCacheMillis = 250L;
            signOcclusionMinDistance = 8.0F;
            textCacheMinEntries = 256;
            textCacheMaxEntries = 2048;
            textCacheTtlSeconds = 300.0F;
            generationalTextCache = false;
            adaptiveTextTemplateCache = false;
            monospaceCharacterCacheMaxEntries = 16384;
            asyncFontRendering = false;
            asyncFallbackGlyphMaxEntries = 512;
            asyncWorkerThreads = 1;
            monospaceCharacterCache = false;
            measureCacheMaxEntries = 4096;
            compatRasterBackend = "awt";
            debugOverlayEngine = "inherit";
            optimizeDebugOverlay = false;
            debugOverlayRefreshHz = 20;
            debugOverlayStyle = "panel";
            compatRasterScale = 0.0F;
            compatGutter = 2;
            compatFilter = "linear";
            compatRasterFormat = "auto";
            compatPageCachePages = 257;
            compatDiskCache = true;
            compatDiskMaxBytes = 64 * 1024 * 1024;
            compatPrefetchBasicLatin = true;
        }

        private Snapshot(CommentedFileConfig config) {
            enabled = config.getOrElse("enabled", true);
            fixImeInput = config.getOrElse("fixImeInput", true);
            debugImeInput = config.getOrElse("debug.imeInput", false);
            debugRenderStats = config.getOrElse("debug.renderStats", false);
            allowSignPaste = config.getOrElse("input.allowSignPaste", true);
            fixUnicodeTextDeletion = config.getOrElse("input.fixUnicodeTextDeletion", true);
            fixCjkLineBreak = config.getOrElse("fix.cjkLineBreak", true);
            relaxedObfuscation = config.getOrElse("fix.relaxedObfuscation", false);
            int rawObfHz = config.getIntOrElse("fix.obfuscationRefreshHz", 60);
            obfuscationRefreshHz = rawObfHz <= 0 ? 0 : Math.max(10, Math.min(240, rawObfHz));
            protocolWrapEnabled = config.getOrElse("fix.protocolWrap", true);
            protocolWrapChat = config.getOrElse("fix.protocolWrapScopes.chat", true);
            protocolWrapTooltip = config.getOrElse("fix.protocolWrapScopes.tooltip", true);
            protocolWrapSign = config.getOrElse("fix.protocolWrapScopes.sign", true);
            protocolWrapOther = config.getOrElse("fix.protocolWrapScopes.other", true);
            laboratoryHexChat = config.getOrElse("laboratory.hexChat", false);
            laboratoryHexChatResetStyles = config.getOrElse("laboratory.hexChatResetStyles", true);
            laboratoryTextUndoRedo = config.getOrElse("laboratory.textUndoRedo", false);
            laboratoryBrilliantAnyPosition = config.getOrElse("laboratory.brilliantAnyPosition", false);
            laboratoryTextAnimatorEnabled = config.getOrElse("laboratory.textAnimator.enabled", true);
            laboratoryTextAnimatorAnyPosition = config.getOrElse("laboratory.textAnimator.anyPosition", true);
            laboratoryTextAnimatorEffects = normalizeTextAnimatorEffects(
                config.getOrElse("laboratory.textAnimator.effects", "all"));
            laboratoryTextAnimatorTypewriterSpeed = Math.clamp(
                getInt(config, "laboratory.textAnimator.typewriterSpeed", 5), 1, 9);
            laboratoryTextAnimatorTypewriterMode = normalizeTextAnimatorTypewriterMode(
                config.getOrElse("laboratory.textAnimator.typewriterMode", "by_char"));
            laboratoryTextAnimatorPulseMinimum = getFloat(config,
                "laboratory.textAnimator.pulseMinimum", 0.6F);
            laboratoryTextAnimatorPulseMaximum = Math.max(laboratoryTextAnimatorPulseMinimum,
                getFloat(config, "laboratory.textAnimator.pulseMaximum", 1.0F));
            compatModernSplash = config.getOrElse("compat.modernsplash.enabled", true);
            compatTinkersAntique = config.getOrElse("compat.tinkersantique.enabled", true);
            compatThaumcraftTooltip = config.getOrElse("compat.thaumcraft.tooltip.enabled", true);
            compatCustomMainMenu = config.getOrElse("compat.custommainmenu.novaBranding", true);
            compatFancyMenu = config.getOrElse("compat.fancymenu.novaBranding", true);
            enableEasterEgg = config.getOrElse("ui.enableEasterEgg", false);
            showMainMenuBranding = config.getOrElse("ui.showMainMenuBranding", true);
            splashFontOverrideEnabled = config.getOrElse("splash.enabled", true);
            fontStyle = config.getOrElse("font.style", 0);
            fontVariableWeight = Math.clamp(getInt(config, "font.variableWeight", 0), 0, 1000);
            cosmicVariantOverridesOnlySwitchFont = config.getOrElse("font.cosmic.variantOverridesOnlySwitchFont", false);
            fontSize = getFloat(config, "font.size", 8.5F);
            adaptiveFontSize = config.getOrElse("font.adaptiveSize", false);
            fontOversample = getFloat(config, "font.oversample", 12.0F);
            fontAutoBaseline = config.getOrElse("font.autoBaseline", true);
            fontBaselineShift = getFloat(config, "font.baselineShift", 0.0F);
            fontReferenceBaseline = getFloat(config, "font.referenceBaseline", 7.0F);
            fontAntialias = config.getOrElse("font.antialias", true);
            fontAntialiasMode = normalizeAntialiasMode(config.getOrElse("font.antialiasMode", fontAntialias ? "on" : "off"));
            fontFractionalMetrics = config.getOrElse("font.fractionalMetrics", true);
            fontLcdSubpixel = config.getOrElse("font.lcdSubpixel", false);
            builtinFallbacks = config.getOrElse("font.builtinFallbacks", true);
            shadowLength = getFloat(config, "shadow.length", 1.0F);
            modernShadow = config.getOrElse("shadow.modern", true);
            shadowOffsetX = getFloat(config, "shadow.offsetX", shadowLength);
            shadowOffsetY = getFloat(config, "shadow.offsetY", shadowLength);
            shadowBlurBackend = "gpu".equalsIgnoreCase(config.getOrElse("shadow.blurBackend", "cpu")) ? "gpu" : "cpu";
            shadowBlurRadius = Math.max(0.0F, getFloat(config, "shadow.blurRadius", 0.5F));
            shadowColor = getInt(config, "shadow.color", 0xFF000000);
            shadowColorMode = normalizeShadowColorMode(config.getOrElse(
                "shadow.colorMode", ShadowColorPolicy.COLORED));
            shadowColoredRatio = ShadowColorPolicy.clampRatio(getFloat(config,
                "shadow.coloredRatio", ShadowColorPolicy.DEFAULT_COLORED_RATIO));
            shadowColoredFunction = ShadowColorPolicy.normalizeColoredFunction(config.getOrElse(
                "shadow.coloredFunction", ShadowColorPolicy.COLORED_FUNCTION_SRGB));
            shadowColorOverrides = ShadowColorRemapRules.parse(config.getOrElse(
                "shadow.colorOverrides", ""));
            shadowOpacity = getFloat(config, "shadow.opacity", 0.25F);
            shadowMode = normalizeShadowMode(config.getOrElse("shadow.mode", "mask"));
            shadowMaskFonts = config.getOrElse("shadow.maskFonts", "");
            shadowMaskCodepoints = config.getOrElse("shadow.maskCodepoints", "");
            renderingEngine = normalizeRenderingEngine(config.getOrElse("rendering.engine", "cosmic"));
            advancedStringMode = config.getOrElse("rendering.advancedStringMode", true);
            sdfEnabled = config.getOrElse("rendering.sdf", false);
            msdfEnabled = config.getOrElse("rendering.msdf", false);
            sdfDistanceRange = Math.clamp(getInt(config, "rendering.sdfDistanceRange", 4), 2, 8);
            sdfEdgeSoftness = Math.clamp(
                getFloat(config, "rendering.sdfEdgeSoftness", 1.0F), 0.5F, 2.0F);
            glyphAtlasEnabled = config.getOrElse("rendering.glyphAtlas", false);
            cosmicRgbaAtlas = config.getOrElse("rendering.cosmicRgbaAtlas", false);
            gpuGlyphRasterization = config.getOrElse("rendering.gpuGlyphRasterization", false);
            segmentCache = config.getOrElse("rendering.segmentCache", true);
            segmentCacheMinRunLength = Math.max(1, getInt(config, "rendering.segmentCacheMinRunLength", 8));
            segmentCacheMaxRunCodePoints = Math.max(1, getInt(config, "rendering.segmentCacheMaxRunCodePoints", 24));
            segmentCacheMaxSegments = Math.max(2, getInt(config, "rendering.segmentCacheMaxSegments", 96));
            renderingInterpolation = config.getOrElse("rendering.interpolation", true);
            renderingMipmap = config.getOrElse("rendering.mipmap", true);
            adaptiveRasterScale = config.getOrElse("rendering.adaptiveRasterScale", true);
            adaptiveRasterMin = getFloat(config, "rendering.adaptiveRasterMin", 1.5F);
            adaptiveRasterMax = getFloat(config, "rendering.adaptiveRasterMax", 14.0F);
            adaptiveRasterStep = getFloat(config, "rendering.adaptiveRasterStep", 0.5F);
            excludeIntegerScale = config.getOrElse("rendering.excludeIntegerScale", true);
            excludeHighMagnification = config.getOrElse("rendering.excludeHighMagnification", true);
            limitMagnification = getFloat(config, "rendering.limitMagnification", 3.0F);
            scaleRoundingToleranceRate = getFloat(config, "rendering.scaleRoundingTolerance", 0.5F) * 0.01F;
            mipmapLodBias = getFloat(config, "rendering.mipmapLodBias", -0.3F);
            overlayMipmapLodBias = getFloat(config, "rendering.overlayMipmapLodBias", -0.5F);
            anisotropicFiltering = config.getOrElse("rendering.anisotropicFiltering", true);
            blurReductionThreshold = getFloat(config, "rendering.blurReduction", 10.0F);
            smoothShadowThreshold = getFloat(config, "rendering.smoothShadowThreshold", 24.0F);
            enhancedTextPipeline = config.getOrElse("rendering.enhancedTextPipeline", false);
            shaderTextPipeline = config.getOrElse("rendering.shaderTextPipeline", false);
            glyphBatchingMode = normalizeGlyphBatchingMode(
                    config.getOrElse("rendering.glyphBatching", "auto"));
            glyphBatchBufferMode = normalizeGlyphBatchBufferMode(
                config.getOrElse("rendering.glyphBatchBuffer", "adaptive"));
            vanillaFormattingCompatibility = config.getOrElse("rendering.vanillaFormattingCompatibility", true);
            brilliantTextEnabled = config.getOrElse("brilliant.enabled", true);
            debugCacheOverlay = config.getOrElse("debug.cacheOverlay", false);
            cacheOverlayPinned = config.getOrElse("debug.cacheOverlayPinned", false);
            cacheOverlayX = Math.max(0, getInt(config, "debug.cacheOverlayX", 0));
            cacheOverlayY = Math.max(0, getInt(config, "debug.cacheOverlayY", 0));
            cacheOverlayOpacity = Math.clamp(
                getFloat(config, "debug.cacheOverlayOpacity", 0.78F), 0.15F, 1.0F);
            cacheOverlayFps = config.getOrElse("debug.cacheOverlayFps", false);
            renderingBrightness = getFloat(config, "rendering.brightness", 0.0F);
            renderingBrightnessAuto = config.getOrElse("rendering.brightnessAuto", true);
            forceBlendForText = config.getOrElse("rendering.forceBlendForText", true);
            performanceAsyncInit = config.getOrElse("performance.asyncInit", true);
            performancePrewarmBasicLatin = config.getOrElse("performance.prewarmBasicLatin", true);
            signTextLodCulling = config.getOrElse("performance.signTextLodCulling", true);
            signTextMinPixelHeight = Math.max(0.0F, getFloat(config, "performance.signTextMinPixelHeight", 4.0F));
            signTextFrustumCulling = config.getOrElse("performance.signTextFrustumCulling", true);
            signModelLod = config.getOrElse("performance.signModelLod", false);
            signModelLodDistance = Math.max(4.0F, getFloat(config, "performance.signModelLodDistance", 24.0F));
            signBlockOcclusionCulling = config.getOrElse("performance.signBlockOcclusionCulling", true);
            signOcclusionChecksPerFrame = Math.max(1, getInt(config, "performance.signOcclusionChecksPerFrame", 48));
            signOcclusionCacheMillis = Math.max(50L, getInt(config, "performance.signOcclusionCacheMillis", 250));
            signOcclusionMinDistance = Math.max(2.0F, getFloat(config, "performance.signOcclusionMinDistance", 8.0F));
            textCacheMinEntries = Math.max(0, getInt(config, "performance.textCacheMinEntries", 256));
            textCacheMaxEntries = Math.max(1, getInt(config, "performance.textCacheMaxEntries", 2048));
            textCacheTtlSeconds = Math.max(0.0F, getFloat(config, "performance.textCacheTtlSeconds", 300.0F));
            generationalTextCache = config.getOrElse("performance.generationalTextCache", false);
            adaptiveTextTemplateCache = config.getOrElse("performance.adaptiveTextTemplateCache", false);
            monospaceCharacterCacheMaxEntries = Math.clamp(getInt(config, "performance.monospaceCharacterCacheMaxEntries", 16384), 1, 262144);
            asyncFontRendering = config.getOrElse("performance.asyncFontRendering", false);
            asyncFallbackGlyphMaxEntries = Math.clamp(
                getInt(config, "performance.asyncFallbackGlyphMaxEntries", 512), 1, 65536);
            asyncWorkerThreads = Math.clamp(
                getInt(config, "performance.asyncWorkerThreads", 1), 1, 8);
            monospaceCharacterCache = config.getOrElse("performance.monospaceCharacterCache", false);
            measureCacheMaxEntries = Math.max(1, getInt(config, "performance.measureCacheMaxEntries", 4096));
            compatRasterBackend = normalizeCompatRasterBackend(
                config.getOrElse("compat.rasterBackend", "awt"));
            debugOverlayEngine = normalizeDebugOverlayEngine(
                config.getOrElse("debug.overlayEngine", "inherit"));
            optimizeDebugOverlay = config.getOrElse("debug.optimizeOverlay", false);
            debugOverlayRefreshHz = Math.clamp((int) config.getOrElse("debug.overlayRefreshHz", 20), 0, 60);
            debugOverlayStyle = normalizeDebugOverlayStyle(config.getOrElse("debug.overlayStyle", "panel"));
            compatRasterScale = Math.clamp(
                getFloat(config, "compat.rasterScale", 0.0F), 0.0F, 8.0F);
            compatGutter = Math.clamp(getInt(config, "compat.gutter", 2), 0, 8);
            compatFilter = normalizeCompatFilter(config.getOrElse("compat.filter", "linear"));
            compatRasterFormat = normalizeCompatRasterFormat(config.getOrElse("compat.rasterFormat", "auto"));
            compatPageCachePages = Math.clamp(
                getInt(config, "compat.pageCachePages", 257), 1, 512);
            compatDiskCache = config.getOrElse("compat.diskCache", true);
            compatDiskMaxBytes = Math.max(0, getInt(config, "compat.diskMaxBytes", 64 * 1024 * 1024));
            compatPrefetchBasicLatin = config.getOrElse("compat.prefetchBasicLatin", true);
        }

        private static Snapshot defaults() {
            return new Snapshot();
        }

        private static Snapshot from(CommentedFileConfig config) {
            return new Snapshot(config);
        }
    }

    private static void addFontNames(Set<String> fonts, String value) {
        if (value == null) {
            return;
        }
        for (String part : value.split("[,;]")) {
            String font = part.trim();
            if (!font.isEmpty()) {
                fonts.add(normalizeFontLocation(font));
            }
        }
    }

    private static boolean migratePortableFontLocations() {
        boolean changed = migratePrimaryFontFields();
        changed |= migrateSingleFontLocation("font.path");
        changed |= migrateFallbackFontNames();
        changed |= migrateSingleFontLocation("font.cosmic.regular");
        changed |= migrateSingleFontLocation("font.cosmic.bold");
        changed |= migrateSingleFontLocation("font.cosmic.italic");
        changed |= migrateSingleFontLocation("font.cosmic.boldItalic");
        changed |= migrateFontLocationList("shadow.maskFonts", false);
        if (changed) {
            NeoFontRender.LOGGER.info("Migrated game-folder font paths to portable locations");
        }
        return changed;
    }

    private static boolean migrateFallbackFontNames() {
        Object current = config.get("font.fallbacks");
        if (current == null) return false;
        List<?> values = current instanceof List ? (List<?>) current : Collections.singletonList(current);
        List<String> migrated = new ArrayList<>();
        for (Object item : values) {
            if (item == null) continue;
            for (String part : item.toString().split("[,;]")) {
                String value = normalizeSingleFont(part.trim());
                File file = resolveFontFile(value);
                String name = file.isFile() && isFontFileLocation(value)
                    ? inferFontFamily(file, value) : value;
                if (!name.isEmpty() && !migrated.contains(name)) migrated.add(name);
            }
        }
        if (migrated.equals(current)) return false;
        config.set("font.fallbacks", migrated);
        return true;
    }

    private static boolean migratePrimaryFontFields() {
        Object current = config.get("font.name");
        if (!(current instanceof String)) {
            return false;
        }
        String value = ((String) current).trim();
        if (!isFontFileLocation(value)) {
            return false;
        }
        String location = normalizeSingleFont(value);
        config.set("font.path", location);
        config.set("font.name", inferFontFamily(resolveFontFile(location), value));
        return true;
    }

    private static boolean migrateSingleFontLocation(String key) {
        Object current = config.get(key);
        if (!(current instanceof String)) {
            return false;
        }
        String normalized = normalizeSingleFont((String) current);
        if (normalized.equals(current)) {
            return false;
        }
        config.set(key, normalized);
        return true;
    }

    private static boolean migrateFontLocationList(String key, boolean storeAsList) {
        Object current = config.get(key);
        if (current == null) {
            return false;
        }
        List<?> currentValues = current instanceof List
            ? (List<?>) current
            : Collections.singletonList(current);
        List<String> normalized = normalizeFontValues(currentValues);
        Object replacement = storeAsList ? normalized : joinFontLocations(normalized);
        if (replacement.equals(current)) {
            return false;
        }
        config.set(key, replacement);
        return true;
    }

    private static String normalizeSingleFont(String value) {
        return normalizeFontLocation(value == null ? "" : value.trim());
    }

    private static List<String> normalizeFontValues(Iterable<?> values) {
        List<String> normalized = new ArrayList<>();
        for (String value : FontFileResolver.normalizeLocations(Minecraft.getMinecraft().gameDir, values)) {
            String font = normalizeSingleFont(value);
            if (!font.isEmpty() && !normalized.contains(font)) {
                normalized.add(font);
            }
        }
        return normalized;
    }

    private static String joinFontLocations(List<String> fonts) {
        return String.join(", ", fonts);
    }

    private static String normalizeFontLocation(String font) {
        if ("neofontrender:fonts/NotoColorEmoji-Regular.ttf".equals(font)) {
            return "neofontrender:fonts/noto_color_emoji_regular.ttf";
        }
        if ("neofontrender:fonts/IBMPlexSansSC-Regular.ttf".equals(font)) {
            return DEFAULT_FONT;
        }
        return FontFileResolver.normalizeLocation(Minecraft.getMinecraft().gameDir, font);
    }

    private static boolean isFontFileLocation(String value) {
        if (value == null) return false;
        String lower = value.trim().toLowerCase(Locale.ROOT);
        return lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".ttc");
    }

    private static String inferFontFamily(File file, String fallback) {
        if (file != null && file.isFile()) {
            return FontFileResolver.familyName(file);
        }
        String name = fallback == null ? "" : fallback.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        return name.isEmpty() ? DEFAULT_FONT_NAME : name;
    }

    private static String normalizeAntialiasMode(String value) {
        if (value == null) {
            return "on";
        }
        String mode = value.trim().toLowerCase().replace('-', '_');
        return switch (mode) {
            case "false", "none", "off" -> "off";
            case "true", "default", "on" -> "on";
            case "gasp", "lcd_hrgb", "lcd_hbgr", "lcd_vrgb", "lcd_vbgr" -> mode;
            default -> "on";
        };
    }

    private static String normalizeRenderingEngine(String value) {
        if (value == null) {
            return "cosmic";
        }
        String mode = value.trim().toLowerCase().replace('-', '_');
        return switch (mode) {
            case "off", "original", "default", "minecraft", "vanilla" -> "vanilla";
            case "smr", "sfr", "awt" -> "sfr";
            case "cosmic_text", "cosmic" -> "cosmic";
            case "compat", "compatibility", "classic" -> "compat";
            default -> "cosmic";
        };
    }

    private static String normalizeDebugOverlayEngine(String value) {
        if (value == null) return "inherit";
        String mode = value.trim().toLowerCase(Locale.ROOT);
        return "vanilla".equals(mode) || "cosmic".equals(mode) || "compat".equals(mode)
            ? mode : "inherit";
    }

    private static String normalizeGlyphBatchingMode(String value) {
        if (value == null) return "auto";
        String mode = value.trim().toLowerCase(Locale.ROOT);
        return "off".equals(mode) || "force".equals(mode) ? mode : "auto";
    }

    private static String normalizeGlyphBatchBufferMode(String value) {
        if (value == null) return "adaptive";
        String mode = value.trim().toLowerCase(Locale.ROOT);
        return "exact".equals(mode) || "fixed".equals(mode) ? mode : "adaptive";
    }

    private static String normalizeCompatRasterBackend(String value) {
        if (value == null) {
            return "awt";
        }
        String mode = value.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        if ("cosmic".equals(mode) || "native".equals(mode)) {
            return "cosmic";
        }
        return "awt";
    }

    private static String normalizeCompatFilter(String value) {
        if (value == null) {
            return "linear";
        }
        String mode = value.trim().toLowerCase(Locale.ROOT);
        return "nearest".equals(mode) ? "nearest" : "linear";
    }

    private static String normalizeCompatRasterFormat(String value) {
        if (value == null) {
            return "auto";
        }
        String mode = value.trim().toLowerCase(Locale.ROOT);
        if ("alpha".equals(mode)) {
            return "alpha";
        }
        if ("swizzle".equals(mode) || "r8".equals(mode)) {
            return "swizzle";
        }
        return "auto";
    }

    private static String normalizeShadowMode(String value) {
        if (value == null) {
            return "mask";
        }
        String mode = value.trim().toLowerCase(Locale.ROOT);
        return "all".equals(mode) || "mask".equals(mode) || "emoji".equals(mode) || "none".equals(mode)
            ? mode : "mask";
    }

    private static String normalizeShadowColorMode(String value) {
        return ShadowColorPolicy.normalizeMode(value);
    }

    private static String normalizeTextAnimatorEffects(String value) {
        String mode = value == null ? "all" : value.trim().toLowerCase(Locale.ROOT);
        return "none".equals(mode) || "no_rainbow".equals(mode) ? mode : "all";
    }

    private static String normalizeTextAnimatorTypewriterMode(String value) {
        return "by_word".equals(value == null ? "" : value.trim().toLowerCase(Locale.ROOT))
            ? "by_word" : "by_char";
    }

    public static void reload() {
        if (config != null) {
            config.load();
        }
    }

}
