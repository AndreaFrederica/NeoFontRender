package neofontrender.client.gui.model;

import net.minecraft.client.Minecraft;
import neofontrender.client.gui.font.FontEntry;
import neofontrender.core.config.NeofontrenderConfig;
import java.util.List;
import java.util.Locale;
import static neofontrender.client.gui.util.FontCatalog.isFontFile;
import static neofontrender.core.util.ConfigValueParser.joinFontList;
import static neofontrender.core.util.ConfigValueParser.parseFloat;
import static neofontrender.core.util.ConfigValueParser.parseFontList;
import static neofontrender.core.util.ConfigValueParser.parseInt;

public final class NfrSettingsDraft {
    public static final int SOURCE_SYSTEM = 0;
    public static final int SOURCE_FOLDER = 1;
    public static final int SOURCE_BUILTIN = 2;
    public static final int TARGET_PRIMARY = 0;
    public static final int TARGET_FALLBACK = 1;
    public static final int TARGET_COSMIC_REGULAR = 2;
    public static final int TARGET_COSMIC_BOLD = 3;
    public static final int TARGET_COSMIC_ITALIC = 4;
    public static final int TARGET_COSMIC_BOLD_ITALIC = 5;
    public static final int TARGET_SHADOW_MASK = 6;
    public static final int TARGET_COUNT = 7;
    public final boolean originalEnabled = NeofontrenderConfig.enabled();
    public final boolean originalForceUnicodeFont = Minecraft.getMinecraft().gameSettings.forceUnicodeFont;
    public final String originalFontName = NeofontrenderConfig.fontName();
    public final String originalFontPath = NeofontrenderConfig.fontPath();
    public final String originalCosmicRegular = NeofontrenderConfig.cosmicRegularFont();
    public final String originalCosmicBold = NeofontrenderConfig.cosmicBoldFont();
    public final String originalCosmicItalic = NeofontrenderConfig.cosmicItalicFont();
    public final String originalCosmicBoldItalic = NeofontrenderConfig.cosmicBoldItalicFont();
    public final boolean originalCosmicVariantOverridesOnlySwitchFont =
            NeofontrenderConfig.cosmicVariantOverridesOnlySwitchFont();
    public final int originalFontStyle = NeofontrenderConfig.fontStyle();
    public final String originalVariableWeight = Integer.toString(NeofontrenderConfig.fontVariableWeight());
    public final String originalFontSize = Float.toString(NeofontrenderConfig.fontSize());
    public final String originalOversample = Float.toString(NeofontrenderConfig.fontOversample());
    public final boolean originalAutoBaseline = NeofontrenderConfig.fontAutoBaseline();
    public final String originalBaselineShift = Float.toString(NeofontrenderConfig.fontBaselineShift());
    public final boolean originalAntialias = NeofontrenderConfig.fontAntialias();
    public final String originalAntialiasMode = NeofontrenderConfig.fontAntialiasMode();
    public final boolean originalFractionalMetrics = NeofontrenderConfig.fontFractionalMetrics();
    public final String originalFontFallbacks = joinFontList(NeofontrenderConfig.fontFallbacks());
    public final boolean originalBuiltinFallbacks = NeofontrenderConfig.builtinFallbacksEnabled();
    public final String originalEngine = NeofontrenderConfig.renderingEngine();
    public final String originalCompatRasterBackend = NeofontrenderConfig.compatRasterBackend();
    public final String originalDebugOverlayEngine = NeofontrenderConfig.debugOverlayEngine();
    public final boolean originalOptimizeDebugOverlay = NeofontrenderConfig.optimizeDebugOverlay();
    public final int originalDebugOverlayRefreshHz = NeofontrenderConfig.debugOverlayRefreshHz();
    public final String originalDebugOverlayStyle = NeofontrenderConfig.debugOverlayStyle();
    public final boolean originalAdvancedStringMode = NeofontrenderConfig.advancedStringMode();
    public final boolean originalSdfEnabled = NeofontrenderConfig.sdfEnabled();
    public final String originalSdfDistanceRange = Integer.toString(NeofontrenderConfig.sdfDistanceRange());
    public final String originalSdfEdgeSoftness = Float.toString(NeofontrenderConfig.sdfEdgeSoftness());
    public final boolean originalGpuGlyphRasterization = NeofontrenderConfig.gpuGlyphRasterization();
    public final boolean originalCosmicRgbaAtlas = NeofontrenderConfig.cosmicRgbaAtlas();
    public final boolean originalGlyphAtlasEnabled = NeofontrenderConfig.glyphAtlasEnabled();
    public final boolean originalAdaptiveRasterScale = NeofontrenderConfig.adaptiveRasterScale();
    public final boolean originalExcludeIntegerScale = NeofontrenderConfig.excludeIntegerScale();
    public final boolean originalExcludeHighMagnification = NeofontrenderConfig.excludeHighMagnification();
    public final boolean originalAnisotropicFiltering = NeofontrenderConfig.anisotropicFiltering();
    public final boolean originalInterpolation = NeofontrenderConfig.renderingInterpolation();
    public final boolean originalMipmap = NeofontrenderConfig.renderingMipmap();
    public final boolean originalEnhancedTextPipeline = NeofontrenderConfig.enhancedTextPipeline();
    public final boolean originalShaderTextPipeline = NeofontrenderConfig.shaderTextPipeline();
    public final String originalGlyphBatchingMode = NeofontrenderConfig.glyphBatchingMode();
    public final String originalGlyphBatchBufferMode = NeofontrenderConfig.glyphBatchBufferMode();
    public final boolean originalVanillaFormattingCompatibility = NeofontrenderConfig.vanillaFormattingCompatibility();
    public final boolean originalBrilliantTextEnabled = NeofontrenderConfig.brilliantTextEnabled();
    public final boolean originalDebugRenderStats = NeofontrenderConfig.debugRenderStats();
    public final boolean originalDebugCacheOverlay = NeofontrenderConfig.debugCacheOverlay();
    public final float originalCacheOverlayOpacity = NeofontrenderConfig.cacheOverlayOpacity();
    public final boolean originalCacheOverlayFps = NeofontrenderConfig.cacheOverlayFps();
    public final boolean originalSignModelLod = NeofontrenderConfig.signModelLod();
    public final boolean originalSignBlockOcclusionCulling = NeofontrenderConfig.signBlockOcclusionCulling();
    public final String originalBrightness = Float.toString(NeofontrenderConfig.renderingBrightness());
    public final String originalShadowMode = NeofontrenderConfig.shadowMode();
    public final String originalShadowMaskFonts = NeofontrenderConfig.shadowMaskFonts();
    public final String originalShadowMaskCodepoints = NeofontrenderConfig.shadowMaskCodepoints();
    public final float originalShadowLength = NeofontrenderConfig.shadowLength();
    public final float originalShadowOpacity = NeofontrenderConfig.shadowOpacity();
    public final boolean originalModernShadow = NeofontrenderConfig.modernShadowEnabled();
    public final float originalShadowOffsetX = NeofontrenderConfig.shadowOffsetX();
    public final float originalShadowOffsetY = NeofontrenderConfig.shadowOffsetY();
    public final String originalShadowBlurBackend = NeofontrenderConfig.shadowBlurBackend();
    public final float originalShadowBlurRadius = NeofontrenderConfig.shadowBlurRadius();
    public final int originalShadowColor = NeofontrenderConfig.shadowColor();
    public final String originalShadowColorMode = NeofontrenderConfig.shadowColorMode();
    public final float originalShadowColoredRatio = NeofontrenderConfig.shadowColoredRatio();
    public final String originalShadowColoredFunction = NeofontrenderConfig.shadowColoredFunction();
    public final String originalShadowColorOverrides =
            NeofontrenderConfig.shadowColorOverridesConfig();
    public final boolean originalFixImeInput = NeofontrenderConfig.fixImeInput();
    public final boolean originalFixUnicodeTextDeletion = NeofontrenderConfig.fixUnicodeTextDeletion();
    public final boolean originalFixCjkLineBreak = NeofontrenderConfig.fixCjkLineBreak();
    public final boolean originalRelaxedObfuscation = NeofontrenderConfig.relaxedObfuscation();
    public final int originalObfuscationRefreshHz = NeofontrenderConfig.obfuscationRefreshHz();
    public final boolean originalAllowSignPaste = NeofontrenderConfig.allowSignPaste();
    public final boolean originalLaboratoryHexChat = NeofontrenderConfig.laboratoryHexChat();
    public final boolean originalLaboratoryHexChatResetStyles = NeofontrenderConfig.laboratoryHexChatResetStyles();
    public final boolean originalLaboratoryTextUndoRedo = NeofontrenderConfig.laboratoryTextUndoRedo();
    public final boolean originalLaboratoryBrilliantAnyPosition = NeofontrenderConfig.laboratoryBrilliantAnyPosition();
    public final boolean originalLaboratoryTextAnimatorEnabled = NeofontrenderConfig.laboratoryTextAnimatorEnabled();
    public final boolean originalLaboratoryTextAnimatorAnyPosition = NeofontrenderConfig.laboratoryTextAnimatorAnyPosition();
    public final String originalLaboratoryTextAnimatorEffects = NeofontrenderConfig.laboratoryTextAnimatorEffects();
    public final String originalLaboratoryTextAnimatorTypewriterSpeed = Integer.toString(NeofontrenderConfig.laboratoryTextAnimatorTypewriterSpeed());
    public final String originalLaboratoryTextAnimatorTypewriterMode = NeofontrenderConfig.laboratoryTextAnimatorTypewriterMode();
    public final String originalLaboratoryTextAnimatorPulseMinimum = Float.toString(
            NeofontrenderConfig.laboratoryTextAnimatorPulseMinimum());
    public final String originalLaboratoryTextAnimatorPulseMaximum = Float.toString(
            NeofontrenderConfig.laboratoryTextAnimatorPulseMaximum());
    public final boolean originalCompatModernSplash = NeofontrenderConfig.compatModernSplash();
    public final boolean originalCompatTinkersAntique = NeofontrenderConfig.compatTinkersAntique();
    public final boolean originalCompatThaumcraftTooltip = NeofontrenderConfig.compatThaumcraftTooltip();
    public final boolean originalCompatCustomMainMenu = NeofontrenderConfig.compatCustomMainMenu();
    public final boolean originalCompatFancyMenu = NeofontrenderConfig.compatFancyMenu();
    public final boolean originalShowMainMenuBranding = NeofontrenderConfig.showMainMenuBranding();
    public final boolean originalEnableEasterEgg = NeofontrenderConfig.enableEasterEgg();
    public final String originalTextColorPaletteProvider =
            NeofontrenderConfig.textColorPaletteProvider();
    public final String originalCustomTextColorPalette =
            NeofontrenderConfig.customTextColorPalette();
    public final String originalEnchantmentBackend = NeofontrenderConfig.enchantmentFontBackend();
    public final String originalEnchantmentFonts = joinFontList(NeofontrenderConfig.enchantmentFonts());
    public final boolean originalSplashFontOverride = NeofontrenderConfig.splashFontOverrideEnabled();
    public final String originalTextCacheMin = Integer.toString(NeofontrenderConfig.textCacheMinEntries());
    public final String originalTextCacheMax = Integer.toString(NeofontrenderConfig.textCacheMaxEntries());
    public final String originalTextCacheTtl = Float.toString(NeofontrenderConfig.textCacheTtlSeconds());
    public final boolean originalGenerationalTextCache = NeofontrenderConfig.generationalTextCache();
    public final boolean originalAdaptiveTextTemplateCache = NeofontrenderConfig.adaptiveTextTemplateCache();
    public final String originalMonospaceCharacterCacheMax = Integer.toString(NeofontrenderConfig.monospaceCharacterCacheMaxEntries());
    public final boolean originalAsyncFontRendering = NeofontrenderConfig.asyncFontRendering();
    public final String originalAsyncFallbackGlyphMax = Integer.toString(NeofontrenderConfig.asyncFallbackGlyphMaxEntries());
    public final String originalAsyncWorkerThreads = Integer.toString(NeofontrenderConfig.asyncWorkerThreads());
    public final boolean originalMonospaceCharacterCache = NeofontrenderConfig.monospaceCharacterCache();
    public final String originalMeasureCacheMax = Integer.toString(NeofontrenderConfig.measureCacheMaxEntries());

