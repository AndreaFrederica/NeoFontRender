package neofontrender.client.gui.component.base;

import cc.sirrus.modernconfig.ui.widget.SettingsSearch;
import com.cleanroommc.modularui.api.widget.IWidget;
import java.util.function.Supplier;

public final class NfrSettingsSearch {
    private NfrSettingsSearch() {}
    public static void query(String value) { SettingsSearch.query(value); }
    public static String query() { return SettingsSearch.query(); }
    public static <T extends IWidget> T register(T widget, Supplier<String> label, String... keywords) {
        return SettingsSearch.register(widget, label, keywords);
    }
    public static boolean isRegistered(IWidget widget) { return SettingsSearch.isRegistered(widget); }
    public static void appendKeywords(IWidget widget, String... extra) { SettingsSearch.appendKeywords(widget, extra); }
    public static boolean matches(IWidget widget) { return SettingsSearch.matches(widget); }
}
