package neofontrender.core.font.awt;

import neofontrender.build.BuildFeatures;
import neofontrender.core.config.NeofontrenderConfig;
import neofontrender.core.font.awt.providers.AwtTtfGlyphProvider;
import neofontrender.core.font.compat.VanillaAsciiSheet;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * A collection of {@link GlyphProvider}s that together form a single font.
 * Caches {@link GlyphInfo} and {@link BakedGlyph} on demand with LRU eviction.
 *
 * <p>Equivalent to 1.20.1 {@code net.minecraft.client.gui.font.FontSet}.</p>
 */
public class FontSet implements AutoCloseable {

    private static final Random RANDOM = new Random();
    private static final String OBFUSCATED_CANDIDATES = VanillaAsciiSheet.obfuscationGlyphs();
    private static final int MAX_BAKED_GLYPHS = 4096;
    private static final int MAX_GLYPH_INFOS = 4096;

    private final List<GlyphProvider> providers;
    private final FontTexture atlas;
    private final AwtTtfGlyphProvider layoutProvider;
    private final List<AwtTtfGlyphProvider> layoutProviders = new ArrayList<>();
    private final int maxBakedGlyphs;
    private final int maxGlyphInfos;
    private final Map<Integer, GlyphInfo> glyphInfos;
    private final Map<Integer, BakedGlyph> bakedGlyphs;
    private final Map<Integer, List<Integer>> glyphsByWidth = new HashMap<>();
    private final List<Integer> validObfuscationGlyphs = new ArrayList<>();
    private long glyphInfoHits;
    private long glyphInfoMisses;
    private long bakedGlyphHits;
    private long bakedGlyphMisses;

    public FontSet(List<GlyphProvider> providers, FontTexture atlas) {
        this(providers, atlas, MAX_BAKED_GLYPHS, MAX_GLYPH_INFOS, true);
    }

