package neofontrender.api.text;

import neofontrender.core.font.backend.TextRenderResult;
import neofontrender.core.font.cosmic.CosmicTextRenderer;
import neofontrender.text.animation.TextAnimationFrame;

import java.util.function.Supplier;

/**
 * Draw-ready native-size text produced by {@link ModernTextApi}.
 *
 * <p>Layouts are owned by NFR's renderer caches and must not be closed by callers. Obtain a new
 * layout after a resource reload or font-setting change.</p>
 */
public final class ModernTextLayout {
    static final ModernTextLayout EMPTY = new ModernTextLayout(TextRenderResult.EMPTY, 1.0F);

    private volatile TextRenderResult result;
    private Supplier<TextRenderResult> deferredResult;
    private final float alpha;
    private final Supplier<TextRenderResult> dynamicResult;

    ModernTextLayout(TextRenderResult result, float alpha) {
        this(result, alpha, null);
    }

    private ModernTextLayout(TextRenderResult result, float alpha,
                             Supplier<TextRenderResult> dynamicResult) {
        this(result == null ? TextRenderResult.EMPTY : result, alpha, dynamicResult, null);
    }

    private ModernTextLayout(TextRenderResult result, float alpha,
                             Supplier<TextRenderResult> dynamicResult, Supplier<TextRenderResult> deferredResult) {
        this.result = result;
        this.deferredResult = deferredResult;
        this.alpha = Math.max(0.0F, Math.min(1.0F, alpha));
        this.dynamicResult = dynamicResult;
    }

    /** Builds a layout around a post-processed draw result. */
    public static ModernTextLayout fromPostProcessResult(TextRenderResult result, float alpha) {
        return new ModernTextLayout(result, alpha);
    }

    /** Supplies the foreground only if a post-processor or the final layout needs it. */
    public static ModernTextLayout fromDeferredPostProcessResult(Supplier<TextRenderResult> result, float alpha) {
        return new ModernTextLayout(null, alpha, null, java.util.Objects.requireNonNull(result, "result"));
    }

    /**
     * Creates a layout whose geometry is retained but whose animated draw result is rebuilt at
     * draw time. This keeps retained public API layouts in sync with time-based effects.
     */
    public static ModernTextLayout withDynamicResult(ModernTextLayout initial,
                                                     Supplier<TextRenderResult> supplier) {
        if (initial == null || supplier == null) return initial;
        return new ModernTextLayout(initial.resultForPostProcess(), initial.alpha, supplier);
    }

    /** Internal bridge for post-processors that need to wrap the draw result. */
    public TextRenderResult resultForPostProcess() {
        TextRenderResult resolved = result;
        return resolved == null ? resolveForeground() : resolved;
    }

    private synchronized TextRenderResult resolveForeground() {
        if (result == null) {
            TextRenderResult resolved = deferredResult.get();
            result = resolved == null ? TextRenderResult.EMPTY : resolved;
            deferredResult = null;
        }
        return result;
    }

    /** Preserves the caller alpha when a post-processor replaces the result wrapper. */
    public float alphaForPostProcess() {
        return alpha;
    }

    public float advance() {
        return resultForPostProcess().advance();
    }

    public float visualLeft() {
        return resultForPostProcess().visualLeft();
    }

    public float visualRight() {
        return resultForPostProcess().visualRight();
    }

    public float visualTop() {
        return resultForPostProcess().visualTop();
    }

    public float visualBottom() {
        return resultForPostProcess().visualBottom();
    }

    public void draw(float x, float y) {
        try (TextAnimationFrame.Scope ignored = TextAnimationFrame.openCurrent()) {
            TextRenderResult current = dynamicResult == null ? resultForPostProcess() : dynamicResult.get();
            if (current != null) current.draw(x, y, alpha);
        }
    }

    public boolean appendCosmicOverlay(float x, float y) {
        return dynamicResult == null
                && CosmicTextRenderer.appendRgbaOverlay(resultForPostProcess(), x, y, alpha);
    }

    public void draw(float x, float y, float opacity) {
        try (TextAnimationFrame.Scope ignored = TextAnimationFrame.openCurrent()) {
            TextRenderResult current = dynamicResult == null ? resultForPostProcess() : dynamicResult.get();
            if (current != null) {
                current.draw(x, y, alpha * Math.max(0.0F, Math.min(1.0F, opacity)));
            }
        }
    }
}
