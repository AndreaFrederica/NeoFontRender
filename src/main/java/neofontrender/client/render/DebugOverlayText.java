package neofontrender.client.render;

import neofontrender.api.text.postprocess.TextPostProcessApi;
import neofontrender.api.text.route.TextRenderRouteApi;
import neofontrender.core.config.NeofontrenderConfig;
import neofontrender.core.font.FontManager;
import neofontrender.core.font.awt.AwtModernTextRenderer;
import neofontrender.core.font.compat.CompatFontEngine;
import neofontrender.core.font.cosmic.CosmicTextRenderer;
import neofontrender.core.font.pipeline.StructuredTextRuntime;
import neofontrender.core.font.postprocess.BrilliantTextPostProcessor;
import neofontrender.core.font.postprocess.ShadowPostProcessor;
import neofontrender.core.font.support.FontBatchingPolicy;
import neofontrender.core.font.support.FontEngineScope;
import neofontrender.core.font.support.FontRenderTuning;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Owns the two F3 text columns inside the Forge HUD pass. */
public final class DebugOverlayText {
    private static final int TEXT_COLOR = 0xE0E0E0;
    private static final int BACKGROUND_COLOR = 0xC018212B;
    private static final int SCREEN_MARGIN = 3;
    private static final int PADDING = 4;
    private static final int ROW_SPACING = 1;

    private List<String> left = List.of();
    private List<String> right = List.of();
    private SampleContext sampleContext;
    private long nextSample;

    private MetricsContext metricsContext;
    private Map<String, Integer> previousWidths = new HashMap<>();
    private Map<String, Integer> currentWidths = new HashMap<>();
    private final Column leftColumn = new Column();
    private final Column rightColumn = new Column();
    private AwtModernTextRenderer.OverlayBatch awtRows;
    private long routeRevision = -1;
    private long syntaxRevision = -1;
    private long processorRevision = -1;
    private boolean builtInPipeline;

    public void collect(Minecraft mc, Supplier<List<String>> leftSource, Supplier<List<String>> rightSource) {
        int hz = NeofontrenderConfig.debugOverlayRefreshHz();
        SampleContext context = new SampleContext(mc.world, mc.player, mc.getRenderViewEntity(), hz,
                mc.player.hasReducedDebug() || mc.gameSettings.reducedDebugInfo,
                mc.gameSettings.showLagometer, mc.gameSettings.showDebugProfilerChart);
        long now = System.nanoTime();
        boolean changed = !context.equals(sampleContext);
        if (!changed && hz != 0 && now - nextSample < 0) return;

        // Forge copies both lists into fresh mutable event lists before calling listeners.
        left = new ArrayList<>(leftSource.get());
        right = new ArrayList<>(rightSource.get());
        if (hz != 0) {
            long period = 1_000_000_000L / hz;
            nextSample = changed ? now + period : now + period - (now - nextSample) % period;
        }
        sampleContext = context;
    }

    public List<String> left() {
        return left;
    }

    public List<String> right() {
        return right;
    }

    public void draw(FontRenderer font, int width, int height, List<String> finalLeft, List<String> finalRight) {
        FontEngineScope.Mode mode = FontEngineScope.overlayMode();
        FontManager manager = FontManager.INSTANCE;
        MetricsContext context = new MetricsContext(font, mode, manager.backendState(),
                manager.getCompatEngine(), font.getUnicodeFlag(), font.getBidiFlag());
        if (!context.equals(metricsContext)) {
            previousWidths.clear();
            metricsContext = context;
        }
        FontEngineScope.callForOverlay(true, mode, () -> {
            CompatFontEngine compat = mode == FontEngineScope.Mode.VANILLA ? context.compat() : null;
            int rowHeight = font.FONT_HEIGHT + ROW_SPACING;
            int visibleRows = Math.max(0, (height - 2 * (SCREEN_MARGIN + PADDING)) / rowHeight);
            measureColumn(font, finalLeft, compat, leftColumn, visibleRows);
            measureColumn(font, finalRight, compat, rightColumn, visibleRows);
            drawColumns(font, width, rowHeight, finalLeft, finalRight);
            return 0;
        });
        Map<String, Integer> swap = previousWidths;
        previousWidths = currentWidths;
        currentWidths = swap;
        currentWidths.clear();
    }

    private void drawColumns(FontRenderer font, int width, int rowHeight, List<String> finalLeft, List<String> finalRight) {
        int rightEdge = width - SCREEN_MARGIN;
        leftColumn.drawBackground(SCREEN_MARGIN, rowHeight, false);
        rightColumn.drawBackground(rightEdge, rowHeight, true);
        AwtModernTextRenderer.OverlayBatch batch = prepareAwtRows(font);
        boolean cosmic = FontEngineScope.current() == FontEngineScope.Mode.COSMIC
                || !FontEngineScope.isActive() && FontManager.INSTANCE.isCosmicActive();
        try (var cosmicBatch = NeofontrenderConfig.cosmicRgbaAtlas() && cosmic
                && font.getClass() == FontRenderer.class && hasBuiltInPipeline()
                ? CosmicTextRenderer.openRgbaOverlay() : null) {
            leftColumn.drawLines(font, finalLeft, SCREEN_MARGIN, rowHeight, false, batch);
            rightColumn.drawLines(font, finalRight, rightEdge, rowHeight, true, batch);
        } finally {
            if (batch != null) batch.flush();
        }
    }

