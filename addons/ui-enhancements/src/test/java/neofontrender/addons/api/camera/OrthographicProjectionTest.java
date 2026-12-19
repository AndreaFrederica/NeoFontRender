package neofontrender.addons.api.camera;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import java.nio.ByteBuffer;
import static org.junit.jupiter.api.Assertions.*;

class OrthographicProjectionTest {
    private final CameraLens base = new CameraLens(800, 400, 90, 0.5, 100);

    @Test void parallelRaysAndDepthIndependentBounds() {
        CameraMeasurement m = new CameraMeasurement(null, base.withOrthographicBlend(1, 10));
        CameraRay left = m.screenRay(0, 200), right = m.screenRay(800, 200);
        assertEquals(20, left.origin().subtract(right.origin()).length(), 1e-8);
        assertEquals(1, left.direction().dot(right.direction()), 1e-8);
        for (double z : new double[]{0.5, 80}) {
            assertEquals(80, m.projectBounds(new AxisAlignedBounds(new CameraVector(-1,-1,z),
                    new CameraVector(1,1,z+1))).width(), 1e-7);
            assertFalse(m.isWithinFrustum(new AxisAlignedBounds(new CameraVector(11,0,z),
                    new CameraVector(12,1,z+1))));
        }
        assertFalse(m.isInsideFrustum(new CameraVector(0,0,0.49)));
        assertFalse(m.isInsideFrustum(new CameraVector(0,0,101)));
        assertFalse(m.horizon().isVisible());
    }

    @Test void raysAndDepthMatchMatrixThroughTransition() {
        CameraAttitude view = CameraAttitude.fromMinecraftDegrees(90, 30, 55);
        CameraVector pos = new CameraVector(15, 3, 7);
        CameraFrame frame = new CameraFrame(1, 0, view, view, pos, pos, false);
        for (double amount : new double[]{0, 0.25, 0.75, 1}) {
            CameraLens lens = base.withOrthographicBlend(amount, 16);
            CameraMeasurement m = new CameraMeasurement(frame, lens);
            CameraRay ray = m.screenRay(600, 80);
            float[] matrix = lens.projectionMatrix();
            for (double depth : new double[]{0.5, 100}) {
                CameraVector world = ray.point(depth / ray.direction().dot(view.forward()));
                CameraVector v = m.worldToView(world);
                double w = matrix[15] - matrix[11] * v.z;
                assertEquals(0.5, -v.x * matrix[0] / w, 1e-6);
                assertEquals(0.6, v.y * matrix[5] / w, 1e-6);
                assertEquals(depth == 100 ? 1 : -1, (matrix[14] - v.z * matrix[10]) / w, 1e-6);
                assertEquals(600, m.project(world).pixelX(), 1e-6);
                assertEquals(80, m.project(world).pixelY(), 1e-6);
            }
        }
    }

    @Test @EnabledIfSystemProperty(named = "nfr.test.opengl", matches = "true")
    void equalSquaresRenderAtEqualSizeOnlyInOrthographicView() throws ReflectiveOperationException {
        assertTrue(GLFW.glfwInit());
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        long window = GLFW.glfwCreateWindow(128, 64, "Projection test", 0, 0);
        try {
            assertNotEquals(0L, window);
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            GL11.glViewport(0,0,128,64);
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            for (double blend : new double[]{0, 1, 0}) {
                GL11.glLoadIdentity();
                var buffer = org.lwjgl.BufferUtils.createFloatBuffer(16);
                buffer.put(base.withOrthographicBlend(blend, 8).projectionMatrix()).flip();
                // The standalone test JVM runs LWJGL 3 without the client loader's LWJGL 2 bridge.
                GL11.class.getMethod("glMultMatrixf", java.nio.FloatBuffer.class).invoke(null, buffer);
                for (int depth : new int[]{4, 16}) {
                    GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                    GL11.glBegin(GL11.GL_QUADS);
                    GL11.glVertex3i(-1,-1,-depth);
                    GL11.glVertex3i(1,-1,-depth);
                    GL11.glVertex3i(1,1,-depth);
                    GL11.glVertex3i(-1,1,-depth);
                    GL11.glEnd();
                    ByteBuffer pixels = ByteBuffer.allocateDirect(128 * 4);
                    GL11.glReadPixels(0,32,128,1,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixels);
                    int width = 0;
                    for (int i = 0; i < 128; i++) if (pixels.get(i * 4) != 0) width++;
                    assertEquals(blend == 1 ? 16 : 64 / depth, width);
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
