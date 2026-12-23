package neofontrender.addons.mixin.compat;

import net.minecraft.client.gui.GuiScreen;
import neofontrender.addons.tooltips.ThaumcraftTooltipCompat;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import net.minecraft.client.renderer.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import neofontrender.addons.effects.ScreenEffectsRenderer;

/** Prevents TC6's legacy depth-equal pass from rejecting the research background. */
@Pseudo
@Mixin(targets = "thaumcraft.client.gui.GuiResearchBrowser", remap = false)
public abstract class MixinThaumcraftResearchBrowserBackground {
    // Only the node call adds (+3,-3). The timed notification is in drawScreen.
    @ModifyArgs(method = "genResearchBackgroundFixedPost(IIFII)V", require = 0, remap = false,
            at = @At(value = "INVOKE", remap = false, target = "Lthaumcraft/client/lib/UtilsFX;drawCustomTooltip("
                    + "Lnet/minecraft/client/gui/GuiScreen;Lnet/minecraft/client/gui/FontRenderer;Ljava/util/List;III)V"))
    private void nfrUi$nodeAnchor(Args args, int mouseX, int mouseY, float ticks, int left, int top) {
        if (!ThaumcraftTooltipCompat.isEnabled()) return;
        args.set(2, new ThaumcraftTooltipCompat.NodeLines(args.get(2)));
        args.set(3, mouseX);
        args.set(4, mouseY);
    }

    @Inject(method = "genResearchBackgroundFixedPre", at = @At("RETURN"),
            require = 0, remap = false)
    private void nfrUi$disableLegacyDepthEqual(int mouseX, int mouseY, float partialTicks,
                                                int guiLeft, int guiTop, CallbackInfo ci) {
        if (!ScreenEffectsRenderer.INSTANCE.drawBackground((GuiScreen) (Object) this)) return;
        GlStateManager.disableDepth();
    }
}
