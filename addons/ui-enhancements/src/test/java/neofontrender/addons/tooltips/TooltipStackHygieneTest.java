package neofontrender.addons.tooltips;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.client.config.GuiUtils;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TooltipStackHygieneTest {
    @Test
    void tooltipModuleClearsLeakedForgeCachedTooltipStackAtScreenAndFrameBoundaries() throws Exception {
        // Forge GuiUtils exposes preItemToolTip/postItemToolTip without a public getter for cachedTooltipStack.
        Field cachedField = GuiUtils.class.getDeclaredField("cachedTooltipStack");
        cachedField.setAccessible(true);
        ItemStack sentinel = new ItemStack((Item) null);
        TooltipModule module = new TooltipModule();
        try {
            GuiUtils.preItemToolTip(sentinel);
            module.screenChanged(new GuiOpenEvent(null));
            assertSame(ItemStack.EMPTY, cachedField.get(null));

            GuiUtils.preItemToolTip(sentinel);
            module.clearStaleTooltipStackBeforePostDraw(
                    new GuiScreenEvent.DrawScreenEvent.Post(null, 0, 0, 0.0F));
            assertSame(ItemStack.EMPTY, cachedField.get(null));

            GuiUtils.preItemToolTip(sentinel);
            module.clearStaleTooltipStackAfterPostDraw(
                    new GuiScreenEvent.DrawScreenEvent.Post(null, 0, 0, 0.0F));
            assertSame(ItemStack.EMPTY, cachedField.get(null));
        } finally {
            GuiUtils.postItemToolTip();
        }
    }

    @Test
    void forgeGuiUtilsTooltipStackMixinClearsCacheOnBothDrawHoveringTextOverloads() {
        String path = "neofontrender/addons/mixin/MixinForgeGuiUtilsTooltipStack.class";
        InputStream stream = TooltipStackHygieneTest.class.getClassLoader().getResourceAsStream(path);
        assertNotNull(stream, path);
        try (InputStream input = stream) {
            String bytecode = new String(input.readAllBytes(), StandardCharsets.ISO_8859_1);
            assertTrue(bytecode.contains(
                    "drawHoveringText(Ljava/util/List;IIIIILnet/minecraft/client/gui/FontRenderer;)V"));
            assertTrue(bytecode.contains(
                    "drawHoveringText(Lnet/minecraft/item/ItemStack;Ljava/util/List;IIIIILnet/minecraft/client/gui/FontRenderer;)V"));
            assertTrue(bytecode.contains("postItemToolTip"));
        } catch (Exception error) {
            throw new AssertionError("Failed to read " + path, error);
        }
    }
}
