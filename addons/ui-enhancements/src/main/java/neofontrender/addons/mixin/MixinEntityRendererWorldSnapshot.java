package neofontrender.addons.mixin;

import net.minecraft.client.renderer.EntityRenderer;
import neofontrender.addons.loading.WorldLoadingSnapshotManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class MixinEntityRendererWorldSnapshot {
    @Inject(method = "updateCameraAndRender", at = @At("HEAD"))
    private void nfrUi$beginSnapshotFrame(float ticks, long time, CallbackInfo ci) {
        WorldLoadingSnapshotManager.INSTANCE.beginFrame();
    }

    @Inject(method = "updateCameraAndRender", at = @At("RETURN"))
    private void nfrUi$endSnapshotFrame(float ticks, long time, CallbackInfo ci) {
        WorldLoadingSnapshotManager.INSTANCE.endFrame();
    }

    @Inject(method = "renderWorldPass", at = @At("HEAD"))
    private void nfrUi$enterPass(int pass, float ticks, long time, CallbackInfo ci) {
        WorldLoadingSnapshotManager.INSTANCE.enterPass(pass);
    }

    @Inject(method = "renderWorldPass", at = @At("RETURN"))
    private void nfrUi$leavePass(int pass, float ticks, long time, CallbackInfo ci) {
        WorldLoadingSnapshotManager.INSTANCE.leavePass();
    }
}
