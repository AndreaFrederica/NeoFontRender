package neofontrender.addons.controller.sdl;

import net.minecraft.util.ResourceLocation;
import neofontrender.addons.api.input.InputDeviceSample;
import neofontrender.addons.api.input.InputValue;


/** One open SDL gamepad or generic joystick with normalized, edge-aware controls. */
final class SdlControllerDevice implements AutoCloseable {
    // Indexed by SDL_GamepadAxis and SDL_GamepadButton values.
    private static final ResourceLocation[] GAMEPAD_AXIS_IDS = {
            ControllerControls.LEFT_STICK_X, ControllerControls.LEFT_STICK_Y,
            ControllerControls.RIGHT_STICK_X, ControllerControls.RIGHT_STICK_Y,
            ControllerControls.LEFT_TRIGGER, ControllerControls.RIGHT_TRIGGER
    };
    private static final ResourceLocation[] GAMEPAD_BUTTON_IDS = {
            ControllerControls.SOUTH, ControllerControls.EAST,
            ControllerControls.WEST, ControllerControls.NORTH,
            ControllerControls.BACK, ControllerControls.GUIDE, ControllerControls.START,
            ControllerControls.LEFT_STICK, ControllerControls.RIGHT_STICK,
            ControllerControls.LEFT_SHOULDER, ControllerControls.RIGHT_SHOULDER,
            ControllerControls.DPAD_UP, ControllerControls.DPAD_DOWN,
            ControllerControls.DPAD_LEFT, ControllerControls.DPAD_RIGHT,
            ControllerControls.MISC_1, ControllerControls.RIGHT_PADDLE_1,
            ControllerControls.LEFT_PADDLE_1, ControllerControls.RIGHT_PADDLE_2,
            ControllerControls.LEFT_PADDLE_2, ControllerControls.TOUCHPAD,
            ControllerControls.MISC_2, ControllerControls.MISC_3, ControllerControls.MISC_4,
            ControllerControls.MISC_5, ControllerControls.MISC_6
    };

    private final SdlBackend.Device handle;
    private final ResourceLocation deviceId;
    private final String persistentId;
    private final String name;
    private final boolean gamepad;
    private final int joystickAxes;
    private final int joystickButtons;
    private final int joystickHats;
    private final ControlStateTracker buttonStates = new ControlStateTracker();
    private boolean closed;

    SdlControllerDevice(SdlBackend backend, int id) {
        this.deviceId = ControllerControls.device(id);
        this.handle = backend.openDevice(id);
        try {
            this.gamepad = handle.isGamepad();
            String detectedName = handle.name();
            this.name = detectedName == null || detectedName.isBlank()
                    ? "SDL controller " + id : detectedName;
            this.persistentId = SdlDeviceIdentity.create(backend.guid(id), handle.serial(), handle.path(), name);
            this.joystickAxes = gamepad ? 0 : handle.axisCount();
            this.joystickButtons = gamepad ? 0 : handle.buttonCount();
            this.joystickHats = gamepad ? 0 : handle.hatCount();
        } catch (RuntimeException | LinkageError error) {
            handle.close();
            throw error;
        }
    }

    ResourceLocation deviceId() { return deviceId; }
    String persistentId() { return persistentId; }
    boolean isGamepad() { return gamepad; }
    String mapping() { return handle.mapping(); }

    ControllerSnapshot snapshot() {
        if (closed || !handle.isConnected()) return null;
        InputDeviceSample.Builder sample = InputDeviceSample.builder(deviceId);
        if (gamepad) sampleGamepad(sample);
        else sampleJoystick(sample);
        InputDeviceSample built = sample.build();
        return new ControllerSnapshot(deviceId, name, gamepad,
                built.controls(), System.nanoTime());
    }

    private void sampleGamepad(InputDeviceSample.Builder sample) {
        float leftTrigger = 0.0F;
        float rightTrigger = 0.0F;
        for (int index = 0; index < GAMEPAD_AXIS_IDS.length; index++) {
            if (handle.hasAxis(index)) {
                float value = AxisNormalizer.normalize(
                        handle.axis(index), 0.0F);
                sample.put(GAMEPAD_AXIS_IDS[index], InputValue.axis(value));
                if (GAMEPAD_AXIS_IDS[index].equals(ControllerControls.LEFT_TRIGGER)) {
                    leftTrigger = Math.max(0.0F, value);
                } else if (GAMEPAD_AXIS_IDS[index].equals(ControllerControls.RIGHT_TRIGGER)) {
                    rightTrigger = Math.max(0.0F, value);
                }
            }
        }
        sample.put(ControllerControls.TRIGGER_RUDDER,
                InputValue.axis(rightTrigger - leftTrigger));
        for (int index = 0; index < GAMEPAD_BUTTON_IDS.length; index++) {
            if (handle.hasButton(index)) {
                ResourceLocation control = GAMEPAD_BUTTON_IDS[index];
                sample.put(control, buttonStates.button(control,
                        handle.button(index)));
            }
        }
    }

    private void sampleJoystick(InputDeviceSample.Builder sample) {
        for (int index = 0; index < joystickAxes; index++) {
            sample.put(ControllerControls.joystickAxis(index), InputValue.axis(
                    AxisNormalizer.normalize(handle.axis(index), 0.0F)));
        }
        for (int index = 0; index < joystickButtons; index++) {
            ResourceLocation control = ControllerControls.joystickButton(index);
            sample.put(control, buttonStates.button(control,
                    handle.button(index)));
        }
        for (int index = 0; index < joystickHats; index++) {
            byte hat = handle.hat(index);
            sampleHat(sample, index, "up", 0x01, hat);
            sampleHat(sample, index, "right", 0x02, hat);
            sampleHat(sample, index, "down", 0x04, hat);
            sampleHat(sample, index, "left", 0x08, hat);
        }
    }

    private void sampleHat(InputDeviceSample.Builder sample, int index, String direction,
                           int flag, byte state) {
        ResourceLocation control = ControllerControls.joystickHat(index, direction);
        sample.put(control, buttonStates.button(control, (state & flag) != 0));
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        buttonStates.clear();
        handle.close();
    }
}
