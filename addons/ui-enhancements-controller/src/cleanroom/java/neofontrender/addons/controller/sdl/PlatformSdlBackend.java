package neofontrender.addons.controller.sdl;

import org.apache.logging.log4j.Logger;

import java.util.function.IntConsumer;
import dev.isxander.sdl.Sdl;
import dev.isxander.sdl.SdlEvent;
import dev.isxander.sdl.SdlGamepadHandle;
import dev.isxander.sdl.SdlJoystickHandle;
import dev.isxander.sdl.SdlJoystickId;

import java.util.Arrays;

import static dev.isxander.sdl.SdlEvents.SDL_EVENT_JOYSTICK_ADDED;
import static dev.isxander.sdl.SdlEvents.SDL_EVENT_JOYSTICK_REMOVED;
import static dev.isxander.sdl.SdlInit.*;

final class PlatformSdlBackend implements SdlBackend {
    private final Sdl sdl;
    private final SdlEvent event = new SdlEvent();

    private PlatformSdlBackend(Sdl sdl) {
        this.sdl = sdl;
    }

    static SdlBackend open(Logger logger) {
        Sdl sdl = SdlRuntime.open(logger);
        return sdl == null ? null : new PlatformSdlBackend(sdl);
    }

    @Override public int[] devices() {
        SdlJoystickId[] ids = sdl.joystick().SDL_GetJoysticks();
        return ids == null ? new int[0] : Arrays.stream(ids).mapToInt(SdlJoystickId::value).toArray();
    }

    @Override public void pollDeviceChanges(IntConsumer connect, IntConsumer disconnect) {
        while (sdl.events().SDL_PollEvent(event)) {
            if (!(event.data() instanceof SdlEvent.JoyDevice device)) continue;
            if (event.type() == SDL_EVENT_JOYSTICK_ADDED) connect.accept(device.which().value());
            else if (event.type() == SDL_EVENT_JOYSTICK_REMOVED) disconnect.accept(device.which().value());
        }
    }

    @Override public boolean isGamepad(int id) { return sdl.gamepad().SDL_IsGamepad(new SdlJoystickId(id)); }
    @Override public String guid(int id) {
        return String.valueOf(sdl.joystick().SDL_GetJoystickGUIDForID(new SdlJoystickId(id)));
    }
    @Override public int addMapping(String mapping) { return sdl.gamepad().SDL_AddGamepadMapping(mapping); }

    @Override public Device openDevice(int id) {
        SdlJoystickId joystickId = new SdlJoystickId(id);
        if (isGamepad(id)) {
            SdlGamepadHandle gamepad = sdl.gamepad().SDL_OpenGamepad(joystickId);
            if (gamepad != null) return new OpenDevice(gamepad, null);
        } else {
            SdlJoystickHandle joystick = sdl.joystick().SDL_OpenJoystick(joystickId);
            if (joystick != null) return new OpenDevice(null, joystick);
        }
        throw new IllegalStateException("Failed to open SDL controller " + id);
    }

    @Override public void close() {
        sdl.init().SDL_QuitSubSystem(SDL_INIT_JOYSTICK | SDL_INIT_GAMEPAD | SDL_INIT_EVENTS);
    }

    private final class OpenDevice implements Device {
        private final SdlGamepadHandle gamepad;
        private final SdlJoystickHandle joystick;

        private OpenDevice(SdlGamepadHandle gamepad, SdlJoystickHandle joystick) {
            this.gamepad = gamepad;
            this.joystick = joystick;
        }

        @Override public boolean isGamepad() { return gamepad != null; }
        @Override public String name() {
            return isGamepad() ? sdl.gamepad().SDL_GetGamepadName(gamepad) : sdl.joystick().SDL_GetJoystickName(joystick);
        }

        @Override public String serial() {
            return isGamepad() ? sdl.gamepad().SDL_GetGamepadSerial(gamepad) : sdl.joystick().SDL_GetJoystickSerial(joystick);
        }

        @Override public String path() {
            return isGamepad() ? sdl.gamepad().SDL_GetGamepadPath(gamepad) : sdl.joystick().SDL_GetJoystickPath(joystick);
        }

        @Override public boolean isConnected() {
            return isGamepad() ? sdl.gamepad().SDL_GamepadConnected(gamepad) : sdl.joystick().SDL_JoystickConnected(joystick);
        }

        @Override public int axisCount() {
            return sdl.joystick().SDL_GetNumJoystickAxes(joystick);
        }

        @Override public int buttonCount() {
            return sdl.joystick().SDL_GetNumJoystickButtons(joystick);
        }

        @Override public int hatCount() {
            return sdl.joystick().SDL_GetNumJoystickHats(joystick);
        }

        @Override public boolean hasAxis(int index) {
            return sdl.gamepad().SDL_GamepadHasAxis(gamepad, index);
        }

        @Override public boolean hasButton(int index) {
            return sdl.gamepad().SDL_GamepadHasButton(gamepad, index);
        }

        @Override public short axis(int index) {
            return isGamepad() ? sdl.gamepad().SDL_GetGamepadAxis(gamepad, index) : sdl.joystick().SDL_GetJoystickAxis(joystick, index);
        }

        @Override public boolean button(int index) {
            return isGamepad() ? sdl.gamepad().SDL_GetGamepadButton(gamepad, index) : sdl.joystick().SDL_GetJoystickButton(joystick, index);
        }

        @Override public byte hat(int index) {
            return sdl.joystick().SDL_GetJoystickHat(joystick, index);
        }

        @Override public String mapping() {
            return isGamepad() ? String.valueOf(sdl.gamepad().SDL_GetGamepadMapping(gamepad)) : "<joystick>";
        }
        @Override public void close() {
            if (isGamepad()) sdl.gamepad().SDL_CloseGamepad(gamepad);
            else sdl.joystick().SDL_CloseJoystick(joystick);
        }
    }
}
