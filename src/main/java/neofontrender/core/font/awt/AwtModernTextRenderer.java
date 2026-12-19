package neofontrender.core.font.awt;

import neofontrender.api.text.TextLayoutMeasurement;
import neofontrender.api.text.TextVisualBounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import neofontrender.NeoFontRender;
import neofontrender.api.color.TextColorPaletteRegistry;
import neofontrender.core.config.NeofontrenderConfig;
import neofontrender.core.font.awt.providers.AwtTtfGlyphProvider;
import neofontrender.core.font.awt.providers.MissingGlyphProvider;
import neofontrender.core.font.backend.TextRenderBackend;
import neofontrender.core.font.backend.TextRenderResult;
import neofontrender.core.font.pipeline.StructuredTextRuntime;
import neofontrender.core.font.support.FontRenderTuning;
import neofontrender.core.font.support.FontRenderPipeline;
import neofontrender.core.font.support.OptionalGlProgramBinding;
import neofontrender.core.font.support.FramebufferAlphaBlend;
import neofontrender.core.font.support.FontBatchingPolicy;
import neofontrender.core.font.support.ShadowColorPolicy;
import neofontrender.core.font.support.ShadowRenderSpec;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import neofontrender.text.StructuredText;
import neofontrender.text.InlineSpan;
import neofontrender.core.font.inline.InlineRasterTextRenderResult;
import neofontrender.core.font.backend.CompositeTextRenderResult;
import neofontrender.text.StyledSpan;
import neofontrender.text.TextStyle;
import neofontrender.text.animation.TextAnimationFrame;
import neofontrender.text.animation.TextAnimationEngine;
import neofontrender.text.animation.TextAnimationPlan;
import neofontrender.text.animation.TextAnimationRenderMode;
import neofontrender.text.animation.TextAnimationSampler;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Native logical-size adapter for the SFR/AWT renderer.
 *
 * <p>Each distinct logical-size/raster-scale pair owns an atlas created from fonts at that real
 * size. This is intentionally separate from model-view scaling so callers of the public modern
 * text API receive crisp glyphs even while the globally selected engine is SFR or vanilla.</p>
 */
public final class AwtModernTextRenderer implements TextRenderBackend {
    private static final int MAX_SIZE_ATLASES = 48;
    private static final int MAX_OVERLAY_ROWS = 128;
    private static final int MAX_SHADOW_CACHE_PIXELS = 4_000_000;
    private final TextureManager textureManager;
    private final IResourceManager resourceManager;
    private final List<String> selectors;
    private final LinkedHashMap<SizeKey, FontSet> fontSets =
            new LinkedHashMap<>(8, 0.75F, true);
    private int nextAtlasId;
    private final LinkedHashMap<ShadowKey, ComposedShadow> composedShadows = new LinkedHashMap<>(32, 0.75F, true);
    private int composedShadowPixels;
    private volatile int[] legacyColorCodes = TextColorPaletteRegistry.vanillaColorCodes();

    public AwtModernTextRenderer(TextureManager textureManager, IResourceManager resourceManager) {
        this(textureManager, resourceManager, NeofontrenderConfig.fontFamily());
    }

    public AwtModernTextRenderer(TextureManager textureManager, IResourceManager resourceManager,
                                 List<String> selectors) {
        this.textureManager = textureManager;
        this.resourceManager = resourceManager;
        this.selectors = selectors == null || selectors.isEmpty()
                ? NeofontrenderConfig.fontFamily() : new ArrayList<>(selectors);
    }

    @Override
    public boolean isReady() {
        return textureManager != null && resourceManager != null;
    }

    @Override
    public synchronized void updateLegacyColorCodes(int[] colorCodes) {
        int[] normalized = TextColorPaletteRegistry.normalizeColorCodes(colorCodes);
        if (!Arrays.equals(legacyColorCodes, normalized)) {
            legacyColorCodes = normalized;
            clearComposedShadows();
        }
    }

    @Override
    public boolean supportsNativeFontSize() {
        return true;
    }

    @Override
    public float measure(String text, boolean bold, boolean italic) {
        return measurePlainAtSize(text, bold, italic, NeofontrenderConfig.fontSize());
    }

    @Override
    public TextRenderResult render(String text, int argb, boolean bold, boolean italic) {
        if (text == null || text.isEmpty()) return TextRenderResult.EMPTY;
        float size = NeofontrenderConfig.fontSize();
        float scale = currentRasterScale();
        int mask = styleMask(bold, italic);
        FontSet[] sets = new FontSet[4];
        sets[mask] = fontSet(size, scale, mask);
        return build(sets, List.of(new FormattedRun(text, normalizeAlpha(argb), bold, italic,
                false, false, false)), size);
    }

    @Override
    public float measureStructuredAtSize(StructuredText text, int baseArgb, boolean shadow,
                                         float fontSize) {
        if (text == null || text.plainText().isEmpty()) return 0.0F;
        if (!text.inlineSpans().isEmpty()) {
            float advance = 0.0F;
            int cursor = 0;
            for (InlineSpan inline : text.inlineSpans()) {
                if (inline.start() > cursor) {
                    advance += measureStructuredAtSize(text.slice(cursor, inline.start()),
                            baseArgb, shadow, fontSize);
                }
                advance += new InlineRasterTextRenderResult(inline.content(), fontSize,
                        inlineColor(text, inline.start(), baseArgb, shadow,
                                ShadowRenderSpec.fromConfig()), shadow).advance();
                cursor = inline.end();
            }
            if (cursor < text.plainText().length()) {
                advance += measureStructuredAtSize(text.slice(cursor, text.plainText().length()),
                        baseArgb, shadow, fontSize);
            }
            return advance;
        }
        float rasterScale = currentRasterScale();
        FontSet[] sets = new FontSet[4];
        float advance = 0.0F;
        for (FormattedRun run : structuredRuns(text, baseArgb, shadow)) {
            int mask = styleMask(run.bold, run.italic);
            FontSet runSet = sets[mask];
            if (runSet == null) {
                runSet = fontSet(fontSize, rasterScale, mask);
                sets[mask] = runSet;
            }
            float[] positions = layoutPositions(runSet, run.text);
            advance += positions[positions.length - 1];
        }
        return advance;
    }