    public boolean enabled = originalEnabled;
    public boolean forceUnicodeFont = originalForceUnicodeFont;
    public String engine = originalEngine;
    public String compatRasterBackend = originalCompatRasterBackend;
    public String debugOverlayEngine = originalDebugOverlayEngine;
    public boolean optimizeDebugOverlay = originalOptimizeDebugOverlay;
    public int debugOverlayRefreshHz = originalDebugOverlayRefreshHz;
    public String debugOverlayStyle = originalDebugOverlayStyle;
    public boolean advancedStringMode = originalAdvancedStringMode;
    public boolean sdfEnabled = originalSdfEnabled;
    public String sdfDistanceRange = originalSdfDistanceRange;
    public String sdfEdgeSoftness = originalSdfEdgeSoftness;
    public boolean gpuGlyphRasterization = originalGpuGlyphRasterization;
    public boolean cosmicRgbaAtlas = originalCosmicRgbaAtlas;
    public boolean glyphAtlasEnabled = originalGlyphAtlasEnabled;
    public boolean adaptiveRasterScale = originalAdaptiveRasterScale;
    public boolean excludeIntegerScale = originalExcludeIntegerScale;
    public boolean excludeHighMagnification = originalExcludeHighMagnification;
    public boolean anisotropicFiltering = originalAnisotropicFiltering;
    public boolean interpolation = originalInterpolation;
    public boolean mipmap = originalMipmap;
    public boolean enhancedTextPipeline = originalEnhancedTextPipeline;
    public boolean shaderTextPipeline = originalShaderTextPipeline;
    public String glyphBatchingMode = originalGlyphBatchingMode;
    public String glyphBatchBufferMode = originalGlyphBatchBufferMode;
    public boolean vanillaFormattingCompatibility = originalVanillaFormattingCompatibility;
    public boolean brilliantTextEnabled = originalBrilliantTextEnabled;
    public boolean debugRenderStats = originalDebugRenderStats;
    public boolean debugCacheOverlay = originalDebugCacheOverlay;
    public float cacheOverlayOpacity = originalCacheOverlayOpacity;
    public boolean cacheOverlayFps = originalCacheOverlayFps;
    public boolean signModelLod = originalSignModelLod;
    public boolean signBlockOcclusionCulling = originalSignBlockOcclusionCulling;
    public String brightness = originalBrightness;
    public String shadowMode = originalShadowMode;
    public String shadowMaskFonts = originalShadowMaskFonts;
    public String shadowMaskCodepoints = originalShadowMaskCodepoints;
    public float shadowLength = originalShadowLength;
    public float shadowOpacity = originalShadowOpacity;
    public boolean modernShadow = originalModernShadow;
    public float shadowOffsetX = originalShadowOffsetX;
    public float shadowOffsetY = originalShadowOffsetY;
    public String shadowBlurBackend = originalShadowBlurBackend;
    public float shadowBlurRadius = originalShadowBlurRadius;
    public int shadowColor = originalShadowColor;
    public String shadowColorMode = originalShadowColorMode;
    public float shadowColoredRatio = originalShadowColoredRatio;
    public String shadowColoredFunction = originalShadowColoredFunction;
    public String shadowColorOverrides = originalShadowColorOverrides;
    public boolean fixImeInput = originalFixImeInput;
    public boolean fixUnicodeTextDeletion = originalFixUnicodeTextDeletion;
    public boolean fixCjkLineBreak = originalFixCjkLineBreak;
    public boolean relaxedObfuscation = originalRelaxedObfuscation;
    public int obfuscationRefreshHz = originalObfuscationRefreshHz;
    public boolean allowSignPaste = originalAllowSignPaste;
    public boolean laboratoryHexChat = originalLaboratoryHexChat;
    public boolean laboratoryHexChatResetStyles = originalLaboratoryHexChatResetStyles;
    public boolean laboratoryTextUndoRedo = originalLaboratoryTextUndoRedo;
    public boolean laboratoryBrilliantAnyPosition = originalLaboratoryBrilliantAnyPosition;
    public boolean laboratoryTextAnimatorEnabled = originalLaboratoryTextAnimatorEnabled;
    public boolean laboratoryTextAnimatorAnyPosition = originalLaboratoryTextAnimatorAnyPosition;
    public String laboratoryTextAnimatorEffects = originalLaboratoryTextAnimatorEffects;
    public String laboratoryTextAnimatorTypewriterSpeed = originalLaboratoryTextAnimatorTypewriterSpeed;
    public String laboratoryTextAnimatorTypewriterMode = originalLaboratoryTextAnimatorTypewriterMode;
    public String laboratoryTextAnimatorPulseMinimum = originalLaboratoryTextAnimatorPulseMinimum;
    public String laboratoryTextAnimatorPulseMaximum = originalLaboratoryTextAnimatorPulseMaximum;
    public boolean compatModernSplash = originalCompatModernSplash;
    public boolean compatTinkersAntique = originalCompatTinkersAntique;
    public boolean compatThaumcraftTooltip = originalCompatThaumcraftTooltip;
    public boolean compatCustomMainMenu = originalCompatCustomMainMenu;
    public boolean compatFancyMenu = originalCompatFancyMenu;
    public boolean showMainMenuBranding = originalShowMainMenuBranding;
    public boolean enableEasterEgg = originalEnableEasterEgg;
    public String textColorPaletteProvider = originalTextColorPaletteProvider;
    public String customTextColorPalette = originalCustomTextColorPalette;
    public String enchantmentBackend = originalEnchantmentBackend;
    public String enchantmentFonts = originalEnchantmentFonts;
    public boolean splashFontOverride = originalSplashFontOverride;
    public boolean sodiumSettings = cc.sirrus.modernconfig.ui.widget.SettingsTheme.sodium();
    private final boolean originalTheme = sodiumSettings;
    private final java.util.Map<String, java.util.function.BooleanSupplier> extensionChanges = new java.util.LinkedHashMap<>();

