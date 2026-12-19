package neofontrender.addons.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.ResourceLocation;
import neofontrender.addons.api.camera.CameraBasis;
import neofontrender.addons.api.camera.CameraVector;
import neofontrender.addons.api.camera.CameraRegistration;
import neofontrender.addons.api.camera.CameraShaderCompatibility;
import neofontrender.addons.zoom.ZoomModule;
import neofontrender.addons.zoom.ZoomTransition;
import org.apache.logging.log4j.LogManager;
import neofontrender.addons.api.camera.CameraApi;
import neofontrender.addons.api.camera.CameraLens;
import neofontrender.addons.api.camera.CameraLensProvider;
import neofontrender.addons.api.camera.CameraFrame;
import neofontrender.addons.ui.UiEnhancementsConfig;
import neofontrender.addons.compat.CameraExternalCompat;
import neofontrender.api.config.NfrConfigFile;

/** User controlled orthographic lens, independent of the active camera rig. */
final class OrthographicCameraConfig {
    static boolean enabled;
    static double height = 16.0D;
    static int duration = 200;
    private static final ZoomTransition transition = new ZoomTransition();
    private static CameraRegistration registration;
    private static float blend;
    private static String blocked;

    private OrthographicCameraConfig() {}

    static void load() {
        NfrConfigFile file = UiEnhancementsConfig.file();
        file.define("camera.orthographic.enabled", false, "Use an orthographic projection for world rendering.");
        file.define("camera.orthographic.height", 16.0D, "Visible world height in orthographic projection.");
        file.define("camera.orthographic.transitionMs", 200, "Projection transition in milliseconds.");
        duration = file.getInt("camera.orthographic.transitionMs", 200, 0, 1000);
        enabled = file.getBoolean("camera.orthographic.enabled", false);
        height = file.getDouble("camera.orthographic.height", 16.0D, 2, 128);
        file.save();
    }

    static void save() {
        UiEnhancementsConfig.file().set("camera.orthographic.enabled", enabled)
                .set("camera.orthographic.height", height)
                .set("camera.orthographic.transitionMs", duration).save();
    }

    static void reset() {
        if (registration != null) registration.close();
        registration = null;
        transition.reset();
        blend = 0;
    }

    static void beginFrame() {
        if (!enabled && registration == null) return;
        String reason = CameraExternalCompat.internalCameraAllowed() ? null : CameraExternalCompat.failClosedReason();
        if (reason == null && ShaderCameraCompat.type() != CameraShaderCompatibility.NONE)
            reason = "external shader renderer";
        if (reason == null) reason = ActiniumCameraCompat.blockedReason();
        if (reason != null) {
            if (!reason.equals(blocked)) LogManager.getLogger("UIE Camera").warn(
                    "Orthographic projection disabled: {}", reason);
            blocked = reason;
            reset();
            return;
        }
        blocked = null;
        blend = transition.update(enabled, System.nanoTime(), duration);
        if (!enabled && blend == 0) reset();
        else if (registration == null) registration = CameraApi.registerLensProvider(PROVIDER);
    }

    private static final CameraLensProvider PROVIDER = new CameraLensProvider() {
        private final ResourceLocation id = new ResourceLocation("neofontrender_ui_enhancements", "orthographic");
        @Override public ResourceLocation id() { return id; }
        @Override public int priority() { return Integer.MIN_VALUE; }
        @Override public CameraLens lens(CameraFrame frame, float partialTicks, CameraLens fallback) {
            CameraLens lens = fallback.withOrthographicBlend(blend, height * ZoomModule.projectionScale());
            CameraBasis basis = frame.viewBasis();
            double downward = -basis.forward().y;
            Minecraft mc = Minecraft.getMinecraft();
            if (blend <= 0 || downward <= 0 || mc.world == null) return lens;
            double vertical = Math.abs(basis.up().y) + lens.aspectRatio() * Math.abs(basis.right().y);
            double extent = vertical * lens.halfHeight(0);
            if (extent <= 0) return lens;
            CameraVector eye = frame.position();
            Vec3d start = new Vec3d(eye.x, eye.y, eye.z);
            RayTraceResult floor = mc.world.rayTraceBlocks(start, start.add(0, -extent - 1, 0), true, true, false);
            if (floor == null || floor.hitVec.y >= eye.y) return lens;
            double depth = ActiniumCameraCompat.groundNearPlane(lens.nearPlane(), extent,
                    vertical * lens.slope(), downward, eye.y - floor.hitVec.y,
                    Math.max(1, mc.gameSettings.renderDistanceChunks - 1) * 16.0);
            return lens.withNearDepth(depth);
        }
    };
}
