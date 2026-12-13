package neofontrender.addons.loading;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.lwjgl.opengl.GL11;

/** Render-thread owned, one reusable nearest-filtered texture. */
final class SpawnPreviewRenderer {
    private final SpawnPreview.Tile[] tiles = new SpawnPreview.Tile[SpawnPreview.COUNT];
    private final SpawnPreviewFade fade = new SpawnPreviewFade();
    private DynamicTexture texture;
    private int side;
    private boolean dirty;

    void draw(SpawnPreview map, int width, int height, long now, float alpha, boolean visible) {
        if (map == null || map.scale == 0 || map.count() == 0) return;
        int size = Math.min(WorldLoadingConfig.previewSize, Math.min(width - 24, height - 112));
        if (size < 25) return;
        alpha = Math.min(alpha, fade.opacity(map, now, visible));
        if (alpha <= 0) return;
        int left = (width - size) / 2, top = (height - 88 - size) / 2;
        if (side != SpawnPreview.SIDE * map.scale) {
            if (texture != null) texture.deleteGlTexture();
            side = SpawnPreview.SIDE * map.scale;
            texture = new DynamicTexture(side, side);
            dirty = true;
        }
        dirty |= rasterize(map, texture.getTextureData(), now, WorldLoadingConfig.previewFadeMs);
        // Keep the translucent backing out of the map interior during the fade.
        int border = Math.round(176 * alpha) << 24;
        Gui.drawRect(left - 3, top - 3, left + size + 3, top, border);
        Gui.drawRect(left - 3, top + size, left + size + 3, top + size + 3, border);
        Gui.drawRect(left - 3, top, left, top + size, border);
        Gui.drawRect(left + size, top, left + size + 3, top + size, border);
        GlStateManager.enableTexture2D();
        LoadingBlendMode.enableSourceOver();
        GlStateManager.color(1, 1, 1, alpha);
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        if (dirty) { texture.updateDynamicTexture(); dirty = false; }
        GlStateManager.bindTexture(texture.getGlTextureId());
        Gui.drawScaledCustomSizeModalRect(left, top, 0, 0, side, side, size, size, side, side);
        GlStateManager.bindTexture(previous);
        GlStateManager.color(1, 1, 1, 1);
        LoadingBlendMode.enableSourceOver();
    }

    boolean rasterize(SpawnPreview map, int[] pixels, long now, int duration) {
        int side = SpawnPreview.SIDE * map.scale;
        map.copyTo(tiles);
        boolean changed = false;
        for (int i = 0; i < tiles.length; i++) {
            SpawnPreview.Tile tile = tiles[i];
            float t = tile == null || duration == 0 ? 1 : Math.min(1F, Math.max(0F, (now - tile.start) / (duration * 1e6F)));
            int origin = (i / SpawnPreview.SIDE * side + i % SpawnPreview.SIDE) * map.scale;
            for (int p = 0; p < map.scale * map.scale; p++) {
                int index = origin + p / map.scale * side + p % map.scale;
                int color = 0xff171b22;
                if (tile == SpawnPreview.Tile.LOADING) {
                    color = 0xff607f9d;
                } else if (tile != null) {
                    int target = tile.colors == null || tile.colors[p] == 0 ? 0xff91cf87 : tile.colors[p];
                    int start = "terrain".equals(map.style) ? color : 0xffefba66;
                    color = t == 1 ? target : SpawnPreview.mix(start, target, t);
                }
                if (pixels[index] != color) { pixels[index] = color; changed = true; }
            }
        }
        return changed;
    }
}
