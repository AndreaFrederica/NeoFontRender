package neofontrender.addons.camera;

import neofontrender.addons.api.camera.CameraAttitude;
import neofontrender.addons.api.camera.CameraVector;

/** Pure quaternion fly-camera integrator. It never references or mutates player state. */
final class DroneMotionController {
    private static final double MAX_FRAME_SECONDS = 0.05D;
    private CameraVector position;
    private CameraAttitude attitude;
    private CameraVector velocity = new CameraVector(0.0D, 0.0D, 0.0D);

    DroneMotionController(CameraVector position, CameraAttitude attitude) {
        this.position = position;
        this.attitude = attitude;
    }

    void look(int deltaX, int deltaY, boolean invertMouse) {
        double yaw = -deltaX * DroneCameraConfig.lookSensitivity;
        double pitch = deltaY * DroneCameraConfig.lookSensitivity * (invertMouse ? -1.0D : 1.0D);
        CameraAttitude yawDelta = CameraAttitude.axisAngle(new CameraVector(0.0D, 1.0D, 0.0D), yaw);
        CameraAttitude pitchDelta = CameraAttitude.axisAngle(new CameraVector(1.0D, 0.0D, 0.0D), pitch);
        attitude = yawDelta.multiply(attitude).multiply(pitchDelta);
    }

    void move(double localX, double localY, double localZ, double frameSeconds) {
        double dt = Math.max(0.0D, Math.min(MAX_FRAME_SECONDS, frameSeconds));
        boolean worldLift = DroneCameraConfig.worldVertical;
        CameraVector direction = attitude.rotate(new CameraVector(localX, worldLift ? 0 : localY, localZ));
        if (worldLift && localY != 0) {
            // Full lift must still win over forward while looking straight down. Blend analog triggers.
            double vertical = localY + direction.y * (1 - Math.min(1, Math.abs(localY)));
            direction = new CameraVector(direction.x, vertical, direction.z);
        }
        CameraVector targetVelocity = direction.scale(DroneCameraConfig.speed);
        double blend = DroneCameraConfig.translationResponse <= 0.0D ? 1.0D
                : 1.0D - Math.exp(-DroneCameraConfig.translationResponse * dt);
        velocity = velocity.scale(1.0D - blend).add(targetVelocity.scale(blend));
        position = position.add(velocity.scale(dt));
    }

    void roll(double axis, double frameSeconds) {
        double dt = Math.max(0.0D, Math.min(MAX_FRAME_SECONDS, frameSeconds));
        if (Math.abs(axis) < 1.0E-6D || dt == 0.0D) return;
        attitude = attitude.multiply(CameraAttitude.axisAngle(
                new CameraVector(0.0D, 0.0D, 1.0D),
                axis * Math.toRadians(DroneCameraConfig.rollSpeedDegrees) * dt));
    }

    void applyCollision(CameraVector resolved) {
        // A blocked component must not keep pushing against the surface on the next frame.
        if (resolved != position) {
            velocity = new CameraVector(resolved.x == position.x ? velocity.x : 0,
                    resolved.y == position.y ? velocity.y : 0,
                    resolved.z == position.z ? velocity.z : 0);
            position = resolved;
        }
    }

    CameraVector position() { return position; }
    CameraAttitude attitude() { return attitude; }
    CameraVector velocity() { return velocity; }
}
