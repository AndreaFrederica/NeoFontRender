package neofontrender.addons.api.wheel;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

/**
 * Public client-side action contract for UIE's radial Action Wheel.
 * Any mod can implement and register custom actions via {@link ActionWheelActionRegistry}.
 */
public interface ActionWheelAction {
    /** Unique stable identifier, e.g. {@code mymod:open_map}. */
    ResourceLocation id();

    /** Localized category display label used to group actions in the wheel editor. */
    String category();

    /** Localized action display label shown in the wheel editor and as default sector text. */
    String displayName();

    /** Optional default item icon id ({@code namespace:path[@meta]}) suggested when selecting this action. */
    default String defaultIconItem() {
        return "";
    }

    /** Optional default highlight RGB color ({@code 0xRRGGBB}) suggested when selecting this action. */
    default int defaultAccentColor() {
        return 0x38BDF8;
    }

    /** Returns true when this action can run in the current client state. */
    default boolean isAvailable(Minecraft mc) {
        return mc != null && mc.player != null && mc.world != null;
    }

    /** Executes the action on the Minecraft client thread. */
    void execute(Minecraft mc);
}
