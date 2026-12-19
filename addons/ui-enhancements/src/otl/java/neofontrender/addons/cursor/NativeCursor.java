package neofontrender.addons.cursor;

import java.nio.ByteBuffer;
import java.util.function.LongSupplier;

import org.lwjgl.MainThread;
import org.lwjgl.opengl.Display;
import org.lwjgl.sdl.SDLMouse;
import org.lwjgl.sdl.SDLPixels;
import org.lwjgl.sdl.SDLSurface;

public final class NativeCursor {
    private NativeCursor() {}

    public static boolean available() {
        return Display.isCreated();
    }

    static long createStandard(CursorType type) {
        int shape = switch (type) {
            case TEXT -> SDLMouse.SDL_SYSTEM_CURSOR_TEXT;
            case LINK, BUTTON, GRAB, GRABBING -> SDLMouse.SDL_SYSTEM_CURSOR_POINTER;
            case CROSSHAIR -> SDLMouse.SDL_SYSTEM_CURSOR_CROSSHAIR;
            case RESIZE_HORIZONTAL -> SDLMouse.SDL_SYSTEM_CURSOR_EW_RESIZE;
            case RESIZE_VERTICAL -> SDLMouse.SDL_SYSTEM_CURSOR_NS_RESIZE;
            case RESIZE_DIAGONAL -> SDLMouse.SDL_SYSTEM_CURSOR_NWSE_RESIZE;
            case FORBIDDEN -> SDLMouse.SDL_SYSTEM_CURSOR_NOT_ALLOWED;
            case WAIT -> SDLMouse.SDL_SYSTEM_CURSOR_WAIT;
            case CUSTOM -> -1;
            default -> SDLMouse.SDL_SYSTEM_CURSOR_DEFAULT;
        };
        return shape < 0 ? 0L : MainThread.runOnMainThread((LongSupplier) () -> SDLMouse.SDL_CreateSystemCursor(shape));
    }

    static long createImage(ByteBuffer pixels, int width, int height, int x, int y) {
        return MainThread.runOnMainThread((LongSupplier) () -> {
            var surface = SDLSurface.SDL_CreateSurfaceFrom(width, height, SDLPixels.SDL_PIXELFORMAT_RGBA32, pixels, width * 4);
            if (surface == null) return 0L;
            try {
                return SDLMouse.SDL_CreateColorCursor(surface, x, y);
            } finally {
                SDLSurface.SDL_DestroySurface(surface);
            }
        });
    }

    static boolean apply(long cursor) {
        return available() && MainThread.runOnMainThread(() -> SDLMouse.SDL_SetCursor(
                cursor == 0L ? SDLMouse.SDL_GetDefaultCursor() : cursor));
    }

    static void destroy(long cursor) {
        MainThread.runOnMainThread(() -> SDLMouse.SDL_DestroyCursor(cursor));
    }

    public static void move(double x, double y) {
        if (!available()) return;
        MainThread.runOnMainThread(() -> {
            long window = SDLMouse.SDL_GetMouseFocus();
            if (window != 0L) SDLMouse.SDL_WarpMouseInWindow(window, (float) x, (float) y);
        });
    }

    public static boolean setHidden(boolean hidden) {
        return available() && MainThread.runOnMainThread(() -> hidden ? SDLMouse.SDL_HideCursor() : SDLMouse.SDL_ShowCursor());
    }
}
