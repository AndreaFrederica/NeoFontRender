package neofontrender.client;

import neofontrender.NeoFontRender;
import neofontrender.core.font.FontManager;
import neofontrender.core.font.backend.TextRenderResult;
import neofontrender.core.font.cosmic.CosmicTextRenderer;
import neofontrender.core.font.support.FontRenderTuning;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Offscreen comparison using Cosmic's actual premultiplied RGBA textures. */
final class CosmicRgbaAtlasBenchmark {
    private static final int WIDTH = 1024;
    private static final int HEIGHT = 512;
    private static final int PAGE = 2048;
    private static final int ROUNDS = 7;
    private static final int FRAMES = 64;
    private static final int TEXT_COLOR = 0xFFE0E0E0;

    private record Line(TextRenderResult result, float x, float y) {}
    private record Region(int x, int y, int width, int height, ByteBuffer pixels) {}
    private record Quad(float left, float top, float right, float bottom, Region region) {}
    private record Timing(double cpu, double complete) {}

    private CosmicRgbaAtlasBenchmark() {}

    static void run(Minecraft mc) {
        CosmicTextRenderer renderer = FontManager.INSTANCE.getCosmicTextRenderer();
        if (renderer == null || !renderer.isReady()) throw new IllegalStateException("Cosmic is unavailable");

        Framebuffer target = new Framebuffer(WIDTH, HEIGHT, false);
        try {
            target.setFramebufferColor(0, 0, 0, 0);
            target.bindFramebuffer(true);
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.loadIdentity();
            GlStateManager.ortho(0, WIDTH, HEIGHT, 0, -1, 1);
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.loadIdentity();
            GlStateManager.disableDepth();
            GlStateManager.disableLighting();
            GlStateManager.disableFog();
            GlStateManager.disableCull();
            FontRenderTuning.updateFromCurrentGlState(false);

            List<Line> lines = createLines(renderer);
            try (Atlas atlas = new Atlas()) {
                for (Line line : lines) atlas.append(line.result(), line.x(), line.y());
                atlas.upload();
                comparePixels(target, lines, atlas);
                compareDraw(target, lines, atlas);
                compareUploads(atlas);
            }
        } finally {
            target.deleteFramebuffer();
            mc.getFramebuffer().bindFramebuffer(true);
        }
    }

