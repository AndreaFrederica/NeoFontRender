package neofontrender.addons.tooltips;

import neofontrender.api.text.TextVisualBounds;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.RenderTooltipEvent;
import neofontrender.addons.cjk.CjkTypographyRenderer;
import neofontrender.api.text.route.TextRenderRouteApi;
import neofontrender.api.client.tooltip.NfrTooltipApi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;

final class TooltipLayout {
    final List<String> lines;
    final List<Boolean> compactLines;
    final int titleLines;
    final int x;
    final int y;
    final int width;
    final int height;
    final int visualTop;
    final int visualBottom;
    /** Final per-line widths; TC6 title/divider drawing must consume these exact values. */
    final List<Integer> lineWidths;
    final List<TooltipTextLine> textLines;
    final HeaderMetrics header;
    final TooltipTextLine rarity;
    final List<Integer> lineAdvances;
    final TooltipVisualPlan visualPlan;
    private final TooltipConfig.Profile profile;

    private TooltipLayout(List<String> lines, List<Boolean> compactLines, int titleLines,
                          int x, int y, int width, int height, List<Integer> lineWidths,
                          List<Integer> lineAdvances, List<TooltipTextLine> textLines,
                          int visualTop, int visualBottom,
                          TooltipConfig.Profile profile, TooltipVisualPlan visualPlan,
                          HeaderMetrics header, TooltipTextLine rarity) {
        this.lines = lines;
        this.compactLines = compactLines;
        this.titleLines = titleLines;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.visualTop = visualTop;
        this.visualBottom = visualBottom;
        this.lineWidths = lineWidths;
        this.lineAdvances = lineAdvances;
        this.profile = profile;
        this.visualPlan = visualPlan;
        this.textLines = textLines;
        this.header = header;
        this.rarity = rarity;
    }

    TooltipConfig.Profile profile() { return profile; }

    TooltipPanelBounds panelBounds() {
        return TooltipPanelBounds.of(x, y, width, visualTop, visualBottom);
    }

    /** Builds the same retained composition for the settings screen without a Forge event. */
    static TooltipLayout preview(FontRenderer font, ItemStack stack, List<String> source,
                                 List<Boolean> compactSource, TooltipConfig.Profile profile,
                                 int maxWidth) {
        List<String> safeSource = source == null ? java.util.Collections.<String>emptyList() : source;
        TooltipConfig.Profile active = profile == null ? TooltipConfig.profile("vanilla") : profile;
        List<Boolean> compact = flagsFor(safeSource.size(), compactSource == null ? null
                : toFlags(compactSource));
        Map<LineKey, TooltipTextLine> measurements = new HashMap<>();
        int titleLines = safeSource.isEmpty() ? 0 : 1;
        List<TooltipTextLine> textLines = measureLines(font, safeSource, titleLines, measurements);
        List<Integer> widths = lineWidths(safeSource, textLines, compact, active, titleLines);
        TooltipTextLine rarity = measureRarity(font, stack, titleLines);
        TooltipVisualPlan visualPlan;
        List<NfrTooltipApi.VisualNode> previous = TooltipVisualPlan.EXTERNAL.get();
        try {
            java.util.Optional<NfrTooltipApi.TooltipDocument> document =
                    BuiltinPreviewProvider.INSTANCE.create(stack, safeSource);
            if (document.isPresent()) TooltipVisualPlan.EXTERNAL.set(document.get().nodes);
            else TooltipVisualPlan.EXTERNAL.remove();
            visualPlan = TooltipVisualPlan.collect(stack, safeSource, font, Math.max(1, maxWidth));
        } finally {
            if (previous == null) TooltipVisualPlan.EXTERNAL.remove();
            else TooltipVisualPlan.EXTERNAL.set(previous);
        }
        visualPlan = visualPlan.constrain(Math.max(1, maxWidth));
        int limit = Math.max(1, maxWidth);
        int width = visualPlanContentWidth(widths, visualPlan, stack, titleLines, rarity);
        List<String> finalLines = safeSource;
        List<Boolean> finalCompact = compact;
        if (width > limit && !safeSource.isEmpty()) {
            List<String> wrapped = new ArrayList<>();
            List<Boolean> wrappedCompact = new ArrayList<>();
            List<Integer> last = new ArrayList<>();
            for (int i = 0; i < safeSource.size(); i++) {
                int available = Math.max(1, limit - visualPlan.sideWidth()
                        - (i == 0 ? TooltipHeaderLayout.titleInset(stack) : 0));
                int sourceWidth = Math.max(1, Math.round(available / active.rowScale(i == 0, finalCompact.get(i))));
                List<String> parts = wrapLine(font, safeSource.get(i), sourceWidth,
                        textLines.get(i).inlineHeight > 0);
                if (i == 0) titleLines = parts.size();
                wrapped.addAll(parts);
                for (int p = 0; p < parts.size(); p++) wrappedCompact.add(finalCompact.get(i));
                last.add(wrapped.size() - 1);
            }
            finalLines = wrapped;
            finalCompact = wrappedCompact;
            visualPlan = visualPlan.remap(last, finalLines.size());
            textLines = measureLines(font, finalLines, titleLines, measurements);
            widths = lineWidths(finalLines, textLines, finalCompact, active, titleLines);
            width = Math.min(limit, visualPlanContentWidth(widths, visualPlan, stack, titleLines, rarity));
        }
        List<Integer> raw = lineAdvances(finalLines, finalCompact, active, titleLines, textLines);
        List<Integer> expanded = new ArrayList<>(raw);
        addHeaderAdvance(expanded, stack, titleLines);
        int height = contentFlowHeight(expanded, titleLines, finalLines, visualPlan);
        HeaderMetrics header = HeaderMetrics.measure(stack, titleLines, expanded, raw,
                textLines, active.rowScale(true, false), finalCompact, rarity);
        int[] bounds = visualBounds(finalLines, textLines, finalCompact, expanded, titleLines,
                active, active.offsetY, visualPlan, stack, header, rarity);
        return new TooltipLayout(finalLines, finalCompact, titleLines, 0, 0, width,
                height, widths, expanded, textLines, bounds[0], bounds[1], active, visualPlan, header, rarity);
    }

