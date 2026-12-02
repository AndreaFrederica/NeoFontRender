package neofontrender.client;

import neofontrender.NeoFontRender;
import neofontrender.core.config.NeofontrenderConfig;
import neofontrender.core.font.FontManager;
import neofontrender.core.font.support.FontEngineScope;
import neofontrender.core.font.support.FontRenderPerfStats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.GameType;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Mod.EventBusSubscriber(modid = "neofontrender", value = Side.CLIENT)
public final class F3Benchmark {
    private static final boolean ENABLED = Boolean.getBoolean("nfr.f3Benchmark");
    private static final boolean RGBA_ATLAS_BENCHMARK = Boolean.getBoolean("nfr.f3BenchmarkRgbaAtlas");
    private static final boolean MANUAL = Boolean.getBoolean("nfr.f3Manual");
    private static final boolean ROW_BENCHMARK = Boolean.getBoolean("nfr.f3BenchmarkRows");
    private static final boolean COSMIC_BENCHMARK = Boolean.getBoolean("nfr.f3BenchmarkCosmic");
    private static final boolean SUBMISSION_BENCHMARK = Boolean.getBoolean("nfr.f3BenchmarkSubmission");
    private static final boolean ATLAS_TOGGLE = Boolean.getBoolean("nfr.f3AtlasToggle");
    private static final boolean CAMERA_BENCHMARK = ROW_BENCHMARK || COSMIC_BENCHMARK || SUBMISSION_BENCHMARK || ATLAS_TOGGLE;
    private static final long SECOND = 1_000_000_000L;
    private static final long WARMUP = 2 * SECOND;
    private static final long SAMPLE = 5 * SECOND;
    private static final List<Case> CASES = cases();
    private static final List<Long> frameTimes = new ArrayList<>();
    private static final List<Long> textTimes = new ArrayList<>();
    private static final List<Long> collectTimes = new ArrayList<>();
    private static int menuTicks, worldTicks, elapsedTicks, index;
    private static int leftRows, rightRows;
    private static long startedAt, previousFrame, collectStarted, textStarted;
    private static boolean launched, done, capturePending;
    private static EntityArmorStand camera;
    private static double originX, originY, originZ;
    private static float originYaw, originPitch;
    private static FontRenderPerfStats.Snapshot textStartCounters;
    private static long glyphSubmissions, batchSubmissions;
    private static long glyphSubmitNanos, batchSubmitNanos;
    private static long directSubmissions, batchVertices;

    private record Case(boolean visible, String engine, boolean optimized, int hz, boolean rows, boolean moving,
                        boolean directSubmission) {
        private Case(boolean visible, String engine, boolean optimized, int hz, boolean rows, boolean moving) {
            this(visible, engine, optimized, hz, rows, moving, false);
        }

        private Case(boolean visible, String engine, boolean optimized, int hz) {
            this(visible, engine, optimized, hz, false, false);
        }
    }

