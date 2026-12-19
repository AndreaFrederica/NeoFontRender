package neofontrender.addons.api.camera;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OrthographicProjectionMathTest {
    @Test void orthographicViewportDoesNotDependOnDepth() {
        CameraLens lens = new CameraLens(1600, 900, 90, 0.1, 100)
                .withOrthographicBlend(1, 9);
        float[] m = lens.projectionMatrix();
        assertEquals(1.0 / lens.aspectRatio(), m[0], 1e-7);
        assertEquals(1, m[5], 1e-7);
        CameraMeasurement view = new CameraMeasurement(null, lens);
        for (double depth : new double[]{0.1, 100}) {
            assertEquals(0, view.project(new CameraVector(8, 0, depth)).pixelX(), 1e-7);
            assertEquals(1600, view.project(new CameraVector(-8, 0, depth)).pixelX(), 1e-7);
        }
        assertEquals(-1, (m[14] - 0.1 * m[10]) / m[15], 1e-6);
        assertEquals(1, (m[14] - 100 * m[10]) / m[15], 1e-6);
    }

    @Test void perspectiveAndOrthographicMatricesStayFiniteDuringTransition() {
        for (double amount : new double[]{0, 0.0001, 0.5, 0.9999, 1}) {
            float[] matrix = new CameraLens(800, 600, 70, 0.05, 1024)
                    .withOrthographicBlend(amount, 16).projectionMatrix();
            for (float value : matrix) assertTrue(Float.isFinite(value));
        }
    }

    @Test void extendedGroundDepthKeepsScreenQueriesConsistent() {
        CameraLens lens = new CameraLens(960, 540, 70, 0.05, 256)
                .withOrthographicBlend(1, 16).withNearDepth(-41);
        CameraMeasurement view = new CameraMeasurement(null, lens);
        assertTrue(view.isInsideFrustum(new CameraVector(0, 0, -40)));
        assertFalse(view.isInsideFrustum(new CameraVector(0, 0, -42)));
        CameraRay ray = view.screenRay(150, 510);
        assertEquals(0, ray.origin().z, 1e-6);
        assertEquals(510, view.project(ray.point(2)).pixelY(), 1e-6);
        float[] m = lens.projectionMatrix();
        assertEquals(-1, (m[14] + 41 * m[10]) / m[15], 1e-6);
        CameraLens transition = lens.withOrthographicBlend(0.2, 16);
        assertSame(transition, transition.withNearDepth(-100));
    }
}
