package neofontrender.addons.hud;

import neofontrender.addons.nutrition.NutritionNetwork;
import neofontrender.addons.nutrition.NutritionNetwork.Sample;
import neofontrender.addons.tooltips.AddonI18n;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.INetHandler;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;
import java.util.Locale;

final class NutritionClient {
    private static INetHandler connection;
    private static Sample latest;

    static void init() {
        NutritionNetwork.initialize((handler, sample) -> Minecraft.getMinecraft().addScheduledTask(() -> {
            if (handler == Minecraft.getMinecraft().getConnection()) {
                connection = handler;
                latest = sample;
            }
        }));
        MinecraftForge.EVENT_BUS.register(new NutritionClient());
    }

    @SubscribeEvent public void channels(FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
        if (event.getSide() == Side.CLIENT && event.getRegistrations().contains(NutritionNetwork.NAME)
                && "REGISTER".equals(event.getOperation())) NutritionNetwork.subscribe();
    }

    @SubscribeEvent public void disconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        var old = event.getManager();
        Minecraft.getMinecraft().addScheduledTask(() -> {
            if (connection == old.getNetHandler() || Minecraft.getMinecraft().getConnection() == null) {
                connection = null;
                latest = null;
            }
        });
    }

    private static Sample sample(EntityPlayer player) {
        return latest != null && connection == Minecraft.getMinecraft().getConnection()
                && player == Minecraft.getMinecraft().player && latest.entity() == player.getEntityId() ? latest : null;
    }
    static float saturation(EntityPlayer player) {
        Sample s = sample(player);
        return s == null ? player.getFoodStats().getSaturationLevel() : s.saturation();
    }
    static float exhaustion(EntityPlayer player) {
        Sample s = sample(player);
        return s == null ? AppleCoreCompat.exhaustion(player, NutritionNetwork.exhaustion(player)) : s.exhaustion();
    }
    static float waterExhaustion(EntityPlayer player, float local) {
        Sample s = sample(player);
        return s == null || s.thirstExhaustion() < 0 ? local : s.thirstExhaustion();
    }
    static String stats(String key, int level, float sat, float spent, float max) {
        String template = "waterStats".equals(key) ? NutritionOptions.waterFormat : NutritionOptions.foodFormat;
        if (template.isBlank()) return AddonI18n.tr(NutritionSettingsPage.PREFIX + key, level, format(sat), format(spent), format(max));
        return template.replace("%eM", format(max)).replace("%e", format(spent)).replace("%s", format(sat))
                .replace("%h", Integer.toString(level)).replace("%t", Integer.toString(level));
    }
    private static String format(float amount) { return String.format(Locale.ROOT, "%.2f", amount); }

    @SubscribeEvent public void debug(RenderGameOverlayEvent.Text event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!mc.gameSettings.showDebugInfo || mc.player == null || mc.isReducedDebug()) return;
        if (NutritionOptions.DEBUG_FOOD.on()) event.getLeft().add(stats("foodStats", mc.player.getFoodStats().getFoodLevel(),
                saturation(mc.player), exhaustion(mc.player), AppleCoreCompat.maximumExhaustion(mc.player)));
        if (NutritionOptions.DEBUG_WATER.on()) {
            String line = SimpleDifficultyHud.debug(mc.player);
            if (line != null) event.getLeft().add(line);
        }
    }
}
