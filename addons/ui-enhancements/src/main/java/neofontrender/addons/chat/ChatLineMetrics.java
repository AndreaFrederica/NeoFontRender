package neofontrender.addons.chat;

import neofontrender.api.text.TextVisualBounds;
import neofontrender.api.text.route.TextRenderRouteLayout;

/** Ink already includes the backend baseline, inline draw offset and requested shadow. */
public record ChatLineMetrics(int origin, int height) {
    public static ChatLineMetrics measure(TextRenderRouteLayout layout, int fontHeight) {
        return fit(fontHeight, layout.height(), layout.measureLayout().bounds());
    }

    static ChatLineMetrics fit(int fontHeight, float logicalHeight, TextVisualBounds ink) {
        int above = ink.isEmpty() ? 0 : Math.max(0, (int) Math.ceil(-ink.top));
        int bottom = Math.max(fontHeight, (int) Math.ceil(logicalHeight));
        if (!ink.isEmpty()) bottom = Math.max(bottom, (int) Math.ceil(ink.bottom));
        return new ChatLineMetrics(above, above + bottom);
    }

    public static int centeredOrigin(int boxHeight, int fontHeight, TextVisualBounds ink) {
        if (ink.isEmpty()) return Math.max(0, (boxHeight - fontHeight) / 2);
        return Math.round((boxHeight - ink.top - ink.bottom) * 0.5F);
    }
}
