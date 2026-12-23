package neofontrender.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(targets = "net.minecraftforge.client.GuiIngameForge$GuiOverlayDebugForge", remap = false)
public interface ForgeDebugOverlayAccess {
    @Invoker("getLeft")
    List<String> nfr$getLeft();

    @Invoker("getRight")
    List<String> nfr$getRight();
}
