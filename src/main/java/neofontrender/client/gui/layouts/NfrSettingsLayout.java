package neofontrender.client.gui.layouts;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.widget.ParentWidget;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrScrollablePane;
import neofontrender.client.gui.component.business.NfrSettingsFooter;

import cc.sirrus.modernconfig.ui.widget.SettingsFrame;
import java.util.function.IntSupplier;
import java.util.function.IntBinaryOperator;

/** Application-shell layout shared by every settings route: title, search, layer switch, tabs, view slot, and footer. */
public final class NfrSettingsLayout extends ParentWidget<NfrSettingsLayout> implements ILayoutWidget {
    private static final int PAD = 12, GAP = 12;
    private final IWidget title, searchField, layerSwitch, view;
    private final NfrScrollablePane tabs;
    private final NfrSettingsFooter footer;
    private final IntSupplier tabsHeight;
    private final int initialTabsScroll;
    private final IntBinaryOperator revealSelection;

    public NfrSettingsLayout(IWidget title, NfrScrollablePane tabs, IWidget view, NfrSettingsFooter footer,
                             IntSupplier tabsHeight, int initialTabsScroll) {
        this(title, null, null, tabs, view, footer, tabsHeight, initialTabsScroll);
    }

    public NfrSettingsLayout(IWidget title, IWidget searchField, IWidget layerSwitch,
                             NfrScrollablePane tabs, IWidget view, NfrSettingsFooter footer,
                             IntSupplier tabsHeight, int initialTabsScroll) {
        this(title, searchField, layerSwitch, tabs, view, footer, tabsHeight, initialTabsScroll, (y, h) -> y);
    }

    public NfrSettingsLayout(IWidget title, IWidget searchField, IWidget layerSwitch,
                             NfrScrollablePane tabs, IWidget view, NfrSettingsFooter footer,
                             IntSupplier tabsHeight, int initialTabsScroll, IntBinaryOperator revealSelection) {
        this.revealSelection = revealSelection;
        this.title = title;
        this.searchField = searchField;
        this.layerSwitch = layerSwitch;
        this.tabs = tabs;
        this.view = view;
        this.footer = footer;
        this.tabsHeight = tabsHeight;
        this.initialTabsScroll = initialTabsScroll;
        if (title != null) child(title);
        if (searchField != null) child(searchField);
        if (layerSwitch != null) child(layerSwitch);
        child(tabs.widget());
        child(view);
        child(footer);
    }

    @Override public boolean layoutWidgets() {
        int width=getArea().w(), height=getArea().h(), contentTop=PAD+28, footerHeight=footer.preferredHeight();
        if (title == null) {
            SettingsFrame frame = new SettingsFrame(width, height, layerSwitch != null);
            frame.layout(searchField, layerSwitch, tabs, tabsHeight.getAsInt());
            tabs.restoreScrollOnce(revealSelection.applyAsInt(initialTabsScroll, frame.body));
            NfrLayout.place(view, frame.viewX, frame.top + 26, frame.viewWidth, frame.body);
            NfrLayout.place(footer, frame.left, frame.footerY, frame.inner, footerHeight);
            return true;
        }
        int contentHeight=Math.max(0,height-contentTop-PAD-footerHeight-GAP);
        int rightCursor = width - PAD;
        if (layerSwitch != null) {
            int pillW = Math.min(138, Math.max(96, width / 5));
            rightCursor -= pillW;
            NfrLayout.place(layerSwitch, rightCursor, PAD - 1, pillW, 18);
            rightCursor -= 6;
        }
        if (searchField != null) {
            int searchW = Math.min(140, Math.max(80, width / 5));
            rightCursor -= searchW;
            NfrLayout.place(searchField, rightCursor, PAD - 1, searchW, 18);
            rightCursor -= 8;
        }
        NfrLayout.place(title, PAD, PAD, Math.max(40, rightCursor - PAD), 16);
        int tabsWidth=clamp(width/8,104,150), viewX=PAD+tabsWidth+GAP;
        tabs.layout(PAD,contentTop,tabsWidth,contentHeight,tabsWidth,tabsHeight.getAsInt());
        tabs.restoreScrollOnce(revealSelection.applyAsInt(initialTabsScroll, contentHeight));
        NfrLayout.place(view,viewX,contentTop,Math.max(0,width-viewX-PAD),contentHeight);
        NfrLayout.place(footer,PAD,height-PAD-footerHeight,Math.max(0,width-PAD*2),footerHeight);
        return true;
    }

    private static int clamp(int v,int min,int max){return Math.max(min,Math.min(max,v));}
}
