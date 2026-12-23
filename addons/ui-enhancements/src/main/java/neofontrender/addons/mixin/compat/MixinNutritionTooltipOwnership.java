package neofontrender.addons.mixin.compat;

import neofontrender.addons.tooltips.QuarkTooltipVisuals;
import neofontrender.addons.hud.NutritionOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only gate external event subscribers. All measurement and painting belongs to UIE. */
@Pseudo
@Mixin(targets = {"ua.myxazaur.lemonskin.client.TooltipOverlayHandler",
        "ua.myxazaur.lemonskin.client.compat.ThirstTooltipHandler",
        "squeek.appleskin.client.TooltipOverlayHandler"}, remap = false)
public abstract class MixinNutritionTooltipOwnership {
    @Inject(method = "onItemTooltip", at = @At("HEAD"), cancellable = true, require = 0)
    private void nfrUi$skipTransportRows(CallbackInfo ci) {
        if (NutritionOptions.ENABLED.on() && QuarkTooltipVisuals.ownsModernTooltip()) ci.cancel();
    }

    @Inject(method = "onRenderTooltip", at = @At("HEAD"), cancellable = true, require = 0)
    private void nfrUi$skipDuplicate(CallbackInfo ci) {
        if (NutritionOptions.ENABLED.on() && QuarkTooltipVisuals.replaceOriginalDrawing()) ci.cancel();
    }
}
