package neofontrender.addons.camera;

import net.minecraft.util.math.AxisAlignedBB;
import neofontrender.addons.api.camera.CameraAttitude;
import neofontrender.addons.api.camera.CameraVector;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DroneCollisionTest {
    private static final AxisAlignedBB FLOOR = new AxisAlignedBB(-10, -1, -10, 10, 0, 10);
    private static final AxisAlignedBB WALL = new AxisAlignedBB(2, 0, -10, 3, 4, 10);

    @Test void slidesAcrossFloorAndWallInOneFrame() {
        CameraVector result = DroneCollision.slide(new CameraVector(0, 1, 0), new CameraVector(3, -2, 4),
                List.of(WALL, FLOOR));
        assertEquals(1.9, result.x, 2e-6);
        assertEquals(0.1, result.y, 2e-6);
        assertEquals(4, result.z);
    }

    @Test void contactAndHighSpeedCannotTunnelThroughThinObstacle() {
        AxisAlignedBB plate = new AxisAlignedBB(2, 0, -1, 2.01, 2, 1);
        for (double x : new double[]{-6, 1.9, 1.899999999}) {
            CameraVector result = DroneCollision.slide(new CameraVector(x, 1, 0), new CameraVector(6, 1, 0), List.of(plate));
            assertEquals(1.9, result.x, 2e-6);
            assertTrue(result.x <= 1.9);
        }
        CameraVector diagonal = DroneCollision.slide(new CameraVector(-6, 1, -4), new CameraVector(10, 1, 4), List.of(plate));
        assertEquals(1.9, diagonal.x, 2e-6);
        assertEquals(4, diagonal.z);
    }

    @Test void canEscapeAnOverlapAndStillHitTheNextBlock() {
        CameraVector start = new CameraVector(0, .05, 0);
        CameraVector end = new CameraVector(0, 1, 0);
        assertSame(end, DroneCollision.slide(start, end, List.of(FLOOR)));
        assertEquals(.05, DroneCollision.slide(start, new CameraVector(0, -1, 0), List.of(FLOOR)).y);
        assertEquals(1.9, DroneCollision.slide(start, new CameraVector(4, 1, 0), List.of(FLOOR, WALL)).x, 2e-6);
    }

    @Test void touchingSurfaceDoesNotConsumeTangentialInertia() {
        var motion = new DroneMotionController(new CameraVector(0, .1, 0), CameraAttitude.IDENTITY);
        motion.move(0, -1, 1, .05);
        double speed = motion.velocity().z;
        motion.applyCollision(DroneCollision.slide(new CameraVector(0, .1, 0), motion.position(), List.of(FLOOR)));
        assertEquals(0, motion.velocity().y);
        assertTrue(speed > 0);
        assertEquals(speed, motion.velocity().z);
        motion.move(0, 1, 0, .05);
        assertTrue(motion.position().y > .1);
    }

    @Test void worldLiftIgnoresPitchAndRollButLocalLiftIsStillAvailable() {
        boolean old = DroneCameraConfig.worldVertical;
        try {
            for (boolean world : new boolean[]{true, false}) {
                DroneCameraConfig.worldVertical = world;
                var motion = new DroneMotionController(new CameraVector(0, 0, 0),
                        CameraAttitude.fromMinecraftDegrees(90, 15, 35));
                motion.move(0, 1, 0, .05);
                assertTrue(motion.position().length() > 0);
                assertEquals(world ? motion.position().length() : 0, motion.position().y, 1e-9);
                if (world) {
                    var dive = new DroneMotionController(new CameraVector(0, 0, 0),
                            CameraAttitude.fromMinecraftDegrees(90, 0, 0));
                    dive.move(0, 1, 1, .05);
                    assertTrue(dive.position().y > 0);
                }
            }
        } finally {
            DroneCameraConfig.worldVertical = old;
        }
    }
}