    private static boolean[] toFlags(List<Boolean> values) {
        boolean[] result = new boolean[values.size()];
        for (int i = 0; i < result.length; i++) result[i] = Boolean.TRUE.equals(values.get(i));
        return result;
    }

    static TooltipLayout calculate(RenderTooltipEvent.Pre event, boolean[] compactSource,
                                   TooltipConfig.Profile profile) {
        return calculate(event, compactSource, profile, null);
    }

    static TooltipLayout calculate(RenderTooltipEvent.Pre event, boolean[] compactSource,
                                   TooltipConfig.Profile profile,
                                   ThaumcraftTooltipCompat.Context thaumcraftContext) {
        if (thaumcraftContext != null) {
            return calculateThaumcraft(event, compactSource, profile, thaumcraftContext);
        }
        FontRenderer font = event.getFontRenderer();
        List<String> source = normalizedSource(event.getLines(), event.getStack().isEmpty());
        TooltipConfig.Profile activeProfile = profile == null ? TooltipConfig.profile("vanilla") : profile;
        int leftPadding = TooltipConfig.leftPadding;
        int rightPadding = TooltipConfig.rightPadding;
        int cursorOffsetX = TooltipConfig.cursorOffsetX;
        int cursorOffsetY = TooltipConfig.cursorOffsetY;
        TooltipVisualExtents extents = TooltipVisualExtents.current();
        List<Boolean> compactLines = flagsFor(source.size(), compactSource);
        int titleLines = source.isEmpty() ? 0 : 1;
        Map<LineKey, TooltipTextLine> measurements = new HashMap<>();
        List<TooltipTextLine> textLines = measureLines(font, source, titleLines, measurements);
        TooltipTextLine rarity = measureRarity(font, event.getStack(), titleLines);
        List<Integer> lineWidths = lineWidths(source, textLines, compactLines, activeProfile, titleLines);
        int width = visualPlanContentWidth(lineWidths, null, event.getStack(), titleLines, rarity);
        // x/y are content origins, while the user-facing cursor offset describes the
        // outer panel border. Account for the configured panel inset here so offset 0
        // really means that the border begins at the cursor.
        int x = event.getX() + cursorOffsetX + leftPadding;
        boolean wrap = false;

        int screenWidthLimit = screenWidthLimit(
                event.getScreenWidth(), leftPadding, rightPadding, extents);
        int contentLimit = screenWidthLimit;
        if (event.getMaxWidth() > 0) contentLimit = Math.min(contentLimit, event.getMaxWidth());
        if (TooltipConfig.maxWidth > 0) contentLimit = Math.min(contentLimit, TooltipConfig.maxWidth);
        TooltipVisualPlan visualPlan = TooltipVisualPlan.collect(
                event.getStack(), source, font, contentLimit);
        visualPlan = visualPlan.constrain(contentLimit);
        width = visualPlan.contentWidth(width);
        if (width > screenWidthLimit) {
            width = screenWidthLimit;
            wrap = true;
        } else if (x + width + rightPadding > event.getScreenWidth()) {
            x = event.getX() - cursorOffsetX - rightPadding - width;
        }
        if (event.getMaxWidth() > 0 && width > event.getMaxWidth()) {
            width = event.getMaxWidth();
            wrap = true;
        }
        if (TooltipConfig.maxWidth > 0 && width > TooltipConfig.maxWidth) {
            width = TooltipConfig.maxWidth;
            wrap = true;
        }

        List<String> lines = source;
        if (wrap) {
            List<String> wrapped = new ArrayList<>();
            List<Boolean> wrappedCompact = new ArrayList<>();
            List<Integer> lastWrappedLineBySource = new ArrayList<>(source.size());
            for (int i = 0; i < source.size(); i++) {
                int textWidth = Math.max(1, width - visualPlan.sideWidth()
                        - (i == 0 ? TooltipHeaderLayout.titleInset(event.getStack()) : 0));
                int sourceWidth = Math.max(1, Math.round(textWidth / activeProfile.rowScale(i == 0, compactLines.get(i))));
                List<String> part = wrapLine(font, source.get(i), sourceWidth,
                        textLines.get(i).inlineHeight > 0);
                if (i == 0) titleLines = part.size();
                wrapped.addAll(part);
                lastWrappedLineBySource.add(wrapped.size() - 1);
                for (int j = 0; j < part.size(); j++) {
                    wrappedCompact.add(compactLines.get(i));
                }
            }
            lines = wrapped;
            compactLines = wrappedCompact;
            visualPlan = visualPlan.remap(lastWrappedLineBySource, lines.size());
            textLines = measureLines(font, lines, titleLines, measurements);
            lineWidths = lineWidths(lines, textLines, compactLines, activeProfile, titleLines);
            width = visualPlanContentWidth(lineWidths, visualPlan, event.getStack(), titleLines, rarity);
            x = event.getX() > event.getScreenWidth() / 2
                    ? event.getX() - cursorOffsetX - rightPadding - width
                    : event.getX() + cursorOffsetX + leftPadding;
        }

        List<Integer> rawLineAdvances = lineAdvances(lines, compactLines, activeProfile, titleLines, textLines);
        List<Integer> lineAdvances = new ArrayList<>(rawLineAdvances);
        addHeaderAdvance(lineAdvances, event.getStack(), titleLines);
        int height = contentFlowHeight(lineAdvances, titleLines, lines, visualPlan);
        HeaderMetrics header = HeaderMetrics.measure(event.getStack(), titleLines, lineAdvances,
                rawLineAdvances, textLines, activeProfile.rowScale(true, false), compactLines, rarity);
        int[] visualBounds = visualBounds(lines, textLines, compactLines, lineAdvances,
                titleLines, activeProfile, activeProfile.offsetY, visualPlan, event.getStack(), header, rarity);
        // Positive Y offset places the tooltip above the cursor, matching the old
        // symmetric behavior while allowing horizontal and vertical gaps to differ.
        int y = event.getY() + cursorOffsetY + TooltipConfig.topPadding - visualBounds[0];
        y = Math.max(TooltipConfig.topPadding + extents.top - visualBounds[0], Math.min(y,
                event.getScreenHeight() - visualBounds[1] - TooltipConfig.bottomPadding - extents.bottom));
        x = Math.max(leftPadding + extents.left, Math.min(x,
                event.getScreenWidth() - width - rightPadding - extents.right));
        return new TooltipLayout(lines, compactLines, titleLines, x, y, width, height,
                lineWidths, lineAdvances, textLines, visualBounds[0], visualBounds[1], activeProfile,
                visualPlan, header, rarity);
    }

