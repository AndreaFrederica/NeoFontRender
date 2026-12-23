package neofontrender.addons.hud;

import neofontrender.addons.hud.api.HudBarSide;
import neofontrender.addons.hud.api.HudBarValue;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.GuiIngameForge;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.Loader;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class SimpleDifficultyHud {
    static final ResourceLocation ICONS = new ResourceLocation("simpledifficulty:textures/gui/thirsthud.png");
    private static final Arc3DHudBarRenderer RENDERER = new Arc3DHudBarRenderer();
    private static final String API = "com.charles445.simpledifficulty.api.";
    private static SimpleDifficultyHud bridge;
    private static boolean unavailable;
    private final Method enabled, data, level, hydration;
    private final Field display, drawSaturation;
    private final Object client;
    private final Method exhaustion;
    private final Object thirstConfig;
    private final Field limit;

    private SimpleDifficultyHud() throws ReflectiveOperationException {
        enabled = Class.forName(API + "config.QuickConfig").getMethod("isThirstEnabled");
        display = Class.forName(API + "SDCompatibility").getField("defaultThirstDisplay");
        data = Class.forName(API + "SDCapabilities").getMethod("getThirstData", EntityPlayer.class);
        level = data.getReturnType().getMethod("getThirstLevel");
        hydration = data.getReturnType().getMethod("getThirstSaturation");
        client = Class.forName("com.charles445.simpledifficulty.config.ModConfig").getField("client").get(null);
        drawSaturation = client.getClass().getField("drawThirstSaturation");
        exhaustion = data.getReturnType().getMethod("getThirstExhaustion");
        Object server = Class.forName("com.charles445.simpledifficulty.config.ModConfig").getField("server").get(null);
        thirstConfig = server.getClass().getField("thirst").get(server);
        limit = thirstConfig.getClass().getField("thirstExhaustionLimit");
    }

    public static boolean draw(RenderGameOverlayEvent.Pre event) {
        boolean bar = HudBarsConfig.enabled && HudBarsConfig.thirst;
        if (event.getType() != RenderGameOverlayEvent.ElementType.AIR || event.isCanceled() || unavailable
                || (!bar && !NutritionOptions.ICON_OVERLAYS.on())
                || (HudBarsConfig.yieldToClassicBar && Loader.isModLoaded("classicbar"))) return false;
        EntityPlayer player = Minecraft.getMinecraft().player;
        if (player == null || player != Minecraft.getMinecraft().getRenderViewEntity()
                || player.capabilities.isCreativeMode || player.isSpectator()) return false;
        try {
            if (bridge == null) bridge = new SimpleDifficultyHud();
            HudBarValue value = bridge.sample(player);
            if (value == null) return false;
            int x = event.getResolution().getScaledWidth() / 2 + 10;
            int y = event.getResolution().getScaledHeight() - GuiIngameForge.right_height;
            if (bar) RENDERER.draw("simpledifficulty:thirst", value, HudBarSide.RIGHT, x, y);
            else Arc3DHudBarRenderer.drawIcons(value, x, y, true);
            GuiIngameForge.right_height += bar ? HudBarsConfig.height + HudBarsConfig.gap : 10;
            return true;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            unavailable = true;
            return false;
        }
    }

    static String debug(EntityPlayer player) {
        if (unavailable || !Loader.isModLoaded("simpledifficulty")) return null;
        try {
            if (bridge == null) bridge = new SimpleDifficultyHud();
            if (!(boolean) bridge.enabled.invoke(null)) return null;
            Object cap = bridge.data.invoke(null, player);
            if (cap == null) return null;
            return NutritionClient.stats("waterStats", (int) bridge.level.invoke(cap), (float) bridge.hydration.invoke(cap),
                    NutritionClient.waterExhaustion(player, (float) bridge.exhaustion.invoke(cap)),
                    ((Number) bridge.limit.get(bridge.thirstConfig)).floatValue());
        } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }

    private HudBarValue sample(EntityPlayer player) throws ReflectiveOperationException {
        if (!display.getBoolean(null) || !(boolean) enabled.invoke(null)) return null;
        Object cap = data.invoke(null, player);
        if (cap == null) return null;
        int water = (int) level.invoke(cap);
        boolean visible = NutritionOptions.HYDRATION.on() && drawSaturation.getBoolean(client);
        float sat = visible ? (float) hydration.invoke(cap) : 0;
        int previewColor = NutritionOptions.waterPreviewColor;
        float preview = 0, satPreview = 0, depletion = 0;
        float max = ((Number) limit.get(thirstConfig)).floatValue();
        if (max > 0 && NutritionOptions.WATER_EXHAUSTION.on()) depletion = 20 * NutritionClient.waterExhaustion(player, (float) exhaustion.invoke(cap)) / max;
        if (water < 20 && NutritionOptions.DRINK_PREVIEW.on()) {
            DrinkValues drink = DrinkValues.of(player.getHeldItemMainhand());
            if (drink == null) drink = DrinkValues.of(player.getHeldItemOffhand());
            if (drink != null) {
                if (drink.dirtyChance() > 0 && NutritionOptions.DANGER.on()) previewColor = NutritionOptions.dangerColor;
                preview = drink.waterGain(water);
                if (visible) satPreview = drink.hydrationGain(water, sat);
            }
        }
        return new HudBarValue(water, 20, sat, preview, satPreview, depletion,
                NutritionOptions.waterColor, NutritionOptions.hydrationColor, previewColor, 0x90FFFFFF,
                VanillaHudBarProviders.text(water, 20), preview > 0 || satPreview > 0);
    }
}
