package neofontrender.addons.controller.sdl;

import org.apache.logging.log4j.Logger;

import java.util.function.IntConsumer;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.sdl.SDLGamepad.*;
import static org.lwjgl.sdl.SDLGUID.SDL_GUIDToString;
import static org.lwjgl.sdl.SDLInit.*;
import static org.lwjgl.sdl.SDLJoystick.*;
import static org.lwjgl.sdl.SDLStdinc.SDL_free;
import static org.lwjgl.system.MemoryUtil.memUTF8;
import org.lwjgl.sdl.SDL_GUID;

final class PlatformSdlBackend implements SdlBackend {
    private static final long DISCOVERY_INTERVAL_NANOS = java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(500);
    private long nextDiscovery;

    static SdlBackend open(Logger logger) {
        try {
            int required = SDL_INIT_GAMEPAD | SDL_INIT_JOYSTICK;
            if ((SDL_WasInit(required) & required) != required) {
                logger.warn("Outlands SDL3 controller subsystem is unavailable");
                return null;
            }
            logger.info("Using Outlands' SDL3 runtime for controllers");
            return new PlatformSdlBackend();
        } catch (RuntimeException | LinkageError error) {
            logger.error("Unable to access Outlands' SDL3 runtime", error);
            return null;
        }
    }

    @Override public int[] devices() {
        var ids = SDL_GetJoysticks();
        if (ids == null) return new int[0];
        try {
            int[] result = new int[ids.remaining()];
            ids.get(ids.position(), result, 0, result.length);
            return result;
        } finally {
            SDL_free(ids);
        }
    }

    @Override public void pollDeviceChanges(IntConsumer connect, IntConsumer disconnect) {
        // Outlands pumps the shared SDL event queue. Check for new devices periodically;
        // disconnected handles are detected when the manager samples their state.
        long now = System.nanoTime();
        if (nextDiscovery != 0 && now - nextDiscovery < 0) return;
        nextDiscovery = now + DISCOVERY_INTERVAL_NANOS;
        for (int id : devices()) connect.accept(id);
    }

    @Override public boolean isGamepad(int id) { return SDL_IsGamepad(id); }
    @Override public String guid(int id) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var guid = SDL_GetJoystickGUIDForID(id, SDL_GUID.malloc(stack));
            var buffer = stack.malloc(33);
            SDL_GUIDToString(guid, buffer);
            return memUTF8(buffer, 32);
        }
    }
    @Override public int addMapping(String mapping) { return SDL_AddGamepadMapping(mapping); }

    @Override public Device openDevice(int id) {
        boolean gamepad = isGamepad(id);
        long handle = gamepad ? SDL_OpenGamepad(id) : SDL_OpenJoystick(id);
        if (handle == 0L) throw new IllegalStateException("Failed to open SDL controller " + id);
        return new OpenDevice(handle, gamepad);
    }

    @Override public void close() {
        // Outlands owns the SDL subsystem and shuts it down with the game.
    }

    private record OpenDevice(long handle, boolean isGamepad) implements Device {
        @Override public String name() {
            return isGamepad() ? SDL_GetGamepadName(handle) : SDL_GetJoystickName(handle);
        }

        @Override public String serial() {
            return isGamepad() ? SDL_GetGamepadSerial(handle) : SDL_GetJoystickSerial(handle);
        }

        @Override public String path() {
            return isGamepad() ? SDL_GetGamepadPath(handle) : SDL_GetJoystickPath(handle);
        }

        @Override public boolean isConnected() {
            return isGamepad() ? SDL_GamepadConnected(handle) : SDL_JoystickConnected(handle);
        }

        @Override public int axisCount() {
            return SDL_GetNumJoystickAxes(handle);
        }

        @Override public int buttonCount() {
            return SDL_GetNumJoystickButtons(handle);
        }

        @Override public int hatCount() {
            return SDL_GetNumJoystickHats(handle);
        }

        @Override public boolean hasAxis(int index) {
            return SDL_GamepadHasAxis(handle, index);
        }

        @Override public boolean hasButton(int index) {
            return SDL_GamepadHasButton(handle, index);
        }

        @Override public short axis(int index) {
            return isGamepad() ? SDL_GetGamepadAxis(handle, index) : SDL_GetJoystickAxis(handle, index);
        }

        @Override public boolean button(int index) {
            return isGamepad() ? SDL_GetGamepadButton(handle, index) : SDL_GetJoystickButton(handle, index);
        }

        @Override public byte hat(int index) {
            return SDL_GetJoystickHat(handle, index);
        }

        @Override public String mapping() {
            if (!isGamepad) return "<joystick>";
            long value = nSDL_GetGamepadMapping(handle);
            if (value == 0L) return "";
            try {
                return memUTF8(value);
            } finally {
                org.lwjgl.sdl.SDLStdinc.nSDL_free(value);
            }
        }
        @Override public void close() {
            if (isGamepad()) SDL_CloseGamepad(handle);
            else SDL_CloseJoystick(handle);
        }
    }
}
