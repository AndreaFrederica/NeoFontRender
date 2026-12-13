package neofontrender.addons.mixin.compat;

import neofontrender.addons.hud.SimpleDifficultyHud;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.charles445.simpledifficulty.client.gui.ThirstGui", priority = 1100, remap = false)
public abstract class MixinSimpleDifficultyThirstGui {
    // Run before LemonSkin's HEAD underlay. Never cancel Forge's AIR event here.
    @Inject(method = "onPreRenderGameOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void nfrUi$drawThirst(RenderGameOverlayEvent.Pre event, CallbackInfo ci) {
        if (SimpleDifficultyHud.draw(event)) ci.cancel();
    }
}
