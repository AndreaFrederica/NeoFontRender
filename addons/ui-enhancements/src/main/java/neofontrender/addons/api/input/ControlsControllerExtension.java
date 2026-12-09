package neofontrender.addons.api.input;

import net.minecraft.util.ResourceLocation;

import javax.annotation.Nullable;

/**
 * Optional extension point implemented by the controller addon so UIE's modern Controls screen
 * and radial action wheel can display, capture, and poll controller inputs without a hard dependency.
 */
public interface ControlsControllerExtension {
    /** Returns true when at least one controller device is currently connected. */
    boolean isConnected();

    /** Returns the active controller display name, or empty string if disconnected. */
    String activeDeviceName();

    /** Returns a human-readable label for the controller binding assigned to a KeyBinding description, or empty string. */
    String bindingLabel(String keyDescription);

    /** Returns true when the given KeyBinding description has a controller assignment. */
    boolean hasBinding(String keyDescription);

    /** Returns how many KeyBinding descriptions currently share the same controller control as this one. */
    int bindingUseCount(String keyDescription);

    /** Removes the controller assignment for the given KeyBinding description and persists it. */
    void clearBinding(String keyDescription);

    /** Removes all Forge KeyBinding controller assignments and persists the change. */
    void clearAllBindings();

    /** Starts capturing a controller button or axis direction for a KeyBinding description. */
    void beginCapture(String targetId);

    /** Cancels any active controller capture session. */
    void cancelCapture();

    /** Returns true if a capture session is active for the given target id. */
    boolean isCapturing(String targetId);

    /** Returns true if any capture session is active. */
    boolean isCapturingAny();

    /** Returns true once the capture session is armed (all controls released after arming). */
    boolean isCaptureArmed();

    /**
     * Polls the active capture session; when an input is captured for a KeyBinding target,
     * assigns and persists it automatically and returns the captured control label.
     */
    @Nullable
    String pollKeyBindingCapture();

    /**
     * Polls the active capture session for an arbitrary target (such as a radial wheel trigger)
     * without mutating Forge KeyBinding assignments.
     */
    @Nullable
    CapturedControl pollRawCapture();

    /** Returns a human-readable display label for a stored control id and axis direction. */
    String controlLabel(@Nullable String controlId, int axisDirection);

    /** Returns true when the given stored control id and axis direction is currently pressed. */
    boolean isControlDown(@Nullable String controlId, int axisDirection);

    /**
     * Reads the current analog aim stick vector into {@code outXY} (length >= 2, X in [-1, 1], Y in [-1, 1]).
     * Prefers the right stick when deflected past deadzone, falling back to the left stick.
     *
     * @return true if a stick is deflected past selection deadzone
     */
    boolean readWheelStick(float[] outXY);

    /** Opens the full controller workbench settings page. */
    void openWorkbench();

    /** Immutable snapshot of a captured controller button or directional axis. */
    final class CapturedControl {
        private final ResourceLocation control;
        private final int axisDirection;
        private final String label;

        public CapturedControl(ResourceLocation control, int axisDirection, String label) {
            this.control = control;
            this.axisDirection = axisDirection;
            this.label = label == null ? "" : label;
        }

        public ResourceLocation control() { return control; }
        public int axisDirection() { return axisDirection; }
        public String label() { return label; }
    }
}
