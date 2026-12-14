package neofontrender.client.gui.views;

import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Platform;
import com.cleanroommc.modularui.widget.Widget;
import neofontrender.client.TypeMetal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;

/** The two detached rows contain La–Lu and Ac–Lr. */
final class NfrElementTable extends Widget<NfrElementTable> {
    private static final String[] SYMBOLS = ("H He Li Be B C N O F Ne Na Mg Al Si P S Cl Ar "
            + "K Ca Sc Ti V Cr Mn Fe Co Ni Cu Zn Ga Ge As Se Br Kr Rb Sr Y Zr Nb Mo Tc Ru Rh Pd Ag Cd In Sn Sb Te I Xe "
            + "Cs Ba La Ce Pr Nd Pm Sm Eu Gd Tb Dy Ho Er Tm Yb Lu Hf Ta W Re Os Ir Pt Au Hg Tl Pb Bi Po At Rn "
            + "Fr Ra Ac Th Pa U Np Pu Am Cm Bk Cf Es Fm Md No Lr Rf Db Sg Bh Hs Mt Ds Rg Cn Nh Fl Mc Lv Ts Og").split(" ");
    // Each run starts at (column, row) and covers consecutive atomic numbers.
    private record Cell(String symbol, int number, int column, int row, boolean lit, String module) {}
    private final Cell[] cells = new Cell[SYMBOLS.length];
    private final TypeMetal state = TypeMetal.current();
    private final String title = I18n.format("neofontrender.gui.elements.title", state.active.size());
    private final String hint = I18n.format("neofontrender.gui.elements.hint");

    NfrElementTable() {
        run(1, 1, 0, 0);   run(2, 2, 17, 0);
        run(3, 4, 0, 1);   run(5, 10, 12, 1);
        run(11, 12, 0, 2); run(13, 18, 12, 2);
        run(19, 36, 0, 3);
        run(37, 54, 0, 4);
        run(55, 56, 0, 5); run(72, 86, 3, 5);
        run(87, 88, 0, 6); run(104, 118, 3, 6);
        run(57, 71, 2, 7);
        run(89, 103, 2, 8);
    }

    private void run(int first, int last, int column, int row) {
        for (int n = first; n <= last; n++) {
            String symbol = SYMBOLS[n - 1];
            cells[n - 1] = new Cell(symbol, n, column++, row, state.active.contains(symbol), state.modules.get(symbol));
        }
    }

    private static int pitch(int width) { return Math.min(23, Math.max(1, (width - 12) / 18)); }
    private static int line() { return Minecraft.getMinecraft().fontRenderer.FONT_HEIGHT + 6; }
    static int preferredHeight(int width) { return 2 * line() + 9 * pitch(width - 6) + 12; }

    @Override public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        Platform.setupDrawFont();
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        int width = getArea().w(), size = pitch(width), left = (width - 18 * size) / 2;
        int mx = context.getMouseX(), my = context.getMouseY();
        String detail = hint;
        Gui.drawRect(0, 0, width, getArea().h(), 0xCC101923);
        for (Cell cell : cells) {
            String symbol = cell.symbol;
            int x = left + cell.column * size, y = 4 + line() + cell.row * size + (cell.row >= 7 ? 5 : 0);
            boolean lit = cell.lit, mapped = cell.module != null;
            boolean hover = mx >= x && mx < x + size && my >= y && my < y + size;
            if (hover) {
                detail = symbol + "-" + cell.number;
                if (mapped) detail += "  /  " + cell.module + "  ·  "
                        + I18n.format("neofontrender.gui.elements." + (lit ? "on" : "off"));
            }
            Gui.drawRect(x, y, x + size - 1, y + size - 1,
                    hover ? 0xFFEAC280 : lit ? 0xFF58DED0 : mapped ? 0xFF344B62 : 0xFF202E3B);
            int w = font.getStringWidth(symbol);
            if (w < size && font.FONT_HEIGHT < size) font.drawString(symbol, x + (size - w) / 2,
                    y + (size - font.FONT_HEIGHT) / 2, hover || lit ? 0x10212C : mapped ? 0xDBE7F1 : 0x8494A4);
        }
        font.drawString(font.trimStringToWidth(title, width - 12), 6, 5, 0x66E5D8);
        font.drawString(font.trimStringToWidth(detail, width - 12), 6, getArea().h() - line(), 0xD9E7F4);
    }
}
