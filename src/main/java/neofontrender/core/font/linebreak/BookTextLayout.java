package neofontrender.core.font.linebreak;

import net.minecraft.client.gui.FontRenderer;
import java.util.List;

public final class BookTextLayout {
    private BookTextLayout() {}

    public static String[] crop(FontRenderer font, String text, String style, int width,
                                int height, int firstWidth, float scale) {
        // Match TinkerPage's ceil(getStringWidth(title) * scale), including float rounding.
        if (text.indexOf('\n') < 0 && font.getStringWidth(style + text) * scale <= firstWidth) {
            return new String[]{text};
        }
        List<String> lines = ProtocolTextWrapper.wrap(font, style + text,
                (int) (firstWidth / scale), (int) (width / scale), true);
        int limit = Math.max(1, height / Math.max(1, (int) (font.FONT_HEIGHT * scale)));
        return lines.subList(0, Math.min(limit, lines.size())).toArray(new String[0]);
    }
}
