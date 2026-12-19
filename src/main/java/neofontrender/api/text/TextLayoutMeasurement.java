package neofontrender.api.text;

/** Logical advance and visible geometry relative to the text origin. */
public record TextLayoutMeasurement(float advance, TextVisualBounds bounds) {
    public static final TextLayoutMeasurement EMPTY = new TextLayoutMeasurement(0, TextVisualBounds.EMPTY);

    public TextLayoutMeasurement append(TextLayoutMeasurement next) {
        return new TextLayoutMeasurement(advance + next.advance,
                bounds.union(next.bounds.translate(advance, 0)));
    }
}
