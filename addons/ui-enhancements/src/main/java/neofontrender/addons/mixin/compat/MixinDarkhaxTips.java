package neofontrender.addons.mixin.compat;

import neofontrender.addons.loading.LoadingTrace;
import neofontrender.addons.loading.WorldLoadingConfig;
import neofontrender.addons.tips.TipManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.darkhax.tips.TipsAPI", remap = false)
public abstract class MixinDarkhaxTips {
    @Inject(method = "renderTip()V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void uie$overlay(CallbackInfo ci) {
        boolean hide = WorldLoadingConfig.suppressTipsOverlay();
        LoadingTrace.mark(hide ? "Tips.blocked" : "Tips.render");
        if (hide) ci.cancel();
    }

    @Inject(method = "reloadTips()V", at = @At("RETURN"), require = 0)
    private static void uie$refresh(CallbackInfo ci) {
        TipManager.INSTANCE.invalidateExternal();
    }
}