    public <T> void trackSetting(String id, java.util.function.Supplier<T> read) {
        extensionChanges.computeIfAbsent(id, key -> {
            T initial = read.get();
            return () -> !java.util.Objects.equals(initial, read.get());
        });
    }

    public boolean hasChanges() {
        for (java.util.function.BooleanSupplier changed : extensionChanges.values()) {
            if (changed.getAsBoolean()) return true;
        }
        return sodiumSettings != originalTheme
                || enabled != originalEnabled
                || forceUnicodeFont != originalForceUnicodeFont
                || !java.util.Objects.equals(engine, originalEngine)
                || !java.util.Objects.equals(compatRasterBackend, originalCompatRasterBackend)
                || !java.util.Objects.equals(debugOverlayEngine, originalDebugOverlayEngine)
                || optimizeDebugOverlay != originalOptimizeDebugOverlay
                || debugOverlayRefreshHz != originalDebugOverlayRefreshHz
                || !java.util.Objects.equals(debugOverlayStyle, originalDebugOverlayStyle)
                || advancedStringMode != originalAdvancedStringMode
                || sdfEnabled != originalSdfEnabled
                || !java.util.Objects.equals(sdfDistanceRange, originalSdfDistanceRange)
                || !java.util.Objects.equals(sdfEdgeSoftness, originalSdfEdgeSoftness)
                || gpuGlyphRasterization != originalGpuGlyphRasterization
                || cosmicRgbaAtlas != originalCosmicRgbaAtlas
                || glyphAtlasEnabled != originalGlyphAtlasEnabled
                || adaptiveRasterScale != originalAdaptiveRasterScale
                || excludeIntegerScale != originalExcludeIntegerScale
                || excludeHighMagnification != originalExcludeHighMagnification
                || anisotropicFiltering != originalAnisotropicFiltering
                || interpolation != originalInterpolation
                || mipmap != originalMipmap
                || enhancedTextPipeline != originalEnhancedTextPipeline
                || shaderTextPipeline != originalShaderTextPipeline
                || !java.util.Objects.equals(glyphBatchingMode, originalGlyphBatchingMode)
                || !java.util.Objects.equals(glyphBatchBufferMode, originalGlyphBatchBufferMode)
                || vanillaFormattingCompatibility != originalVanillaFormattingCompatibility
                || brilliantTextEnabled != originalBrilliantTextEnabled
                || debugRenderStats != originalDebugRenderStats
                || debugCacheOverlay != originalDebugCacheOverlay
                || cacheOverlayOpacity != originalCacheOverlayOpacity
                || cacheOverlayFps != originalCacheOverlayFps
                || signModelLod != originalSignModelLod
                || signBlockOcclusionCulling != originalSignBlockOcclusionCulling
                || !java.util.Objects.equals(brightness, originalBrightness)
                || !java.util.Objects.equals(shadowMode, originalShadowMode)
                || !java.util.Objects.equals(shadowMaskFonts, originalShadowMaskFonts)
                || !java.util.Objects.equals(shadowMaskCodepoints, originalShadowMaskCodepoints)
                || shadowLength != originalShadowLength
                || shadowOpacity != originalShadowOpacity
                || modernShadow != originalModernShadow
                || shadowOffsetX != originalShadowOffsetX
                || shadowOffsetY != originalShadowOffsetY
                || !java.util.Objects.equals(shadowBlurBackend, originalShadowBlurBackend)
                || shadowBlurRadius != originalShadowBlurRadius
                || shadowColor != originalShadowColor
                || !java.util.Objects.equals(shadowColorMode, originalShadowColorMode)
                || shadowColoredRatio != originalShadowColoredRatio
                || !java.util.Objects.equals(shadowColoredFunction, originalShadowColoredFunction)
                || !java.util.Objects.equals(shadowColorOverrides, originalShadowColorOverrides)
                || fixImeInput != originalFixImeInput
                || fixUnicodeTextDeletion != originalFixUnicodeTextDeletion
                || fixCjkLineBreak != originalFixCjkLineBreak
                || relaxedObfuscation != originalRelaxedObfuscation
                || obfuscationRefreshHz != originalObfuscationRefreshHz
                || allowSignPaste != originalAllowSignPaste
                || laboratoryHexChat != originalLaboratoryHexChat
                || laboratoryHexChatResetStyles != originalLaboratoryHexChatResetStyles
                || laboratoryTextUndoRedo != originalLaboratoryTextUndoRedo
                || laboratoryBrilliantAnyPosition != originalLaboratoryBrilliantAnyPosition
                || laboratoryTextAnimatorEnabled != originalLaboratoryTextAnimatorEnabled
                || laboratoryTextAnimatorAnyPosition != originalLaboratoryTextAnimatorAnyPosition
                || !java.util.Objects.equals(laboratoryTextAnimatorEffects, originalLaboratoryTextAnimatorEffects)
                || !java.util.Objects.equals(laboratoryTextAnimatorTypewriterSpeed, originalLaboratoryTextAnimatorTypewriterSpeed)
                || !java.util.Objects.equals(laboratoryTextAnimatorTypewriterMode, originalLaboratoryTextAnimatorTypewriterMode)
                || !java.util.Objects.equals(laboratoryTextAnimatorPulseMinimum, originalLaboratoryTextAnimatorPulseMinimum)
                || !java.util.Objects.equals(laboratoryTextAnimatorPulseMaximum, originalLaboratoryTextAnimatorPulseMaximum)
                || compatModernSplash != originalCompatModernSplash
                || compatTinkersAntique != originalCompatTinkersAntique
                || compatThaumcraftTooltip != originalCompatThaumcraftTooltip
                || compatCustomMainMenu != originalCompatCustomMainMenu
                || compatFancyMenu != originalCompatFancyMenu
                || showMainMenuBranding != originalShowMainMenuBranding
                || enableEasterEgg != originalEnableEasterEgg
                || !java.util.Objects.equals(textColorPaletteProvider, originalTextColorPaletteProvider)
                || !java.util.Objects.equals(customTextColorPalette, originalCustomTextColorPalette)
                || !java.util.Objects.equals(enchantmentBackend, originalEnchantmentBackend)
                || !java.util.Objects.equals(enchantmentFonts, originalEnchantmentFonts)
                || splashFontOverride != originalSplashFontOverride
                || !java.util.Objects.equals(fontName, originalFontName)
                || !java.util.Objects.equals(fontPath, originalFontPath)
                || !java.util.Objects.equals(cosmicRegular, originalCosmicRegular)
                || !java.util.Objects.equals(cosmicBold, originalCosmicBold)
                || !java.util.Objects.equals(cosmicItalic, originalCosmicItalic)
                || !java.util.Objects.equals(cosmicBoldItalic, originalCosmicBoldItalic)
                || cosmicVariantOverridesOnlySwitchFont != originalCosmicVariantOverridesOnlySwitchFont
                || !java.util.Objects.equals(fontFallbacks, originalFontFallbacks)
                || fontStyle != originalFontStyle
                || !java.util.Objects.equals(variableWeight, originalVariableWeight)
                || !java.util.Objects.equals(fontSize, originalFontSize)
                || !java.util.Objects.equals(oversample, originalOversample)
                || autoBaseline != originalAutoBaseline
                || !java.util.Objects.equals(baselineShift, originalBaselineShift)
                || antialias != originalAntialias
                || !java.util.Objects.equals(antialiasMode, originalAntialiasMode)
                || fractionalMetrics != originalFractionalMetrics
                || builtinFallbacks != originalBuiltinFallbacks
                || !java.util.Objects.equals(textCacheMin, originalTextCacheMin)
                || !java.util.Objects.equals(textCacheMax, originalTextCacheMax)
                || !java.util.Objects.equals(textCacheTtl, originalTextCacheTtl)
                || generationalTextCache != originalGenerationalTextCache
                || adaptiveTextTemplateCache != originalAdaptiveTextTemplateCache
                || !java.util.Objects.equals(monospaceCharacterCacheMax, originalMonospaceCharacterCacheMax)
                || asyncFontRendering != originalAsyncFontRendering
                || !java.util.Objects.equals(asyncFallbackGlyphMax, originalAsyncFallbackGlyphMax)
                || !java.util.Objects.equals(asyncWorkerThreads, originalAsyncWorkerThreads)
                || monospaceCharacterCache != originalMonospaceCharacterCache
                || !java.util.Objects.equals(measureCacheMax, originalMeasureCacheMax);
    }
    public int categoryScroll;
    public String fontName = originalFontName;
    public String fontPath = originalFontPath;
    public String cosmicRegular = originalCosmicRegular;
    public String cosmicBold = originalCosmicBold;
    public String cosmicItalic = originalCosmicItalic;
    public String cosmicBoldItalic = originalCosmicBoldItalic;
    public boolean cosmicVariantOverridesOnlySwitchFont = originalCosmicVariantOverridesOnlySwitchFont;
    public String fontFallbacks = originalFontFallbacks;
    public int fontStyle = originalFontStyle;
    public String variableWeight = originalVariableWeight;
    public String fontSize = originalFontSize;
    public String oversample = originalOversample;
    public boolean autoBaseline = originalAutoBaseline;
    public String baselineShift = originalBaselineShift;
    public boolean antialias = originalAntialias;
    public String antialiasMode = originalAntialiasMode;
    public boolean fractionalMetrics = originalFractionalMetrics;
    public String search = "";
    public int fontSource = SOURCE_SYSTEM;
    public int fontTarget = TARGET_PRIMARY;
    public boolean builtinFallbacks = originalBuiltinFallbacks;
    public String textCacheMin = originalTextCacheMin;
    public String textCacheMax = originalTextCacheMax;
    public String textCacheTtl = originalTextCacheTtl;
    public boolean generationalTextCache = originalGenerationalTextCache;
    public boolean adaptiveTextTemplateCache = originalAdaptiveTextTemplateCache;
    public String monospaceCharacterCacheMax = originalMonospaceCharacterCacheMax;
    public boolean asyncFontRendering = originalAsyncFontRendering;
    public String asyncFallbackGlyphMax = originalAsyncFallbackGlyphMax;
    public String asyncWorkerThreads = originalAsyncWorkerThreads;
    public boolean monospaceCharacterCache = originalMonospaceCharacterCache;
    public String measureCacheMax = originalMeasureCacheMax;

