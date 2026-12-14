package neofontrender.addons.api.camera;

/** Immutable viewport and projection parameters for one render sample. */
public final class CameraLens {
    public enum Projection { PERSPECTIVE, ORTHOGRAPHIC, TRANSITION }

    private final int width, height;
    private final double verticalFovDegrees, nearPlane, farPlane;
    private final Projection projection;
    private final double orthographicHeight, blend, slope, intercept;

    public CameraLens(int width, int height, double verticalFovDegrees,
                      double nearPlane, double farPlane) {
        this(width, height, verticalFovDegrees, nearPlane, farPlane,
                Projection.PERSPECTIVE, 16.0D);
    }

    public CameraLens(int width, int height, double verticalFovDegrees,
                      double nearPlane, double farPlane, Projection projection,
                      double orthographicHeight) {
        this(width, height, verticalFovDegrees, nearPlane, farPlane,
                projection == Projection.ORTHOGRAPHIC ? 1.0 : 0.0, orthographicHeight);
    }

    private CameraLens(int width, int height, double verticalFovDegrees,
                       double nearPlane, double farPlane, double amount, double orthographicHeight) {
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        this.verticalFovDegrees = clamp(verticalFovDegrees, 1.0D, 179.0D, 70.0D);
        this.nearPlane = Math.max(1.0E-6D, finite(nearPlane, 0.05D));
        this.farPlane = Math.max(this.nearPlane + 1.0E-6, finite(farPlane, 1024.0D));
        blend = clamp(amount, 0, 1, 0);
        projection = blend == 0 ? Projection.PERSPECTIVE : blend == 1 ? Projection.ORTHOGRAPHIC : Projection.TRANSITION;
        this.orthographicHeight = clamp(orthographicHeight, 0.1D, 4096.0D, 16.0D);
        slope = (1 - blend) * Math.tan(Math.toRadians(this.verticalFovDegrees) / 2);
        intercept = blend * this.orthographicHeight / 2;
    }

    public CameraLens withOrthographicBlend(double amount, double worldHeight) {
        return new CameraLens(width, height, verticalFovDegrees, nearPlane, farPlane, amount, worldHeight);
    }

    /** Allow terrain behind the eye while keeping the homogeneous divisor positive. */
    public CameraLens withNearDepth(double depth) {
        if (projection == Projection.PERSPECTIVE || !Double.isFinite(depth)
                || depth >= nearPlane || halfHeight(depth) <= 1.0E-6) return this;
        return new CameraLens(this, depth);
    }

    private CameraLens(CameraLens source, double depth) {
        width = source.width;
        height = source.height;
        verticalFovDegrees = source.verticalFovDegrees;
        nearPlane = depth;
        farPlane = source.farPlane;
        projection = source.projection;
        orthographicHeight = source.orthographicHeight;
        blend = source.blend;
        slope = source.slope;
        intercept = source.intercept;
    }

    // The homogeneous divisor is the visible half-height at positive view depth z.
    public double halfHeight(double z) { return intercept + slope * z; }
    public double slope() { return slope; }

    /** Column-major OpenGL matrix, eye space looks down -Z. Map near/far to -1/+1. */
    public float[] projectionMatrix() {
        double n = halfHeight(nearPlane), f = halfHeight(farPlane);
        double scale = (f + n) / (farPlane - nearPlane);
        return new float[] {
                (float) (1 / aspectRatio()), 0, 0, 0,
                0, 1, 0, 0,
                0, 0, (float) -scale, (float) -slope,
                0, 0, (float) (-n - nearPlane * scale), (float) intercept
        };
    }

    public int width() { return width; }
    public int height() { return height; }
    public double verticalFovDegrees() { return verticalFovDegrees; }
    public double aspectRatio() { return (double) width / height; }
    public double nearPlane() { return nearPlane; }
    public double farPlane() { return farPlane; }
    public Projection projection() { return projection; }
    public boolean isOrthographic() { return projection == Projection.ORTHOGRAPHIC; }
    public double orthographicHeight() { return orthographicHeight; }
    public double orthographicWidth() { return orthographicHeight * aspectRatio(); }
    private static double finite(double value, double fallback) { return Double.isFinite(value) ? value : fallback; }
    private static double clamp(double value, double min, double max, double fallback) {
        return Math.max(min, Math.min(max, finite(value, fallback)));
    }
}
