package neofontrender.addons.tooltips;

import net.minecraftforge.client.event.RenderTooltipEvent;

import java.util.List;

/** Keeps LemonSkin's vanilla whitespace placeholders tied to their retained tooltip rows. */
public final class LemonSkinTooltipCompat {
    static final int ROW_HEIGHT = 10;
    // LemonSkin v4 draws at most ten 9px hunger icons before using a multiplier.
    static final int ROW_WIDTH = 90;
    private static final String FOOD_ROW = new String("\u00A0");
    private static final ThreadLocal<Position> CURRENT = new ThreadLocal<>();

    private LemonSkinTooltipCompat() {}

    public static boolean reserve(List<String> lines, String placeholder) {
        return lines.add("\u00A0".equals(placeholder) ? FOOD_ROW : placeholder);
    }

    static boolean isFoodRow(String line) {
        return line == FOOD_ROW;
    }

    static void publish(RenderTooltipEvent.PostText event, TooltipContentLayout content) {
        for (TooltipContentLayout.Row row : content.rows) {
            if (isFoodRow(event.getLines().get(row.index))) {
                CURRENT.set(new Position(event, row.x, row.y));
                return;
            }
        }
        CURRENT.remove();
    }

    static void clear() {
        CURRENT.remove();
    }

    public static RenderTooltipEvent.PostText align(RenderTooltipEvent.PostText event) {
        Position position = CURRENT.get();
        if (position == null || position.event != event) return event;
        // v4 computes y + (lineCount - 2) * 10 + 2. Leave one pixel above the 9px icons.
        int y = position.y - (event.getLines().size() - 2) * ROW_HEIGHT - 1;
        return new RenderTooltipEvent.PostText(event.getStack(), event.getLines(), position.x, y,
                event.getFontRenderer(), event.getWidth(), event.getHeight());
    }

    private record Position(RenderTooltipEvent.PostText event, int x, int y) {}
}
