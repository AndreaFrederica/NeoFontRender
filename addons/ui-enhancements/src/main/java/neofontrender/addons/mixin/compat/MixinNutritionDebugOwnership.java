package neofontrender.addons.mixin.compat;

import neofontrender.addons.hud.NutritionOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {"ua.myxazaur.lemonskin.client.DebugInfoHandler", "squeek.appleskin.client.DebugInfoHandler"}, remap = false)
public abstract class MixinNutritionDebugOwnership {
    @Inject(method = "onTextRender", at = @At("HEAD"), cancellable = true, require = 0)
    private void nfrUi$skipDuplicate(CallbackInfo ci) {
        if (NutritionOptions.ENABLED.on()) ci.cancel();
    }
}
