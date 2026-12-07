package neofontrender.addons.mixin.compat;

import net.minecraftforge.client.event.RenderTooltipEvent;
import neofontrender.addons.tooltips.LemonSkinTooltipCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import neofontrender.addons.tooltips.QuarkTooltipVisuals;

@Pseudo
@Mixin(targets = "ua.myxazaur.lemonskin.client.TooltipOverlayHandler", remap = false)
public abstract class MixinLemonSkinTooltipOverlay {
    @Inject(method = "renderModern", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void nfrUi$suppressNativeFoodDrawing(CallbackInfo ci) {
        if (QuarkTooltipVisuals.replaceOriginalDrawing()) ci.cancel();
    }

    @ModifyVariable(method = "renderModern", at = @At("HEAD"), argsOnly = true, require = 0)
    private RenderTooltipEvent.PostText nfrUi$alignFoodRows(RenderTooltipEvent.PostText event) {
        return LemonSkinTooltipCompat.align(event);
    }
}
