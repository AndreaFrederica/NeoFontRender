package neofontrender.addons.tooltips;

import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** Captures food data for UIE's shared tooltip visual plan. */
final class FoodTooltipHandler {
    @SubscribeEvent(priority = EventPriority.LOW)
    public void capture(ItemTooltipEvent event) {
        QuarkTooltipVisuals.captureFoodTooltip(event);
    }
}