    @Override
    public synchronized TextLayoutMeasurement measureLayout(StructuredText text, int baseArgb, float requestedFontSize) {
        if (text == null || text.plainText().isEmpty()) return TextLayoutMeasurement.EMPTY;
        float fontSize = Math.max(1.0F, requestedFontSize);
        float rasterScale = currentRasterScale();
        FontSet[] sets = new FontSet[4];
        TextLayoutMeasurement result = TextLayoutMeasurement.EMPTY;
        int cursor = 0;
        for (InlineSpan inline : text.inlineSpans()) {
            if (inline.start() > cursor) {
                result = result.append(measureLayoutRuns(sets, fontSize, rasterScale,
                        text.slice(cursor, inline.start()), baseArgb));
            }
            InlineRasterTextRenderResult object =
                    new InlineRasterTextRenderResult(inline.content(), fontSize, baseArgb, false);
            result = result.append(new TextLayoutMeasurement(object.advance(), object.visualBounds()));
            cursor = inline.end();
        }
        if (cursor < text.plainText().length()) {
            result = result.append(measureLayoutRuns(sets, fontSize, rasterScale,
                    text.slice(cursor, text.plainText().length()), baseArgb));
        }
        return result;
    }

    private TextLayoutMeasurement measureLayoutRuns(FontSet[] sets, float fontSize, float rasterScale,
                                                    StructuredText text, int argb) {
        float advance = 0;
        TextVisualBounds bounds = TextVisualBounds.EMPTY;
        float sizeRatio = fontSize / Math.max(1.0F, NeofontrenderConfig.fontSize());
        for (FormattedRun run : structuredRuns(text, argb, false)) {
            int mask = styleMask(run.bold, run.italic);
            FontSet runSet = sets[mask];
            if (runSet == null) {
                runSet = fontSet(fontSize, rasterScale, mask);
                sets[mask] = runSet;
            }
            float[] positions = layoutPositions(runSet, run.text);
            for (int index = 0; index < run.text.length(); ) {
                int codePoint = run.text.codePointAt(index);
                GlyphInfo info = codePoint == ' ' || codePoint == 160 ? null : runSet.getGlyphInfo(codePoint);
                if (info != null) {
                    TextVisualBounds glyph = info.layoutBounds(fontSize);
                    if (!glyph.isEmpty()) {
                        float x = advance + positions[index];
                        bounds = bounds.union(new TextVisualBounds(
                                x + glyph.left, glyph.top,
                                x + glyph.right, glyph.bottom));
                    }
                }
                index += Character.charCount(codePoint);
            }
            float end = advance + positions[positions.length - 1];
            float thickness = Math.max(1.0F, sizeRatio);
            if (run.strikethrough) {
                float y = fontSize * 0.5F;
                bounds = bounds.union(new TextVisualBounds(advance, y, end, y + thickness));
            }
            if (run.underline) {
                bounds = bounds.union(new TextVisualBounds(advance, fontSize, end, fontSize + thickness));
            }
            advance = end;
        }
        return new TextLayoutMeasurement(advance, bounds);
    }

    @Override
    public synchronized TextRenderResult renderStructuredAtSize(
            StructuredText text, int baseArgb, boolean shadow, float requestedFontSize) {
        if (text == null || text.plainText().isEmpty()) return TextRenderResult.EMPTY;
        float fontSize = Math.max(1.0F, requestedFontSize);
        float rasterScale = currentRasterScale();
        if (!text.inlineSpans().isEmpty()) {
            return structuredWithInline(fontSize, rasterScale, text, baseArgb, shadow,
                    ShadowRenderSpec.fromConfig());
        }
        List<FormattedRun> runs = structuredRuns(text, baseArgb, shadow);
        FontSet[] sets = resolveFontSets(runs, fontSize, rasterScale);
        float shadowOffset = shadow ? NeofontrenderConfig.shadowLength() : 0.0F;
        return build(sets, runs, fontSize, text, shadow, shadowOffset, shadowOffset);
    }

    /** Opens an ordered batch using the live atlas for the current HUD transform. */
    public synchronized OverlayBatch overlayBatch(OverlayBatch previous, float fontSize) {
        FontSet set = fontSet(fontSize);
        if (previous != null && previous.set == set) return previous;
        return new OverlayBatch(set, fontSize);
    }

    public static final class OverlayBatch {
        private final FontSet set;
        private final float fontSize;
        private final TextRunBatcher vertices = new TextRunBatcher();
        private final LinkedHashMap<String, AwtRenderedText> rows =
                new LinkedHashMap<>(MAX_OVERLAY_ROWS, 0.75F, true);
        private StraightAlphaBlendState blend;

        private OverlayBatch(FontSet set, float fontSize) {
            this.set = set;
            this.fontSize = fontSize;
        }

        public boolean appendPlain(String line, float x, float y) {
            if (line.isEmpty()) return true;
            if (line.length() > 256) return false;
            AwtRenderedText prepared = rows.get(line);
            if (prepared == null && !rows.containsKey(line)) {
                StructuredText parsed = StructuredTextRuntime.parse(line);
                if (!line.equals(parsed.plainText()) || !parsed.effects().isEmpty() || !parsed.inlineSpans().isEmpty()
                        || parsed.styles().size() != 1 || !TextStyle.DEFAULT.equals(parsed.styles().getFirst().style())) {
                    remember(line, null);
                    return false;
                }
                FontSet[] plainSets = new FontSet[4];
                plainSets[0] = set;
                prepared = build(plainSets, List.of(new FormattedRun(line, 0xFFE0E0E0, false, false,
                        false, false, false)), fontSize, null, false, 0, 0);
                remember(line, prepared);
                set.flushAtlas();
            }
            if (prepared == null) return false;
            if (prepared.glyphs.isEmpty()) return true;
            if (blend == null) {
                GlStateManager.enableTexture2D();
                GlStateManager.enableAlpha();
                blend = new StraightAlphaBlendState();
            }
            for (GlyphDraw draw : prepared.glyphs) {
                BakedGlyph glyph = draw.glyph;
                if (glyph.getDown() <= glyph.getUp() || glyph.getV1() <= glyph.getV0()) continue;
                vertices.addGlyph(glyph, false, x + draw.x, y,
                        (draw.argb >>> 16 & 255) / 255.0F,
                        (draw.argb >>> 8 & 255) / 255.0F,
                        (draw.argb & 255) / 255.0F, 1.0F);
            }
            return true;
        }

