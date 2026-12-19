package neofontrender.core.font.support;

import neofontrender.core.config.NeofontrenderConfig;

/**
 * Decides whether modern AWT text should submit ordinary glyphs through NFR's quad batcher.
 *
 * <p>The policy deliberately detects Actinium by optional class names.  NFR therefore keeps
 * compiling and running with the legacy per-glyph path when Actinium is absent, while the
 * {@code force} mode remains available for an apples-to-apples NFR batch benchmark.</p>
 */
public final class FontBatchingPolicy {
    private static final String ACTINIUM_STREAMING_DRAWER =
            "com.dhj.actinium.render.BufferBuilderStreamingDrawer";
    private static final String ANGELICA_STREAMING_DRAWER =
            "com.gtnewhorizons.angelica.glsm.streaming.TessellatorStreamingDrawer";
    /** Short draws are dominated by Actinium's fixed VAO/upload/state cost. */
    private static final int AUTO_MIN_GLYPHS = Math.max(1,
            Integer.getInteger("nfr.glyphBatchingMinGlyphs", 64));

    private static volatile Boolean actiniumStreamingAvailable;
    private static final ThreadLocal<String> BENCHMARK_OVERRIDE = new ThreadLocal<>();
    private static final ThreadLocal<String> STORAGE_OVERRIDE = new ThreadLocal<>();

    private FontBatchingPolicy() {
    }

    /** Returns whether the AWT renderer may use NFR's ordered quad batcher. */
    public static boolean useAwtBatching() {
        return useAwtBatching(Integer.MAX_VALUE, true);
    }

    /**
     * Selects batching for one prepared result. Auto mode is deliberately conservative: the
     * Actinium streaming drawer has a substantial per-draw setup cost, and transformed/clipped
     * animation layers must retain the old per-glyph ordering and state boundaries.
     */
    public static boolean useAwtBatching(int glyphCount, boolean batchSafe) {
        String mode = selectedMode();
        if ("off".equals(mode)) return false;
        if ("force".equals(mode)) return true;
        return batchSafe && glyphCount >= AUTO_MIN_GLYPHS && actiniumStreamingAvailable();
    }

    public static int autoMinGlyphs() { return AUTO_MIN_GLYPHS; }

    public static String batchBufferMode() {
        String override = STORAGE_OVERRIDE.get();
        return override == null ? NeofontrenderConfig.glyphBatchBufferMode() : override;
    }

    public static Scope overrideBatchBufferForBenchmark(String mode) {
        String normalized = "exact".equals(mode) || "fixed".equals(mode)
                ? mode : "adaptive";
        String previous = STORAGE_OVERRIDE.get();
        STORAGE_OVERRIDE.set(normalized);
        return new Scope(previous, true);
    }

    /** True when Actinium's generic streaming renderer is available without a hard dependency. */
    public static boolean actiniumStreamingAvailable() {
        if (ActiniumFontStreaming.isLinked()) return ActiniumFontStreaming.isEnabled();
        Boolean cached = actiniumStreamingAvailable;
        if (cached != null) return cached;
        boolean detected;
        try {
            ClassLoader loader = FontBatchingPolicy.class.getClassLoader();
            Class<?> drawer = Class.forName(ACTINIUM_STREAMING_DRAWER, false, loader);
            // Actinium owns the generic Tessellator interception, while Angelica supplies the
            // streaming implementation. Require both classes and honor Actinium's runtime
            // switch so auto mode never claims a persistent path that has been disabled.
            Class.forName(ANGELICA_STREAMING_DRAWER, false, loader);
            detected = isDrawerEnabled(drawer);
        } catch (Throwable ignored) {
            detected = false;
        }
        actiniumStreamingAvailable = detected;
        return detected;
    }

    private static boolean isDrawerEnabled(Class<?> drawer) {
        try {
            Object enabled = drawer.getMethod("isEnabled").invoke(null);
            return Boolean.TRUE.equals(enabled);
        } catch (NoSuchMethodException ignored) {
            // Older Actinium builds do not expose the probe; class presence is still a valid
            // compatibility signal for their Tessellator interception.
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Human-readable active path for diagnostics and benchmark reports. */
    public static String activePath() {
        if (!useAwtBatching()) return "legacy";
        return actiniumStreamingAvailable() ? "nfr-batch+actinium-stream" : "nfr-batch";
    }

    /** Temporarily selects a batching mode for a render-thread benchmark. */
    public static Scope overrideForBenchmark(String mode) {
        String normalized = "off".equals(mode) || "force".equals(mode) || "auto".equals(mode)
                ? mode : "auto";
        String previous = BENCHMARK_OVERRIDE.get();
        BENCHMARK_OVERRIDE.set(normalized);
        return new Scope(previous, false);
    }

    private static String selectedMode() {
        String override = BENCHMARK_OVERRIDE.get();
        return override == null ? NeofontrenderConfig.glyphBatchingMode() : override;
    }

    public static final class Scope implements AutoCloseable {
        private final String previous;
        private final boolean storage;
        private boolean closed;

        private Scope(String previous, boolean storage) {
            this.previous = previous;
            this.storage = storage;
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            ThreadLocal<String> target = storage ? STORAGE_OVERRIDE : BENCHMARK_OVERRIDE;
            if (previous == null) target.remove();
            else target.set(previous);
        }
    }
}