    /**
     * Keeps the coordinates used by UtilsFX stable while still reusing NFR's panel and text
     * renderer. TC6 passes a side flag instead of letting Forge choose a side from the measured
     * width; recomputing that choice in the generic layout is what made small windows oscillate.
     */
    private static TooltipLayout calculateThaumcraft(RenderTooltipEvent.Pre event,
                                                     boolean[] compactSource,
                                                     TooltipConfig.Profile profile,
                                                     ThaumcraftTooltipCompat.Context context) {
        FontRenderer font = event.getFontRenderer();
        TooltipConfig.Profile activeProfile = profile == null ? TooltipConfig.profile("thaumcraft") : profile;
        int leftPadding = TooltipConfig.leftPadding;
        int rightPadding = TooltipConfig.rightPadding;
        TooltipVisualExtents extents = TooltipVisualExtents.current();
        List<String> source = event.getLines();
        List<Boolean> sourceCompact = flagsFor(source.size(), compactSource);
        int titleLines = source.isEmpty() ? 0 : 1;
        Map<LineKey, TooltipTextLine> measurements = new HashMap<>();
        List<TooltipTextLine> textLines = measureLines(font, source, titleLines, measurements);
        TooltipTextLine rarity = measureRarity(font, event.getStack(), titleLines);
        List<Integer> lineWidths = lineWidths(source, textLines, sourceCompact, activeProfile, titleLines);
        int maxWidth = event.getMaxWidth() > 0 ? event.getMaxWidth() : 240;
        if (TooltipConfig.maxWidth > 0) maxWidth = Math.min(maxWidth, TooltipConfig.maxWidth);
        maxWidth = Math.min(maxWidth, screenWidthLimit(
                event.getScreenWidth(), leftPadding, rightPadding, extents));
        TooltipVisualPlan visualPlan = TooltipVisualPlan.collect(
                event.getStack(), source, font, maxWidth);
        int width = visualPlanContentWidth(lineWidths, visualPlan, event.getStack(), titleLines, rarity);

        boolean placeLeft = context.right;
        if (!placeLeft && context.cursorX + width + 24 > event.getScreenWidth()) {
            placeLeft = true;
        }
        int available = placeLeft ? context.cursorX - 24 - 8
                : event.getScreenWidth() - context.cursorX - 24;
        if (available > 0 && width > available) maxWidth = Math.min(maxWidth, available);
        visualPlan = visualPlan.constrain(maxWidth);
        width = visualPlan.contentWidth(maxWidth(lineWidths));
        boolean wrap = width > maxWidth;

        List<String> lines = source;
        List<Boolean> compactLines = sourceCompact;
        if (wrap) {
            List<String> wrapped = new ArrayList<>();
            List<Boolean> wrappedCompact = new ArrayList<>();
            List<Integer> lastWrappedLineBySource = new ArrayList<>(source.size());
            for (int i = 0; i < source.size(); i++) {
                int textWidth = Math.max(1, maxWidth - visualPlan.sideWidth()
                        - (i == 0 ? TooltipHeaderLayout.titleInset(event.getStack()) : 0));
                int sourceWidth = Math.max(1, Math.round(textWidth / activeProfile.rowScale(i == 0, sourceCompact.get(i))));
                List<String> part = wrapLine(font, source.get(i), sourceWidth,
                        textLines.get(i).inlineHeight > 0);
                if (i == 0) titleLines = part.size();
                wrapped.addAll(part);
                lastWrappedLineBySource.add(wrapped.size() - 1);
                for (int j = 0; j < part.size(); j++) wrappedCompact.add(sourceCompact.get(i));
            }
            lines = wrapped;
            compactLines = wrappedCompact;
            visualPlan = visualPlan.remap(lastWrappedLineBySource, lines.size());
            textLines = measureLines(font, lines, titleLines, measurements);
            lineWidths = lineWidths(lines, textLines, compactLines, activeProfile, titleLines);
            width = visualPlanContentWidth(lineWidths, visualPlan, event.getStack(), titleLines, rarity);
        }

        int x = placeLeft ? context.cursorX - width - 24 : context.cursorX + 12;
        List<Integer> rawLineAdvances = lineAdvances(lines, compactLines, activeProfile, titleLines, textLines);
        List<Integer> lineAdvances = new ArrayList<>(rawLineAdvances);
        addHeaderAdvance(lineAdvances, event.getStack(), titleLines);
        int height = contentFlowHeight(lineAdvances, titleLines, lines, visualPlan);
        HeaderMetrics header = HeaderMetrics.measure(event.getStack(), titleLines, lineAdvances,
                rawLineAdvances, textLines, activeProfile.rowScale(true, false), compactLines, rarity);
        int[] visualBounds = visualBounds(lines, textLines, compactLines, lineAdvances,
                titleLines, activeProfile, activeProfile.offsetY, visualPlan, event.getStack(), header, rarity);
        int y = context.cursorY - 12;
        y = Math.max(TooltipConfig.topPadding + extents.top - visualBounds[0], Math.min(y,
                event.getScreenHeight() - visualBounds[1] - TooltipConfig.bottomPadding - extents.bottom));
        x = Math.max(leftPadding + extents.left, Math.min(x,
                event.getScreenWidth() - width - rightPadding - extents.right));
        return new TooltipLayout(lines, compactLines, titleLines, x, y, width, height,
                lineWidths, lineAdvances, textLines, visualBounds[0], visualBounds[1], activeProfile,
                visualPlan, header, rarity);
    }

