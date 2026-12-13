package neofontrender.addons.tooltips;

import neofontrender.addons.hud.NutritionOptions;
import net.minecraft.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import java.util.List;

/** RecipeBookPage passes only text to GuiUtils. Match its original title by identity, never by translated name. */
final class FoodTooltipHandler {
    private static String title;
    private static ItemStack output;
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void capture(ItemTooltipEvent event) {
        if (!NutritionOptions.RECIPE_BOOK.on() || event.getToolTip().isEmpty()) return;
        title = event.getToolTip().get(0);
        output = event.getItemStack();
    }
    @SubscribeEvent public void clear(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END) { title = null; output = null; }
    }
    static ItemStack resolve(ItemStack stack, List<String> lines) {
        if (stack != null && !stack.isEmpty()) return stack;
        return NutritionOptions.RECIPE_BOOK.on() && title != null && lines.get(0) == title ? output : stack;
    }
}
