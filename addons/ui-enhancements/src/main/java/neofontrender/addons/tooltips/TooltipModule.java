package neofontrender.addons.tooltips;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import neofontrender.addons.ui.NfrUiEnhancements;
import neofontrender.addons.build.UiBuildFeatures;
import neofontrender.addons.ui.UiEnhancementModule;
import neofontrender.api.client.settings.NfrSettingsPageRegistry;
import net.minecraftforge.fml.client.config.GuiUtils;
import org.apache.logging.log4j.Logger;
import neofontrender.addons.notifications.CompatibilityNotificationPrompt;
import neofontrender.addons.notifications.CompatibilityNotificationsSettingsPage;

/** Modern tooltip feature module and its independent settings-page registration. */
public final class TooltipModule implements UiEnhancementModule {
    static final Logger LOGGER = NfrUiEnhancements.LOGGER;

    @Override
    public void preInit() {
        TooltipConfig.load();
        TooltipPreviewRenderers.initialize();
        PreviewStyleRegistry.INSTANCE.initialize();
        if (UiBuildFeatures.DIAGNOSTIC_LOGS) {
            LOGGER.info("Tooltip module preInit; enabled={}, style={}", TooltipConfig.enabled, TooltipConfig.renderStyle);
        }
        Arc3DRuntimeSupport.verify();
    }

    @Override
    public void init() {
        ItemZoomKeyBindings.register();
        neofontrender.api.client.tooltip.NfrTooltipApi.register(
                TooltipDocumentRenderer::render);
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                .registerReloadListener(LegendaryResourceCompat.INSTANCE);
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                .registerReloadListener(PreviewStyleRegistry.INSTANCE);
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                .registerReloadListener(manager -> ThaumcraftAspectTooltipCompat.clearCache());
        NfrSettingsPageRegistry.register(new ModernTooltipSettingsPage());
        CompatibilityNotificationPrompt.register();
        NfrSettingsPageRegistry.register(new CompatibilityNotificationsSettingsPage());
        neofontrender.api.client.tooltip.NfrTooltipApi.registerDocumentFinalizer(
                DurabilityTooltipHandler::finalizeDocument);
        neofontrender.api.client.tooltip.NfrTooltipApi.registerDocumentFinalizer(
                ModNameTooltipHandler::finalizeDocument);
        neofontrender.api.client.tooltip.NfrTooltipApi.registerDocumentProvider(
                BuiltinPreviewProvider.INSTANCE);
        if (UiBuildFeatures.DIAGNOSTIC_LOGS) {
            LOGGER.info("Registered Revo UI tooltip settings page: {}", NfrUiEnhancements.MOD_ID + ":tooltips");
        }
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new ItemZoomOverlay());
        MinecraftForge.EVENT_BUS.register(new AdvancedTooltipHandler());
        MinecraftForge.EVENT_BUS.register(new DurabilityTooltipHandler());
        MinecraftForge.EVENT_BUS.register(new FoodTooltipHandler());
        MinecraftForge.EVENT_BUS.register(new RpgHudLiteTooltipCompat());
        MinecraftForge.EVENT_BUS.register(new ModernTooltipHandler());
    }

    /** Preserve the original Mica source immediately before the current GuiScreen is drawn. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void captureOriginalMicaScene(GuiScreenEvent.DrawScreenEvent.Pre event) {
        GuiUtils.postItemToolTip();
        if (!TooltipConfig.micaSampleUi
                && !TooltipConfig.lowBrightnessMicaEnhancement && isMicaEnabled()) {
            MicaBackdrop.captureScene();
        }
    }

    /** Clear any leaked Forge cachedTooltipStack before DrawScreenEvent.Post tooltips render. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void clearStaleTooltipStackBeforePostDraw(GuiScreenEvent.DrawScreenEvent.Post event) {
        GuiUtils.postItemToolTip();
    }

    /** Clear any leaked Forge cachedTooltipStack after all DrawScreenEvent.Post tooltips finish. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void clearStaleTooltipStackAfterPostDraw(GuiScreenEvent.DrawScreenEvent.Post event) {
        GuiUtils.postItemToolTip();
    }

    /** Preserve world and HUD before UIE's screen gradient for low-brightness enhancement. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void captureMicaSceneAfterHud(RenderGameOverlayEvent.Post event) {
        if (TooltipConfig.micaSampleUi) return;
        if (!TooltipConfig.lowBrightnessMicaEnhancement) return;
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL) return;
        if (isMicaEnabled()) MicaBackdrop.captureScene();
    }

    @SubscribeEvent
    public void screenChanged(GuiOpenEvent event) {
        GuiUtils.postItemToolTip();
        MicaBackdrop.invalidateScene();
        ItemZoomOverlay.reset();
    }

    @SubscribeEvent
    public void worldUnloaded(WorldEvent.Unload event) {
        if (event.getWorld() != null && event.getWorld().isRemote) {
            TooltipPreviewRenderers.releaseWorld(event.getWorld());
            ThaumcraftAspectTooltipCompat.clearCache();
        }
    }

    private static boolean isMicaEnabled() {
        return TooltipConfig.enabled && "mica".equals(TooltipConfig.renderStyle);
    }
}
