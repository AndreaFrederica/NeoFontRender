package neofontrender.addons.hud.compositor;

import net.minecraft.client.renderer.OpenGlHelper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real-driver regression coverage; opt in with -PtestOpenGl=true on a desktop. */
@EnabledIfSystemProperty(named = "nfr.test.opengl", matches = "true")
class HudGlStateSnapshotGlTest {
    private static long window;
    private static int originalDefaultTexture;
    private static final int[] framebuffers = new int[2];
    private static final int[] renderbuffers = new int[2];

    @BeforeAll
    static void createContext() {
        assertTrue(GLFW.glfwInit(), "GLFW initialization requires a desktop GL driver");
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_COMPAT_PROFILE);
        window = GLFW.glfwCreateWindow(32, 32, "HUD framebuffer regression", 0, 0);
        assertNotEquals(0L, window, "A compatibility-profile GL context is required");
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        originalDefaultTexture = OpenGlHelper.defaultTexUnit;
        // The test uses Minecraft's state cache without starting the game client.
        OpenGlHelper.defaultTexUnit = GL13.GL_TEXTURE0;
        for (int i = 0; i < framebuffers.length; i++) {
            framebuffers[i] = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffers[i]);
            renderbuffers[i] = GL30.glGenRenderbuffers();
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, renderbuffers[i]);
            GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL11.GL_RGBA8, 32, 32);
            GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL30.GL_RENDERBUFFER, renderbuffers[i]);
            assertEquals(GL30.GL_FRAMEBUFFER_COMPLETE,
                    GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER));
        }
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
    }

    @AfterAll
    static void destroyContext() {
        if (window != 0) {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
            for (int framebuffer : framebuffers) GL30.glDeleteFramebuffers(framebuffer);
            for (int renderbuffer : renderbuffers) GL30.glDeleteRenderbuffers(renderbuffer);
            OpenGlHelper.defaultTexUnit = originalDefaultTexture;
            GL.setCapabilities(null);
            GLFW.glfwDestroyWindow(window);
        }
        GLFW.glfwTerminate();
    }

    @Test
    void restoresFramebufferAfterShaderUnbindsItsOutput() {
        verifyRestore(framebuffers[0], framebuffers[0], 0);
    }

    @Test
    void preservesSeparateDrawAndReadFramebuffers() {
        verifyRestore(framebuffers[0], framebuffers[1], 0);
    }

    @Test
    void restoresDefaultFramebufferAfterAnOffscreenPass() {
        verifyRestore(0, 0, framebuffers[0]);
    }

    @Test
    void nestedSnapshotsRestoreTheirOwnTargets() {
        bind(framebuffers[0], framebuffers[1]);
        try (HudGlStateSnapshot outer = HudGlStateSnapshot.capture()) {
            bind(0, 0);
            try (HudGlStateSnapshot inner = HudGlStateSnapshot.capture()) {
                bind(framebuffers[1], framebuffers[0]);
            }
            assertBindings(0, 0);
        }
        assertBindings(framebuffers[0], framebuffers[1]);
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
    }

    private static void verifyRestore(int draw, int read, int temporaryFramebuffer) {
        bind(draw, read);
        int drawBuffer = GL11.glGetInteger(GL11.GL_DRAW_BUFFER);
        int readBuffer = GL11.glGetInteger(GL11.GL_READ_BUFFER);
        HudGlStateSnapshot snapshot = HudGlStateSnapshot.capture();
        try (snapshot) {
            bind(temporaryFramebuffer, temporaryFramebuffer);
        }
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError(), "Closing must restore valid buffer selections");
        assertBindings(draw, read);
        assertEquals(drawBuffer, GL11.glGetInteger(GL11.GL_DRAW_BUFFER));
        assertEquals(readBuffer, GL11.glGetInteger(GL11.GL_READ_BUFFER));

        // A second close must not pop another attribute frame or change the current target.
        bind(temporaryFramebuffer, temporaryFramebuffer);
        snapshot.close();
        assertBindings(temporaryFramebuffer, temporaryFramebuffer);
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
    }

    private static void bind(int draw, int read) {
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
    }

    private static void assertBindings(int draw, int read) {
        assertEquals(draw, GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING));
        assertEquals(read, GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING));
    }
}