    public String selectedFont() {
        String path = fontPath == null ? "" : fontPath.trim();
        return path.isEmpty() ? fontName.trim() : path;
    }

    public boolean matchesSearch(String font) {
        String query = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return query.isEmpty() || font.toLowerCase(Locale.ROOT).contains(query);
    }

    public boolean isSelected(FontEntry font) {
        switch (fontTarget) {
            case TARGET_FALLBACK:
                return parseFontList(fontFallbacks).contains(fallbackFontValue(font));
            case TARGET_COSMIC_REGULAR:
                return fontValue(font).equals(cosmicRegular);
            case TARGET_COSMIC_BOLD:
                return fontValue(font).equals(cosmicBold);
            case TARGET_COSMIC_ITALIC:
                return fontValue(font).equals(cosmicItalic);
            case TARGET_COSMIC_BOLD_ITALIC:
                return fontValue(font).equals(cosmicBoldItalic);
            case TARGET_SHADOW_MASK:
                return parseFontList(shadowMaskFonts).contains(fontValue(font));
            case TARGET_PRIMARY:
            default:
                String path = font.path == null ? "" : font.path;
                return path.isEmpty()
                        ? fontPath.isEmpty() && fontName.equals(font.displayName)
                        : selectedFont().equals(path);
        }
    }