    private static List<Case> cases() {
        List<Case> cases = new ArrayList<>();
        if (SUBMISSION_BENCHMARK || ATLAS_TOGGLE) {
            for (boolean moving : new boolean[]{false, true}) {
                for (boolean direct : new boolean[]{false, true, true, false}) {
                    cases.add(new Case(true, "cosmic", true, 20, false, moving, direct));
                }
            }
            return List.copyOf(cases);
        }
        if (COSMIC_BENCHMARK) {
            for (boolean moving : new boolean[]{false, true}) {
                for (boolean optimized : new boolean[]{false, true, true, false}) {
                    cases.add(new Case(true, "cosmic", optimized, optimized ? 20 : 0, false, moving));
                }
            }
            return List.copyOf(cases);
        }
        if (ROW_BENCHMARK) {
            for (boolean moving : new boolean[]{false, true}) {
                for (boolean rows : new boolean[]{false, true, true, false}) {
                    cases.add(new Case(true, "inherit", true, 20, rows, moving));
                }
            }
            return List.copyOf(cases);
        }
        cases.add(new Case(false, "inherit", false, 0));
        for (String engine : List.of("inherit", "vanilla", "cosmic", "compat")) {
            cases.add(new Case(true, engine, false, 0));
            for (int hz : new int[]{0, 20, 5}) cases.add(new Case(true, engine, true, hz));
        }
        cases.addAll(List.copyOf(cases.reversed()));
        return List.copyOf(cases);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if ((!ENABLED && !MANUAL) || done || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (MANUAL) {
            if (!(mc.currentScreen instanceof GuiMainMenu) || !NeofontrenderConfig.isLoaded()
                    || FontManager.INSTANCE.isAsyncLoading()) return;
            NeofontrenderConfig.setOptimizeDebugOverlay(true);
            NeofontrenderConfig.setDebugOverlayEngine("inherit");
            NeofontrenderConfig.setDebugOverlayRefreshHz(20);
            NeoFontRender.LOGGER.info("[F3 manual] Ready at main menu: engine={}, refresh=20 Hz, row batching={}",
                    NeofontrenderConfig.renderingEngine(), Boolean.getBoolean("nfr.f3RowBatching"));
            done = true;
            return;
        }
        if (++elapsedTicks > 6_000) {
            NeoFontRender.LOGGER.error("[F3 benchmark] Timed out");
            mc.shutdown();
            done = true;
            return;
        }
        if (!launched && mc.currentScreen instanceof GuiMainMenu && ++menuTicks > 30
                && !FontManager.INSTANCE.isAsyncLoading()) {
            launched = true;
            if (mc.gameSettings.enableVsync) mc.gameSettings.setOptionValue(GameSettings.Options.ENABLE_VSYNC, 1);
            mc.gameSettings.limitFramerate = 260;
            mc.gameSettings.renderDistanceChunks = 5;
            mc.gameSettings.pauseOnLostFocus = false;
            mc.launchIntegratedServer("nfr-f3-audit-flat", "NFR F3 audit",
                    new WorldSettings(101L, GameType.CREATIVE, false, false, WorldType.FLAT));
        }
        if (!launched || mc.world == null || mc.player == null || mc.currentScreen != null || ++worldTicks < 160) return;
        if (RGBA_ATLAS_BENCHMARK) {
            done = true;
            try {
                CosmicRgbaAtlasBenchmark.run(mc);
            } finally {
                mc.shutdown();
            }
            return;
        }
        if (startedAt == 0) begin(mc);
    }

    private static void begin(Minecraft mc) {
        Case current = CASES.get(index);
        if (CAMERA_BENCHMARK) {
            if (index == 0) {
                originX = mc.player.posX;
                originY = mc.player.posY;
                originZ = mc.player.posZ;
                originYaw = mc.player.rotationYaw;
                originPitch = mc.player.rotationPitch;
                camera = new EntityArmorStand(mc.world);
                mc.setRenderViewEntity(camera);
            }
        }
        if (ROW_BENCHMARK) {
            System.setProperty("nfr.f3RowBatching", Boolean.toString(current.rows()));
            glyphSubmissions = batchSubmissions = 0;
            glyphSubmitNanos = batchSubmitNanos = 0;
            directSubmissions = batchVertices = 0;
            textStartCounters = null;
        }
        if (SUBMISSION_BENCHMARK) {
            System.setProperty("nfr.cosmicDirectSubmission", Boolean.toString(current.directSubmission()));
        }
        if (ATLAS_TOGGLE) {
            NeofontrenderConfig.setCosmicRgbaAtlas(current.directSubmission());
            batchSubmissions = batchVertices = 0;
        }
        mc.gameSettings.showDebugInfo = current.visible();
        mc.gameSettings.showLagometer = false;
        mc.gameSettings.showDebugProfilerChart = false;
        NeofontrenderConfig.setDebugOverlayEngine(current.engine());
        NeofontrenderConfig.setOptimizeDebugOverlay(current.optimized());
        NeofontrenderConfig.setDebugOverlayRefreshHz(current.hz());
        previousFrame = collectStarted = textStarted = 0;
        leftRows = rightRows = 0;
        frameTimes.clear();
        textTimes.clear();
        collectTimes.clear();
        capturePending = ROW_BENCHMARK ? index < 2 : index == 3;
        startedAt = System.nanoTime();
        if (index == 0) {
            NeoFontRender.LOGGER.info("[F3 benchmark] main={} framebuffer={}x{} vsync={} cap={} distance={}",
                    NeofontrenderConfig.renderingEngine(), mc.displayWidth, mc.displayHeight,
                    mc.gameSettings.enableVsync, mc.gameSettings.limitFramerate, mc.gameSettings.renderDistanceChunks);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeDebug(RenderGameOverlayEvent.Pre event) {
        if (!ENABLED || done || startedAt == 0 || event.getType() != RenderGameOverlayEvent.ElementType.DEBUG) return;
        collectStarted = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void text(RenderGameOverlayEvent.Text event) {
        if (!ENABLED || done || startedAt == 0) return;
        if (FontEngineScope.isActive()) throw new IllegalStateException("F3 engine escaped into Forge Text");
        leftRows = event.getLeft().size();
        rightRows = event.getRight().size();
        textStarted = System.nanoTime();
        if (ROW_BENCHMARK || ATLAS_TOGGLE) textStartCounters = FontRenderPerfStats.snapshot();
        if (collectStarted != 0 && textStarted - startedAt >= WARMUP) collectTimes.add(textStarted - collectStarted);
        collectStarted = 0;
    }

    @SubscribeEvent
    public static void afterText(RenderGameOverlayEvent.Post event) {
        if (!ENABLED || done || startedAt == 0 || event.getType() != RenderGameOverlayEvent.ElementType.TEXT) return;
        if (FontEngineScope.isActive()) throw new IllegalStateException("F3 engine escaped into Forge Post");
        long now = System.nanoTime();
        if (textStarted != 0 && now - startedAt >= WARMUP) {
            textTimes.add(now - textStarted);
            if (ATLAS_TOGGLE) {
                FontRenderPerfStats.Snapshot after = FontRenderPerfStats.snapshot();
                batchSubmissions += after.batchFlushes() - textStartCounters.batchFlushes();
                batchVertices += after.batchVertices() - textStartCounters.batchVertices();
            }
            if (ROW_BENCHMARK) {
                FontRenderPerfStats.Snapshot after = FontRenderPerfStats.snapshot();
                glyphSubmissions += after.glyphDraws() - textStartCounters.glyphDraws();
                batchSubmissions += after.batchFlushes() - textStartCounters.batchFlushes();
                glyphSubmitNanos += after.glyphNanos() - textStartCounters.glyphNanos();
                batchSubmitNanos += after.batchNanos() - textStartCounters.batchNanos();
                directSubmissions += after.actiniumDirectFlushes() - textStartCounters.actiniumDirectFlushes();
                batchVertices += after.batchVertices() - textStartCounters.batchVertices();
            }
        }
        textStarted = 0;
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent event) {
        if (!ENABLED || done || startedAt == 0) return;
        long now = System.nanoTime();
        if (event.phase == TickEvent.Phase.START) {
            if (CAMERA_BENCHMARK) moveCamera(CASES.get(index).moving() ? (now - startedAt) / (double) SECOND : 0.0);
            return;
        }
        if (capturePending && now - startedAt >= SECOND / 2) {
            capturePending = false;
            Minecraft mc = Minecraft.getMinecraft();
            NeoFontRender.LOGGER.info("[F3 benchmark] {}", ScreenShotHelper.saveScreenshot(mc.gameDir,
                    ROW_BENCHMARK ? "nfr-f3-rows-" + CASES.get(index).rows() + ".png" : "nfr-f3-optimized.png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer()).getUnformattedText());
        }
        if (now - startedAt >= WARMUP && previousFrame - startedAt >= WARMUP) {
            frameTimes.add(now - previousFrame);
        }
        previousFrame = now;
        if (now - startedAt < WARMUP + SAMPLE) return;
        Case current = CASES.get(index);
        double mean = frameTimes.stream().mapToLong(Long::longValue).average().orElseThrow();
        double textMean = textTimes.stream().mapToLong(Long::longValue).average().orElse(0);
        double collectMean = collectTimes.stream().mapToLong(Long::longValue).average().orElse(0);
        frameTimes.sort(Long::compareTo);
        NeoFontRender.LOGGER.info(String.format(Locale.ROOT,
                "[F3 benchmark] f3=%s engine=%s optimized=%s hz=%d moving=%s frames=%d rows=%d/%d fps=%.2f p95_ms=%.3f p99_ms=%.3f collect_ms=%.3f text_ms=%.3f",
                current.visible(), current.engine(), current.optimized(), current.hz(), current.moving(),
                frameTimes.size(), leftRows, rightRows,
                SECOND / mean, percentile(0.95), percentile(0.99), collectMean / 1_000_000, textMean / 1_000_000));
        if (ROW_BENCHMARK) {
            double textSamples = textTimes.size();
            NeoFontRender.LOGGER.info(String.format(Locale.ROOT,
                    "[F3 rows] moving=%s batch=%s fps=%.2f p95_ms=%.3f p99_ms=%.3f text_ms=%.3f "
                            + "glyph_calls=%.2f batch_calls=%.2f direct_calls=%.2f batch_vertices=%.2f "
                            + "glyph_submit_ms=%.3f batch_submit_ms=%.3f",
                    current.moving(), current.rows(), SECOND / mean, percentile(0.95), percentile(0.99),
                    textMean / 1_000_000, glyphSubmissions / textSamples, batchSubmissions / textSamples,
                    directSubmissions / textSamples, batchVertices / textSamples,
                    glyphSubmitNanos / textSamples / 1_000_000, batchSubmitNanos / textSamples / 1_000_000));
        }
        if (SUBMISSION_BENCHMARK) {
            NeoFontRender.LOGGER.info(String.format(Locale.ROOT,
                    "[F3 submission] moving=%s direct=%s text_ms=%.3f p95_ms=%.3f",
                    current.moving(), current.directSubmission(), textMean / 1_000_000, percentile(0.95)));
        }
        if (ATLAS_TOGGLE) {
            NeoFontRender.LOGGER.info(String.format(Locale.ROOT,
                    "[F3 atlas toggle] moving=%s atlas=%s text_ms=%.3f p95_ms=%.3f atlas_batches=%.2f atlas_quads=%.2f",
                    current.moving(), NeofontrenderConfig.cosmicRgbaAtlas(), textMean / 1_000_000, percentile(0.95),
                    batchSubmissions / (double) textTimes.size(), batchVertices / (4.0 * textTimes.size())));
        }
        startedAt = 0;
        if (++index == CASES.size()) {
            done = true;
            NeoFontRender.LOGGER.info("[F3 benchmark] Complete");
            Minecraft.getMinecraft().shutdown();
        }
    }

    private static void moveCamera(double seconds) {
        double x = originX + 3 * Math.sin(seconds * 1.2);
        double z = originZ + 2 * Math.sin(seconds * 0.9);
        float yaw = originYaw + (float) (50 * Math.sin(seconds * 1.3));
        float pitch = originPitch + (float) (18 * Math.sin(seconds));
        camera.setPositionAndRotation(x, originY, z, yaw, pitch);
        camera.prevPosX = camera.lastTickPosX = x;
        camera.prevPosY = camera.lastTickPosY = originY;
        camera.prevPosZ = camera.lastTickPosZ = z;
        camera.prevRotationYaw = yaw;
        camera.prevRotationPitch = pitch;
    }

    private static double percentile(double fraction) {
        return frameTimes.get((int) Math.ceil(fraction * frameTimes.size()) - 1) / 1_000_000.0;
    }
}
