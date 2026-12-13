package neofontrender.addons.mixin;

import net.minecraft.client.renderer.RenderGlobal;
import net.minecraftforge.client.ForgeHooksClient;
import neofontrender.addons.loading.WorldLoadingSnapshotManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ForgeHooksClient.class, remap = false)
public abstract class MixinForgeHooksClientWorldSnapshot {
    // Inside the callee: after Actinium's caller-side Iris resolve, before any event listener.
    @Inject(method = "dispatchRenderLast", at = @At("HEAD"), require = 1)
    private static void nfrUi$beforeRenderLast(RenderGlobal context, float ticks, CallbackInfo ci) {
        WorldLoadingSnapshotManager.INSTANCE.captureWorldBeforeRenderLast(context);
    }
}
