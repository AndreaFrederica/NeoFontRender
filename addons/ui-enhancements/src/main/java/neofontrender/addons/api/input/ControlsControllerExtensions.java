package neofontrender.addons.api.input;

import javax.annotation.Nullable;

/** Global holder for the optional controller extension consumed by UIE Controls and Action Wheel. */
public final class ControlsControllerExtensions {
    private static volatile ControlsControllerExtension active;

    private ControlsControllerExtensions() {}

    public static void register(@Nullable ControlsControllerExtension extension) {
        active = extension;
    }

    @Nullable
    public static ControlsControllerExtension current() {
        return active;
    }

    public static boolean isAvailable() {
        return active != null;
    }
}