    private static int[] visualBounds(List<String> lines, List<TooltipTextLine> textLines,
                                      List<Boolean> compactLines, List<Integer> lineAdvances,
                                      int titleLines, TooltipConfig.Profile profile, float offsetY,
                                      TooltipVisualPlan visualPlan, ItemStack stack,
                                      HeaderMetrics header, TooltipTextLine rarity) {
        float top = Float.POSITIVE_INFINITY;
        float bottom = Float.NEGATIVE_INFINITY;
        int textHeight = textFlowHeight(lineAdvances, titleLines, lines, visualPlan);
        int sideHeight = visualPlan == null ? 0 : visualPlan.sideHeight();
        int textOffset = verticalOffset(textHeight, sideHeight);
        float baseline = textOffset;
        int titleCount = Math.max(0, Math.min(titleLines, lines.size()));
        for (int i = 0; i < lines.size(); i++) {
            boolean compact = compactLines.get(i);
            float scale = profile.rowScale(i < titleCount, compact);
            String line = lines.get(i);
            float lineTop = 0.0F;
            float lineBottom;
            if (line == null || line.trim().isEmpty() || LemonSkinTooltipCompat.isFoodRow(line)
                    || NfrTooltipAnchor.isAnchorLine(line)) {
                lineBottom = lineAdvances.get(i);
            } else {
                TextVisualBounds measured = textLines.get(i).bounds;
                lineTop = measured.top * scale;
                lineBottom = measured.bottom * scale;
            }
            // Use the same final title origin as TooltipContentLayout, including optical
            // centering. Measuring at the unshifted baseline makes single-line text sit low.
            float textOrigin = baseline + (i < titleCount ? header.textOffset : 0) + offsetY;
            top = Math.min(top, textOrigin + lineTop);
            bottom = Math.max(bottom, textOrigin + lineBottom);
            baseline += lineAdvances.get(i);
            if (i + 1 == titleCount && rarity != null) {
                float rarityY = baseline + header.textOffset
                        - TooltipHeaderLayout.RARITY_HEIGHT - TooltipHeaderLayout.RARITY_BOTTOM_GAP;
                TextVisualBounds rarityBounds = rarity.bounds;
                top = Math.min(top, rarityY + rarityBounds.top);
                bottom = Math.max(bottom, rarityY + rarityBounds.bottom);
            }
            if (i + 1 == titleCount && TooltipConfig.titleBreak
                    && hasContentAfterTitle(lines, titleCount, visualPlan)) {
                float dividerY = baseline + TooltipConfig.dividerTopMargin;
                top = Math.min(top, dividerY);
                bottom = Math.max(bottom, dividerY + 1);
                baseline += dividerSpacing();
            }
            for (TooltipVisualBlock block : visualPlan.after(i)) {
                top = Math.min(top, baseline);
                baseline += block.height();
                bottom = Math.max(bottom, baseline);
            }
        }
        if (TooltipHeaderLayout.hasIcon(stack)) {
            top = Math.min(top, textOffset + header.iconY - TooltipHeaderLayout.iconDecorationInset());
            bottom = Math.max(bottom, textOffset + header.iconY + TooltipHeaderLayout.ICON_SIZE
                    + TooltipHeaderLayout.iconDecorationInset());
        }
        if (visualPlan != null && visualPlan.sideHeight() > 0) {
            int sideOffset = verticalOffset(sideHeight, textHeight);
            top = Math.min(top, sideOffset);
            bottom = Math.max(bottom, sideOffset + sideHeight);
        }
        if (!Float.isFinite(top) || !Float.isFinite(bottom) || bottom <= top) {
            return roundedVisualBounds(0, Math.max(1, baseline));
        }
        return roundedVisualBounds(top, bottom);
    }

