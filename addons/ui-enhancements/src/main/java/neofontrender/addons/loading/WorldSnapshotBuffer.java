package neofontrender.addons.loading;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.IntBuffer;

/** One-shot GPU copy, before any RenderWorldLast listeners can draw over the world. */
final class WorldSnapshotBuffer {
    private int id, width, height;

    void release() {
        if (id != 0) net.minecraft.client.renderer.GlStateManager.deleteTexture(id);
        id = 0;
    }

    boolean draw(int w, int h, float alpha, float zoom, boolean blur) {
        if (id == 0) return false;
        float ratio = (float) width * h / (height * (float) w);
        float u = .5F / (Math.max(1, ratio) * zoom), v = .5F * Math.min(1, ratio) / zoom;
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager.enableTexture2D();
        GlStateManager.bindTexture(id);
        LoadingBlendMode.enableSourceOver();
        // Optional four-tap softening. Keep the menu crossfade a single source-over pass.
        int taps = blur && alpha == 1 ? 4 : 1;
        for (int i = 0; i < taps; i++) {
            float x = .5F + (taps == 1 ? 0 : (i % 2 == 0 ? -1 : 1) / (float) width);
            float y = .5F + (taps == 1 ? 0 : (i < 2 ? -1 : 1) / (float) height);
            GlStateManager.color(1, 1, 1, alpha / (i + 1));
            BufferBuilder b = Tessellator.getInstance().getBuffer();
            b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
            b.pos(0,h,0).tex(x-u,y+v).endVertex();
            b.pos(w,h,0).tex(x+u,y+v).endVertex();
            b.pos(w,0,0).tex(x+u,y-v).endVertex();
            b.pos(0,0,0).tex(x-u,y-v).endVertex();
            Tessellator.getInstance().draw();
        }
        GlStateManager.color(1,1,1,1);
        GlStateManager.bindTexture(previous);
        return true;
    }

    static BufferedImage capture(int source, int texture, int width, int height) {
        return capture(source, texture, width, height, null, true);
    }

    boolean ready() { return id != 0; }

    static BufferedImage capture(int source, int texture, int width, int height, WorldSnapshotBuffer keep, boolean persist) {
        if (source <= 0 || texture <= 0 || width <= 0 || height <= 0 || !GL.getCapabilities().OpenGL30
                || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != source
                || GL11.glGetInteger(GL11.GL_DRAW_BUFFER) != GL30.GL_COLOR_ATTACHMENT0
                || GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE
                || attachment(GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL11.GL_TEXTURE
                || attachment(GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME) != texture
                || GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING) != 0
                || GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING) != 0) return null;

        double scale = Math.min(1.0, Math.min(1920.0 / width, 1080.0 / height));
        int w = Math.max(1, (int) Math.round(width * scale));
        int h = Math.max(1, (int) Math.round(height * scale));
        int oldRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int binding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean srgb = GL11.glIsEnabled(GL30.GL_FRAMEBUFFER_SRGB);
        int copy = GL30.glGenFramebuffers();
        int color = GL11.glGenTextures();
        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source);
            if (GL11.glGetInteger(GL11.GL_READ_BUFFER) != GL30.GL_COLOR_ATTACHMENT0) return null;
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, color);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, w, h, 0, GL11.GL_RGB,
                    GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, color, 0);
            if (GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                return null;
            }
            if (scissor) GL11.glDisable(GL11.GL_SCISSOR_TEST);
            if (srgb) GL11.glDisable(GL30.GL_FRAMEBUFFER_SRGB);
            // Flip vertically during the copy; the PNG's first scanline is the top of the world.
            GL30.glBlitFramebuffer(0, 0, width, height, 0, h, w, 0, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, copy);
            if (keep != null) {
                keep.id = color;
                keep.width = w;
                keep.height = h;
                color = 0;
            }
            return persist ? readImage(w, h) : null;
        } finally {
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
            if (srgb) GL11.glEnable(GL30.GL_FRAMEBUFFER_SRGB);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, binding);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, source);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
            if (color != 0) GL11.glDeleteTextures(color);
            GL30.glDeleteFramebuffers(copy);
        }
    }

    private static int attachment(int key) {
        return GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER,
                GL30.GL_COLOR_ATTACHMENT0, key);
    }

    private static BufferedImage readImage(int w, int h) {
        int alignment = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        int row = GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
        int skipX = GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS);
        int skipY = GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
        int swap = GL11.glGetInteger(GL11.GL_PACK_SWAP_BYTES);
        IntBuffer pixels = MemoryUtil.memAllocInt(w * h);
        try {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SWAP_BYTES, 0);
            GL11.glReadPixels(0, 0, w, h, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
            BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            pixels.get(((DataBufferInt) image.getRaster().getDataBuffer()).getData());
            return image;
        } finally {
            MemoryUtil.memFree(pixels);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, alignment);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, row);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, skipX);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, skipY);
            GL11.glPixelStorei(GL11.GL_PACK_SWAP_BYTES, swap);
        }
    }
}
