package neofontrender.addons.mixin.compat;

import neofontrender.addons.tooltips.LemonSkinTooltipCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

@Pseudo
@Mixin(targets = "ua.myxazaur.lemonskin.helpers.TooltipHelper", remap = false)
public abstract class MixinLemonSkinTooltipHelper {
    @Redirect(method = "reserveFoodTooltipSpace", at = @At(value = "INVOKE",
            target = "Ljava/util/List;add(Ljava/lang/Object;)Z"), require = 0)
    private static boolean nfrUi$markFoodRow(List<String> lines, Object placeholder) {
        return LemonSkinTooltipCompat.reserve(lines, (String) placeholder);
    }
}
