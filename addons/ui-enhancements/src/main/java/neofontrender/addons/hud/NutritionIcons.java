package neofontrender.addons.hud;

import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

/** Resolve optional atlases once per resource reload, never per HUD slot. */
public final class NutritionIcons {
    private static final ResourceLocation FOOD = new ResourceLocation("lemonskin:textures/icons.png");
    private static final ResourceLocation APPLE = new ResourceLocation("appleskin:textures/icons.png");
    private static final ResourceLocation WATER = new ResourceLocation("lemonskin:textures/waterskin.png");
    private static final ResourceLocation FALLBACK = new ResourceLocation(
            "neofontrender_ui_enhancements:textures/gui/nutrition.png");
    private static ResourceLocation food, water;
    private NutritionIcons() { }

    private static boolean present(IResourceManager resources, ResourceLocation id) {
        try (var ignored = resources.getResource(id)) { return true; }
        catch (IOException missing) { return false; }
    }

    private static void reload(IResourceManager resources) {
        food = present(resources, FOOD) ? FOOD : present(resources, APPLE) ? APPLE : FALLBACK;
        water = present(resources, WATER) ? WATER : SimpleDifficultyHud.ICONS;
    }

    public static void outline(int x, int y, boolean drink, float fraction, int color) {
        if (fraction <= 0) return;
        var mc = Minecraft.getMinecraft();
        if (food == null) {
            if (mc.getResourceManager() instanceof IReloadableResourceManager manager)
                manager.registerReloadListener(NutritionIcons::reload);
            else reload(mc.getResourceManager());
        }
        ResourceLocation atlas = drink ? water : food;
        mc.getTextureManager().bindTexture(atlas);
        float alpha = (color >>> 24) / 255f;
        if (atlas == FALLBACK) {
            GlStateManager.color((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f,
                    (color & 255) / 255f, alpha);
            int height = Math.min(9, Math.max(2, Math.round(fraction * 9)));
            Gui.drawModalRectWithCustomSizedTexture(x, y + 9 - height, 0, 9 - height, 9, height, 9, 9);
        } else {
            GlStateManager.color(1, 1, 1, alpha);
            int u = atlas == SimpleDifficultyHud.ICONS ? (fraction >= 1 ? 126 : 135)
                    : fraction >= 1 ? 27 : fraction > .5f ? 18 : fraction > .25f ? 9 : 0;
            Gui.drawModalRectWithCustomSizedTexture(x, y, u, 0, 9, 9, 256, 256);
        }
        GlStateManager.color(1, 1, 1, 1);
    }
}
