package neofontrender.addons.typst;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.Loader;

/** Optional Typst inline-rendering addon. */
@Mod(modid = TypstRendererMod.MOD_ID, name = TypstRendererMod.MOD_NAME,
        version = TypstRendererMod.VERSION, dependencies = TypstRendererMod.DEPENDENCIES,
        clientSideOnly = true, acceptedMinecraftVersions = "[1.12,1.13)")
public final class TypstRendererMod {
    public static final String MOD_ID = "neofontrender_typst_renderer";
    public static final String MOD_NAME = "NFR Typst Renderer";
    public static final String VERSION = "0.2.1";
    public static final String DEPENDENCIES =
            "required-after:neofontrender@[0.6.0,)";

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        TypstConfig.load();
        TypstLaboratorySettings.register();
        TypstMiddleware.initialize();
        neofontrender.client.TypeMetal.registerTypst(TypstConfig.enabled());
        neofontrender.api.client.settings.NfrSettingsPageRegistry.register(new TypstPackagesSettings());
        if (Loader.isModLoaded("neofontrender_ui_enhancements")) {
            TypstStatus.INSTANCE.registerHud();
        }
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        TypstMiddleware.initializeShutdownHook();
    }
}