    public void selectFont(FontEntry font) {
        switch (fontTarget) {
            case TARGET_FALLBACK:
                String value = fallbackFontValue(font);
                List<String> fonts = parseFontList(fontFallbacks);
                if (fonts.contains(value)) {
                    fonts.remove(value);
                } else {
                    fonts.add(value);
                }
                fontFallbacks = joinFontList(fonts);
                return;
            case TARGET_COSMIC_REGULAR:
                cosmicRegular = toggleSingleFont(cosmicRegular, fontValue(font));
                return;
            case TARGET_COSMIC_BOLD:
                cosmicBold = toggleSingleFont(cosmicBold, fontValue(font));
                return;
            case TARGET_COSMIC_ITALIC:
                cosmicItalic = toggleSingleFont(cosmicItalic, fontValue(font));
                return;
            case TARGET_COSMIC_BOLD_ITALIC:
                cosmicBoldItalic = toggleSingleFont(cosmicBoldItalic, fontValue(font));
                return;
            case TARGET_SHADOW_MASK:
                List<String> masks = parseFontList(shadowMaskFonts);
                String maskValue = fontValue(font);
                if (masks.contains(maskValue)) masks.remove(maskValue); else masks.add(maskValue);
                shadowMaskFonts = joinFontList(masks);
                return;
            case TARGET_PRIMARY:
            default:
                fontName = font.familyName;
                fontPath = font.path;
        }
    }

    public String toggleSingleFont(String current, String value) {
        String existing = current == null ? "" : current.trim();
        return existing.equals(value) ? "" : value;
    }

    public void writeToConfig(boolean save) {
        writeToConfig(save, true);
    }

    /** Applies live-preview settings while keeping the Shadow page isolated until Apply. */
    public void writePreviewToConfig() {
        writeToConfig(false, false);
    }

