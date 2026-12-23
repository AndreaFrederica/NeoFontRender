package neofontrender.core.font.linebreak;

import neofontrender.core.font.pipeline.LayoutText;
import neofontrender.core.font.pipeline.StructuredTextRuntime;
import neofontrender.core.font.pipeline.builtin.HexChatStructuredMiddleware;
import neofontrender.core.font.pipeline.builtin.TinkersAntiqueSyntaxProvider;
import neofontrender.text.StructuredText;
import net.minecraft.client.gui.FontRenderer;

import java.util.List;

/** Keeps decoded RGB colors stable when a legacy string API splits a paragraph. */
public final class FormattedColorWrapping {
    private FormattedColorWrapping() {}

    public static String prepare(String source) {
        if (!mayHaveExtendedColor(source)) return source;
        StructuredText parsed = StructuredTextRuntime.parse(source);
        // These protocols need their original source and route-owned geometry.
        if (!parsed.inlineSpans().isEmpty() || !parsed.effects().isEmpty()) return source;
        if (!parsed.appliedMiddlewareIds().contains(HexChatStructuredMiddleware.ID)
                && !parsed.appliedSyntaxProviderIds().contains(TinkersAntiqueSyntaxProvider.INSTANCE.id())) {
            return source;
        }
        LayoutText layout = LayoutText.fromStructured(parsed);
        return layout.formattedRange(0, layout.visibleText().length());
    }

    /** Returns null when this text should stay on its existing wrapping path. */
    public static List<String> wrap(FontRenderer font, String source, int width) {
        if (source == null || !ProtocolTextWrapper.enabled(ProtocolTextWrapper.Scope.TOOLTIP)) {
            return null;
        }
        if (prepare(source) == source) return null;
        // The wrapper rebuilds each line from the parsed state instead of slicing the raw
        // source, so a color token is never split and every line remains parseable.
        return ProtocolTextWrapper.wrap(font, source, width, true);
    }

    private static boolean mayHaveExtendedColor(String source) {
        if (source.indexOf('#') >= 0) return true;
        for (int i = 0; i < source.length(); i++) {
            if (TinkersAntiqueSyntaxProvider.isMarker(source.charAt(i))) return true;
        }
        return false;
    }
}
