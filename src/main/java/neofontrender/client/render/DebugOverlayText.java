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
    private static final int PANEL_BACKGROUND_COLOR = 0xC018212B;
    private static final int VANILLA_BACKGROUND_COLOR = 0x90505050;
    private static final int CARD_BACKGROUND_COLOR = 0xB8141C26;
    private static final int CARD_BORDER_COLOR = 0x557FA4C8;

    private enum Style {
        PANEL(3, 4, 1, false),
        VANILLA(2, 0, 0, false),
        CARDS(3, 4, 1, false),
        MINIMAL(3, 2, 1, true);

        final int margin;
        final int padding;
        final int rowSpacing;
        final boolean shadow;

        Style(int margin, int padding, int rowSpacing, boolean shadow) {
            this.margin = margin;
            this.padding = padding;
            this.rowSpacing = rowSpacing;
            this.shadow = shadow;
        }

        static Style fromConfig(String value) {
            if ("vanilla".equalsIgnoreCase(value)) return VANILLA;
            if ("cards".equalsIgnoreCase(value)) return CARDS;
            if ("minimal".equalsIgnoreCase(value)) return MINIMAL;
            return PANEL;
        }
    }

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
        Style style = Style.fromConfig(NeofontrenderConfig.debugOverlayStyle());
        FontEngineScope.callForOverlay(true, mode, () -> {
            CompatFontEngine compat = mode == FontEngineScope.Mode.VANILLA ? context.compat() : null;
            int rowHeight = font.FONT_HEIGHT + style.rowSpacing;
            int visibleRows = Math.max(0, (height - 2 * (style.margin + style.padding)) / rowHeight);
            measureColumn(font, finalLeft, compat, leftColumn, visibleRows);
            measureColumn(font, finalRight, compat, rightColumn, visibleRows);
            drawColumns(font, width, rowHeight, style, finalLeft, finalRight);
            return 0;
        });
        Map<String, Integer> swap = previousWidths;
        previousWidths = currentWidths;
        currentWidths = swap;
        currentWidths.clear();
    }

    private void drawColumns(FontRenderer font, int width, int rowHeight, Style style,
                             List<String> finalLeft, List<String> finalRight) {
        int rightEdge = width - style.margin;
        leftColumn.drawBackground(finalLeft, style.margin, rowHeight, font.FONT_HEIGHT, false, style);
        rightColumn.drawBackground(finalRight, rightEdge, rowHeight, font.FONT_HEIGHT, true, style);
        AwtModernTextRenderer.OverlayBatch batch = style.shadow ? null : prepareAwtRows(font);
        boolean cosmic = FontEngineScope.current() == FontEngineScope.Mode.COSMIC
                || !FontEngineScope.isActive() && FontManager.INSTANCE.isCosmicActive();
        try (var cosmicBatch = !style.shadow && NeofontrenderConfig.cosmicRgbaAtlas() && cosmic
                && font.getClass() == FontRenderer.class && hasBuiltInPipeline()
                ? CosmicTextRenderer.openRgbaOverlay() : null) {
            leftColumn.drawLines(font, finalLeft, style.margin, rowHeight, false, style, batch);
            rightColumn.drawLines(font, finalRight, rightEdge, rowHeight, true, style, batch);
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

        private void drawBackground(List<String> lines, int edge, int rowHeight, int fontHeight,
                                    boolean rightAligned, Style style) {
            if (rows == 0 || style == Style.MINIMAL) return;
            if (style == Style.PANEL) {
                int width = widest + 2 * style.padding;
                int x = rightAligned ? edge - width : edge;
                Gui.drawRect(x, style.margin, x + width, style.margin + rows * rowHeight + 2 * style.padding,
                        PANEL_BACKGROUND_COLOR);
                return;
            }
            if (style == Style.VANILLA) {
                int row = 0;
                for (String line : lines) {
                    if (row == rows) break;
                    if (line == null) continue;
                    int lineWidth = widths[row];
                    if (!line.isEmpty() && lineWidth > 0) {
                        int x = rightAligned ? edge - lineWidth : edge;
                        int y = style.margin + row * rowHeight;
                        Gui.drawRect(x - 1, y - 1, x + lineWidth + 1, y + fontHeight - 1,
                                VANILLA_BACKGROUND_COLOR);
                    }
                    row++;
                }
                return;
            }
            // CARDS: split non-empty runs into distinct framed cards.
            int row = 0;
            int groupStart = -1;
            int groupWidest = 0;
            for (String line : lines) {
                if (row == rows) break;
                if (line == null) continue;
                if (line.isEmpty()) {
                    if (groupStart >= 0) {
                        drawCard(edge, rowHeight, rightAligned, style, groupStart, row, groupWidest);
                        groupStart = -1;
                        groupWidest = 0;
                    }
                } else {
                    if (groupStart < 0) groupStart = row;
                    groupWidest = Math.max(groupWidest, widths[row]);
                }
                row++;
            }
            if (groupStart >= 0) {
                drawCard(edge, rowHeight, rightAligned, style, groupStart, row, groupWidest);
            }
        }

        private void drawCard(int edge, int rowHeight, boolean rightAligned, Style style,
                              int startRow, int endRow, int groupWidest) {
            int pad = style.padding;
            int width = groupWidest + 2 * pad;
            int x0 = rightAligned ? edge - width : edge;
            int y0 = style.margin + pad + startRow * rowHeight - 2;
            int x1 = x0 + width;
            int y1 = style.margin + pad + endRow * rowHeight + 2;
            Gui.drawRect(x0, y0, x1, y1, CARD_BACKGROUND_COLOR);
            Gui.drawRect(x0, y0, x1, y0 + 1, CARD_BORDER_COLOR);
            Gui.drawRect(x0, y1 - 1, x1, y1, CARD_BORDER_COLOR);
            Gui.drawRect(x0, y0 + 1, x0 + 1, y1 - 1, CARD_BORDER_COLOR);
            Gui.drawRect(x1 - 1, y0 + 1, x1, y1 - 1, CARD_BORDER_COLOR);
        }

        private void drawLines(FontRenderer font, List<String> lines, int edge, int rowHeight, boolean rightAligned,
                               Style style, AwtModernTextRenderer.OverlayBatch batch) {
            int row = 0;
            for (String line : lines) {
                if (row == rows) break;
                if (line == null) continue;
                if (!line.isEmpty()) {
                    int x = rightAligned ? edge - style.padding - widths[row] : edge + style.padding;
                    int y = style.margin + style.padding + row * rowHeight;
                    if (!style.shadow && batch != null && batch.appendPlain(line, x, y)) {
                        row++;
                        continue;
                    }
                    if (batch != null) batch.flush();
                    if (style.shadow) {
                        font.drawStringWithShadow(line, x, y, TEXT_COLOR);
                    } else {
                        font.drawString(line, x, y, TEXT_COLOR);
                    }
                }
                row++;
            }
        }
    }
}
