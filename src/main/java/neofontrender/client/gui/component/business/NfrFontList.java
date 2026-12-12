package neofontrender.client.gui.component.business;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Platform;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.font.FontEntry;
import neofontrender.client.gui.font.FontListPreviewCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

import cc.sirrus.modernconfig.ui.widget.SettingsTheme;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Filterable/selectable font result list independent from the settings draft implementation. */
public final class NfrFontList extends ListWidget<IWidget, NfrFontList> {
    private final Supplier<List<FontEntry>> source;
    private final Predicate<FontEntry> visible;
    private final Predicate<FontEntry> selected;
    private final Consumer<FontEntry> select;
    private final Runnable afterSelect;
    private List<FontEntry> fonts = Collections.emptyList();

    public NfrFontList(Supplier<List<FontEntry>> source, Predicate<FontEntry> visible,
                       Predicate<FontEntry> selected, Consumer<FontEntry> select, Runnable afterSelect) {
        this.source = source;
        this.visible = visible;
        this.selected = selected;
        this.select = select;
        this.afterSelect = afterSelect;
        scrollDirection(GuiAxis.Y);
        collapseDisabledChild();
        reloadFonts();
    }

    public void reloadFonts() {
        List<FontEntry> loaded = source.get();
        fonts = loaded == null ? Collections.emptyList() : loaded;
        refresh();
    }

    public void refresh() {
        while (!getChildren().isEmpty()) remove(0);
        for (FontEntry font : fonts) {
            if (visible.test(font)) child(fontButton(font));
        }
        if (isValid()) {
            getScrollData().scrollTo(getScrollArea(), 0);
            layoutWidgets();
        }
    }

    private ButtonWidget<?> fontButton(FontEntry font) {
        ButtonWidget<?> button = new ButtonWidget<>();
        button.child(new FontEntryLabel(font, () -> selected.test(font)));
        button.onMousePressed(mouseButton -> {
            select.accept(font);
            afterSelect.run();
            return true;
        });
        button.height(16);
        return button;
    }

    private static final class FontEntryLabel extends Widget<FontEntryLabel> {
        private static final int SELECTED_BAR_COLOR = 0xFF00C2D1;
        private static final int SELECTED_TEXT_COLOR = 0xFF7BE8F2;
        private static final int NORMAL_TEXT_COLOR = 0xFFFFFFFF;
        private static final int PADDING_LEFT = 6;
        private static final int PADDING_RIGHT = 4;

        private final FontEntry font;
        private final BooleanSupplier isSelected;

        private FontEntryLabel(FontEntry font, BooleanSupplier isSelected) {
            this.font = font;
            this.isSelected = isSelected;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
            int w = getArea().w();
            int h = getArea().h();
            if (w <= PADDING_LEFT + PADDING_RIGHT || h <= 2) return;

            boolean sel = isSelected.getAsBoolean();
            boolean sodium = SettingsTheme.isSodium(context);
            int selectedColor = sodium ? SettingsTheme.ACCENT : SELECTED_TEXT_COLOR;
            int textLeft = PADDING_LEFT;
            if (sel) {
                Gui.drawRect(1, 2, 3, h - 2, sodium ? SettingsTheme.ACCENT : SELECTED_BAR_COLOR);
                textLeft += 2;
            }
            int availW = Math.max(1, w - textLeft - PADDING_RIGHT);

            FontListPreviewCache.TextureEntry preview = FontListPreviewCache.INSTANCE.getOrRequest(font, h);
            if (preview != null) {
                float drawW = Math.min(availW, preview.widthGui);
                float maxU = preview.widthGui > 0.0F ? Math.min(1.0F, drawW / preview.widthGui) : 1.0F;
                float drawY = (h - preview.heightGui) * 0.5F;
                float r = sel ? ((selectedColor >> 16) & 255) / 255f : 1.0F;
                float g = sel ? ((selectedColor >> 8) & 255) / 255f : 1.0F;
                float b = sel ? (selectedColor & 255) / 255f : 1.0F;

                GlStateManager.enableTexture2D();
                GlStateManager.enableBlend();
                GlStateManager.disableAlpha();
                GlStateManager.tryBlendFuncSeparate(
                        GlStateManager.SourceFactor.SRC_ALPHA,
                        GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                        GlStateManager.SourceFactor.ONE,
                        GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                Minecraft.getMinecraft().getTextureManager().bindTexture(preview.location);

                Tessellator tessellator = Tessellator.getInstance();
                BufferBuilder buffer = tessellator.getBuffer();
                buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
                buffer.pos(textLeft, drawY, 0.0D).tex(0.0D, 0.0D).color(r, g, b, 1.0F).endVertex();
                buffer.pos(textLeft, drawY + preview.heightGui, 0.0D).tex(0.0D, 1.0D).color(r, g, b, 1.0F).endVertex();
                buffer.pos(textLeft + drawW, drawY + preview.heightGui, 0.0D).tex(maxU, 1.0D).color(r, g, b, 1.0F).endVertex();
                buffer.pos(textLeft + drawW, drawY, 0.0D).tex(maxU, 0.0D).color(r, g, b, 1.0F).endVertex();
                tessellator.draw();

                GlStateManager.enableAlpha();
                GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
                return;
            }

            Platform.setupDrawFont();
            FontRenderer renderer = Minecraft.getMinecraft().fontRenderer;
            String label = (sel ? "> " : "") + font.displayName;
            String visible = renderer.trimStringToWidth(label, availW);
            int textY = Math.max(0, (h - renderer.FONT_HEIGHT) / 2);
            renderer.drawString(visible, textLeft, textY, sel ? selectedColor : NORMAL_TEXT_COLOR);
        }
    }

    @Override
    public boolean layoutWidgets() {
        int y = getArea().getPadding().getTop();
        int width = Math.max(0, getArea().w() - getArea().getPadding().horizontal());
        for (Object object : getChildren()) {
            if (!(object instanceof IWidget)) continue;
            IWidget child = (IWidget) object;
            NfrLayout.place(child, getArea().getPadding().getLeft(), y, width, 16);
            if (!child.getChildren().isEmpty()) NfrLayout.place(child.getChildren().get(0), 0, 0, width, 16);
            y += 16;
        }
        getScrollData().setScrollSize(y + getArea().getPadding().getBottom());
        return true;
    }
}