    static int[] roundedVisualBounds(float top, float bottom) {
        return new int[]{(int) Math.floor(top), (int) Math.ceil(bottom)};
    }

    static int dividerSpacing() {
        return TooltipConfig.titleBreak
                ? Math.max(0, TooltipConfig.dividerTopMargin)
                + 1 + Math.max(0, TooltipConfig.dividerBottomMargin) : 0;
    }

    private static int contentFlowHeight(List<Integer> lineAdvances, int titleLines,
                                         List<String> lines, TooltipVisualPlan visualPlan) {
        return Math.max(1, Math.max(textFlowHeight(lineAdvances, titleLines, lines, visualPlan),
                visualPlan == null ? 0 : visualPlan.sideHeight()));
    }

    static int textFlowHeight(List<Integer> lineAdvances, int titleLines,
                              List<String> lines, TooltipVisualPlan visualPlan) {
        int height = lineAdvances == null ? 0 : lineAdvances.stream().mapToInt(Integer::intValue).sum();
        if (visualPlan != null) height += visualPlan.totalHeight();
        if (hasContentAfterTitle(lines, titleLines, visualPlan)) height += dividerSpacing();
        return Math.max(0, height);
    }

    static int verticalOffset(int height, int otherHeight) {
        return "center".equals(TooltipConfig.sideAlignment) ? Math.max(0, (otherHeight - height) / 2) : 0;
    }