    private static List<Line> createLines(CosmicTextRenderer renderer) {
        String[] sample = {"Frame time: %.2f ms", "XYZ: %.2f / 64.00 / -127.50",
                "Chunk: %.2f / 4 / 8", "Facing: south (Towards positive Z) (%.2f / 0.0)",
                "Local Difficulty: %.2f // 0.00 (Day 82)", "Memory: %.2f MB / 4096 MB",
                "Allocated: %.2f MB", "Particle count: %.2f"};
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < 48; i++) {
            String text = String.format(Locale.ROOT, sample[i % sample.length], i * 4.39);
            TextRenderResult result = renderer.render(text, TEXT_COLOR, false, false);
            lines.add(new Line(result, i < 24 ? 8 : WIDTH - 8 - result.advance(), 8 + (i % 24) * 18));
        }
        return lines;
    }

    private static void comparePixels(Framebuffer target, List<Line> lines, Atlas atlas) {
        ByteBuffer baseline = readFrame(target, () -> drawLines(lines));
        ByteBuffer packed = readFrame(target, atlas::draw);
        int covered = 0;
        int atlasCovered = 0;
        int differingPixels = 0;
        int maxChannelDelta = 0;
        for (int pixel = 0; pixel < baseline.capacity(); pixel += 4) {
            if (baseline.get(pixel + 3) != 0) covered++;
            if (packed.get(pixel + 3) != 0) atlasCovered++;
            int delta = 0;
            for (int channel = 0; channel < 4; channel++) {
                delta = Math.max(delta, Math.abs((baseline.get(pixel + channel) & 255)
                        - (packed.get(pixel + channel) & 255)));
            }
            if (delta != 0) differingPixels++;
            maxChannelDelta = Math.max(maxChannelDelta, delta);
        }
        NeoFontRender.LOGGER.info("[Cosmic RGBA atlas] covered_pixels={} atlas_covered_pixels={} differing_pixels={} max_channel_delta={}"
                        + " quads={} textures={} page_format=0x{} page_bytes={}",
                covered, atlasCovered, differingPixels, maxChannelDelta, atlas.quads.size(), atlas.regions.size(),
                Integer.toHexString(atlas.format), (long) PAGE * PAGE * (atlas.format == GL30.GL_RGBA16F ? 8 : 4));
        if (covered == 0 || maxChannelDelta > 1) {
            throw new IllegalStateException("Atlas differs from Cosmic's RGBA output");
        }
    }

    private static ByteBuffer readFrame(Framebuffer target, Runnable draw) {
        target.framebufferClear();
        target.bindFramebuffer(true);
        draw.run();
        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
        GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        return pixels;
    }

    private static void drawLines(List<Line> lines) {
        for (Line line : lines) line.result().draw(line.x(), line.y(), 1.0F);
    }

    private static void compareDraw(Framebuffer target, List<Line> lines, Atlas atlas) {
        target.bindFramebuffer(true);
        compare("draw", FRAMES, () -> drawLines(lines), atlas::draw, () -> {});
    }

    private static void compareUploads(Atlas atlas) {
        int[] standalone = new int[atlas.regions.size()];
        int[] next = {0};
        compare("upload", 1, () -> {
            for (Region region : atlas.regions) {
                int texture = GlStateManager.generateTexture();
                standalone[next[0]++] = texture;
                GlStateManager.bindTexture(texture);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, atlas.format, region.width(), region.height(), 0,
                        GL11.GL_RGBA, atlas.pixelType(), region.pixels());
            }
        }, atlas::upload, () -> {
            for (int i = 0; i < next[0]; i++) GlStateManager.deleteTexture(standalone[i]);
            next[0] = 0;
        });
    }

    private static void compare(String stage, int iterations, Runnable baseline, Runnable atlas, Runnable cleanup) {
        measure(iterations, baseline);
        cleanup.run();
        measure(iterations, atlas);
        Timing[] original = new Timing[ROUNDS];
        Timing[] packed = new Timing[ROUNDS];
        for (int i = 0; i < ROUNDS; i++) {
            if (i % 2 == 0) {
                original[i] = measure(iterations, baseline);
                cleanup.run();
                packed[i] = measure(iterations, atlas);
            } else {
                packed[i] = measure(iterations, atlas);
                original[i] = measure(iterations, baseline);
                cleanup.run();
            }
        }
        NeoFontRender.LOGGER.info(String.format(Locale.ROOT,
                "[Cosmic RGBA atlas] %s baseline_cpu_us=%.1f atlas_cpu_us=%.1f"
                        + " baseline_completed_us=%.1f atlas_completed_us=%.1f",
                stage, median(original, false), median(packed, false), median(original, true), median(packed, true)));
    }

    private static Timing measure(int iterations, Runnable draw) {
        GL11.glFinish();
        long start = System.nanoTime();
        for (int i = 0; i < iterations; i++) draw.run();
        long submitted = System.nanoTime();
        GL11.glFinish();
        return new Timing((submitted - start) / (iterations * 1000.0), (System.nanoTime() - start) / (iterations * 1000.0));
    }

    private static double median(Timing[] samples, boolean completed) {
        return Arrays.stream(samples).mapToDouble(completed ? Timing::complete : Timing::cpu)
                .sorted().skip(samples.length / 2).findFirst().orElseThrow();
    }

    private static final class Atlas implements AutoCloseable {
        private final Tessellator tessellator = new Tessellator(4096);
        private final List<Region> regions = new ArrayList<>();
        private final List<Quad> quads = new ArrayList<>();
        private final Constructor<?> blendConstructor;
        private final int texture = GlStateManager.generateTexture();
        private int format;
        private float scale;
        private int x = 1;
        private int y = 1;
        private int shelfHeight;

        Atlas() {
            try {
                Class<?> state = Class.forName(CosmicTextRenderer.class.getName() + "$PremultipliedBlendState");
                blendConstructor = state.getDeclaredConstructor();
                blendConstructor.setAccessible(true);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        void append(TextRenderResult result, float left, float top) {
            if (result.getClass().getSimpleName().equals("CompositeResult")) {
                for (Object part : (List<?>) field(result, "parts")) {
                    append((TextRenderResult) field(part, "result"), left + (float) field(part, "x"), top);
                }
                return;
            }
            if (result.visualBounds().isEmpty()) return;
            if (!result.getClass().getSimpleName().equals("CosmicRenderedText") || (boolean) field(result, "sdf")
                    || field(result, "atlasResult") != null || field(result, "shadowTexture") != null) {
                throw new IllegalStateException("Expected plain Cosmic RGBA text, got " + result.getClass());
            }
            int source = ((AbstractTexture) field(result, "texture")).getGlTextureId();
            GlStateManager.bindTexture(source);
            int sourceFormat = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
            int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            float sourceScale = (float) field(result, "scale");
            if (format == 0) {
                format = sourceFormat == GL30.GL_RGBA16F ? sourceFormat : GL11.GL_RGBA8;
                scale = sourceScale;
                GlStateManager.bindTexture(texture);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, PAGE, PAGE, 0, GL11.GL_RGBA,
                        pixelType(), (ByteBuffer) null);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GlStateManager.bindTexture(source);
            }
            if ((sourceFormat == GL30.GL_RGBA16F) != (format == GL30.GL_RGBA16F)
                    || Float.compare(scale, sourceScale) != 0) {
                throw new IllegalStateException("Benchmark requires one texture format and raster scale");
            }
            if (x + width + 1 > PAGE) {
                x = 1;
                y += shelfHeight + 2;
                shelfHeight = 0;
            }
            if (x + width + 1 > PAGE || y + height + 1 > PAGE) {
                throw new IllegalStateException("Sample exceeded one texture page");
            }
            ByteBuffer pixels = BufferUtils.createByteBuffer(width * height * (format == GL30.GL_RGBA16F ? 8 : 4));
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, pixelType(), pixels);
            Region region = new Region(x, y, width, height, pixels);
            regions.add(region);
            float alignedLeft = FontRenderTuning.alignToPixel(left + (float) field(result, "offsetX"));
            float alignedTop = FontRenderTuning.alignToPixel(top + (float) field(result, "offsetY"));
            quads.add(new Quad(alignedLeft, alignedTop, alignedLeft + (float) field(result, "width"),
                    alignedTop + (float) field(result, "height"), region));
            x += width + 2;
            shelfHeight = Math.max(shelfHeight, height);
        }

        void draw() {
            try (AutoCloseable blend = (AutoCloseable) blendConstructor.newInstance()) {
                GlStateManager.bindTexture(texture);
                FontRenderTuning.applyBoundTextureFilter(scale, false);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GlStateManager.color(1, 1, 1, 1);
                BufferBuilder buffer = tessellator.getBuffer();
                buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
                for (Quad quad : quads) {
                    Region region = quad.region();
                    float u0 = region.x() / (float) PAGE;
                    float u1 = (region.x() + region.width()) / (float) PAGE;
                    float v0 = region.y() / (float) PAGE;
                    float v1 = (region.y() + region.height()) / (float) PAGE;
                    buffer.pos(quad.left(), quad.top(), 0).tex(u0, v0).color(255, 255, 255, 255).endVertex();
                    buffer.pos(quad.left(), quad.bottom(), 0).tex(u0, v1).color(255, 255, 255, 255).endVertex();
                    buffer.pos(quad.right(), quad.bottom(), 0).tex(u1, v1).color(255, 255, 255, 255).endVertex();
                    buffer.pos(quad.right(), quad.top(), 0).tex(u1, v0).color(255, 255, 255, 255).endVertex();
                }
                tessellator.draw();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        int pixelType() {
            return format == GL30.GL_RGBA16F ? GL30.GL_HALF_FLOAT : GL11.GL_UNSIGNED_BYTE;
        }

        void upload() {
            GlStateManager.bindTexture(texture);
            for (Region region : regions) {
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, region.x(), region.y(), region.width(),
                        region.height(), GL11.GL_RGBA, pixelType(), region.pixels());
            }
        }

        @Override
        public void close() {
            GlStateManager.deleteTexture(texture);
        }
    }

    private static Object field(Object object, String name) {
        try {
            Field field = object.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(object);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
