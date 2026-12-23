package neofontrender.addons.inline;

import neofontrender.addons.ui.NfrUiEnhancements;
import neofontrender.addons.build.UiBuildFeatures;
import neofontrender.api.text.StructuredTextApi;
import neofontrender.api.text.route.TextRenderRouteApi;
import neofontrender.uie.text.v3.UiEnhancementsTextPlugin;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;

/** Registers UIE-owned providers while leaving the registry open to third-party providers. */
public final class TextPipelineMiddleware {
    private static boolean initialized;
    private static UiEnhancementsTextPlugin plugin;

    private TextPipelineMiddleware() {}

    public static synchronized void initialize() {
        if (initialized) return;
        initialized = true;
        Path gameDirectory = Minecraft.getMinecraft().gameDir.toPath();
        plugin = new UiEnhancementsTextPlugin(
                new UiEnhancementsTextPlugin.Config(
                        EmbeddedContentConfig::markdownEnabled,
                        EmbeddedContentConfig::latexEnabled,
                        EmbeddedContentConfig::svgEnabled,
                        neofontrender.addons.chat.EnhancedChatFeatures::localImageGlyphs,
                        neofontrender.addons.chat.EnhancedChatFeatures::externalImageGlyphs,
                        neofontrender.addons.chat.EnhancedChatFeatures::goslingImageGlyphs,
                        LocalImageCatalog.galleryRoot(gameDirectory),
                        EmbeddedContentConfig.latexOversample(),
                        EmbeddedContentConfig.fullSvgEnabled(),
                        EmbeddedContentConfig::latexMatchLineHeight,
                        TextPipelineMiddleware::latexFontSelectors,
                        EmbeddedContentConfig::rasterCacheEntries,
                        EmbeddedContentConfig::rasterCacheMegapixels,
                        neofontrender.api.text.route.TextRenderRouteApi::invalidate,
                        TextPipelineMiddleware::minecraftGuiScale,
                        () -> EmbeddedContentConfig.diskCacheDirectory(gameDirectory),
                        EmbeddedContentConfig::diskCacheEnabled,
                        EmbeddedContentConfig::diskCacheMaxBytes));
        StructuredTextApi.register(plugin);
        StructuredTextApi.register(UiEInlineContentResolver.INSTANCE);
        LocalImageCatalog.INSTANCE.initialize();
        if (UiBuildFeatures.DIAGNOSTIC_LOGS) {
            NfrUiEnhancements.LOGGER.info(
                    "Initialized text pipeline middleware (LaTeX={}, SVG={}, full SVG={}, Markdown={})",
                    EmbeddedContentConfig.latexEnabled(), EmbeddedContentConfig.svgEnabled(),
                    EmbeddedContentConfig.fullSvgEnabled(), EmbeddedContentConfig.markdownEnabled());
        }
    }

    public static void trimCache() {
        UiEnhancementsTextPlugin current = plugin;
        if (current != null) current.trimCache();
        RasterGlyphService.INSTANCE.trimToConfiguredBudget();
    }

    public static void clearCache() {
        UiEnhancementsTextPlugin current = plugin;
        if (current != null) current.clearCache();
        RasterGlyphService.INSTANCE.clear();
        StructuredTextApi.invalidate();
        TextRenderRouteApi.invalidate();
    }

    private static java.util.List<String> latexFontSelectors() {
        String configured = EmbeddedContentConfig.latexFontFamily();
        if (!configured.isEmpty()) return java.util.Collections.singletonList(configured);
        java.util.ArrayList<String> selectors = new java.util.ArrayList<>();
        selectors.add(EmbeddedContentFonts.FIRA_MATH_LOCATION);
        selectors.addAll(neofontrender.core.config.NeofontrenderConfig.fontFamily());
        return selectors;
    }

    private static double minecraftGuiScale() {
        try {
            net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getMinecraft();
            return minecraft == null ? 1.0D
                    : Math.max(1, new net.minecraft.client.gui.ScaledResolution(minecraft).getScaleFactor());
        } catch (RuntimeException ignored) {
            return 1.0D;
        }
    }

    public static java.util.List<String> emojiSuggestions(String prefix, int maximum) {
        int limit = Math.max(1, maximum);
        java.util.LinkedHashSet<String> combined = new java.util.LinkedHashSet<>();
        boolean localRaster = neofontrender.addons.chat.EnhancedChatFeatures.localImageGlyphs();
        boolean localSvg = EmbeddedContentConfig.svgEnabled();
        if (localRaster || localSvg) {
            combined.addAll(LocalImageCatalog.INSTANCE.suggestions(
                    prefix, limit, localRaster, localSvg));
        }
        if (neofontrender.addons.chat.EnhancedChatFeatures.goslingImageGlyphs()) {
            combined.addAll(GoslingEmojiCatalog.INSTANCE.suggestions(prefix, limit));
        }
        java.util.ArrayList<String> result = new java.util.ArrayList<>(combined);
        return result.size() <= limit ? result : result.subList(0, limit);
    }
}
