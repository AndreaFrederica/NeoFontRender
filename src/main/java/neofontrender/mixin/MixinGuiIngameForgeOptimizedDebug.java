package neofontrender.mixin;

import neofontrender.client.render.DebugOverlayText;
import neofontrender.core.config.NeofontrenderConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraftforge.client.GuiIngameForge;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = GuiIngameForge.class, remap = false)
public abstract class MixinGuiIngameForgeOptimizedDebug {
    @Shadow private FontRenderer fontrenderer;

    @Unique private final DebugOverlayText nfr$debugText = new DebugOverlayText();
    @Unique private boolean nfr$optimizeThisFrame;
    @Unique private boolean nfr$collectedDebugColumns;

    @Inject(method = "renderHUDText", at = @At("HEAD"))
    private void nfr$beginDebugText(int width, int height, CallbackInfo ci) {
        Minecraft mc = Minecraft.getMinecraft();
        nfr$optimizeThisFrame = NeofontrenderConfig.optimizeDebugOverlay() && mc.gameSettings.showDebugInfo
                && mc.player != null && mc.world != null;
        nfr$collectedDebugColumns = false;
        if (!nfr$optimizeThisFrame) nfr$debugText.clear();
    }

    @Redirect(method = "renderHUDText", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/GuiIngameForge$GuiOverlayDebugForge;getLeft()Ljava/util/List;"))
    private List<String> nfr$debugLeft(@Coerce Object overlay) {
        ForgeDebugOverlayAccess source = (ForgeDebugOverlayAccess) overlay;
        if (!nfr$optimizeThisFrame) return source.nfr$getLeft();
        nfr$collectedDebugColumns = true;
        nfr$debugText.collect(Minecraft.getMinecraft(), source::nfr$getLeft, source::nfr$getRight);
        return nfr$debugText.left();
    }

    @Redirect(method = "renderHUDText", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/GuiIngameForge$GuiOverlayDebugForge;getRight()Ljava/util/List;"))
    private List<String> nfr$debugRight(@Coerce Object overlay) {
        return nfr$collectedDebugColumns ? nfr$debugText.right()
                : ((ForgeDebugOverlayAccess) overlay).nfr$getRight();
    }

    @Redirect(method = "renderHUDText", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/fml/common/eventhandler/EventBus;post(Lnet/minecraftforge/fml/common/eventhandler/Event;)Z"))
    private boolean nfr$drawAfterTextEvent(EventBus bus, Event event, int width, int height) {
        boolean canceled = bus.post(event);
        if (canceled || !nfr$collectedDebugColumns || !(event instanceof RenderGameOverlayEvent.Text text)) {
            return canceled;
        }
        nfr$debugText.draw(fontrenderer, width, height, text.getLeft(), text.getRight());
        // Bypass the original draw loops while keeping Forge's normal profiler and TEXT Post.
        return true;
    }
}
