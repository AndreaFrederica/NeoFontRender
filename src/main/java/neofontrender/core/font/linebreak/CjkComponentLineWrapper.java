package neofontrender.core.font.linebreak;

import neofontrender.api.text.route.TextRenderRouteApi;
import neofontrender.api.text.route.TextRenderRouteLayout;
import neofontrender.core.font.pipeline.LayoutText;
import neofontrender.core.font.support.ScopedFontRenderBypass;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiUtilRenderComponents;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;

import java.util.ArrayList;
import java.util.List;

/**
 * Component-preserving counterpart of FontRenderer's formatted-string wrapping.
 */
public final class CjkComponentLineWrapper {
    private CjkComponentLineWrapper() {
    }

    @FunctionalInterface
    public interface WidthMeasurer {
        int sizeToWidth(FontRenderer font, String text, int width);
    }

    public static List<ITextComponent> wrap(ITextComponent text, int maxWidth,
                                            FontRenderer font, boolean removeLeadingSpace,
                                            boolean forceTextColor) {
        return wrap(text, maxWidth, font, removeLeadingSpace, forceTextColor,
                (renderer, source, width) -> renderer.sizeStringToWidth(source, width));
    }

    public static List<ITextComponent> wrap(ITextComponent text, int maxWidth,
                                            FontRenderer font, boolean removeLeadingSpace,
                                            boolean forceTextColor, WidthMeasurer measurer) {
        int widthLimit = Math.max(1, maxWidth);
        List<ITextComponent> lines = new ArrayList<>();
        ITextComponent line = new TextComponentString("");
        int lineWidth = 0;

        for (ITextComponent source : text) {
            String formatted = GuiUtilRenderComponents.removeTextColorsIfConfigured(
                    source.getStyle().getFormattingCode() + source.getUnformattedComponentText(),
                    forceTextColor);
            // Resolve gradients before slicing; their colors belong to the original paragraph.
            LayoutText parsed = LayoutText.process(FormattedColorWrapping.prepare(formatted));
            String visible = parsed.visibleText();
            if (visible.isEmpty()) {
                if (!formatted.isEmpty()) line.appendSibling(copyWithText(source, formatted));
                continue;
            }
            int cursor = 0;
            int newline = visible.indexOf('\n');
            while (cursor < visible.length()) {
                int limit = newline < 0 ? visible.length() : newline;
                if (cursor == limit) {
                    lines.add(line);
                    line = new TextComponentString("");
                    lineWidth = 0;
                    cursor++;
                    newline = visible.indexOf('\n', cursor);
                    continue;
                }
                int available = widthLimit - lineWidth;
                if (lineWidth > 0 && available <= 0) {
                    lines.add(line);
                    line = new TextComponentString("");
                    lineWidth = 0;
                    continue;
                }
                // Grow only the candidate for this row. Never measure or parse its entire tail.
                int end = cursor;
                int step = 1;
                String candidate;
                int candidateWidth;
                do {
                    for (int count = 0; count < step && end < limit; count++) {
                        end += Character.charCount(visible.codePointAt(end));
                    }
                    candidate = range(parsed, cursor, end);
                    candidateWidth = font.getStringWidth(candidate);
                    step = Math.min(Integer.MAX_VALUE / 2, step) * 2;
                } while (candidateWidth <= available && end < limit);

                boolean softBreak = candidateWidth > available;
                if (softBreak) {
                    int rawCut = measurer.sizeToWidth(font, candidate, Math.max(1, available));
                    int rawStart = parsed.rawStartBoundary(cursor);
                    int prefixLength = candidate.length()
                        - (rawBoundary(parsed, end) - rawStart);
                    int absoluteCut = rawStart + Math.max(0, rawCut - prefixLength);
                    int low = cursor;
                    int high = end;
                    while (low < high) {
                        int middle = (low + high + 1) >>> 1;
                        if (parsed.rawStartBoundary(middle) <= absoluteCut) low = middle;
                        else high = middle - 1;
                    }
                    end = Math.max(cursor + Character.charCount(visible.codePointAt(cursor)), low);
                    if (end < visible.length() && Character.isLowSurrogate(visible.charAt(end))
                        && Character.isHighSurrogate(visible.charAt(end - 1))) end--;
                    candidate = range(parsed, cursor, end);
                    candidateWidth = font.getStringWidth(candidate);
                    if (lineWidth > 0 && candidateWidth > available) {
                        lines.add(line);
                        line = new TextComponentString("");
                        lineWidth = 0;
                        continue;
                    }
                }
                line.appendSibling(copyWithText(source, candidate));
                lineWidth += candidateWidth;
                cursor = end;
                if (softBreak) {
                    if (removeLeadingSpace && cursor < limit && visible.charAt(cursor) == ' ') cursor++;
                    lines.add(line);
                    line = new TextComponentString("");
                    lineWidth = 0;
                }
                // Consume the original mandatory break exactly once, after its final soft row.
                if (newline >= 0 && cursor == limit) {
                    if (!softBreak) lines.add(line);
                    line = new TextComponentString("");
                    lineWidth = 0;
                    cursor++;
                    newline = visible.indexOf('\n', cursor);
                }
            }
        }
        lines.add(line);
        return lines;
    }

    private static int rawBoundary(LayoutText text, int end) {
        return end == text.visibleText().length() ? text.rawText().length() : text.rawStartBoundary(end);
    }

    private static String range(LayoutText text, int start, int end) {
        // A single complete state replaces accumulated legacy prefixes. Keep raw protocol and
        // inline tokens inside the range instead of flattening them into plain text.
        return "\u00a7r" + text.formattedDisplay(start, "")
            + text.rawText().substring(text.rawStartBoundary(start), rawBoundary(text, end));
    }

    private static ITextComponent copyWithText(ITextComponent source, String text) {
        return new TextComponentString(text).setStyle(source.getStyle().createDeepCopy());
    }

    /**
     * Measures through the selected text route when the replacement font is active.
     * The vanilla call is retained only for an explicitly unhandled route; otherwise
     * calling FontRenderer.sizeStringToWidth here re-enters our own Mixin and causes
     * the wrapping/measurement recursion seen during startup.
     */
    public static int routeSizeToWidth(FontRenderer font, String text, int width) {
        TextRenderRouteLayout layout = TextRenderRouteApi.layout(font, text, 0xFFFFFFFF, false);
        if (layout.handled()) {
            return layout.sizeToWidth(Math.max(1, width), true);
        }
        return ScopedFontRenderBypass.call(
                () -> font.sizeStringToWidth(text, Math.max(1, width)));
    }
}
