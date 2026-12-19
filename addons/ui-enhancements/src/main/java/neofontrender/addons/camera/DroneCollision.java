package neofontrender.addons.camera;

import net.minecraft.util.math.AxisAlignedBB;
import neofontrender.addons.api.camera.CameraVector;

import java.util.List;

/** Sweep the camera center against block boxes expanded by the camera half-size. */
final class DroneCollision {
    static final double RADIUS = 0.1;
    static final double MARGIN = 1.0E-6;

    private DroneCollision() {}

    static CameraVector slide(CameraVector from, CameraVector to, List<AxisAlignedBB> boxes) {
        if (boxes.isEmpty()) return to;
        double[] start = {from.x, from.y, from.z};
        double[] end = {to.x, to.y, to.z};
        double[] low = new double[3], high = new double[3];
        // Each impact removes one axis. The remaining segment stays inside the original sweep.
        for (int pass = 0; pass < 3; pass++) {
            double first = 1;
            int blocked = -1;
            double limit = 0;
            for (AxisAlignedBB box : boxes) {
                low[0] = box.minX - RADIUS; high[0] = box.maxX + RADIUS;
                low[1] = box.minY - RADIUS; high[1] = box.maxY + RADIUS;
                low[2] = box.minZ - RADIUS; high[2] = box.maxZ + RADIUS;
                double enter = Double.NEGATIVE_INFINITY, exit = Double.POSITIVE_INFINITY;
                int normal = -1;
                for (int axis = 0; axis < 3; axis++) {
                    double delta = end[axis] - start[axis];
                    if (delta == 0) {
                        if (start[axis] <= low[axis] || start[axis] >= high[axis]) {
                            exit = 0;
                            break;
                        }
                        continue;
                    }
                    double a = (low[axis] - start[axis]) / delta;
                    double b = (high[axis] - start[axis]) / delta;
                    double near = Math.min(a, b);
                    if (near > enter) {
                        enter = near;
                        normal = axis;
                    }
                    exit = Math.min(exit, Math.max(a, b));
                }
                if (exit <= 0 || enter >= exit || enter > first || normal < 0) continue;
                if (enter < 0) {
                    // A block appeared around the camera, or collision was just enabled.
                    // Permit escape and tangential motion, but don't sink farther into a face.
                    normal = nearestFace(start, low, high);
                    double delta = end[normal] - start[normal];
                    double center = (low[normal] + high[normal]) * 0.5;
                    if ((center - start[normal]) * delta <= 0) continue;
                    enter = 0;
                }
                if (enter == first && blocked >= 0) continue;
                first = enter;
                blocked = normal;
                limit = end[normal] > start[normal]
                        ? Math.max(start[normal], low[normal] - MARGIN)
                        : Math.min(start[normal], high[normal] + MARGIN);
            }
            if (blocked < 0) return pass == 0 ? to : new CameraVector(end[0], end[1], end[2]);
            for (int axis = 0; axis < 3; axis++) start[axis] += (end[axis] - start[axis]) * first;
            start[blocked] = end[blocked] = limit;
        }
        return new CameraVector(end[0], end[1], end[2]);
    }

    private static int nearestFace(double[] point, double[] low, double[] high) {
        int closest = 0;
        double distance = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            double depth = Math.min(point[axis] - low[axis], high[axis] - point[axis]);
            if (depth < distance) {
                distance = depth;
                closest = axis;
            }
        }
        return closest;
    }
}
