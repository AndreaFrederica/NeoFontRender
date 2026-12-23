package neofontrender.client.gui;

import neofontrender.NeoFontRender;
import neofontrender.client.NeofontrenderCustomMainMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Wait until a real title screen has rendered, after startup warnings and resource loading. */
public final class NfrFirstRun {
    private static boolean pending;
    private final Path marker;

    NfrFirstRun(Path gameDir) {
        // Local to the instance, independent of the user/pack/system config layer.
        marker = gameDir.resolve("neofontrender/feature-setup.done");
    }

    public static void register() {
        var setup = new NfrFirstRun(Minecraft.getMinecraft().gameDir.toPath());
        if (setup.needed()) {
            pending = true;
            MinecraftForge.EVENT_BUS.register(setup);
        }
    }

    public static boolean pending() { return pending; }

    boolean needed() { return Files.notExists(marker); }

    void markShown() {
        try {
            Files.createDirectories(marker.getParent());
            if (needed()) Files.createFile(marker);
        } catch (IOException | SecurityException error) {
            NeoFontRender.LOGGER.warn("Could not remember feature setup at {}", marker, error);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void draw(GuiScreenEvent.DrawScreenEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        GuiScreen parent = event.getGui();
        if (mc.world != null || mc.currentScreen != parent
                || !(parent instanceof GuiMainMenu || NeofontrenderCustomMainMenu.ownsScreen(parent))) return;
        MinecraftForge.EVENT_BUS.unregister(this);
        try {
            NeofontrenderConfigScreen.openWelcome(parent, this::markShown);
        } catch (RuntimeException | LinkageError error) {
            NeoFontRender.LOGGER.warn("Unable to open first-run feature setup", error);
        } finally {
            pending = false;
        }
    }
}