    private void writeToConfig(boolean save, boolean includeShadowPage) {
        applyForceUnicodeFont(forceUnicodeFont, save);
        NeofontrenderConfig.setEnabled(enabled);
        NeofontrenderConfig.setRenderingEngine(engine);
        NeofontrenderConfig.setCompatRasterBackend(compatRasterBackend);
        NeofontrenderConfig.setDebugOverlayEngine(debugOverlayEngine);
        NeofontrenderConfig.setOptimizeDebugOverlay(optimizeDebugOverlay);
        NeofontrenderConfig.setDebugOverlayRefreshHz(debugOverlayRefreshHz);
        NeofontrenderConfig.setDebugOverlayStyle(debugOverlayStyle);
        NeofontrenderConfig.setAdvancedStringMode(advancedStringMode);
        // SDF is edited on the Advanced page like Shadow: keep draft values isolated until Apply.
        if (save) {
            NeofontrenderConfig.setSdfEnabled(sdfEnabled);
            NeofontrenderConfig.setSdfDistanceRange(parseInt(sdfDistanceRange, 4, 2, 8));
            NeofontrenderConfig.setSdfEdgeSoftness(parseFloat(sdfEdgeSoftness, 1.0F, 0.5F, 2.0F));
            NeofontrenderConfig.setGlyphAtlasEnabled(glyphAtlasEnabled);
            NeofontrenderConfig.setGpuGlyphRasterization(gpuGlyphRasterization);
            NeofontrenderConfig.setCosmicRgbaAtlas(cosmicRgbaAtlas);
        }
        NeofontrenderConfig.setAdaptiveRasterScale(adaptiveRasterScale);
        NeofontrenderConfig.setExcludeIntegerScale(excludeIntegerScale);
        NeofontrenderConfig.setExcludeHighMagnification(excludeHighMagnification);
        NeofontrenderConfig.setAnisotropicFiltering(anisotropicFiltering);
        NeofontrenderConfig.setRenderingInterpolation(interpolation);
        NeofontrenderConfig.setRenderingMipmap(mipmap);
        NeofontrenderConfig.setEnhancedTextPipeline(enhancedTextPipeline);
        NeofontrenderConfig.setShaderTextPipeline(shaderTextPipeline);
        NeofontrenderConfig.setGlyphBatchingMode(glyphBatchingMode);
        NeofontrenderConfig.setGlyphBatchBufferMode(glyphBatchBufferMode);
        NeofontrenderConfig.setVanillaFormattingCompatibility(vanillaFormattingCompatibility);
        NeofontrenderConfig.setBrilliantTextEnabled(brilliantTextEnabled);
        NeofontrenderConfig.setDebugRenderStats(debugRenderStats);
        NeofontrenderConfig.setDebugCacheOverlay(debugCacheOverlay);
        NeofontrenderConfig.setCacheOverlayOpacity(cacheOverlayOpacity);
        NeofontrenderConfig.setCacheOverlayFps(cacheOverlayFps);
        NeofontrenderConfig.setSignModelLod(signModelLod);
        NeofontrenderConfig.setSignBlockOcclusionCulling(signBlockOcclusionCulling);
        NeofontrenderConfig.setRenderingBrightness(parseFloat(brightness, 3.0F, 0.0F, 12.0F));
        NeofontrenderConfig.setShadowMaskFonts(shadowMaskFonts);
        NeofontrenderConfig.setShadowMaskCodepoints(shadowMaskCodepoints);
        if (includeShadowPage) {
            NeofontrenderConfig.setShadowMode(shadowMode);
            NeofontrenderConfig.setShadowLength(shadowLength);
            NeofontrenderConfig.setShadowOpacity(shadowOpacity);
            NeofontrenderConfig.setModernShadowEnabled(modernShadow);
            NeofontrenderConfig.setShadowOffsetX(shadowOffsetX);
            NeofontrenderConfig.setShadowOffsetY(shadowOffsetY);
            NeofontrenderConfig.setShadowBlurBackend(shadowBlurBackend);
            NeofontrenderConfig.setShadowBlurRadius(shadowBlurRadius);
            NeofontrenderConfig.setShadowColor(shadowColor);
            NeofontrenderConfig.setShadowColorMode(shadowColorMode);
            NeofontrenderConfig.setShadowColoredRatio(shadowColoredRatio);
            NeofontrenderConfig.setShadowColoredFunction(shadowColoredFunction);
            NeofontrenderConfig.setShadowColorOverrides(shadowColorOverrides);
        }
        NeofontrenderConfig.setFixImeInput(fixImeInput);
        NeofontrenderConfig.setFixUnicodeTextDeletion(fixUnicodeTextDeletion);
        NeofontrenderConfig.setFixCjkLineBreak(fixCjkLineBreak);
        NeofontrenderConfig.setRelaxedObfuscation(relaxedObfuscation);
        NeofontrenderConfig.setObfuscationRefreshHz(obfuscationRefreshHz);
        NeofontrenderConfig.setAllowSignPaste(allowSignPaste);
        NeofontrenderConfig.setLaboratoryHexChat(laboratoryHexChat);
        NeofontrenderConfig.setLaboratoryHexChatResetStyles(laboratoryHexChatResetStyles);
        NeofontrenderConfig.setLaboratoryTextUndoRedo(laboratoryTextUndoRedo);
        NeofontrenderConfig.setLaboratoryBrilliantAnyPosition(laboratoryBrilliantAnyPosition);
        NeofontrenderConfig.setLaboratoryTextAnimatorEnabled(laboratoryTextAnimatorEnabled);
        NeofontrenderConfig.setLaboratoryTextAnimatorAnyPosition(laboratoryTextAnimatorAnyPosition);
        NeofontrenderConfig.setLaboratoryTextAnimatorEffects(laboratoryTextAnimatorEffects);
        NeofontrenderConfig.setLaboratoryTextAnimatorTypewriterSpeed(parseInt(laboratoryTextAnimatorTypewriterSpeed, 5, 1, 9));
        NeofontrenderConfig.setLaboratoryTextAnimatorTypewriterMode(laboratoryTextAnimatorTypewriterMode);
        float pulseMinimum = parseFloat(laboratoryTextAnimatorPulseMinimum, 0.6F, 0.0F, 1.0F);
        float pulseMaximum = parseFloat(laboratoryTextAnimatorPulseMaximum, 1.0F, pulseMinimum, 1.0F);
        NeofontrenderConfig.setLaboratoryTextAnimatorPulseMinimum(pulseMinimum);
        NeofontrenderConfig.setLaboratoryTextAnimatorPulseMaximum(pulseMaximum);
        NeofontrenderConfig.setCompatModernSplash(compatModernSplash);
        NeofontrenderConfig.setCompatTinkersAntique(compatTinkersAntique);
        NeofontrenderConfig.setCompatThaumcraftTooltip(compatThaumcraftTooltip);
        NeofontrenderConfig.setCompatCustomMainMenu(compatCustomMainMenu);
        NeofontrenderConfig.setCompatFancyMenu(compatFancyMenu);
        if (save) cc.sirrus.modernconfig.ui.widget.SettingsTheme.save(sodiumSettings);
        NeofontrenderConfig.setShowMainMenuBranding(showMainMenuBranding);
        NeofontrenderConfig.setEnableEasterEgg(enableEasterEgg);
        NeofontrenderConfig.setTextColorPaletteProvider(textColorPaletteProvider);
        NeofontrenderConfig.setCustomTextColorPalette(customTextColorPalette);
        NeofontrenderConfig.setEnchantmentFontBackend(enchantmentBackend);
        NeofontrenderConfig.setEnchantmentFonts(parseFontList(enchantmentFonts));
        NeofontrenderConfig.setSplashFontOverrideEnabled(splashFontOverride);
        NeofontrenderConfig.setFontName(fontName == null || fontName.trim().isEmpty()
                ? "Noto Sans SC" : fontName.trim());
        NeofontrenderConfig.setFontPath(fontPath);
        NeofontrenderConfig.setFontFallbacks(parseFontList(fontFallbacks));
        NeofontrenderConfig.setCosmicRegularFont(cosmicRegular);
        NeofontrenderConfig.setCosmicBoldFont(cosmicBold);
        NeofontrenderConfig.setCosmicItalicFont(cosmicItalic);
        NeofontrenderConfig.setCosmicBoldItalicFont(cosmicBoldItalic);
        NeofontrenderConfig.setCosmicVariantOverridesOnlySwitchFont(cosmicVariantOverridesOnlySwitchFont);
        NeofontrenderConfig.setFontStyle(fontStyle);
        NeofontrenderConfig.setFontVariableWeight(parseInt(variableWeight, 0, 0, 1000));
        NeofontrenderConfig.setFontSize(parseFloat(fontSize, 8.5F, 4.0F, 64.0F));
        NeofontrenderConfig.setFontOversample(parseFloat(oversample, 8.0F, 1.0F, 16.0F));
        NeofontrenderConfig.setFontAutoBaseline(autoBaseline);
        NeofontrenderConfig.setFontBaselineShift(parseFloat(baselineShift, 0.0F, -16.0F, 16.0F));
        NeofontrenderConfig.setFontAntialias(antialias);
        NeofontrenderConfig.setFontAntialiasMode(antialias ? antialiasMode : "off");
        NeofontrenderConfig.setFontFractionalMetrics(fractionalMetrics);
        NeofontrenderConfig.setBuiltinFallbacksEnabled(builtinFallbacks);
        NeofontrenderConfig.setTextCacheMinEntries(parseInt(textCacheMin, 256, 0, 65536));
        NeofontrenderConfig.setTextCacheMaxEntries(parseInt(textCacheMax, 2048, 1, 131072));
        NeofontrenderConfig.setTextCacheTtlSeconds(parseFloat(textCacheTtl, 300.0F, 0.0F, 86400.0F));
        NeofontrenderConfig.setGenerationalTextCache(generationalTextCache);
        NeofontrenderConfig.setAdaptiveTextTemplateCache(adaptiveTextTemplateCache);
        NeofontrenderConfig.setMonospaceCharacterCacheMaxEntries(parseInt(monospaceCharacterCacheMax, 16384, 1, 262144));
        NeofontrenderConfig.setAsyncFontRendering(asyncFontRendering);
        NeofontrenderConfig.setAsyncFallbackGlyphMaxEntries(parseInt(asyncFallbackGlyphMax, 512, 1, 65536));
        NeofontrenderConfig.setAsyncWorkerThreads(parseInt(asyncWorkerThreads, 1, 1, 8));
        NeofontrenderConfig.setMonospaceCharacterCache(monospaceCharacterCache);
        NeofontrenderConfig.setMeasureCacheMaxEntries(parseInt(measureCacheMax, 4096, 1, 262144));
        if (save) {
            NeofontrenderConfig.save();
        }
    }

