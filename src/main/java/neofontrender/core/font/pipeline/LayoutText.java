package neofontrender.core.font.pipeline;

import neofontrender.core.font.pipeline.builtin.TinkersAntiqueSyntaxProvider;
import neofontrender.text.StructuredText;
import neofontrender.text.StyledSpan;
import neofontrender.text.TextStyle;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.TreeMap;

/**
 * A paragraph-layout view of formatted text.
 *
 * <p>Protocol markers and Minecraft formatting codes are removed from {@link #visibleText()},
 * while raw-string boundaries and the draw state at every visible position are retained. Layout
 * engines can therefore shape only visible glyphs and reconstruct independently drawn runs with
 * {@link #formattedDisplay(int, String)}.</p>
 */
public final class LayoutText {
    private final String rawText;
    private final String visibleText;
    private final int[] rawStarts;
    private final int[] rawEnds;
    private final int[] stateOffsets;
    private final State[] states;
    private final boolean transformed;
    private final boolean tinkersRgbEncoding;

    private LayoutText(String rawText, String visibleText, int[] rawStarts, int[] rawEnds,
                       TreeMap<Integer, State> stateChanges, boolean transformed,
                       boolean tinkersRgbEncoding) {
        this.rawText = rawText;
        this.visibleText = visibleText;
        this.rawStarts = rawStarts;
        this.rawEnds = rawEnds;
        this.stateOffsets = new int[stateChanges.size()];
        this.states = new State[stateChanges.size()];
        int index = 0;
        for (java.util.Map.Entry<Integer, State> entry : stateChanges.entrySet()) {
            stateOffsets[index] = entry.getKey();
            states[index++] = entry.getValue();
        }
        this.transformed = transformed;
        this.tinkersRgbEncoding = tinkersRgbEncoding;
    }

    public static LayoutText process(String rawText) {
        String raw = rawText == null ? "" : rawText;
        return fromStructured(StructuredTextRuntime.parse(raw));
    }

    public static LayoutText fromStructured(StructuredText structured) {
        Objects.requireNonNull(structured, "structured");
        int length = structured.plainText().length();
        int[] starts = new int[length + 1];
        int[] ends = new int[length + 1];
        for (int index = 0; index <= length; index++) {
            starts[index] = structured.sourceMap().sourceStart(index);
            ends[index] = structured.sourceMap().sourceEnd(index);
        }
        boolean transformed = !structured.sourceText().equals(structured.plainText())
                || !structured.inlineSpans().isEmpty() || !structured.effects().isEmpty();
        return new LayoutText(structured.sourceText(), structured.plainText(), starts, ends,
                drawStates(structured), transformed,
                TinkersAntiqueSyntaxProvider.INSTANCE.isEnabled());
    }

    public String rawText() { return rawText; }
    public String visibleText() { return visibleText; }
    public boolean transformed() { return transformed; }

    private static TreeMap<Integer, State> drawStates(StructuredText text) {
        TreeMap<Integer, State> states = new TreeMap<>();
        states.put(0, State.EMPTY);
        String plain = text.plainText();
        // Reverse overlays preserve StructuredText.styleAt's first-match precedence, including
        // gaps, overlapping spans and style boundaries inside a supplementary codepoint.
        for (int index = text.styles().size() - 1; index >= 0; index--) {
            StyledSpan span = text.styles().get(index);
            int start = codePointBoundary(plain, span.start());
            int end = codePointBoundary(plain, span.end());
            if (start >= end) continue;
            State following = states.floorEntry(end).getValue();
            states.subMap(start, true, end, false).clear();
            states.put(start, drawState(span.style()));
            states.put(end, following);
        }
        State previous = null;
        java.util.Iterator<java.util.Map.Entry<Integer, State>> iterator = states.entrySet().iterator();
        while (iterator.hasNext()) {
            State state = iterator.next().getValue();
            if (state.equals(previous)) iterator.remove();
            else previous = state;
        }
        // The end boundary has historically exposed the last visible character's draw state.
        states.put(plain.length(), plain.isEmpty() ? State.EMPTY
            : states.floorEntry(plain.length() - 1).getValue());
        return states;
    }

    public int rawStartBoundary(int visibleOffset) {
        return rawStarts[clamp(visibleOffset)];
    }

    public int rawEndBoundary(int visibleOffset) {
        return rawEnds[clamp(visibleOffset)];
    }

    private static int codePointBoundary(String plain, int offset) {
        int boundary = Math.max(0, Math.min(plain.length(), offset));
        if (boundary > 0 && boundary < plain.length()
            && Character.isHighSurrogate(plain.charAt(boundary - 1))
            && Character.isLowSurrogate(plain.charAt(boundary))) boundary++;
        return boundary;
    }

    private static State drawState(TextStyle style) {
        Character legacyColor = style.hasColorOverride()
            ? StructuredTextRuntime.legacyColorCode(style.rgb()) : null;
        return new State(legacyColor, style.hasColorOverride() && legacyColor == null, style.rgb(),
            style.obfuscated(), style.bold(), style.strikethrough(), style.underline(), style.italic());
    }

