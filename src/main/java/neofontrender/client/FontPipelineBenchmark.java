package neofontrender.client;

import neofontrender.NeoFontRender;
import neofontrender.core.font.FontManager;
import neofontrender.core.font.awt.AwtModernTextRenderer;
import neofontrender.core.font.backend.TextRenderResult;
import neofontrender.core.font.support.ActiniumFontStreaming;
import neofontrender.core.font.support.FontBatchingPolicy;
import neofontrender.core.font.support.FontRenderPerfStats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.shader.Framebuffer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Locale;

/** Runs an opt-in, one-shot comparison of the two AWT submission paths. */
public final class FontPipelineBenchmark {
    private static final int WIDTH = 1024;
    private static final int HEIGHT = 256;
    private static final int ROUNDS = 8;
    private static final String SAMPLE = "NFR Actinium 01234567890";
    private final int iterations;
    private int framesUntilReady = 40;
    private int waitFrames = 600;

    private FontPipelineBenchmark(int iterations) {
        this.iterations = iterations;
    }

    static void registerStartup() {
        int iterations = Integer.getInteger("nfr.pipelineBenchmark", 0);
        if (iterations >= 100) {
            MinecraftForge.EVENT_BUS.register(new FontPipelineBenchmark(Math.min(iterations, 20_000)));
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || --framesUntilReady > 0) return;
        var backend = FontManager.INSTANCE.getModernTextBackend();
        if (backend == null || !backend.isReady()) {
            if (--waitFrames > 0) return;
        }
        MinecraftForge.EVENT_BUS.unregister(this);
        try {
            if (!(backend instanceof AwtModernTextRenderer awt) || !awt.isReady()) {
                throw new IllegalStateException("Select the AWT (sfr) renderer before running the benchmark");
            }
            if (!ActiniumFontStreaming.canDrawImmediately() || !FontRenderPerfStats.enabled()) {
                throw new IllegalStateException("Enable Actinium streaming and -Dnfr.fontPerfStats=true");
            }
            run(awt);
            NeoFontRender.LOGGER.info("[Pipeline benchmark] Complete");
        } catch (RuntimeException | LinkageError error) {
            NeoFontRender.LOGGER.error("[Pipeline benchmark] Failed", error);
        } finally {
            Minecraft.getMinecraft().shutdown();
        }
    }

    private void run(AwtModernTextRenderer backend) {
        Framebuffer target = new Framebuffer(WIDTH, HEIGHT, false);
        try (FontBatchingPolicy.Scope batching = FontBatchingPolicy.overrideForBenchmark("force");
             FontBatchingPolicy.Scope storage = FontBatchingPolicy.overrideBatchBufferForBenchmark("exact")) {
            target.setFramebufferColor(0.0F, 0.0F, 0.0F, 0.0F);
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
            NeoFontRender.LOGGER.info("[Pipeline benchmark] renderer={}, rounds={}, draws per sample={}",
                    GL11.glGetString(GL11.GL_RENDERER), ROUNDS, iterations);
            for (int repeats : new int[] {1, 4}) {
                TextRenderResult text = backend.render(SAMPLE.repeat(repeats), 0xFFFFFFFF, false, false);
                if (text.advance() <= 0.0F || text.advance() > WIDTH - 8) {
                    throw new IllegalStateException("Benchmark text does not fit the framebuffer");
                }
                compare(target, text);
            }
        } finally {
            target.deleteFramebuffer();
            Minecraft.getMinecraft().getFramebuffer().bindFramebuffer(true);
        }
    }

    private void compare(Framebuffer target, TextRenderResult text) {
        ByteBuffer baseline = capture(target, text, false, 0);
        int glyphs = Math.toIntExact(FontRenderPerfStats.snapshot().batchVertices() / 4);
        ByteBuffer direct = capture(target, text, true, glyphs);
        int coveredPixels = 0;
        for (int alpha = 3; alpha < baseline.limit(); alpha += 4) {
            if (baseline.get(alpha) != 0) coveredPixels++;
        }
        if (coveredPixels == 0 || !baseline.equals(direct)) {
            throw new IllegalStateException("The two paths must render the same non-empty image");
        }
        NeoFontRender.LOGGER.info("[Pipeline benchmark] glyphs={}, identical pixels, covered={}",
                glyphs, coveredPixels);
        for (int warmup = 0; warmup < 3; warmup++) {
            sample(target, text, false, iterations, glyphs);
            sample(target, text, true, iterations, glyphs);
        }
        Sample[] tessellator = new Sample[ROUNDS];
        Sample[] streaming = new Sample[ROUNDS];
        for (int round = 0; round < ROUNDS; round++) {
            if (round % 2 == 0) {
                tessellator[round] = sample(target, text, false, iterations, glyphs);
                streaming[round] = sample(target, text, true, iterations, glyphs);
            } else {
                streaming[round] = sample(target, text, true, iterations, glyphs);
                tessellator[round] = sample(target, text, false, iterations, glyphs);
            }
            logSample(glyphs, round + 1, "tessellator", tessellator[round]);
            logSample(glyphs, round + 1, "actinium-direct", streaming[round]);
        }
        logSample(glyphs, 0, "tessellator", median(tessellator));
        logSample(glyphs, 0, "actinium-direct", median(streaming));
    }

    private ByteBuffer capture(Framebuffer target, TextRenderResult text, boolean direct, int glyphs) {
        sample(target, text, direct, 1, glyphs);
        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
        GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        return pixels;
    }

    private Sample sample(Framebuffer target, TextRenderResult text, boolean direct, int draws, int glyphs) {
        target.framebufferClear();
        target.bindFramebuffer(true);
        GL11.glFinish();
        FontRenderPerfStats.reset();
        long[] elapsed = new long[2];
        Runnable batch = () -> {
            long start = System.nanoTime();
            for (int i = 0; i < draws; i++) {
                text.draw(4, 4 + (i & 15) * 15, 1.0F);
            }
            elapsed[0] = System.nanoTime() - start;
            GL11.glFinish();
            elapsed[1] = System.nanoTime() - start;
        };
        if (direct) batch.run();
        else ActiniumFontStreaming.withTessellatorForBenchmark(batch);

        FontRenderPerfStats.Snapshot stats = FontRenderPerfStats.snapshot();
        if (stats.batchFlushes() != draws || stats.batchVertices() == 0
                || (glyphs > 0 && stats.batchVertices() != 4L * glyphs * draws)
                || stats.actiniumDirectFlushes() != (direct ? draws : 0)) {
            throw new IllegalStateException("Unexpected benchmark submission counts: " + stats);
        }
        return new Sample(elapsed[0] / (draws * 1000.0), elapsed[1] / (draws * 1000.0));
    }

    private static Sample median(Sample[] samples) {
        double[] cpu = Arrays.stream(samples).mapToDouble(Sample::cpu).sorted().toArray();
        double[] completed = Arrays.stream(samples).mapToDouble(Sample::completed).sorted().toArray();
        int middle = samples.length / 2;
        return new Sample((cpu[middle - 1] + cpu[middle]) / 2,
                (completed[middle - 1] + completed[middle]) / 2);
    }

    private static void logSample(int glyphs, int round, String path, Sample sample) {
        NeoFontRender.LOGGER.info("[Pipeline benchmark] {}", String.format(Locale.ROOT,
                "glyphs=%d %s path=%s cpu_us=%.3f completed_us=%.3f", glyphs,
                round == 0 ? "median" : "round=" + round, path, sample.cpu(), sample.completed()));
    }

    /** Microseconds per draw. Completed time includes waiting for GPU work. */
    private record Sample(double cpu, double completed) {}
}
