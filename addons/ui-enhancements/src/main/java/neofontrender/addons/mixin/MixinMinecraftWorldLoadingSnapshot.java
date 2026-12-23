package neofontrender.addons.mixin;

import net.minecraft.client.Minecraft;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.world.WorldSettings;
import neofontrender.addons.loading.WorldLoadingRenderer;
import neofontrender.addons.loading.WorldLoadingSnapshotManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MixinMinecraftWorldLoadingSnapshot {
    @Inject(method = "updateDisplay", at = @At("HEAD"), require = 0)
    private void uie$presentLoadingFrame(CallbackInfo ci) {
        neofontrender.addons.loading.LoadingTrace.present();
    }

    @Inject(method = "launchIntegratedServer", at = @At("HEAD"))
    private void nfrUi$prepareWorldSnapshot(String folderName, String worldName,
                                            WorldSettings settings, CallbackInfo ci) {
        WorldLoadingSnapshotManager.INSTANCE.prepareForWorld(folderName);
        WorldLoadingRenderer.INSTANCE.beginIntegratedWorldLaunch();
    }

    /**
     * Vanilla only polls the integrated server every 200 ms here. While our loading presentation
     * is active, use a frame-sized wait so time-based Arc3D interpolation is actually presented.
     */
    @ModifyConstant(method = "launchIntegratedServer", constant = @Constant(longValue = 200L))
    private long nfrUi$smoothIntegratedLoadingPoll(long original) {
        return WorldLoadingRenderer.INSTANCE.isIntegratedLaunchActive() ? WorldLoadingRenderer.frameMillis() : original;
    }

    @Redirect(method = "launchIntegratedServer", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/mojang/authlib/minecraft/MinecraftSessionService;fillProfileProperties(Lcom/mojang/authlib/GameProfile;Z)Lcom/mojang/authlib/GameProfile;"), require = 0)
    private GameProfile uie$localProfile(MinecraftSessionService service, GameProfile profile, boolean secure) {
        return WorldLoadingRenderer.INSTANCE.awaitLocalProfile(service, profile, secure);
    }

    // Only the vanilla wait loop after initiateShutdown, never the disconnect-to-shutdown gap.
    @Inject(method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V",
            at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V", remap = false), require = 0)
    private void uie$animateShutdown(WorldClient next, String message, CallbackInfo ci) {
        WorldLoadingRenderer.INSTANCE.tickShutdownWait();
    }

    @Inject(method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V",
            at = @At("HEAD"))
    private void nfrUi$captureWorldSnapshot(WorldClient nextWorld, String loadingMessage,
                                            CallbackInfo ci) {
        WorldLoadingRenderer.INSTANCE.beginExit(nextWorld);
        if (nextWorld == null) {
            WorldLoadingSnapshotManager.INSTANCE.saveCurrentWorldAndRelease();
        }
        WorldLoadingRenderer.INSTANCE.beginClientWorldLoad(nextWorld);
    }

    @Inject(method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V",
            at = @At("RETURN"))
    private void nfrUi$finishClientWorldLoad(WorldClient nextWorld, String loadingMessage,
                                             CallbackInfo ci) {
        WorldLoadingRenderer.INSTANCE.endExit();
        WorldLoadingRenderer.INSTANCE.finishClientWorldLoad(nextWorld);
    }
}
