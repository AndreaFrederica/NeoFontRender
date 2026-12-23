package neofontrender.api.client.settings;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * One switch bound to the same value as its detailed settings page.
 * The label and tooltip translations are also indexed by the filter.
 */
public record NfrFeature(Group group, String labelKey, String tooltipKey,
                         Supplier<Boolean> read, Consumer<Boolean> write, String detailsPageId) {
    public NfrFeature(Group group, String labelKey, String tooltipKey,
                      Supplier<Boolean> read, Consumer<Boolean> write) {
        this(group, labelKey, tooltipKey, read, write, null);
    }

    /** Use a dedicated page if registered, otherwise keep the owning page as the destination. */
    public NfrFeature withDetailsPage(String id) {
        return new NfrFeature(group, labelKey, tooltipKey, read, write, id);
    }

    public enum Group { FONT, INTERFACE, HUD, CHAT, CONTROLS, LOADING }
}
