package neofontrender.addons.loading;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "nfr.test.opengl", matches = "true")
class WorldSnapshotBufferGlTest {
    @Test
    void isolatesWorldPixelsAndRestoresSeparateBindings() {
        assertTrue(GLFW.glfwInit());
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        long window = GLFW.glfwCreateWindow(32, 32, "World snapshot", 0, 0);
        assertNotEquals(0L, window);
        try {
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            int texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 3840, 32, 0,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            int source = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, source);
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, texture, 0);
            GL11.glClearColor(0, 0, 1, 1);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(0, 16, 3840, 16);
            GL11.glClearColor(1, 0, 0, 1);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 1);
            assertNull(WorldSnapshotBuffer.capture(source + 1, texture, 3840, 32));
            assertNull(WorldSnapshotBuffer.capture(source, texture + 1, 3840, 32));
            BufferedImage saved = WorldSnapshotBuffer.capture(source, texture, 3840, 32);
            assertNotNull(saved);
            assertEquals(source, GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING));
            assertEquals(0, GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING));
            assertEquals(1, GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS));
            assertTrue(GL11.glIsEnabled(GL11.GL_SCISSOR_TEST));
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glClearColor(0, 1, 0, 1);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            assertEquals(1920, saved.getWidth());
            assertEquals(16, saved.getHeight());
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 1920; x++) {
                    assertEquals(y < 8 ? 0xffff0000 : 0xff0000ff, saved.getRGB(x, y));
                }
            }
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        } finally {
            GL.setCapabilities(null);
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }
}