    /** False when the visible position carries no color or decoration of its own. */
    public boolean hasDrawState(int visibleOffset) {
        return !stateAt(visibleOffset).equals(State.EMPTY);
    }

    /** Prefixes an independently drawn layout run with its RGB and legacy formatting state. */
    public String formattedDisplay(int visibleStart, String displayText) {
        State state = stateAt(visibleStart);
        StringBuilder result = new StringBuilder(displayText.length() + 16);
        if (state.hasRgbOverride()) {
            appendRgbMarker(result, state.rgb());
        }
        return result.append(state.prefix())
                .append(Objects.requireNonNull(displayText, "displayText")).toString();
    }

    /** Stable cache discriminator for layout-visible text, source boundaries and draw states. */
    public int fingerprint() {
        int result = Objects.hash(visibleText, transformed, tinkersRgbEncoding);
        result = 31 * result + Arrays.hashCode(stateOffsets);
        result = 31 * result + Arrays.hashCode(states);
        result = 31 * result + Arrays.hashCode(rawStarts);
        return 31 * result + Arrays.hashCode(rawEnds);
    }

    private void appendRgbMarker(StringBuilder target, int rgb) {
        // Re-emitted runs must use a protocol that is currently enabled. Prefer the compact
        // TiC PUA form when its compatibility switch is on; otherwise the hex-chat switch is
        // necessarily the source of the RGB state. This keeps either feature independently
        // switchable and avoids inventing an always-active hidden protocol.
        if (tinkersRgbEncoding) {
            target.append((char) (TinkersAntiqueSyntaxProvider.MARKER_START
                            + ((rgb >>> 16) & 0xFF)))
                    .append((char) (TinkersAntiqueSyntaxProvider.MARKER_START
                            + ((rgb >>> 8) & 0xFF)))
                    .append((char) (TinkersAntiqueSyntaxProvider.MARKER_START
                            + (rgb & 0xFF)));
        } else {
            target.append(String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF));
        }
    }

    private int clamp(int boundary) {
        return Math.max(0, Math.min(visibleText.length(), boundary));
    }

    public State stateAt(int visibleOffset) {
        return states[stateIndex(clamp(visibleOffset))];
    }

    private int stateIndex(int offset) {
        int index = Arrays.binarySearch(stateOffsets, offset);
        return index >= 0 ? index : -index - 2;
    }

    /** Replays every style in a slice, retaining the original paragraph's gradient positions. */
    public String formattedRange(int visibleStart, int visibleEnd) {
        int start = clamp(visibleStart);
        int end = Math.max(start, clamp(visibleEnd));
        StringBuilder result = new StringBuilder();
        while (start < end) {
            int index = stateIndex(start);
            int next = index + 1 < stateOffsets.length ? Math.min(end, stateOffsets[index + 1]) : end;
            result.append("\u00a7r").append(formattedDisplay(start, visibleText.substring(start, next)));
            start = next;
        }
        return result.toString();
    }

    public static final class State {
        private static final State EMPTY = new State(null, false, 0,
                false, false, false, false, false);

        private final Character legacyColor;
        private final boolean rgbOverride;
        private final int rgb;
        private final boolean random;
        private final boolean bold;
        private final boolean strike;
        private final boolean underline;
        private final boolean italic;

        private State(Character legacyColor, boolean rgbOverride, int rgb, boolean random,
                      boolean bold, boolean strike, boolean underline, boolean italic) {
            this.legacyColor = legacyColor;
            this.rgbOverride = rgbOverride;
            this.rgb = rgb & 0xFFFFFF;
            this.random = random;
            this.bold = bold;
            this.strike = strike;
            this.underline = underline;
            this.italic = italic;
        }

        public boolean hasRgbOverride() { return rgbOverride; }
        public int rgb() { return rgb; }
        public boolean random() { return random; }
        public boolean bold() { return bold; }
        public boolean strike() { return strike; }
        public boolean underline() { return underline; }
        public boolean italic() { return italic; }

        public String prefix() {
            StringBuilder prefix = new StringBuilder();
            if (legacyColor != null) prefix.append('\u00A7').append(legacyColor.charValue());
            if (random) prefix.append("\u00A7k");
            if (bold) prefix.append("\u00A7l");
            if (strike) prefix.append("\u00A7m");
            if (underline) prefix.append("\u00A7n");
            if (italic) prefix.append("\u00A7o");
            return prefix.toString();
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof State)) return false;
            State state = (State) other;
            return rgbOverride == state.rgbOverride && rgb == state.rgb && random == state.random
                    && bold == state.bold && strike == state.strike
                    && underline == state.underline && italic == state.italic
                    && Objects.equals(legacyColor, state.legacyColor);
        }

        @Override
        public int hashCode() {
            return Objects.hash(legacyColor, rgbOverride, rgb, random, bold, strike, underline, italic);
        }
    }

}
