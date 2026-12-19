package neofontrender.mixin.books;

import net.minecraft.client.gui.FontRenderer;
import neofontrender.core.config.NeofontrenderConfig;
import neofontrender.core.font.linebreak.BookTextLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "slimeknights.mantle.client.gui.book.TextDataRenderer", remap = false)
public abstract class MixinMantleText {
    @Inject(method = "cropStringBySize(Ljava/lang/String;Ljava/lang/String;IIILnet/minecraft/client/gui/FontRenderer;F)[Ljava/lang/String;",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void nfr$crop(String text, String style, int width, int height, int firstWidth,
                                 FontRenderer font, float scale, CallbackInfoReturnable<String[]> cir) {
        if (scale <= 0 || width <= 0 || NeofontrenderConfig.useVanillaEngine()
                || !NeofontrenderConfig.compatTinkersAntique()) return;
        cir.setReturnValue(BookTextLayout.crop(font, text, style, width, height, firstWidth, scale));
    }
}