    /**
     * Creates a font set with caller-controlled cache limits.  The lightweight fallback atlas
     * does not need obfuscation width buckets, so it can also skip the eager provider scan and
     * keep all glyph discovery lazy.
     */
    public FontSet(List<GlyphProvider> providers, FontTexture atlas,
                   int maxBakedGlyphs, int maxGlyphInfos, boolean buildWidthBuckets) {
        this.providers = providers;
        this.atlas = atlas;
        this.maxBakedGlyphs = Math.max(1, maxBakedGlyphs);
        this.maxGlyphInfos = Math.max(1, maxGlyphInfos);
        this.glyphInfos = new LinkedHashMap<Integer, GlyphInfo>(64, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Integer, GlyphInfo> eldest) {
                return size() > FontSet.this.maxGlyphInfos;
            }
        };
        this.bakedGlyphs = new LinkedHashMap<Integer, BakedGlyph>(64, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Integer, BakedGlyph> eldest) {
                return size() > FontSet.this.maxBakedGlyphs;
            }
        };
        AwtTtfGlyphProvider awtProvider = null;
        for (GlyphProvider provider : providers) {
            if (provider instanceof AwtTtfGlyphProvider) {
                layoutProviders.add((AwtTtfGlyphProvider) provider);
                if (awtProvider == null) awtProvider = (AwtTtfGlyphProvider) provider;
            }
        }
        this.layoutProvider = awtProvider;

        if (buildWidthBuckets) {
            Set<Integer> seen = new HashSet<>();
            for (GlyphProvider provider : providers) {
                for (int cp : provider.getSupportedGlyphs()) {
                    if (seen.add(cp) && cp != ' ') {
                        addGlyphWidthBucket(cp, provider.getGlyph(cp));
                    }
                }
            }
            for (int i = 0; i < OBFUSCATED_CANDIDATES.length(); ) {
                int cp = OBFUSCATED_CANDIDATES.codePointAt(i);
                GlyphInfo info = getGlyphInfo(cp);
                if (info != null && !Character.isWhitespace(cp)) {
                    validObfuscationGlyphs.add(cp);
                    if (seen.add(cp)) {
                        addGlyphWidthBucket(cp, info);
                    }
                }
                i += Character.charCount(cp);
            }
        }
    }

    public float[] layoutPositions(String text, boolean bold) {
        if (layoutProvider != null && layoutProvider.canDisplayText(text)) {
            return layoutProvider.layoutPositions(text, bold);
        }
        float[] positions = new float[text.length() + 1];
        float advance = 0.0F;
        int runStart = 0;
        while (runStart < text.length()) {
            int firstCodePoint = text.codePointAt(runStart);
            AwtTtfGlyphProvider provider = layoutProvider(firstCodePoint);
            int runEnd = runStart + Character.charCount(firstCodePoint);
            while (runEnd < text.length() && layoutProvider(text.codePointAt(runEnd)) == provider) {
                runEnd += Character.charCount(text.codePointAt(runEnd));
            }

            if (provider != null) {
                float[] runPositions = provider.layoutPositions(text.substring(runStart, runEnd), bold);
                for (int index = 1; index < runPositions.length; index++) {
                    positions[runStart + index] = advance + runPositions[index];
                }
                advance += runPositions[runPositions.length - 1];
            } else {
                for (int index = runStart; index < runEnd; ) {
                    int codePoint = text.codePointAt(index);
                    GlyphInfo info = getGlyphInfo(codePoint);
                    advance += info == null ? 0.0F : info.getAdvance(bold);
                    int next = index + Character.charCount(codePoint);
                    for (int position = index + 1; position <= next; position++) {
                        positions[position] = advance;
                    }
                    index = next;
                }
            }
            runStart = runEnd;
        }
        return positions;
    }

    @Nullable
    private AwtTtfGlyphProvider layoutProvider(int codePoint) {
        for (AwtTtfGlyphProvider provider : layoutProviders) {
            if (provider.canDisplay(codePoint)) return provider;
        }
        return null;
    }

    private void addGlyphWidthBucket(int codePoint, @Nullable GlyphInfo info) {
        if (info == null || codePoint == ' ') {
            return;
        }
        int w = (int) Math.ceil(info.getAdvance(false));
        glyphsByWidth.computeIfAbsent(w, k -> new ArrayList<>()).add(codePoint);
    }

    public GlyphInfo getGlyphInfo(int codePoint) {
        GlyphInfo cached = glyphInfos.get(codePoint);
        if (cached != null || glyphInfos.containsKey(codePoint)) {
            if (BuildFeatures.RENDER_STATS) glyphInfoHits++;
            return cached;
        }
        if (BuildFeatures.RENDER_STATS) glyphInfoMisses++;
        GlyphInfo loaded = findGlyphInfo(codePoint);
        glyphInfos.put(codePoint, loaded);
        return loaded;
    }

    private GlyphInfo findGlyphInfo(int codePoint) {
        for (GlyphProvider provider : providers) {
            GlyphInfo info = provider.getGlyph(codePoint);
            if (info != null) {
                return info;
            }
        }
        return null;
    }

    @Nullable
    public BakedGlyph getGlyph(int codePoint) {
        BakedGlyph cached = bakedGlyphs.get(codePoint);
        if (cached != null || bakedGlyphs.containsKey(codePoint)) {
            if (BuildFeatures.RENDER_STATS) bakedGlyphHits++;
            return cached;
        }
        if (BuildFeatures.RENDER_STATS) bakedGlyphMisses++;
        GlyphInfo info = getGlyphInfo(codePoint);
        if (info == null) {
            bakedGlyphs.put(codePoint, null);
            return null;
        }
        // Create a lazy proxy that defers baking until first render
        BakedGlyph lazy = new LazyBakedGlyph(info, atlas, this, codePoint);
        bakedGlyphs.put(codePoint, lazy);
        return lazy;
    }

    /**
     * Replace a glyph in the cache. Used by {@link LazyBakedGlyph} after baking.
     */
    void replaceGlyph(int codePoint, BakedGlyph baked) {
        bakedGlyphs.put(codePoint, baked);
    }

    /**
     * Flush any pending GPU uploads for this font set's atlas.
     * Should be called before rendering to ensure all recently baked glyphs are visible.
     */
    public void flushAtlas() {
        atlas.flushIfDirty();
    }

    java.awt.image.BufferedImage glyphRaster(BakedGlyph glyph, int rgb) {
        return atlas.glyphRaster(glyph, rgb);
    }

    /** Compares exact GlyphVector layout with the shaping-validated fixed-run path. */
    public synchronized BenchmarkResult benchmarkCharacterLayout(int iterations) {
        int count = Math.max(100, Math.min(20_000, iterations));
        String[] samples = new String[count];
        for (int i = 0; i < count; i++) {
            int a = 1000 + ((i * 37) % 9000);
            int b = 10 + ((i * 13) % 990);
            samples[i] = switch (i % 3) {
                case 0 -> "XYZ: " + a + " / " + b;
                case 1 -> "Block " + a + ": " + b + " ms";
                default -> "Pos " + a + ", " + b + ", " + (i % 64);
            };
        }
        boolean[] previousOptimization = new boolean[layoutProviders.size()];
        for (int i = 0; i < layoutProviders.size(); i++) {
            AwtTtfGlyphProvider provider = layoutProviders.get(i);
            previousOptimization[i] = provider.isFixedLayoutOptimization();
            provider.setFixedLayoutOptimization(false);
            provider.clearLayoutCaches();
        }
        float[] exact = new float[count];
        long started = System.nanoTime();
        for (int i = 0; i < count; i++) exact[i] = layoutPositions(samples[i], false)[samples[i].length()];
        long exactNanos = System.nanoTime() - started;

        for (AwtTtfGlyphProvider provider : layoutProviders) {
            provider.setFixedLayoutOptimization(true);
            provider.clearLayoutCaches();
        }
        float maxError = 0.0F;
        double totalError = 0.0;
        started = System.nanoTime();
        for (int i = 0; i < count; i++) {
            float measured = layoutPositions(samples[i], false)[samples[i].length()];
            float error = Math.abs(measured - exact[i]);
            maxError = Math.max(maxError, error);
            totalError += error;
        }
        long fixedNanos = System.nanoTime() - started;
        for (int i = 0; i < layoutProviders.size(); i++) {
            AwtTtfGlyphProvider provider = layoutProviders.get(i);
            provider.setFixedLayoutOptimization(previousOptimization[i]);
            provider.clearLayoutCaches();
        }
        return new BenchmarkResult(count, exactNanos, fixedNanos, maxError, totalError / count);
    }

    public static final class BenchmarkResult {
        public final int iterations;
        public final long exactNanos;
        public final long fixedNanos;
        public final float maxWidthError;
        public final double averageWidthError;

        private BenchmarkResult(int iterations, long exactNanos, long fixedNanos,
                                float maxWidthError, double averageWidthError) {
            this.iterations = iterations;
            this.exactNanos = exactNanos;
            this.fixedNanos = fixedNanos;
            this.maxWidthError = maxWidthError;
            this.averageWidthError = averageWidthError;
        }

        public double exactMillis() { return exactNanos / 1_000_000.0; }
        public double fixedMillis() { return fixedNanos / 1_000_000.0; }
        public double speedup() { return fixedNanos <= 0 ? 0.0 : (double) exactNanos / fixedNanos; }
    }

    public void prewarmBasicLatin() {
        for (int cp = 32; cp <= 126; cp++) {
            prewarmGlyph(cp);
        }
        for (int cp = 160; cp <= 255; cp++) {
            prewarmGlyph(cp);
        }
    }

    private void prewarmGlyph(int codePoint) {
        getGlyphInfo(codePoint);
        if (codePoint != ' ' && codePoint != 160) {
            // For prewarm, bake eagerly to avoid lazy overhead during first render
            GlyphInfo info = getGlyphInfo(codePoint);
            if (info != null) {
                BakedGlyph baked = info.bake(atlas);
                bakedGlyphs.put(codePoint, baked);
            }
        }
    }

    @Nullable
    private BakedGlyph bakeGlyph(int codePoint) {
        GlyphInfo info = getGlyphInfo(codePoint);
        if (info == null) {
            return null;
        }
        return info.bake(atlas);
    }

    @Nullable
    public BakedGlyph getRandomGlyph(float advance) {
        if (NeofontrenderConfig.relaxedObfuscation()) {
            if (!validObfuscationGlyphs.isEmpty()) {
                return getGlyph(validObfuscationGlyphs.get(RANDOM.nextInt(validObfuscationGlyphs.size())));
            }
            String glyphs = VanillaAsciiSheet.obfuscationGlyphs();
            return getGlyph(glyphs.charAt(RANDOM.nextInt(glyphs.length())));
        }
        List<Integer> bucket = resolveObfuscationBucket((int) Math.ceil(advance));
        if (bucket == null || bucket.isEmpty()) {
            return null;
        }
        int cp = bucket.get(RANDOM.nextInt(bucket.size()));
        return getGlyph(cp);
    }

    /** Deterministic variant used to keep foreground and shadow aligned in one animation frame. */
    @Nullable
    public BakedGlyph getRandomGlyph(float advance, long seed) {
        long h = seed;
        h ^= (h >>> 30);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 27);
        int mixed = (int) (h ^ (h >>> 32));
        if (NeofontrenderConfig.relaxedObfuscation()) {
            if (!validObfuscationGlyphs.isEmpty()) {
                return getGlyph(validObfuscationGlyphs.get(Math.floorMod(mixed, validObfuscationGlyphs.size())));
            }
            String glyphs = VanillaAsciiSheet.obfuscationGlyphs();
            return getGlyph(glyphs.charAt(Math.floorMod(mixed, glyphs.length())));
        }
        List<Integer> bucket = resolveObfuscationBucket((int) Math.ceil(advance));
        if (bucket == null || bucket.isEmpty()) return null;
        int cp = bucket.get(Math.floorMod(mixed, bucket.size()));
        return getGlyph(cp);
    }

    @Nullable
    private List<Integer> resolveObfuscationBucket(int width) {
        List<Integer> exact = glyphsByWidth.get(width);
        if (exact != null && exact.size() >= 4) {
            return exact;
        }
        List<Integer> combined = new ArrayList<>();
        if (exact != null) combined.addAll(exact);
        List<Integer> narrower = glyphsByWidth.get(width - 1);
        if (narrower != null) combined.addAll(narrower);
        List<Integer> wider = glyphsByWidth.get(width + 1);
        if (wider != null) combined.addAll(wider);
        if (!combined.isEmpty()) {
            return combined;
        }
        return findNearestGlyphBucket(width);
    }

    @Nullable
    private List<Integer> findNearestGlyphBucket(int width) {
        List<Integer> nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        for (Map.Entry<Integer, List<Integer>> entry : glyphsByWidth.entrySet()) {
            List<Integer> bucket = entry.getValue();
            if (bucket.isEmpty()) {
                continue;
            }
            int distance = Math.abs(entry.getKey() - width);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = bucket;
            }
        }
        return nearestDistance <= 2 ? nearest : null;
    }

    @Override
    public void close() {
        for (GlyphProvider provider : providers) {
            provider.close();
        }
        atlas.close();
        glyphInfos.clear();
        bakedGlyphs.clear();
        glyphsByWidth.clear();
    }

    public DebugState debugState() {
        int layoutSize = layoutProvider == null ? 0 : layoutProvider.layoutCacheSize();
        int layoutMax = layoutProvider == null ? 0 : layoutProvider.layoutCacheMax();
        long layoutHits = layoutProvider == null ? 0L : layoutProvider.layoutCacheHits();
        long layoutMisses = layoutProvider == null ? 0L : layoutProvider.layoutCacheMisses();
        long layoutEvictions = layoutProvider == null ? 0L : layoutProvider.layoutCacheEvictions();
        return new DebugState(
                glyphInfos.size(), bakedGlyphs.size(), glyphsByWidth.size(),
                glyphInfoHits, glyphInfoMisses, bakedGlyphHits, bakedGlyphMisses,
                layoutSize, layoutMax, layoutHits, layoutMisses, layoutEvictions);
    }

    public static final class DebugState {
        private final int glyphInfoCacheSize;
        private final int bakedGlyphCacheSize;
        private final int glyphWidthBuckets;
        private final long glyphInfoHits;
        private final long glyphInfoMisses;
        private final long bakedGlyphHits;
        private final long bakedGlyphMisses;
        private final int layoutCacheSize;
        private final int layoutCacheMax;
        private final long layoutCacheHits;
        private final long layoutCacheMisses;
        private final long layoutCacheEvictions;

        private DebugState(int glyphInfoCacheSize, int bakedGlyphCacheSize, int glyphWidthBuckets,
                           long glyphInfoHits, long glyphInfoMisses,
                           long bakedGlyphHits, long bakedGlyphMisses,
                           int layoutCacheSize, int layoutCacheMax,
                           long layoutCacheHits, long layoutCacheMisses, long layoutCacheEvictions) {
            this.glyphInfoCacheSize = glyphInfoCacheSize;
            this.bakedGlyphCacheSize = bakedGlyphCacheSize;
            this.glyphWidthBuckets = glyphWidthBuckets;
            this.glyphInfoHits = glyphInfoHits;
            this.glyphInfoMisses = glyphInfoMisses;
            this.bakedGlyphHits = bakedGlyphHits;
            this.bakedGlyphMisses = bakedGlyphMisses;
            this.layoutCacheSize = layoutCacheSize;
            this.layoutCacheMax = layoutCacheMax;
            this.layoutCacheHits = layoutCacheHits;
            this.layoutCacheMisses = layoutCacheMisses;
            this.layoutCacheEvictions = layoutCacheEvictions;
        }

        public int glyphInfoCacheSize() {
            return glyphInfoCacheSize;
        }

        public int bakedGlyphCacheSize() {
            return bakedGlyphCacheSize;
        }

        public int glyphWidthBuckets() {
            return glyphWidthBuckets;
        }

        public long glyphInfoHits() {
            return glyphInfoHits;
        }

        public long glyphInfoMisses() {
            return glyphInfoMisses;
        }

        public long bakedGlyphHits() {
            return bakedGlyphHits;
        }

        public long bakedGlyphMisses() {
            return bakedGlyphMisses;
        }

        public int layoutCacheSize() {
            return layoutCacheSize;
        }

        public int layoutCacheMax() {
            return layoutCacheMax;
        }

        public long layoutCacheHits() {
            return layoutCacheHits;
        }

        public long layoutCacheMisses() {
            return layoutCacheMisses;
        }

        public long layoutCacheEvictions() {
            return layoutCacheEvictions;
        }
    }
}