        private void remember(String line, AwtRenderedText row) {
            rows.put(line, row);
            if (rows.size() > MAX_OVERLAY_ROWS) rows.pollFirstEntry();
        }

        public void flush() {
            if (blend == null) return;
            try {
                vertices.flush();
            } finally {
                blend.close();
                blend = null;
            }
        }
    }

    @Override
    public synchronized TextRenderResult renderStructuredShadowSourceAtSize(
            StructuredText text, int baseArgb, float requestedFontSize, ShadowRenderSpec spec) {
        if (text == null || text.plainText().isEmpty()) return TextRenderResult.EMPTY;
        float fontSize = Math.max(1.0F, requestedFontSize);
        float rasterScale = currentRasterScale();
        if (!text.inlineSpans().isEmpty()) {
            return structuredWithInline(fontSize, rasterScale, text, baseArgb, true,
                    spec == null ? ShadowRenderSpec.fromConfig() : spec);
        }
        ShadowRenderSpec effectiveSpec = spec == null ? ShadowRenderSpec.fromConfig() : spec;
        List<FormattedRun> runs = structuredRuns(text, baseArgb, true, effectiveSpec);
        FontSet[] sets = resolveFontSets(runs, fontSize, rasterScale);
        return build(sets, runs, fontSize, text, true,
                effectiveSpec.offsetX, effectiveSpec.offsetY);
    }

    @Override
    public synchronized TextRenderResult renderStructuredModernShadowAtSize(
            StructuredText text, int baseArgb, float requestedFontSize, ShadowRenderSpec spec) {
        if (text == null || text.plainText().isEmpty()) return TextRenderResult.EMPTY;
        if (text.plainText().length() > 256 || text.styles().size() > 32 || text.animated()
                || !text.effects().isEmpty() || !text.inlineSpans().isEmpty()) return null;
        float size = Math.max(1.0F, requestedFontSize);
        float scale = currentRasterScale();
        float sizeRatio = size / Math.max(1.0F, NeofontrenderConfig.fontSize());
        ShadowRenderSpec settings = spec == null ? ShadowRenderSpec.fromConfig() : spec;
        List<FormattedRun> runs = structuredRuns(text, baseArgb, false, settings);
        ShadowKey key = new ShadowKey(runs, size, scale, sizeRatio, settings.profileHash());
        ComposedShadow cached = composedShadows.get(key);
        if (cached != null) return cached;

        FontSet[] sets = resolveFontSets(runs, size, scale);
        List<AwtShadowComposition.Layer> layers = new ArrayList<>();
        float advance = 0;
        for (FormattedRun run : runs) {
            FontSet runSet = sets[styleMask(run.bold, run.italic)];
            AwtRenderedText prepared = build(sets, List.of(run), size, null, false, 0, 0);
            if (!prepared.glyphs.isEmpty() || !prepared.effects.isEmpty()) {
                int left = (int) Math.floor((advance + prepared.visualLeft) * scale) - 2;
                int right = (int) Math.ceil((advance + prepared.visualRight) * scale) + 2;
                int top = (int) Math.floor(prepared.visualTop * scale) - 2;
                int bottom = (int) Math.ceil(prepared.visualBottom * scale) + 2;
                if (!AwtShadowComposition.fits(right - left, bottom - top)) return null;
                BufferedImage raster = rasterizeRun(runSet, prepared, advance, scale, left, top, right - left, bottom - top);
                int shadowColor = ShadowColorPolicy.modernColor(run.argb | 0xFF000000,
                        settings.color, settings.colorMode, settings.colorOverrides, legacyColorCodes,
                        settings.coloredRatio, settings.coloredFunction);
                layers.add(new AwtShadowComposition.Layer(raster, left, top, shadowColor));
            }
            advance += prepared.advance;
        }
        AwtShadowComposition.Raster raster = AwtShadowComposition.compose(layers, scale, sizeRatio, settings);
        if (raster == null) return null;
        ComposedShadow result = new ComposedShadow(raster, advance, scale);
        composedShadows.put(key, result);
        composedShadowPixels += result.pixels();
        while (composedShadows.size() > 64 || composedShadowPixels > MAX_SHADOW_CACHE_PIXELS) {
            composedShadowPixels -= composedShadows.pollFirstEntry().getValue().pixels();
        }
        return result;
    }

