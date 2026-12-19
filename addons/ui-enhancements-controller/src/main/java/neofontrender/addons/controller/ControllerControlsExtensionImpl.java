package neofontrender.addons.controller;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import neofontrender.addons.api.input.ControlsControllerExtension;
import neofontrender.addons.controller.sdl.ControllerControls;
import neofontrender.addons.controller.sdl.ControllerSnapshot;
import neofontrender.addons.controller.sdl.SdlDeviceManager;
import neofontrender.client.gui.NeofontrenderConfigScreen;

import javax.annotation.Nullable;

/**
 * Controller addon implementation of UIE's ControlsControllerExtension.
 * Bridges ControllerForgeBindings, ControllerBindingCapture, SDL stick vectors, and workbench navigation.
 */
final class ControllerControlsExtensionImpl implements ControlsControllerExtension {
    private static final float WHEEL_STICK_DEADZONE = 0.25F;
    @Nullable
    private final SdlDeviceManager deviceManager;
    @Nullable
    private ControllerBindingCapture activeCapture;

    ControllerControlsExtensionImpl(@Nullable SdlDeviceManager deviceManager) {
        this.deviceManager = deviceManager;
    }

    private ControllerSnapshot latestSnapshot() {
        return deviceManager == null ? ControllerSnapshot.disconnected() : deviceManager.latestSnapshot();
    }

    @Override
    public boolean isConnected() {
        return latestSnapshot().isConnected();
    }

    @Override
    public String activeDeviceName() {
        ControllerSnapshot snapshot = latestSnapshot();
        return snapshot.isConnected() ? snapshot.getDeviceName() : "";
    }

    @Override
    public String bindingLabel(String keyDescription) {
        ControllerKeyBindingAssignment assignment = ControllerForgeBindings.assignment(keyDescription);
        if (assignment == null || assignment.control() == null) return "";
        return formatAssignment(assignment.control(), assignment.axisDirection());
    }

    @Override
    public boolean hasBinding(String keyDescription) {
        return ControllerForgeBindings.assignment(keyDescription) != null;
    }

    @Override
    public int bindingUseCount(String keyDescription) {
        ResourceLocation control = ControllerForgeBindings.control(keyDescription);
        return control == null ? 0 : ControllerForgeBindings.uses(control);
    }

    @Override
    public void clearBinding(String keyDescription) {
        if (activeCapture != null && activeCapture.bindingKey().equals(keyDescription)) {
            activeCapture = null;
        }
        ControllerForgeBindings.clear(keyDescription);
        ControllerConfig.save();
    }

    @Override
    public void clearAllBindings() {
        activeCapture = null;
        ControllerForgeBindings.restore(null);
        ControllerConfig.save();
    }

    @Override
    public void beginCapture(String targetId) {
        activeCapture = new ControllerBindingCapture(targetId, latestSnapshot());
    }

    @Override
    public void cancelCapture() {
        activeCapture = null;
    }

    @Override
    public boolean isCapturing(String targetId) {
        return activeCapture != null && activeCapture.bindingKey().equals(targetId);
    }

    @Override
    public boolean isCapturingAny() {
        return activeCapture != null;
    }

    @Override
    public boolean isCaptureArmed() {
        return activeCapture != null && activeCapture.isArmed();
    }

    @Override
    @Nullable
    public String pollKeyBindingCapture() {
        if (activeCapture == null) return null;
        ControllerBindingCapture.CapturedInput captured = activeCapture.updateInput(latestSnapshot());
        if (captured == null) return null;
        String key = activeCapture.bindingKey();
        activeCapture = null;
        ControllerForgeBindings.assign(key,
                new ControllerKeyBindingAssignment(captured.control(), captured.axisDirection()));
        ControllerConfig.save();
        return formatAssignment(captured.control(), captured.axisDirection());
    }

    @Override
    @Nullable
    public CapturedControl pollRawCapture() {
        if (activeCapture == null) return null;
        ControllerBindingCapture.CapturedInput captured = activeCapture.updateInput(latestSnapshot());
        if (captured == null) return null;
        activeCapture = null;
        String label = formatAssignment(captured.control(), captured.axisDirection());
        return new CapturedControl(captured.control(), captured.axisDirection(), label);
    }

    @Override
    public String controlLabel(@Nullable String controlId, int axisDirection) {
        if (controlId == null || controlId.isEmpty()) return "";
        try {
            return formatAssignment(new ResourceLocation(controlId), axisDirection);
        } catch (RuntimeException ignored) {
            return controlId;
        }
    }

    @Override
    public boolean isControlDown(@Nullable String controlId, int axisDirection) {
        if (controlId == null || controlId.isEmpty()) return false;
        ControllerSnapshot snapshot = latestSnapshot();
        if (!snapshot.isConnected()) return false;
        try {
            ResourceLocation id = new ResourceLocation(controlId);
            ControllerKeyBindingAssignment assignment =
                    new ControllerKeyBindingAssignment(id, axisDirection);
            return assignment.isDown(snapshot.get(id));
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    @Override
    public boolean readWheelStick(float[] outXY) {
        if (outXY == null || outXY.length < 2) return false;
        ControllerSnapshot snapshot = latestSnapshot();
        if (!snapshot.isConnected()) return false;
        float rx = snapshot.get(ControllerControls.RIGHT_STICK_X).getAxis();
        float ry = snapshot.get(ControllerControls.RIGHT_STICK_Y).getAxis();
        if (Math.hypot(rx, ry) >= WHEEL_STICK_DEADZONE) {
            outXY[0] = rx;
            outXY[1] = ry;
            return true;
        }
        float lx = snapshot.get(ControllerControls.LEFT_STICK_X).getAxis();
        float ly = snapshot.get(ControllerControls.LEFT_STICK_Y).getAxis();
        if (Math.hypot(lx, ly) >= WHEEL_STICK_DEADZONE) {
            outXY[0] = lx;
            outXY[1] = ly;
            return true;
        }
        return false;
    }

    @Override
    public void openWorkbench() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        mc.displayGuiScreen(NeofontrenderConfigScreen.createConfigGui(
                mc.currentScreen, ControllerAddonMod.MOD_ID + ":controller"));
    }

    private static String formatAssignment(ResourceLocation control, int axisDirection) {
        String base = ControllerText.control(control);
        if (axisDirection > 0) return base + " +";
        if (axisDirection < 0) return base + " -";
        return base;
    }
}
