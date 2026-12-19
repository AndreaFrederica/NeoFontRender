package neofontrender.addons.mixin;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import neofontrender.addons.api.camera.CameraAttitude;
import neofontrender.addons.api.camera.CameraFrame;
import neofontrender.addons.api.camera.CameraVector;
import org.lwjgl.util.glu.Project;
import net.minecraft.client.renderer.EntityRenderer;
import neofontrender.addons.api.camera.CameraApi;
import neofontrender.addons.camera.ActiniumCameraCompat;
import neofontrender.addons.api.camera.CameraLens;
import org.spongepowered.asm.mixin.Unique;
import org.lwjgl.BufferUtils;
import java.nio.FloatBuffer;
import net.minecraft.client.renderer.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Replaces only the world perspective matrix when UIE's authoritative lens is orthographic. */
@Mixin(EntityRenderer.class)
public abstract class MixinEntityRendererOrthographicProjection {
    @Unique private final FloatBuffer nfrUi$projection = BufferUtils.createFloatBuffer(16);
    @Unique private float[] nfrUi$worldProjection;
    @Unique private CameraFrame nfrUi$lastView;
    @Unique private int nfrUi$lastPerspective;

    @Redirect(method = "setupCameraTransform",
            at = @At(value = "INVOKE", remap = false,
                    target = "Lorg/lwjgl/util/glu/Project;gluPerspective(FFFF)V"),
            require = 1, expect = 1, allow = 1)
    private void nfrUi$applyInitialProjection(float fov, float aspect, float near, float far,
                                               float partialTicks, int pass) {
        CameraLens lens = CameraApi.hasLensProviders() ? CameraApi.lens(partialTicks) : null;
        float[] previous = nfrUi$worldProjection;
        nfrUi$worldProjection = lens == null || lens.projection() == CameraLens.Projection.PERSPECTIVE
                ? null : lens.projectionMatrix();
        if (ActiniumCameraCompat.handlesTerrain()) {
            ActiniumCameraCompat.beginProjection(nfrUi$worldProjection);
        } else if ((nfrUi$worldProjection != null && nfrUi$viewMoved(partialTicks))
                || !Arrays.equals(previous, nfrUi$worldProjection)) {
            // The final interpolated pose can change after the player stops or switches rigs.
            if (nfrUi$worldProjection == null) nfrUi$lastView = null;
            Minecraft.getMinecraft().renderGlobal.setDisplayListEntitiesDirty();
        }
        nfrUi$applyProjection(fov, aspect, near, far);
    }

    @Redirect(method = "renderWorldPass",
            at = @At(value = "INVOKE", remap = false,
                    target = "Lorg/lwjgl/util/glu/Project;gluPerspective(FFFF)V", ordinal = 1),
            require = 1, expect = 1, allow = 1)
    private void nfrUi$applyTerrainProjection(float fov, float aspect, float near, float far) {
        nfrUi$applyProjection(fov, aspect, near, far);
    }

    @Redirect(method = "renderCloudsCheck",
            at = @At(value = "INVOKE", remap = false,
                    target = "Lorg/lwjgl/util/glu/Project;gluPerspective(FFFF)V", ordinal = 1),
            require = 1, expect = 1, allow = 1)
    private void nfrUi$restoreTerrainProjection(float fov, float aspect, float near, float far) {
        nfrUi$applyProjection(fov, aspect, near, far);
    }

    @Unique
    private boolean nfrUi$viewMoved(float partialTicks) {
        CameraFrame view = CameraApi.getFrame(partialTicks);
        CameraFrame previous = nfrUi$lastView;
        int perspective = Minecraft.getMinecraft().gameSettings.thirdPersonView;
        boolean switched = perspective != nfrUi$lastPerspective;
        nfrUi$lastView = view;
        nfrUi$lastPerspective = perspective;
        if (previous == null || switched) return true;
        CameraVector a = previous.position(), b = view.position();
        CameraAttitude q = previous.viewAttitude(), r = view.viewAttitude();
        return a.x != b.x || a.y != b.y || a.z != b.z
                || q.x != r.x || q.y != r.y || q.z != r.z || q.w != r.w;
    }

    @Unique
    private void nfrUi$applyProjection(float fov, float aspect, float near, float far) {
        if (nfrUi$worldProjection == null) {
            Project.gluPerspective(fov, aspect, near, far);
            return;
        }
        // Vanilla owns matrix mode and identity resets, including hand and overlay passes.
        nfrUi$projection.clear();
        nfrUi$projection.put(nfrUi$worldProjection).flip();
        GlStateManager.multMatrix(nfrUi$projection);
    }
}