    private static int visualPlanContentWidth(List<Integer> lineWidths,
                                              TooltipVisualPlan visualPlan,
                                              ItemStack stack, int titleLines,
                                              TooltipTextLine rarity) {
        int width = maxWidth(lineWidths);
        if (lineWidths != null && !lineWidths.isEmpty()) {
            int titleWidth = 1;
            for (int index = 0; index < Math.min(titleLines, lineWidths.size()); index++) {
                Integer lineWidth = lineWidths.get(index);
                titleWidth = Math.max(titleWidth, lineWidth == null ? 1 : lineWidth);
            }
            width = Math.max(width,
                    TooltipHeaderLayout.requiredContentWidth(titleWidth, stack, rarity));
        }
        return visualPlan == null ? width : visualPlan.contentWidth(width);
    }

    private static void addHeaderAdvance(List<Integer> advances,
                                         ItemStack stack, int titleLines) {
        if (advances == null || advances.isEmpty()) return;
        int titleCount = Math.max(1, Math.min(titleLines, advances.size()));
        int titleHeight = 0;
        for (int index = 0; index < titleCount; index++) titleHeight += advances.get(index);
        int extra = TooltipHeaderLayout.extraHeight(stack, titleHeight);
        int last = titleCount - 1;
        advances.set(last, advances.get(last) + extra);
    }

