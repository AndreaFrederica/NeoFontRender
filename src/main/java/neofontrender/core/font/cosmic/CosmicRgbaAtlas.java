package neofontrender.core.font.cosmic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.resources.IResourceManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Client-thread storage for premultiplied Cosmic RGBA8 rasters. */
final class CosmicRgbaAtlas {
    private static final int PAGE_SIZE = 2048;
    private static final int MAX_PAGES = 2;
    private final List<Page> pages = new ArrayList<>();
    private ByteBuffer pixels;
    private int textureLimit;

    Region upload(int[] source, int width, int height) {
        if (width <= 0 || height <= 0 || width > PAGE_SIZE - 2 || height > 256) return null;
        if (textureLimit == 0) textureLimit = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
        if (textureLimit < PAGE_SIZE) return null;
        for (Page page : pages) {
            Rect slot = page.take(width + 2, height + 2);
            if (slot != null) return upload(page, slot, source, width, height);
        }
        if (pages.size() >= MAX_PAGES) return null;
        Page page = new Page();
        pages.add(page);
        return upload(page, page.take(width + 2, height + 2), source, width, height);
    }

    private Region upload(Page page, Rect slot, int[] source, int width, int height) {
        int bytes = slot.width * slot.height * 4;
        if (pixels == null || pixels.capacity() < bytes) {
            pixels = BufferUtils.createByteBuffer(Integer.highestOneBit(bytes - 1) << 1);
        }
        pixels.clear();
        // Duplicate the edge texels so linear sampling matches an independent clamped texture.
        for (int y = -1; y <= height; y++) {
            int row = Math.clamp(y, 0, height - 1) * width;
            for (int x = -1; x <= width; x++) {
                int pixel = CosmicTextRenderer.premultiply(source[row + Math.clamp(x, 0, width - 1)]);
                pixels.put((byte) (pixel >>> 16)).put((byte) (pixel >>> 8))
                        .put((byte) pixel).put((byte) (pixel >>> 24));
            }
        }
        pixels.flip();
        int binding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int alignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int rowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int skipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int skipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        try {
            page.bind();
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, slot.x, slot.y, slot.width, slot.height,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        } finally {
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, alignment);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, rowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, skipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, skipPixels);
            GlStateManager.bindTexture(binding);
        }
        return new Region(this, page, slot);
    }

    private void release(Page page, Rect slot) {
        CosmicTextRenderer.flushRgbaOverlay();
        if (--page.live == 0) {
            pages.remove(page);
            GlStateManager.deleteTexture(page.texture);
        } else {
            page.recycle(slot);
        }
    }

    static final class Region extends AbstractTexture {
        final Page page;
        private final CosmicRgbaAtlas atlas;
        private final Rect slot;

        Region(CosmicRgbaAtlas atlas, Page page, Rect slot) {
            this.atlas = atlas;
            this.page = page;
            this.slot = slot;
        }

        float u(float fraction) { return (slot.x + 1 + fraction * (slot.width - 2)) / PAGE_SIZE; }
        float v(float fraction) { return (slot.y + 1 + fraction * (slot.height - 2)) / PAGE_SIZE; }

        @Override public void loadTexture(IResourceManager resources) {}

        void release() {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.isCallingFromMinecraftThread()) atlas.release(page, slot);
            else mc.addScheduledTask(() -> atlas.release(page, slot));
        }
    }

    static final class Page {
        private final int texture = GlStateManager.generateTexture();
        private final List<Rect> free = new ArrayList<>(List.of(new Rect(0, 0, PAGE_SIZE, PAGE_SIZE)));
        private int live;

        Page() {
            int binding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            try {
                bind();
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, PAGE_SIZE, PAGE_SIZE,
                        0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            } finally {
                GlStateManager.bindTexture(binding);
            }
        }

        void bind() { GlStateManager.bindTexture(texture); }

        void recycle(Rect slot) {
            for (int i = 0; i < free.size();) {
                Rect neighbor = free.get(i);
                Rect merged = slot.merge(neighbor);
                if (merged == null) {
                    i++;
                } else {
                    free.remove(i);
                    slot = merged;
                    i = 0;
                }
            }
            free.add(slot);
        }

        Rect take(int width, int height) {
            Rect best = null;
            for (Rect candidate : free) {
                if (candidate.width >= width && candidate.height >= height
                        && (best == null || candidate.area() < best.area())) best = candidate;
            }
            if (best == null) return null;
            free.remove(best);
            if (best.width > width) free.add(new Rect(best.x + width, best.y, best.width - width, height));
            if (best.height > height) free.add(new Rect(best.x, best.y + height, best.width, best.height - height));
            live++;
            return new Rect(best.x, best.y, width, height);
        }
    }

    private record Rect(int x, int y, int width, int height) {
        int area() { return width * height; }

        Rect merge(Rect other) {
            if (y == other.y && height == other.height && (x + width == other.x || other.x + other.width == x)) {
                return new Rect(Math.min(x, other.x), y, width + other.width, height);
            }
            if (x == other.x && width == other.width && (y + height == other.y || other.y + other.height == y)) {
                return new Rect(x, Math.min(y, other.y), width, height + other.height);
            }
            return null;
        }
    }
}