    public void restoreOriginal() {
        applyForceUnicodeFont(originalForceUnicodeFont, false);
        NeofontrenderConfig.setEnabled(originalEnabled);
        NeofontrenderConfig.setRenderingEngine(originalEngine);
        NeofontrenderConfig.setCompatRasterBackend(originalCompatRasterBackend);
        NeofontrenderConfig.setDebugOverlayEngine(originalDebugOverlayEngine);
        NeofontrenderConfig.setOptimizeDebugOverlay(originalOptimizeDebugOverlay);
        NeofontrenderConfig.setDebugOverlayRefreshHz(originalDebugOverlayRefreshHz);
        NeofontrenderConfig.setDebugOverlayStyle(originalDebugOverlayStyle);
        NeofontrenderConfig.setAdvancedStringMode(originalAdvancedStringMode);
        NeofontrenderConfig.setSdfEnabled(originalSdfEnabled);
        NeofontrenderConfig.setSdfDistanceRange(parseInt(originalSdfDistanceRange, 4, 2, 8));
        NeofontrenderConfig.setSdfEdgeSoftness(parseFloat(originalSdfEdgeSoftness, 1.0F, 0.5F, 2.0F));
        NeofontrenderConfig.setGlyphAtlasEnabled(originalGlyphAtlasEnabled);
        NeofontrenderConfig.setGpuGlyphRasterization(originalGpuGlyphRasterization);
        NeofontrenderConfig.setCosmicRgbaAtlas(originalCosmicRgbaAtlas);
        NeofontrenderConfig.setAdaptiveRasterScale(originalAdaptiveRasterScale);
        NeofontrenderConfig.setExcludeIntegerScale(originalExcludeIntegerScale);
        NeofontrenderConfig.setExcludeHighMagnification(originalExcludeHighMagnification);
        NeofontrenderConfig.setAnisotropicFiltering(originalAnisotropicFiltering);
        NeofontrenderConfig.setRenderingInterpolation(originalInterpolation);
        NeofontrenderConfig.setRenderingMipmap(originalMipmap);
        NeofontrenderConfig.setEnhancedTextPipeline(originalEnhancedTextPipeline);
        NeofontrenderConfig.setShaderTextPipeline(originalShaderTextPipeline);
        NeofontrenderConfig.setGlyphBatchingMode(originalGlyphBatchingMode);
        NeofontrenderConfig.setVanillaFormattingCompatibility(originalVanillaFormattingCompatibility);
        NeofontrenderConfig.setBrilliantTextEnabled(originalBrilliantTextEnabled);
        NeofontrenderConfig.setDebugRenderStats(originalDebugRenderStats);
        NeofontrenderConfig.setDebugCacheOverlay(originalDebugCacheOverlay);
        NeofontrenderConfig.setCacheOverlayOpacity(originalCacheOverlayOpacity);
        NeofontrenderConfig.setCacheOverlayFps(originalCacheOverlayFps);
        NeofontrenderConfig.setSignModelLod(originalSignModelLod);
        NeofontrenderConfig.setSignBlockOcclusionCulling(originalSignBlockOcclusionCulling);
        NeofontrenderConfig.setRenderingBrightness(parseFloat(originalBrightness, 3.0F, 0.0F, 12.0F));
        NeofontrenderConfig.setShadowMode(originalShadowMode);
        NeofontrenderConfig.setShadowMaskFonts(originalShadowMaskFonts);
        NeofontrenderConfig.setShadowMaskCodepoints(originalShadowMaskCodepoints);
        NeofontrenderConfig.setShadowLength(originalShadowLength);
        NeofontrenderConfig.setShadowOpacity(originalShadowOpacity);
        NeofontrenderConfig.setModernShadowEnabled(originalModernShadow);
        NeofontrenderConfig.setShadowOffsetX(originalShadowOffsetX);
        NeofontrenderConfig.setShadowOffsetY(originalShadowOffsetY);
        NeofontrenderConfig.setShadowBlurBackend(originalShadowBlurBackend);
        NeofontrenderConfig.setShadowBlurRadius(originalShadowBlurRadius);
        NeofontrenderConfig.setShadowColor(originalShadowColor);
        NeofontrenderConfig.setShadowColorMode(originalShadowColorMode);
        NeofontrenderConfig.setShadowColoredRatio(originalShadowColoredRatio);
        NeofontrenderConfig.setShadowColoredFunction(originalShadowColoredFunction);
        NeofontrenderConfig.setShadowColorOverrides(originalShadowColorOverrides);
        NeofontrenderConfig.setFixImeInput(originalFixImeInput);
        NeofontrenderConfig.setFixUnicodeTextDeletion(originalFixUnicodeTextDeletion);
        NeofontrenderConfig.setFixCjkLineBreak(originalFixCjkLineBreak);
        NeofontrenderConfig.setRelaxedObfuscation(originalRelaxedObfuscation);
        NeofontrenderConfig.setObfuscationRefreshHz(originalObfuscationRefreshHz);
        NeofontrenderConfig.setAllowSignPaste(originalAllowSignPaste);
        NeofontrenderConfig.setLaboratoryHexChat(originalLaboratoryHexChat);
        NeofontrenderConfig.setLaboratoryHexChatResetStyles(originalLaboratoryHexChatResetStyles);
        NeofontrenderConfig.setLaboratoryTextUndoRedo(originalLaboratoryTextUndoRedo);
        NeofontrenderConfig.setLaboratoryBrilliantAnyPosition(originalLaboratoryBrilliantAnyPosition);
        NeofontrenderConfig.setLaboratoryTextAnimatorEnabled(originalLaboratoryTextAnimatorEnabled);
        NeofontrenderConfig.setLaboratoryTextAnimatorEffects(originalLaboratoryTextAnimatorEffects);
        NeofontrenderConfig.setLaboratoryTextAnimatorTypewriterSpeed(parseInt(originalLaboratoryTextAnimatorTypewriterSpeed, 5, 1, 9));
        NeofontrenderConfig.setLaboratoryTextAnimatorTypewriterMode(originalLaboratoryTextAnimatorTypewriterMode);
        NeofontrenderConfig.setLaboratoryTextAnimatorPulseMinimum(
                parseFloat(originalLaboratoryTextAnimatorPulseMinimum, 0.6F, 0.0F, 1.0F));
        NeofontrenderConfig.setLaboratoryTextAnimatorPulseMaximum(
                parseFloat(originalLaboratoryTextAnimatorPulseMaximum, 1.0F,
                        parseFloat(originalLaboratoryTextAnimatorPulseMinimum, 0.6F, 0.0F, 1.0F), 1.0F));
        NeofontrenderConfig.setCompatModernSplash(originalCompatModernSplash);
        NeofontrenderConfig.setCompatTinkersAntique(originalCompatTinkersAntique);
        NeofontrenderConfig.setCompatThaumcraftTooltip(originalCompatThaumcraftTooltip);
        NeofontrenderConfig.setCompatCustomMainMenu(originalCompatCustomMainMenu);
        NeofontrenderConfig.setCompatFancyMenu(originalCompatFancyMenu);
        NeofontrenderConfig.setShowMainMenuBranding(originalShowMainMenuBranding);
        NeofontrenderConfig.setEnableEasterEgg(originalEnableEasterEgg);
        NeofontrenderConfig.setTextColorPaletteProvider(originalTextColorPaletteProvider);
        NeofontrenderConfig.setCustomTextColorPalette(originalCustomTextColorPalette);
        NeofontrenderConfig.setEnchantmentFontBackend(originalEnchantmentBackend);
        NeofontrenderConfig.setEnchantmentFonts(parseFontList(originalEnchantmentFonts));
        NeofontrenderConfig.setSplashFontOverrideEnabled(originalSplashFontOverride);
        NeofontrenderConfig.setFontName(originalFontName);
        NeofontrenderConfig.setFontPath(originalFontPath);
        NeofontrenderConfig.setFontFallbacks(parseFontList(originalFontFallbacks));
        NeofontrenderConfig.setCosmicRegularFont(originalCosmicRegular);
        NeofontrenderConfig.setCosmicBoldFont(originalCosmicBold);
        NeofontrenderConfig.setCosmicItalicFont(originalCosmicItalic);
        NeofontrenderConfig.setCosmicBoldItalicFont(originalCosmicBoldItalic);
        NeofontrenderConfig.setCosmicVariantOverridesOnlySwitchFont(
                originalCosmicVariantOverridesOnlySwitchFont);
        NeofontrenderConfig.setFontStyle(originalFontStyle);
        NeofontrenderConfig.setFontVariableWeight(parseInt(originalVariableWeight, 0, 0, 1000));
        NeofontrenderConfig.setFontSize(parseFloat(originalFontSize, 8.5F, 4.0F, 64.0F));
        NeofontrenderConfig.setFontOversample(parseFloat(originalOversample, 8.0F, 1.0F, 16.0F));
        NeofontrenderConfig.setFontAutoBaseline(originalAutoBaseline);
        NeofontrenderConfig.setFontBaselineShift(parseFloat(originalBaselineShift, 0.0F, -16.0F, 16.0F));
        NeofontrenderConfig.setFontAntialias(originalAntialias);
        NeofontrenderConfig.setFontAntialiasMode(originalAntialias ? originalAntialiasMode : "off");
        NeofontrenderConfig.setFontFractionalMetrics(originalFractionalMetrics);
        NeofontrenderConfig.setBuiltinFallbacksEnabled(originalBuiltinFallbacks);
        NeofontrenderConfig.setTextCacheMinEntries(parseInt(originalTextCacheMin, 256, 0, 65536));
        NeofontrenderConfig.setTextCacheMaxEntries(parseInt(originalTextCacheMax, 2048, 1, 131072));
        NeofontrenderConfig.setTextCacheTtlSeconds(parseFloat(originalTextCacheTtl, 300.0F, 0.0F, 86400.0F));
        NeofontrenderConfig.setGenerationalTextCache(originalGenerationalTextCache);
        NeofontrenderConfig.setAdaptiveTextTemplateCache(originalAdaptiveTextTemplateCache);
        NeofontrenderConfig.setMonospaceCharacterCacheMaxEntries(parseInt(originalMonospaceCharacterCacheMax, 16384, 1, 262144));
        NeofontrenderConfig.setAsyncFontRendering(originalAsyncFontRendering);
        NeofontrenderConfig.setAsyncFallbackGlyphMaxEntries(parseInt(originalAsyncFallbackGlyphMax, 512, 1, 65536));
        NeofontrenderConfig.setAsyncWorkerThreads(parseInt(originalAsyncWorkerThreads, 1, 1, 8));
        NeofontrenderConfig.setMonospaceCharacterCache(originalMonospaceCharacterCache);
        NeofontrenderConfig.setMeasureCacheMaxEntries(parseInt(originalMeasureCacheMax, 4096, 1, 262144));
    }

    private static void applyForceUnicodeFont(boolean forceUnicode, boolean save) {
        Minecraft minecraft = Minecraft.getMinecraft();
        minecraft.gameSettings.forceUnicodeFont = forceUnicode;
        if (minecraft.fontRenderer != null && minecraft.getLanguageManager() != null) {
            minecraft.fontRenderer.setUnicodeFlag(
                    minecraft.getLanguageManager().isCurrentLocaleUnicode() || forceUnicode);
        }
        if (save) {
            minecraft.gameSettings.saveOptions();
        }
    }

    private static String fontValue(FontEntry font) {
        String path = font.path == null ? "" : font.path.trim();
        return path.isEmpty() ? font.displayName : path;
    }

    private static String fallbackFontValue(FontEntry font) {
        String path = font.path == null ? "" : font.path.trim();
        return path.indexOf(':') > 0 ? path : font.familyName;
    }
}