    private static BufferedImage rasterizeRun(FontSet set, AwtRenderedText run, float advance, float scale,
                                               int left, int top, int width, int height) {
        BufferedImage raster = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = raster.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.translate(-left, -top);
            graphics.scale(scale, scale);
            for (GlyphDraw draw : run.glyphs) {
                BakedGlyph glyph = draw.glyph;
                BufferedImage image = set.glyphRaster(glyph, draw.argb & 0xFFFFFF);
                if (image == null) continue;
                float originX = advance + draw.x + glyph.getLeft();
                float glyphHeight = glyph.getDown() - glyph.getUp();
                AffineTransform transform = new AffineTransform(
                        (glyph.getRight() - glyph.getLeft()) / image.getWidth(), 0,
                        0, glyphHeight / image.getHeight(),
                        originX, glyph.getUp());
                graphics.drawImage(image, transform, null);
            }
            for (EffectDraw effect : run.effects) {
                graphics.setColor(new java.awt.Color(effect.argb | 0xFF000000, true));
                graphics.fill(new java.awt.geom.Rectangle2D.Float(advance + effect.left, effect.top,
                        effect.right - effect.left, effect.bottom - effect.top));
            }
        } finally {
            graphics.dispose();
        }
        return raster;
    }

    private void clearComposedShadows() {
        composedShadows.clear();
        composedShadowPixels = 0;
    }

    private float measurePlainAtSize(String text, boolean bold, boolean italic, float fontSize) {
        if (text == null || text.isEmpty()) return 0.0F;
        FontSet set = fontSet(fontSize, currentRasterScale(), styleMask(bold, italic));
        float[] positions = layoutPositions(set, text);
        return positions[positions.length - 1];
    }

    private FontSet fontSet(float fontSize) {
        return fontSet(fontSize, currentRasterScale(), Font.PLAIN);
    }

    private synchronized FontSet fontSet(float requestedFontSize, float rasterScale, int styleMask) {
        float fontSize = Math.max(1.0F, requestedFontSize);
        SizeKey key = new SizeKey(fontSize, rasterScale, styleMask);
        FontSet cached = fontSets.get(key);
        if (cached != null) return cached;

        int style = NeofontrenderConfig.fontStyle() | styleMask;
        List<GlyphProvider> providers = new ArrayList<>();
        float ratio = fontSize / Math.max(1.0F, NeofontrenderConfig.fontSize());
        for (String selector : selectors) {
            try {
                AwtTtfGlyphProvider provider = AwtTtfGlyphProvider.load(
                        resourceManager, selector, fontSize, rasterScale, 0.0F, 0.0F,
                        NeofontrenderConfig.fontBaselineShift() * ratio,
                        NeofontrenderConfig.fontAutoBaseline(),
                        NeofontrenderConfig.fontReferenceBaseline() * ratio,
                        NeofontrenderConfig.fontAntialias(),
                        NeofontrenderConfig.fontAntialiasMode(),
                        NeofontrenderConfig.fontFractionalMetrics(),
                        style,
                        NeofontrenderConfig.fontVariableWeight(), false);
                if (provider != null) providers.add(provider);
            } catch (Exception error) {
                NeoFontRender.LOGGER.warn(
                        "Modern AWT API skipped unavailable font '{}' at {}px",
                        selector, fontSize);
            }
        }
        if (providers.isEmpty()) {
            try {
                AwtTtfGlyphProvider fallback = AwtTtfGlyphProvider.load(
                        resourceManager, null, fontSize, rasterScale, 0.0F, 0.0F,
                        NeofontrenderConfig.fontBaselineShift() * ratio,
                        NeofontrenderConfig.fontAutoBaseline(),
                        NeofontrenderConfig.fontReferenceBaseline() * ratio,
                        NeofontrenderConfig.fontAntialias(),
                        NeofontrenderConfig.fontAntialiasMode(),
                        NeofontrenderConfig.fontFractionalMetrics(),
                        style,
                        NeofontrenderConfig.fontVariableWeight(), true);
                if (fallback != null) providers.add(fallback);
            } catch (Exception error) {
                throw new IllegalStateException("Unable to create modern AWT font atlas", error);
            }
        }
        providers.add(new MissingGlyphProvider());
        ResourceLocation location = new ResourceLocation("neofontrender",
                "modern_awt/" + nextAtlasId++);
        FontTexture atlas = new FontTexture(textureManager, location,
                rasterScale * FontRenderTuning.textureScale(rasterScale));
        FontSet created = new FontSet(providers, atlas);
        fontSets.put(key, created);
        if (fontSets.size() > MAX_SIZE_ATLASES) {
            Iterator<Map.Entry<SizeKey, FontSet>> iterator = fontSets.entrySet().iterator();
            Map.Entry<SizeKey, FontSet> eldest = iterator.next();
            iterator.remove();
            eldest.getValue().close();
        }
        return created;
    }

    private FontSet[] resolveFontSets(List<FormattedRun> runs, float fontSize, float rasterScale) {
        FontSet[] sets = new FontSet[4];
        for (FormattedRun run : runs) {
            int mask = styleMask(run.bold, run.italic);
            if (sets[mask] == null) {
                FontSet set = fontSet(fontSize, rasterScale, mask);
                set.flushAtlas();
                sets[mask] = set;
            }
        }
        return sets;
    }

    private static int styleMask(boolean bold, boolean italic) {
        return (bold ? Font.BOLD : 0) | (italic ? Font.ITALIC : 0);
    }

    private static FontSet[] compactFontSets(FontSet[] sets) {
        int count = 0;
        for (FontSet set : sets) {
            if (set != null) count++;
        }
        FontSet[] used = new FontSet[count];
        int index = 0;
        for (FontSet set : sets) {
            if (set != null) used[index++] = set;
        }
        return used;
    }

    private static TextRenderResult build(FontSet[] sets, List<FormattedRun> runs, float fontSize) {
        return build(sets, runs, fontSize, null);
    }

    private static TextRenderResult build(FontSet[] sets, List<FormattedRun> runs, float fontSize,
                                          StructuredText structuredText) {
        return build(sets, runs, fontSize, structuredText, false);
    }

    private static TextRenderResult build(FontSet[] sets, List<FormattedRun> runs, float fontSize,
                                          StructuredText structuredText, boolean shadowPass) {
        float shadowOffset = shadowPass ? NeofontrenderConfig.shadowLength() : 0.0F;
        return build(sets, runs, fontSize, structuredText, shadowPass,
                shadowOffset, shadowOffset);
    }

    private static AwtRenderedText build(FontSet[] sets, List<FormattedRun> runs, float fontSize,
                                         StructuredText structuredText, boolean shadowPass,
                                         float shadowOffsetX, float shadowOffsetY) {
        List<GlyphDraw> glyphs = new ArrayList<>();
        List<EffectDraw> effects = new ArrayList<>();
        float x = 0.0F;
        float visualLeft = Float.POSITIVE_INFINITY;
        float visualRight = Float.NEGATIVE_INFINITY;
        float visualTop = Float.POSITIVE_INFINITY;
        float visualBottom = Float.NEGATIVE_INFINITY;
        float sizeRatio = fontSize / Math.max(1.0F, NeofontrenderConfig.fontSize());
        boolean glyphAnimation = structuredText != null && TextAnimationPlan.forText(structuredText,
                TextAnimationRenderMode.AUTO).usesGlyphs();
        TextAnimationEngine.GlyphAnimationFrame animationFrame = !glyphAnimation
                ? TextAnimationEngine.GlyphAnimationFrame.empty(0)
                : new TextAnimationEngine().frame(structuredText, TextAnimationFrame.currentTimeMillis());
        TextAnimationSampler sampler = new TextAnimationSampler();
        int plainIndex = 0;
        for (FormattedRun run : runs) {
            FontSet runSet = sets[styleMask(run.bold, run.italic)];
            float runStart = x;
            float[] positions = layoutPositions(runSet, run.text);
            for (int index = 0; index < run.text.length(); ) {
                int codePoint = run.text.codePointAt(index);
                int next = index + Character.charCount(codePoint);
                TextAnimationSampler.Sample animation = animationFrame.glyphs().isEmpty()
                        ? new TextAnimationSampler.Sample(run.argb)
                        : sampler.sample(animationFrame.glyphs().get(Math.min(plainIndex,
                                animationFrame.glyphs().size() - 1)),
                        animationFrame.timeMillis(), shadowPass, shadowOffsetX, shadowOffsetY,
                        run.argb);
                float characterStart = runStart + positions[index];
                float characterEnd = runStart + positions[next];
                if (glyphAnimation && animation.visible) {
                    int decorationColor = animation.argb;
                    if (run.strikethrough) {
                        float y = fontSize * 0.5F;
                        effects.add(new EffectDraw(characterStart, y, characterEnd,
                                y + Math.max(1.0F, sizeRatio), decorationColor,
                                animation.alpha));
                    }
                    if (run.underline) {
                        float y = fontSize;
                        effects.add(new EffectDraw(characterStart, y, characterEnd,
                                y + Math.max(1.0F, sizeRatio), decorationColor,
                                animation.alpha));
                    }
                }
                if (codePoint != ' ' && codePoint != 160) {
                    BakedGlyph glyph = runSet.getGlyph(codePoint);
                    if (glyph != null) {
                        float glyphX = runStart + positions[index];
                        if (!animation.visible) {
                            index = next;
                            plainIndex += Character.charCount(codePoint);
                            continue;
                        }
                        GlyphInfo info = runSet.getGlyphInfo(codePoint);
                        glyphs.add(new GlyphDraw(glyph, glyphX, run.argb,
                                run.obfuscated ? runSet : null,
                                info == null ? 0.0F : info.getAdvance(false), fontSize, animation));
                        for (TextAnimationSampler.Sample layer : animation.layers()) {
                            if (!layer.visible) continue;
                            visualLeft = Math.min(visualLeft,
                                    glyphX + glyph.visualLeft() + (float) layer.x);
                            visualRight = Math.max(visualRight,
                                    glyphX + glyph.visualRight() + (float) layer.x);
                            visualTop = Math.min(visualTop,
                                    glyph.visualTop() + (float) layer.y);
                            visualBottom = Math.max(visualBottom,
                                    glyph.visualBottom() + (float) layer.y);
                        }
                    }
                }
                index = next;
                // TextAnimationEngine indexes the plain string in UTF-16 boundaries so
                // supplementary code points cannot shift the following effect span.
                plainIndex += Character.charCount(codePoint);
            }
            float runWidth = positions[positions.length - 1];
            x += runWidth;
            if (!glyphAnimation && run.strikethrough) {
                float y = fontSize * 0.5F;
                effects.add(new EffectDraw(runStart, y, x, y + Math.max(1.0F, sizeRatio),
                        run.argb));
            }
            if (!glyphAnimation && run.underline) {
                float y = fontSize;
                effects.add(new EffectDraw(runStart, y, x, y + Math.max(1.0F, sizeRatio),
                        run.argb));
            }
        }
        for (EffectDraw effect : effects) {
            visualLeft = Math.min(visualLeft, effect.left);
            visualRight = Math.max(visualRight, effect.right);
            visualTop = Math.min(visualTop, effect.top);
            visualBottom = Math.max(visualBottom, effect.bottom);
        }
        if (!Float.isFinite(visualLeft)) {
            visualLeft = visualRight = visualTop = visualBottom = 0;
        }
        FontSet[] usedSets = compactFontSets(sets);
        for (FontSet set : usedSets) {
            set.flushAtlas();
        }
        return new AwtRenderedText(usedSets, glyphs, effects, x, visualLeft, visualRight,
                visualTop, visualBottom);
    }

    private List<FormattedRun> structuredRuns(StructuredText text, int baseArgb, boolean shadow) {
        return structuredRuns(text, baseArgb, shadow, ShadowRenderSpec.fromConfig());
    }

    private TextRenderResult structuredWithInline(float fontSize, float rasterScale,
                                                   StructuredText text, int baseArgb,
                                                   boolean shadow, ShadowRenderSpec spec) {
        List<TextRenderResult> pieces = new ArrayList<>();
        int cursor = 0;
        for (InlineSpan inline : text.inlineSpans()) {
            if (inline.start() > cursor) {
                StructuredText segment = text.slice(cursor, inline.start());
                List<FormattedRun> runs = structuredRuns(segment, baseArgb, shadow, spec);
                FontSet[] sets = resolveFontSets(runs, fontSize, rasterScale);
                pieces.add(build(sets, runs, fontSize,
                        segment, shadow, shadow ? spec.offsetX : 0.0F,
                        shadow ? spec.offsetY : 0.0F));
            }
            pieces.add(new InlineRasterTextRenderResult(inline.content(), fontSize,
                    inlineColor(text, inline.start(), baseArgb, shadow, spec), shadow));
            cursor = inline.end();
        }
        if (cursor < text.plainText().length()) {
            StructuredText segment = text.slice(cursor, text.plainText().length());
            List<FormattedRun> runs = structuredRuns(segment, baseArgb, shadow, spec);
            FontSet[] sets = resolveFontSets(runs, fontSize, rasterScale);
            pieces.add(build(sets, runs, fontSize,
                    segment, shadow, shadow ? spec.offsetX : 0.0F,
                    shadow ? spec.offsetY : 0.0F));
        }
        return CompositeTextRenderResult.of(pieces);
    }

    private int inlineColor(StructuredText text, int index, int baseArgb, boolean shadow,
                            ShadowRenderSpec shadowSpec) {
        TextStyle style = text.styleAt(index);
        int color = style.hasColorOverride()
                ? (normalizeAlpha(baseArgb) & 0xFF000000) | style.rgb() : normalizeAlpha(baseArgb);
        if (!shadow) return color;
        ShadowRenderSpec spec = shadowSpec == null ? ShadowRenderSpec.fromConfig() : shadowSpec;
        return ShadowColorPolicy.modernColor(color, spec.color, spec.colorMode,
                spec.colorOverrides, legacyColorCodes, spec.coloredRatio, spec.coloredFunction);
    }

    private List<FormattedRun> structuredRuns(StructuredText text, int baseArgb, boolean shadow,
                                              ShadowRenderSpec shadowSpec) {
        List<FormattedRun> result = new ArrayList<>();
        int base = normalizeAlpha(baseArgb);
        ShadowRenderSpec spec = shadowSpec == null ? ShadowRenderSpec.fromConfig() : shadowSpec;
        for (StyledSpan span : text.styles()) {
            if (span.end() <= span.start()) continue;
            TextStyle style = span.style();
            int color = style.hasColorOverride()
                    ? (base & 0xFF000000) | style.rgb() : base;
            if (shadow) {
                color = ShadowColorPolicy.modernColor(color, spec.color, spec.colorMode,
                        spec.colorOverrides, legacyColorCodes,
                        spec.coloredRatio, spec.coloredFunction);
            }
            result.add(new FormattedRun(text.plainText().substring(span.start(), span.end()),
                    color, style.bold(), style.italic(), style.underline(),
                    style.strikethrough(), style.obfuscated()));
        }
        return result;
    }

    private static float[] layoutPositions(FontSet set, String text) {
        return set.layoutPositions(text, false);
    }

    private static int normalizeAlpha(int argb) {
        return (argb & 0xFC000000) == 0 ? argb | 0xFF000000 : argb;
    }

    private static float currentRasterScale() {
        return Math.max(1.0F,
                FontRenderTuning.rasterScale(NeofontrenderConfig.fontOversample()));
    }

    @Override
    public synchronized void close() {
        for (FontSet set : fontSets.values()) set.close();
        fontSets.clear();
        clearComposedShadows();
    }

    private record ShadowKey(List<FormattedRun> runs, float size, float scale, float sizeRatio, int profile) {}

    private record ComposedShadow(AwtShadowComposition.Raster raster, float advance, float scale)
            implements TextRenderResult {
        private int pixels() { return raster.image().width() * raster.image().height(); }
        @Override public float visualLeft() { return raster.x() / scale; }
        @Override public float visualTop() { return raster.y() / scale; }
        @Override public float visualRight() { return (raster.x() + raster.image().width()) / scale; }
        @Override public float visualBottom() { return (raster.y() + raster.image().height()) / scale; }

        @Override
        public void draw(float x, float y, float alpha) {
            GlStateManager.enableTexture2D();
            ResourceLocation texture = InlineRasterTextRenderResult.textureForRaster(raster.image());
            Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
            FontRenderTuning.applyBoundTextureFilter(scale, false);
            try (StraightAlphaBlendState blend = new StraightAlphaBlendState();
                 FontRenderPipeline.State state = FontRenderPipeline.begin(scale, false);
                 OptionalGlProgramBinding.ExternalProgramScope ignored = state.preserveExternalProgram()) {
                float left = x + visualLeft(), right = x + visualRight();
                float top = y + visualTop(), bottom = y + visualBottom();
                Tessellator tessellator = Tessellator.getInstance();
                BufferBuilder buffer = tessellator.getBuffer();
                buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
                buffer.pos(left, top, 0).tex(0, 0).color(1, 1, 1, alpha).endVertex();
                buffer.pos(left, bottom, 0).tex(0, 1).color(1, 1, 1, alpha).endVertex();
                buffer.pos(right, bottom, 0).tex(1, 1).color(1, 1, 1, alpha).endVertex();
                buffer.pos(right, top, 0).tex(1, 0).color(1, 1, 1, alpha).endVertex();
                tessellator.draw();
            }
        }
    }

    private static final class AwtRenderedText implements TextRenderResult {
        private final FontSet[] fontSets;
        private final List<GlyphDraw> glyphs;
        private final List<EffectDraw> effects;
        private final float advance;
        private final float visualLeft;
        private final float visualRight;
        private final float visualTop;
        private final float visualBottom;
        private final boolean batchSafe;

        private AwtRenderedText(FontSet[] fontSets, List<GlyphDraw> glyphs,
                                List<EffectDraw> effects, float advance,
                                float visualLeft, float visualRight,
                                float visualTop, float visualBottom) {
            this.fontSets = fontSets;
            this.glyphs = glyphs;
            this.effects = effects;
            this.advance = advance;
            this.visualLeft = visualLeft;
            this.visualRight = visualRight;
            this.visualTop = visualTop;
            this.visualBottom = visualBottom;
            this.batchSafe = isBatchSafe(glyphs, effects);
        }

        @Override public float advance() { return advance; }
        @Override public float visualLeft() { return visualLeft; }
        @Override public float visualRight() { return visualRight; }
        @Override public float visualTop() { return visualTop; }
        @Override public float visualBottom() { return visualBottom; }

        @Override
        public void draw(float x, float y, float alpha) {
            for (FontSet set : fontSets) {
                set.flushAtlas();
            }
            Minecraft mc = Minecraft.getMinecraft();
            GlStateManager.enableTexture2D();
            TextRunBatcher batcher = FontBatchingPolicy.useAwtBatching(glyphs.size(), batchSafe)
                    ? new TextRunBatcher(glyphs.size()) : null;
            try (StraightAlphaBlendState ignored = new StraightAlphaBlendState()) {
                for (GlyphDraw draw : glyphs) {
                    BakedGlyph glyph = draw.glyph;
                    if (draw.obfuscatedSet != null) {
                        long frame = TextAnimationFrame.current();
                        long instanceSeed = TextAnimationFrame.currentInstanceId() * 0xBF58476D1CE4E5B9L;
                        BakedGlyph random = draw.obfuscatedSet.getRandomGlyph(draw.obfuscatedAdvance,
                                frame * 0x9E3779B97F4A7C15L
                                        ^ Float.floatToIntBits(draw.x) * 0xC2B2AE3D27D4EB4FL
                                        ^ instanceSeed);
                        if (random != null) glyph = random;
                    }
                    if (batcher == null) {
                        mc.getTextureManager().bindTexture(glyph.getTextureLocation());
                    }
                    TextAnimationSampler.Sample animation = draw.animation;
                    for (TextAnimationSampler.Sample layer : animation.layers()) {
                        if (!layer.visible || layer.alpha == 0.0F) continue;
                        float drawX = x + draw.x + (float) layer.x;
                        float drawY = y + (float) layer.y;
                        float red = (layer.argb >> 16 & 255) / 255.0F;
                        float green = (layer.argb >> 8 & 255) / 255.0F;
                        float blue = (layer.argb & 255) / 255.0F;
                        boolean fractional = layer.x != 0.0 || layer.y != 0.0;
                        try (FontRenderTuning.FractionalPositionScope fractionalScope = fractional
                                ? FontRenderTuning.allowFractionalPosition() : null) {
                            if (batcher != null) {
                                appendAnimatedGlyph(batcher, glyph, draw, drawX, drawY,
                                        red, green, blue, alpha * layer.alpha, layer, animation);
                            } else {
                                renderGlyph(glyph, draw, drawX, drawY, red, green, blue,
                                        alpha * layer.alpha, layer, layer.maskTop, layer.maskBottom);
                                if (!TextAnimationFrame.neonOverdrawSuppressed()) {
                                    for (TextAnimationSampler.Glow glow : animation.glows()) {
                                        if (glow.passes <= 0 || glow.alphaMultiplier <= 0.0F) continue;
                                        for (int pass = 0; pass < glow.passes; pass++) {
                                            double angle = Math.PI * 2.0 * pass / glow.passes;
                                            renderGlyph(glyph, draw,
                                                    drawX + (float) Math.cos(angle) * glow.radius,
                                                    drawY + (float) Math.sin(angle) * glow.radius,
                                                    red, green, blue,
                                                    alpha * layer.alpha * glow.alphaMultiplier, layer,
                                                    0.0F, 0.0F);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (batcher != null) batcher.flush();
                for (EffectDraw effect : effects) {
                    drawSolidQuad(x + effect.left, y + effect.top, x + effect.right,
                            y + effect.bottom, effect.argb, alpha * effect.alpha);
                }
            }
        }

        private static boolean isBatchSafe(List<GlyphDraw> glyphs, List<EffectDraw> effects) {
            for (GlyphDraw draw : glyphs) {
                TextAnimationSampler.Sample animation = draw.animation;
                if (!animation.glows().isEmpty() || animation.layers().size() > 1) return false;
                for (TextAnimationSampler.Sample layer : animation.layers()) {
                    if (layer.rotation != 0.0 || layer.pendulumRotation != 0.0
                            || layer.scale != 1.0F || layer.x != 0.0 || layer.y != 0.0
                            || layer.maskTop != 0.0F || layer.maskBottom != 0.0F) return false;
                }
            }
            return effects.isEmpty();
        }

        private static void appendAnimatedGlyph(TextRunBatcher batcher, BakedGlyph glyph,
                                                GlyphDraw draw, float x, float y,
                                                float red, float green, float blue, float alpha,
                                                TextAnimationSampler.Sample layer,
                                                TextAnimationSampler.Sample animation) {
            double radians = layer.rotation != 0.0 ? layer.rotation : layer.pendulumRotation;
            boolean transformed = radians != 0.0 || layer.scale != 1.0F;
            float pivotX = transformed ? draw.obfuscatedAdvance * 0.5F : 0.0F;
            float pivotY = transformed && layer.rotation != 0.0 ? draw.lineHeight * 0.5F : 0.0F;
            float originX = transformed ? x + pivotX : 0.0F;
            float originY = transformed ? y + pivotY : 0.0F;
            float localX = transformed ? -pivotX : x;
            float localY = transformed ? -pivotY : y;

            appendGlyphQuad(batcher, glyph, localX, localY,
                    originX, originY, radians, layer.scale,
                    red, green, blue, alpha, layer.maskTop, layer.maskBottom);

            if (TextAnimationFrame.neonOverdrawSuppressed()) return;
            for (TextAnimationSampler.Glow glow : animation.glows()) {
                if (glow.passes <= 0 || glow.alphaMultiplier <= 0.0F) continue;
                for (int pass = 0; pass < glow.passes; pass++) {
                    double angle = Math.PI * 2.0 * pass / glow.passes;
                    float glowX = x + (float) Math.cos(angle) * glow.radius;
                    float glowY = y + (float) Math.sin(angle) * glow.radius;
                    // renderGlyph() translates to the glow position plus the same pivot and
                    // renders at -pivot. Keep that matrix order here; including glowX/glowY in
                    // the local coordinates would apply the offset twice after rotation.
                    float glowLocalX = transformed ? -pivotX : glowX;
                    float glowLocalY = transformed ? -pivotY : glowY;
                    float glowOriginX = transformed ? glowX + pivotX : 0.0F;
                    float glowOriginY = transformed ? glowY + pivotY : 0.0F;
                    float glowAlpha = alpha * glow.alphaMultiplier;
                    appendGlyphQuad(batcher, glyph, glowLocalX, glowLocalY,
                            glowOriginX, glowOriginY, radians, layer.scale,
                            red, green, blue, glowAlpha, 0.0F, 0.0F);
                }
            }
        }

        private static void appendGlyphQuad(TextRunBatcher batcher, BakedGlyph glyph,
                                            float x, float y,
                                            float originX, float originY, double radians,
                                            float scale, float red, float green, float blue,
                                            float alpha, float maskTop, float maskBottom) {
            float left = FontRenderTuning.alignToPixel(x + glyph.getLeft());
            float right = FontRenderTuning.alignToPixel(x + glyph.getRight());
            float topBase = FontRenderTuning.alignToPixel(y + glyph.getUp());
            float bottom = FontRenderTuning.alignToPixel(y + glyph.getDown());
            float top = topBase;
            float clippedTop = Math.clamp(maskTop, 0.0F, 1.0F);
            float clippedBottom = Math.clamp(maskBottom, 0.0F, 1.0F);
            float v0 = glyph.getV0() + (glyph.getV1() - glyph.getV0()) * clippedTop;
            float v1 = glyph.getV1() - (glyph.getV1() - glyph.getV0()) * clippedBottom;
            top += (bottom - top) * clippedTop;
            bottom -= (bottom - topBase) * clippedBottom;
            if (bottom <= top || v1 <= v0) return;
            double cosine = Math.cos(radians) * scale;
            double sine = Math.sin(radians) * scale;
            float x0 = left;
            float y0 = top;
            float x1 = left;
            float y1 = bottom;
            float x2 = right;
            float y2 = bottom;
            float x3 = right;
            float y3 = top;
            float tx0 = originX + (float) (x0 * cosine - y0 * sine);
            float ty0 = originY + (float) (x0 * sine + y0 * cosine);
            float tx1 = originX + (float) (x1 * cosine - y1 * sine);
            float ty1 = originY + (float) (x1 * sine + y1 * cosine);
            float tx2 = originX + (float) (x2 * cosine - y2 * sine);
            float ty2 = originY + (float) (x2 * sine + y2 * cosine);
            float tx3 = originX + (float) (x3 * cosine - y3 * sine);
            float ty3 = originY + (float) (x3 * sine + y3 * cosine);
            batcher.addQuad(glyph.getTextureLocation(), glyph.getRasterScale(),
                    tx0, ty0, tx1, ty1, tx2, ty2, tx3, ty3,
                    glyph.getU0(), v0, glyph.getU0(), v1,
                    glyph.getU1(), v1, glyph.getU1(), v0,
                    red, green, blue, alpha);
        }

        private static void renderGlyph(BakedGlyph glyph, GlyphDraw draw, float x, float y,
                                        float red, float green, float blue, float alpha,
                                        TextAnimationSampler.Sample animation,
                                        float maskTop, float maskBottom) {
            double radians = animation.rotation != 0.0
                    ? animation.rotation : animation.pendulumRotation;
            if (radians != 0.0 || animation.scale != 1.0F) {
                float pivotX = draw.obfuscatedAdvance * 0.5F;
                float pivotY = animation.rotation != 0.0 ? draw.lineHeight * 0.5F : 0.0F;
                GlStateManager.pushMatrix();
                GlStateManager.translate(x + pivotX, y + pivotY, 0.0F);
                GlStateManager.rotate((float) Math.toDegrees(radians), 0.0F, 0.0F, 1.0F);
                GlStateManager.scale(animation.scale, animation.scale, 1.0F);
                glyph.renderClipped(false, -pivotX, -pivotY, red, green, blue, alpha,
                        maskTop, maskBottom);
                GlStateManager.popMatrix();
            } else {
                glyph.renderClipped(false, x, y, red, green, blue, alpha,
                        maskTop, maskBottom);
            }
        }
    }

    private static final class StraightAlphaBlendState implements AutoCloseable {
        private final boolean blendEnabled = GL11.glIsEnabled(GL11.GL_BLEND);
        private final boolean alphaTestEnabled = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        private final int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        private final int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        private final int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        private final int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);

        private StraightAlphaBlendState() {
            GlStateManager.disableAlpha();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    FramebufferAlphaBlend.SOURCE_FACTOR, FramebufferAlphaBlend.DESTINATION_FACTOR);
        }

        @Override
        public void close() {
            GlStateManager.tryBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (!blendEnabled) GlStateManager.disableBlend();
            if (alphaTestEnabled) GlStateManager.enableAlpha();
            else GlStateManager.disableAlpha();
        }
    }

    private static void drawSolidQuad(float left, float top, float right, float bottom,
                                      int argb, float alpha) {
        BufferBuilder buffer =
                Tessellator.getInstance().getBuffer();
        GlStateManager.disableTexture2D();
        buffer.begin(7, DefaultVertexFormats.POSITION_COLOR);
        float red = (argb >> 16 & 255) / 255.0F;
        float green = (argb >> 8 & 255) / 255.0F;
        float blue = (argb & 255) / 255.0F;
        buffer.pos(right, top, 0).color(red, green, blue, alpha).endVertex();
        buffer.pos(left, top, 0).color(red, green, blue, alpha).endVertex();
        buffer.pos(left, bottom, 0).color(red, green, blue, alpha).endVertex();
        buffer.pos(right, bottom, 0).color(red, green, blue, alpha).endVertex();
        Tessellator.getInstance().draw();
        GlStateManager.enableTexture2D();
    }

    private static final class GlyphDraw {
        private final BakedGlyph glyph;
        private final float x;
        private final int argb;
        private final FontSet obfuscatedSet;
        private final float obfuscatedAdvance;
        private final float lineHeight;
        private final TextAnimationSampler.Sample animation;

        private GlyphDraw(BakedGlyph glyph, float x, int argb,
                          FontSet obfuscatedSet, float obfuscatedAdvance,
                          float lineHeight, TextAnimationSampler.Sample animation) {
            this.glyph = glyph;
            this.x = x;
            this.argb = argb;
            this.obfuscatedSet = obfuscatedSet;
            this.obfuscatedAdvance = obfuscatedAdvance;
            this.lineHeight = lineHeight;
            this.animation = animation == null ? new TextAnimationSampler.Sample(argb) : animation;
        }
    }

    private static final class EffectDraw {
        private final float left;
        private final float top;
        private final float right;
        private final float bottom;
        private final int argb;
        private final float alpha;

        private EffectDraw(float left, float top, float right, float bottom, int argb) {
            this(left, top, right, bottom, argb, 1.0F);
        }

        private EffectDraw(float left, float top, float right, float bottom, int argb,
                           float alpha) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.argb = argb;
            this.alpha = alpha;
        }
    }

    private record FormattedRun(String text, int argb, boolean bold, boolean italic,
                                boolean underline, boolean strikethrough, boolean obfuscated) {}

    private static final class SizeKey {
        private final int size;
        private final int rasterScale;
        private final int styleMask;

        private SizeKey(float size, float rasterScale, int styleMask) {
            this.size = Float.floatToIntBits(size);
            this.rasterScale = Float.floatToIntBits(rasterScale);
            this.styleMask = styleMask;
        }

        @Override
        public boolean equals(Object object) {
            if (!(object instanceof SizeKey)) return false;
            SizeKey other = (SizeKey) object;
            return size == other.size && rasterScale == other.rasterScale && styleMask == other.styleMask;
        }

        @Override
        public int hashCode() {
            int hash = 31 * size + rasterScale;
            return 31 * hash + styleMask;
        }
    }

}
