package neofontrender.addons.mixin.compat;

import net.minecraftforge.client.event.RenderTooltipEvent;
import neofontrender.addons.tooltips.LemonSkinTooltipCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "ua.myxazaur.lemonskin.client.TooltipOverlayHandler", remap = false)
public abstract class MixinLemonSkinTooltipOverlay {
    @ModifyVariable(method = "renderModern", at = @At("HEAD"), argsOnly = true, require = 0)
    private RenderTooltipEvent.PostText nfrUi$alignFoodRows(RenderTooltipEvent.PostText event) {
        return LemonSkinTooltipCompat.align(event);
    }
}