    private AwtModernTextRenderer.OverlayBatch prepareAwtRows(FontRenderer font) {
        FontManager manager = FontManager.INSTANCE;
        if (!Boolean.getBoolean("nfr.f3RowBatching") || font.getClass() != FontRenderer.class
                || font.getBidiFlag() || font.getUnicodeFlag() || FontEngineScope.isActive()
                || !manager.isSfrActive() || !FontBatchingPolicy.useAwtBatching()
                || !(manager.getModernTextBackend() instanceof AwtModernTextRenderer awt)) return null;

        if (!hasBuiltInPipeline()) return null;
        FontRenderTuning.updateFromCurrentGlState(false);
        awtRows = awt.overlayBatch(awtRows, NeofontrenderConfig.fontSize());
        return awtRows;
    }

    private boolean hasBuiltInPipeline() {
        long route = TextRenderRouteApi.revision();
        long syntax = StructuredTextRuntime.revision();
        long processors = TextPostProcessApi.revision();
        if (route != routeRevision || syntax != syntaxRevision || processors != processorRevision) {
            builtInPipeline = TextRenderRouteApi.routes().stream()
                    .allMatch(info -> "disabled".equals(info.outcome) || switch (info.id) {
                        case "neofontrender:modern_structured", "neofontrender:vanilla_compatibility",
                             "neofontrender:vanilla_passthrough" -> true;
                        default -> false;
                    })
                    && TextPostProcessApi.processorIds().stream().allMatch(
                            id -> ShadowPostProcessor.ID.equals(id) || BrilliantTextPostProcessor.ID.equals(id));
            routeRevision = route;
            syntaxRevision = syntax;
            processorRevision = processors;
            awtRows = null;
        }
        return builtInPipeline;
    }

    private void measureColumn(FontRenderer font, List<String> lines, CompatFontEngine vanillaMetrics, Column column,
                               int visibleRows) {
        column.rows = 0;
        column.widest = 0;
        int capacity = Math.min(visibleRows, lines.size());
        if (column.widths.length < capacity) column.widths = new int[capacity];
        for (String line : lines) {
            if (column.rows == capacity) break;
            if (line == null) continue;
            if (vanillaMetrics != null) vanillaMetrics.prepareVanillaMetrics(font, line);
            Integer width = currentWidths.get(line);
            if (width == null) {
                width = previousWidths.get(line);
                if (width == null) width = font.getStringWidth(line);
                currentWidths.put(line, width);
            }
            column.widths[column.rows++] = width;
            column.widest = Math.max(column.widest, width);
        }
    }

    public void clear() {
        if (sampleContext == null) return;
        sampleContext = null;
        left = List.of();
        right = List.of();
        metricsContext = null;
        awtRows = null;
        previousWidths.clear();
        currentWidths.clear();
    }

    private record SampleContext(Object world, Object player, Object camera, int hz, boolean reduced,
                                 boolean lagometer, boolean profilerChart) {}

    private record MetricsContext(FontRenderer font, FontEngineScope.Mode mode, long backendState,
                                  CompatFontEngine compat, boolean unicode, boolean bidi) {}

    private static final class Column {
        private int[] widths = new int[0];
        private int widest;
        private int rows;

        private int panelWidth() {
            return rows == 0 ? 0 : widest + 2 * PADDING;
        }

        private void drawBackground(int edge, int rowHeight, boolean rightAligned) {
            if (rows == 0) return;
            int width = panelWidth();
            int x = rightAligned ? edge - width : edge;
            Gui.drawRect(x, SCREEN_MARGIN, x + width, SCREEN_MARGIN + rows * rowHeight + 2 * PADDING,
                    BACKGROUND_COLOR);
        }

        private void drawLines(FontRenderer font, List<String> lines, int edge, int rowHeight, boolean rightAligned,
                               AwtModernTextRenderer.OverlayBatch batch) {
            int row = 0;
            for (String line : lines) {
                if (row == rows) break;
                if (line == null) continue;
                int x = rightAligned ? edge - PADDING - widths[row] : edge + PADDING;
                int y = SCREEN_MARGIN + PADDING + row * rowHeight;
                if (batch != null && batch.appendPlain(line, x, y)) {
                    row++;
                    continue;
                }
                if (batch != null) batch.flush();
                font.drawString(line, x, y, TEXT_COLOR);
                row++;
            }
        }
    }
}
