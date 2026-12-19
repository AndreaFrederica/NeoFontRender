package neofontrender.addons.mixin.compat;

import neofontrender.addons.loading.LoadingTrace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.smd.loadingscreens.render.BackgroundRenderer", remap = false)
public abstract class MixinLoadingBackgroundTrace {
    @Inject(method = "render(Lnet/minecraft/client/Minecraft;II)Z", at = @At("RETURN"), require = 0)
    private static void uie$background(CallbackInfoReturnable<Boolean> ci) {
        LoadingTrace.mark(ci.getReturnValueZ() ? "LoadingScreens.draw" : "LoadingScreens.fallback");
    }
}
