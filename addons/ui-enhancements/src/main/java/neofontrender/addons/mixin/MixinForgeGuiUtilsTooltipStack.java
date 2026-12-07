package neofontrender.addons.mixin;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.client.config.GuiUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Prevents leaked {@code GuiUtils.cachedTooltipStack} values from polluting subsequent
 * plain-text tooltips when a caller invokes {@link GuiUtils#preItemToolTip} without a
 * matching {@link GuiUtils#postItemToolTip} or returns early before clearing it.
 */
@Mixin(value = GuiUtils.class, remap = false)
public abstract class MixinForgeGuiUtilsTooltipStack {
    @Inject(
            method = "drawHoveringText(Ljava/util/List;IIIIILnet/minecraft/client/gui/FontRenderer;)V",
            at = @At("RETURN")
    )
    private static void nfrUi$clearCachedTooltipStackAfterPlainDraw(
            List<String> textLines, int mouseX, int mouseY,
            int screenWidth, int screenHeight, int maxTextWidth,
            FontRenderer font, CallbackInfo ci) {
        GuiUtils.postItemToolTip();
    }

    @Inject(
            method = "drawHoveringText(Lnet/minecraft/item/ItemStack;Ljava/util/List;IIIIILnet/minecraft/client/gui/FontRenderer;)V",
            at = @At("RETURN")
    )
    private static void nfrUi$clearCachedTooltipStackAfterStackDraw(
            ItemStack stack, List<String> textLines, int mouseX, int mouseY,
            int screenWidth, int screenHeight, int maxTextWidth,
            FontRenderer font, CallbackInfo ci) {
        GuiUtils.postItemToolTip();
    }
}
