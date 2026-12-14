package neofontrender.addons.camera;

import neofontrender.addons.compat.ClassPresenceChecker;
import org.apache.logging.log4j.LogManager;

import java.lang.reflect.Method;

/** Optional render-thread bridge. Only clear a projection previously submitted by UIE. */
public final class ActiniumCameraCompat {
    private static final boolean PRESENT = ClassPresenceChecker.isPresent("com.dhj.actinium.Actinium");
    private static Method groundNearPlane;
    private static Method setProjection;
    private static Method shaderPackInUse;
    private static Object iris;
    private static boolean submitted;
    private static String failure;

    static {
        if (PRESENT) {
            try {
                ClassLoader loader = ActiniumCameraCompat.class.getClassLoader();
                setProjection = Class.forName("com.dhj.actinium.api.render.terrain.TerrainProjection", false, loader)
                        .getMethod("setOrthographic", float[].class);
                groundNearPlane = setProjection.getDeclaringClass().getMethod("groundNearPlane",
                        double.class, double.class, double.class, double.class, double.class, double.class);
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi", false, loader);
                shaderPackInUse = api.getMethod("isShaderPackInUse");
                iris = api.getMethod("getInstance").invoke(null);
            } catch (ReflectiveOperationException | LinkageError error) {
                failure = "Actinium projection or Iris API unavailable";
            }
        }
    }

    private ActiniumCameraCompat() {}

    static String blockedReason() {
        if (!PRESENT || failure != null) return failure;
        try {
            return Boolean.TRUE.equals(shaderPackInUse.invoke(iris)) ? "Actinium Iris shader pack" : null;
        } catch (ReflectiveOperationException | LinkageError error) {
            failure = "Actinium shader state unavailable";
            return failure;
        }
    }

    static double groundNearPlane(double near, double extent, double growth, double downward,
                                  double clearance, double radius) {
        if (!PRESENT) {
            // At the bottom corner, clearance - extent = depth * (downward + growth).
            double depth = (clearance * 0.98 - extent) / (downward + growth);
            return Math.max(-radius, Math.min(near, depth));
        }
        try {
            return (double) groundNearPlane.invoke(null, near, extent, growth, downward, clearance, radius);
        } catch (ReflectiveOperationException | LinkageError error) {
            failure = "Actinium near plane unavailable";
            return near;
        }
    }

    public static boolean handlesTerrain() { return PRESENT; }

    public static void beginProjection(float[] matrix) {
        if (setProjection == null || (matrix == null && !submitted)) return;
        try {
            setProjection.invoke(null, (Object) matrix);
            submitted = matrix != null;
        } catch (ReflectiveOperationException | LinkageError error) {
            failure = "Actinium projection update failed";
            setProjection = null;
            LogManager.getLogger("UIE Camera").warn(failure, error);
        }
    }
}
