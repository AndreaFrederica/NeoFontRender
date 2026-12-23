package neofontrender.mixin.books;

import net.minecraft.client.gui.FontRenderer;
import neofontrender.core.config.NeofontrenderConfig;
import neofontrender.core.font.linebreak.BookTextLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import slimeknights.mantle.client.book.data.BookData;
import slimeknights.mantle.client.book.data.element.TextData;
import slimeknights.mantle.client.gui.book.TextDataRenderer;
import slimeknights.mantle.client.gui.book.element.BookElement;
import slimeknights.mantle.client.gui.book.element.ElementText;

import java.util.ArrayList;

@Pseudo
@Mixin(targets = "slimeknights.tconstruct.library.book.content.ContentMaterial", remap = false)
public abstract class MixinMaterialPage {
    @Inject(method = "build", at = @At("RETURN"), require = 0, remap = false)
    private void nfr$spaceStats(BookData book, ArrayList<BookElement> elements, boolean right, CallbackInfo ci) {
        if (NeofontrenderConfig.useVanillaEngine() || !NeofontrenderConfig.compatTinkersAntique()) return;
        // The head column is the first multi-span stat block. Move the whole extra group
        // (icon, heading and body), never the handle column or the sidebar item previews.
        FontRenderer font = book.fontRenderer;
        ElementText head = null;
        for (BookElement element : elements) {
            if (!(element instanceof ElementText)) continue;
            ElementText block = (ElementText) element;
            if (block.text.length < 2) continue;
            if (head == null) {
                head = block;
                continue;
            }
            if (block.x != head.x || block.y <= head.y) continue;
            int bottom = head.y;
            for (TextData span : head.text) {
                if (span == null || span.text == null || "\n".equals(span.text)) continue;
                String value = TextDataRenderer.translateString(span.text);
                String[] rows = BookTextLayout.crop(font, value, "", head.width, head.height, head.width, span.scale);
                bottom += rows.length * font.FONT_HEIGHT;
                // Mantle automatically advances at an exact fit before the explicit newline.
                if (font.getStringWidth(rows[rows.length - 1]) * span.scale >= head.width) bottom += font.FONT_HEIGHT;
            }
            int heading = block.y - 12;
            int delta = bottom + 3 - heading;
            if (delta > 0) {
                for (BookElement member : elements) {
                    if (member.x >= block.x && member.x < block.x + block.width
                            && member.y >= heading && member.y <= block.y) member.y += delta;
                }
            }
            return;
        }
    }
}
