package neofontrender.addons.cursor;

import java.nio.ByteBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWImage;

public final class NativeCursor {
    private NativeCursor() {}

    public static boolean available() {
        return GLFW.glfwGetCurrentContext() != 0L;
    }

    static long createStandard(CursorType type) {
        int shape = switch (type) {
            case TEXT -> GLFW.GLFW_IBEAM_CURSOR;
            case LINK, BUTTON, GRAB, GRABBING -> GLFW.GLFW_HAND_CURSOR;
            case CROSSHAIR -> GLFW.GLFW_CROSSHAIR_CURSOR;
            case RESIZE_HORIZONTAL -> GLFW.GLFW_HRESIZE_CURSOR;
            case RESIZE_VERTICAL -> GLFW.GLFW_VRESIZE_CURSOR;
            case FORBIDDEN -> GLFW.GLFW_NOT_ALLOWED_CURSOR;
            case CUSTOM -> -1;
            default -> GLFW.GLFW_ARROW_CURSOR;
        };
        return shape < 0 ? 0 : GLFW.glfwCreateStandardCursor(shape);
    }

    static long createImage(ByteBuffer pixels, int width, int height, int x, int y) {
        try (GLFWImage image = GLFWImage.malloc()) {
            return GLFW.glfwCreateCursor(image.width(width).height(height).pixels(pixels), x, y);
        }
    }

    static boolean apply(long cursor) {
        long window = GLFW.glfwGetCurrentContext();
        if (window == 0L) return false;
        GLFW.glfwSetCursor(window, cursor);
        return true;
    }

    static void destroy(long cursor) {
        GLFW.glfwDestroyCursor(cursor);
    }

    public static void move(double x, double y) {
        GLFW.glfwSetCursorPos(GLFW.glfwGetCurrentContext(), x, y);
    }

    public static boolean setHidden(boolean hidden) {
        long window = GLFW.glfwGetCurrentContext();
        if (window == 0L) return false;
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, hidden ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL);
        return true;
    }
}
