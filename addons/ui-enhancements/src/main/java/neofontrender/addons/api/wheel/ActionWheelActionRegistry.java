package neofontrender.addons.api.wheel;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Global registry for radial Action Wheel actions.
 * Mods should register their client-side actions during {@code FMLInitializationEvent} or later.
 */
public final class ActionWheelActionRegistry {
    private static final Map<ResourceLocation, ActionWheelAction> ACTIONS = new LinkedHashMap<>();

    private ActionWheelActionRegistry() {}

    /** Registers (or replaces) an action by its {@link ActionWheelAction#id()}. */
    public static synchronized ActionWheelAction register(ActionWheelAction action) {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(action.id(), "action.id()");
        ACTIONS.put(action.id(), action);
        return action;
    }

    /** Convenience helper for registering a lightweight lambda-backed wheel action. */
    public static ActionWheelAction register(ResourceLocation id,
                                             Supplier<String> category,
                                             Supplier<String> displayName,
                                             String defaultIconItem,
                                             int defaultAccentColor,
                                             Consumer<Minecraft> handler) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(handler, "handler");
        return register(new SimpleAction(id, category, displayName,
                defaultIconItem == null ? "" : defaultIconItem,
                defaultAccentColor & 0xFFFFFF, handler));
    }

    /** Removes a previously registered action by id. */
    public static synchronized boolean unregister(ResourceLocation id) {
        return id != null && ACTIONS.remove(id) != null;
    }

    @Nullable
    public static synchronized ActionWheelAction find(@Nullable ResourceLocation id) {
        return id == null ? null : ACTIONS.get(id);
    }

    @Nullable
    public static synchronized ActionWheelAction find(@Nullable String id) {
        if (id == null || id.trim().isEmpty()) return null;
        try {
            return ACTIONS.get(new ResourceLocation(id.trim()));
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Returns a snapshot of all registered actions sorted by category then display name. */
    public static synchronized List<ActionWheelAction> all() {
        List<ActionWheelAction> list = new ArrayList<>(ACTIONS.values());
        list.sort(Comparator.comparing(ActionWheelAction::category, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(ActionWheelAction::displayName, String.CASE_INSENSITIVE_ORDER));
        return Collections.unmodifiableList(list);
    }

    private static final class SimpleAction implements ActionWheelAction {
        private final ResourceLocation id;
        private final Supplier<String> category;
        private final Supplier<String> displayName;
        private final String defaultIconItem;
        private final int defaultAccentColor;
        private final Consumer<Minecraft> handler;

        private SimpleAction(ResourceLocation id, Supplier<String> category,
                             Supplier<String> displayName, String defaultIconItem,
                             int defaultAccentColor, Consumer<Minecraft> handler) {
            this.id = id;
            this.category = category;
            this.displayName = displayName;
            this.defaultIconItem = defaultIconItem;
            this.defaultAccentColor = defaultAccentColor;
            this.handler = handler;
        }

        @Override public ResourceLocation id() { return id; }
        @Override public String category() { return category.get(); }
        @Override public String displayName() { return displayName.get(); }
        @Override public String defaultIconItem() { return defaultIconItem; }
        @Override public int defaultAccentColor() { return defaultAccentColor; }
        @Override public void execute(Minecraft mc) { handler.accept(mc); }
    }
}