    private static List<Integer> lineAdvances(List<String> lines, List<Boolean> compactLines,
                                              TooltipConfig.Profile profile, int titleLines,
                                              List<TooltipTextLine> textLines) {
        return computeLineAdvances(lines, compactLines, i -> profile.rowScale(i < titleLines, false),
                i -> textLines.get(i).inlineHeight);
    }

    static List<Integer> lineAdvances(List<String> lines, List<Boolean> compactLines,
                                      float profileScale,
                                      ToIntFunction<String> inlineContentHeight) {
        return computeLineAdvances(lines, compactLines, i -> profileScale,
                i -> inlineContentHeight == null ? 0 : inlineContentHeight.applyAsInt(lines.get(i)));
    }

    private static List<Integer> computeLineAdvances(List<String> lines, List<Boolean> compactLines,
                                                     java.util.function.IntToDoubleFunction rowScale,
                                                     IntUnaryOperator inlineContentHeight) {
        List<Integer> result = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            if (LemonSkinTooltipCompat.isFoodRow(lines.get(i))) {
                result.add(LemonSkinTooltipCompat.ROW_HEIGHT);
                continue;
            }
            if (NfrTooltipAnchor.isAnchorLine(lines.get(i))) {
                // Marker lines carry position only; anchored content advances on its own.
                result.add(0);
                continue;
            }
            boolean compact = compactLines.get(i);
            float profileScale = (float) rowScale.applyAsDouble(i);
            float visualScale = profileScale * (compact ? 0.5F : 1.0F);
            // Use the configured baseline contract for every normal row. Title metrics affect
            // visual bounds, but must not shorten the layout advance of a single-line tooltip.
            int base = compact ? ThaumcraftTooltipCompat.COMPACT_LINE_HEIGHT
                    : TooltipConfig.lineHeight;
            int advance = Math.max(1, Math.round(base * profileScale));
            int rawContentHeight = inlineContentHeight.applyAsInt(i);
            if (rawContentHeight > 0) {
                int contentHeight = Math.max(1, Math.round(
                        rawContentHeight * visualScale));
                // Minecraft's tooltip renderer has no paragraph layout. Reserve whole
                // baseline slots for tall inline content so later lines never overlap it.
                int rowHeight = Math.max(1, Math.round(base * profileScale));
                int rows = (contentHeight + rowHeight - 1) / rowHeight;
                advance = Math.max(advance, rows * rowHeight);
            }
            result.add(advance);
        }
        return result;
    }

    /**
     * Keep inline middleware tokens atomic while deciding tooltip line breaks. Calling the
     * vanilla wrapper here would split a long SVG/LaTeX token before the text pipeline sees it.
     */
    static List<String> wrapLine(FontRenderer font, String line, int width) {
        return wrapLine(font, line, width,
                !NfrTooltipAnchor.isAnchorLine(line) && !LemonSkinTooltipCompat.isFoodRow(line)
                        && hasInlineContent(font, line));
    }

    private static List<String> wrapLine(FontRenderer font, String line, int width, boolean inline) {
        if (NfrTooltipAnchor.isAnchorLine(line) || LemonSkinTooltipCompat.isFoodRow(line)) {
            return java.util.Collections.singletonList(line);
        }
        if (!inline) {
            // Color protocols must win over CJK typography: Tiqian lays out the visible text,
            // but a tooltip line that still carries a raw #RRGGBB token is rebuilt per line by
            // the protocol-aware wrapper so the token can never be split (and its gradient
            // phase survives the break). Falls through to Tiqian when no protocol is active.
            List<String> colored = neofontrender.core.font.linebreak.FormattedColorWrapping.wrap(font, line, width);
            if (colored != null) return colored;
            List<String> tiqian = CjkTypographyRenderer.wrap(
                    font, line, width, TooltipConfig.lineHeight);
            if (tiqian != null) return tiqian;
        }
        return inline
                ? TextRenderRouteApi.wrap(font, line, width)
                : font.listFormattedStringToWidth(line, width);
    }

    static int screenWidthLimit(int screenWidth, int leftPadding, int rightPadding,
                                TooltipVisualExtents extents) {
        int left = extents == null ? 0 : extents.left;
        int right = extents == null ? 0 : extents.right;
        return Math.max(1, screenWidth - Math.max(0, leftPadding) - Math.max(0, rightPadding) - left - right);
    }

    private static List<Boolean> flagsFor(int size, boolean[] compactSource) {
        List<Boolean> flags = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            flags.add(compactSource != null && i < compactSource.length && compactSource[i]);
        }
        return flags;
    }

    private static boolean hasContentAfterTitle(List<String> lines, int titleLines,
                                                TooltipVisualPlan visualPlan) {
        int titleCount = Math.max(0, Math.min(titleLines, lines.size()));
        if (lines.size() > titleCount) return true;
        if (visualPlan == null) return false;
        for (int i = Math.max(0, titleCount - 1); i < lines.size(); i++) {
            if (visualPlan.hasAfter(i)) return true;
        }
        return false;
    }

    /** GUI-label tooltips have no item PostText content, so trailing empty placeholders are inert. */
    static List<String> normalizedSource(List<String> source, boolean emptyStack) {
        if (!emptyStack || source == null || source.size() <= 1) return source;
        int size = source.size();
        while (size > 1) {
            String line = source.get(size - 1);
            if (line != null && !line.trim().isEmpty()) break;
            size--;
        }
        return size == source.size() ? source : new ArrayList<>(source.subList(0, size));
    }

    private record LineKey(String text, int color) {}

    private static List<TooltipTextLine> measureLines(FontRenderer font, List<String> lines,
                                                     int titleLines, Map<LineKey, TooltipTextLine> measurements) {
        List<TooltipTextLine> result = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            int color = i < titleLines ? TooltipConfig.titleColor : TooltipConfig.textColor;
            LineKey key = new LineKey(lines.get(i), color);
            result.add(measurements.computeIfAbsent(key, row ->
                    TooltipTextLine.measure(font, row.text(), row.color(), TooltipConfig.textShadow)));
        }
        return result;
    }

    private static TooltipTextLine measureRarity(FontRenderer font, ItemStack stack, int titleLines) {
        return titleLines > 0 && TooltipHeaderLayout.hasRarity(stack)
                ? TooltipHeaderLayout.measureRarity(stack, font) : null;
    }

    private static List<Integer> lineWidths(List<String> lines, List<TooltipTextLine> textLines,
                                            List<Boolean> compactLines, TooltipConfig.Profile profile,
                                            int titleLines) {
        List<Integer> widths = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            if (LemonSkinTooltipCompat.isFoodRow(lines.get(i))) {
                widths.add(LemonSkinTooltipCompat.ROW_WIDTH);
                continue;
            }
            float scale = profile.rowScale(i < titleLines, compactLines.get(i));
            widths.add(NfrTooltipAnchor.isAnchorLine(lines.get(i)) ? 0
                    : Math.max(1, (int) Math.ceil(textLines.get(i).bounds.width() * scale)));
        }
        return widths;
    }

    private static int maxWidth(List<Integer> widths) {
        int width = 0;
        for (Integer value : widths) width = Math.max(width, value == null ? 1 : value);
        return Math.max(1, width);
    }

    /** Width shared by TC6 layout, title centering, and the divider's horizontal span. */
    static int measuredLineWidth(FontRenderer font, String line, boolean compact, float textScale) {
        if (NfrTooltipAnchor.isAnchorLine(line)) return 0;
        return Math.max(1, (int) Math.ceil(measuredLineBounds(font, line, compact, textScale).width()));
    }

    static TextVisualBounds measuredLineBounds(
            FontRenderer font, String line, boolean compact, float textScale) {
        return TooltipTextLine.measure(font, line, 0xFFFFFFFF, TooltipConfig.textShadow)
                .bounds.scale(textScale * (compact ? 0.5F : 1.0F));
    }

    static float measuredLineVisualLeft(FontRenderer font, String line, boolean compact, float textScale) {
        return measuredLineBounds(font, line, compact, textScale).left;
    }

    private static boolean hasInlineContent(FontRenderer font, String line) {
        try {
            return TextRenderRouteApi.layout(font, line).hasInlineContent();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

}
