package neofontrender.addons.controls;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Platform;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrScrollablePane;
import neofontrender.client.gui.component.base.NfrStringValue;
import neofontrender.client.gui.component.base.NfrTextButton;
import neofontrender.client.gui.component.base.NfrVirtualWindow;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * NFR-styled modal item picker with CreativeTabs categories, per-category & global search,
 * and a viewport-culled item icon grid.
 */
final class ItemPickerOverlay extends ParentWidget<ItemPickerOverlay> implements ILayoutWidget, Interactable {
    private static final int HEADER_H = 22;
    private static final int FOOTER_H = 22;
    private static final int GAP = 6;
    private static final int PAD = 10;
    private static final int SIDEBAR_W = 152;
    private static final int CELL_SIZE = 24;
    private static final int CELL_GAP = 3;

    private final CreativeItemCatalog catalog;
    private final Consumer<String> onSelect;
    private final Runnable onClose;

    private final TextFieldWidget searchField;
    private final NfrTextButton closeBtn;
    private final ControlsVirtualList categoryList;
    private final NfrScrollablePane categoryPane;
    private final ItemGridCanvas itemGrid;
    private final NfrScrollablePane itemPane;
    private final NfrTextButton clearBtn;
    private final NfrTextButton cancelBtn;

    private CreativeItemCatalog.Category selectedCategory;
    private String searchQuery = "";
    private List<CreativeItemCatalog.ItemEntry> filteredItems = new ArrayList<>();
    @Nullable
    private CreativeItemCatalog.ItemEntry hoveredItem;

    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;

    ItemPickerOverlay(Consumer<String> onSelect, Runnable onClose) {
        this.onSelect = onSelect;
        this.onClose = onClose;
        this.catalog = CreativeItemCatalog.build(
                AddonI18n.tr("neofontrender_ui_enhancements.controls.item_picker.all"));
        this.selectedCategory = catalog.categories().get(0);

        this.searchField = new TextFieldWidget()
                .setMaxLength(64)
                .hintText(AddonI18n.tr("neofontrender_ui_enhancements.controls.item_picker.search_hint"))
                .value(new NfrStringValue(() -> searchQuery, value -> {
                    searchQuery = value == null ? "" : value;
                    rebuildFilteredItems();
                }));

        this.closeBtn = new NfrTextButton(() -> "×", true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    onClose.run();
                    return true;
                });

        this.categoryList = new ControlsVirtualList(22, 2);
        this.categoryPane = new NfrScrollablePane(categoryList);

        this.itemGrid = new ItemGridCanvas();
        this.itemPane = new NfrScrollablePane(itemGrid);

        this.clearBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.item_picker.clear"), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    onSelect.accept("");
                    onClose.run();
                    return true;
                });

        this.cancelBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.cancel"), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    onClose.run();
                    return true;
                });

        child(searchField);
        child(closeBtn);
        child(categoryPane.widget());
        child(itemPane.widget());
        child(clearBtn);
        child(cancelBtn);

        rebuildCategories();
        rebuildFilteredItems();
    }

    private void rebuildCategories() {
        List<IWidget> rows = new ArrayList<>();
        for (CreativeItemCatalog.Category cat : catalog.categories()) {
            rows.add(new CategoryRowButton(cat));
        }
        categoryList.setRows(rows);
    }

    private void rebuildFilteredItems() {
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        List<CreativeItemCatalog.ItemEntry> out = new ArrayList<>();
        for (CreativeItemCatalog.ItemEntry entry : selectedCategory.items()) {
            if (entry.matches(q)) {
                out.add(entry);
            }
        }
        this.filteredItems = out;
        this.hoveredItem = null;
        itemPane.resetScroll();
        if (isValid()) layoutWidgets();
    }

    @Override
    public @NotNull Result onMousePressed(int mouseButton) {
        // Consume clicks on the dimmed backdrop so underlying screen widgets are not triggered.
        int mx = getContext().getMouseX();
        int my = getContext().getMouseY();
        if (mx < modalX || mx > modalX + modalW || my < modalY || my > modalY + modalH) {
            if (mouseButton == 0) onClose.run();
            return Result.SUCCESS;
        }
        return Result.SUCCESS;
    }

    @Override
    public void drawBackground(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        int w = getArea().w();
        int h = getArea().h();
        // Neutral NFR dimmed backdrop and modal card
        Gui.drawRect(0, 0, w, h, 0x99000000);
        Gui.drawRect(modalX, modalY, modalX + modalW, modalY + modalH, 0xE60D0D0D);
        // Subtle 1px NFR border
        int border = 0xFF3A3A3A;
        Gui.drawRect(modalX, modalY, modalX + modalW, modalY + 1, border);
        Gui.drawRect(modalX, modalY + modalH - 1, modalX + modalW, modalY + modalH, border);
        Gui.drawRect(modalX, modalY, modalX + 1, modalY + modalH, border);
        Gui.drawRect(modalX + modalW - 1, modalY, modalX + modalW, modalY + modalH, border);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        super.draw(context, widgetTheme);
        Platform.setupDrawFont();
        Minecraft mc = Minecraft.getMinecraft();
        String title = AddonI18n.tr("neofontrender_ui_enhancements.controls.item_picker.title",
                selectedCategory.title(), filteredItems.size());
        mc.fontRenderer.drawStringWithShadow(title, modalX + PAD, modalY + PAD + 6, 0xFFE5E5E5);

        // Footer hovered item summary
        int footerY = modalY + modalH - PAD - FOOTER_H;
        int infoMaxW = Math.max(40, clearBtn.getArea().rx - (modalX + PAD) - 8);
        String infoText;
        if (hoveredItem != null) {
            infoText = hoveredItem.displayName() + " (" + hoveredItem.id() + ")";
        } else {
            infoText = AddonI18n.tr("neofontrender_ui_enhancements.controls.item_picker.hint");
        }
        String trimmed = mc.fontRenderer.trimStringToWidth(infoText, infoMaxW);
        mc.fontRenderer.drawStringWithShadow(trimmed, modalX + PAD,
                footerY + (FOOTER_H - mc.fontRenderer.FONT_HEIGHT) / 2,
                hoveredItem != null ? 0xFF38BDF8 : 0xFFA3A3A3);
    }

    @Override
    public boolean layoutWidgets() {
        int w = Math.max(0, getArea().w());
        int h = Math.max(0, getArea().h());
        modalW = Math.min(640, Math.max(360, w - 48));
        modalH = Math.min(390, Math.max(240, h - 44));
        modalX = (w - modalW) / 2;
        modalY = (h - modalH) / 2;

        int innerX = modalX + PAD;
        int innerW = Math.max(0, modalW - PAD * 2);
        int y = modalY + PAD;

        int closeW = 22;
        int searchW = Math.max(120, Math.min(240, innerW / 2));
        NfrLayout.place(closeBtn, innerX + innerW - closeW, y, closeW, HEADER_H);
        NfrLayout.place(searchField, innerX + innerW - closeW - GAP - searchW, y, searchW, HEADER_H);
        y += HEADER_H + GAP;

        int footerY = modalY + modalH - PAD - FOOTER_H;
        int bodyH = Math.max(40, footerY - y - GAP);
        int sidebarW = Math.min(SIDEBAR_W, Math.max(115, innerW / 4));
        int gridX = innerX + sidebarW + GAP;
        int gridW = Math.max(40, innerW - sidebarW - GAP);

        categoryPane.layout(innerX, y, sidebarW, bodyH, Math.max(0, sidebarW - 6),
                Math.max(bodyH, categoryList.preferredHeight()));

        int innerGridW = Math.max(CELL_SIZE, gridW - 6);
        int gridContentH = Math.max(bodyH, itemGrid.preferredHeight(innerGridW));
        itemPane.layout(gridX, y, gridW, bodyH, innerGridW, gridContentH);

        int btnW = 72;
        NfrLayout.place(cancelBtn, innerX + innerW - btnW, footerY, btnW, FOOTER_H);
        NfrLayout.place(clearBtn, innerX + innerW - btnW * 2 - GAP, footerY, btnW, FOOTER_H);
        return true;
    }

    private final class CategoryRowButton extends Widget<CategoryRowButton> implements Interactable {
        private final CreativeItemCatalog.Category category;

        private CategoryRowButton(CreativeItemCatalog.Category category) {
            this.category = category;
            background(new Rectangle().color(0x88000000));
            hoverBackground(new Rectangle().color(0xA8242424));
        }

        @Override
        public @NotNull Result onMousePressed(int mouseButton) {
            if (mouseButton != 0) return Result.IGNORE;
            selectedCategory = category;
            rebuildFilteredItems();
            return Result.SUCCESS;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
            int w = getArea().w();
            int h = getArea().h();
            boolean active = selectedCategory == category;
            if (active) {
                Gui.drawRect(0, 0, w, h, 0x4422D3EE);
                Gui.drawRect(0, 0, 2, h, 0xFF38BDF8);
            }
            ItemStack icon = category.icon();
            if (!icon.isEmpty()) {
                RenderHelper.enableGUIStandardItemLighting();
                GlStateManager.enableDepth();
                Minecraft.getMinecraft().getRenderItem().renderItemAndEffectIntoGUI(
                        icon, 4, Math.max(0, (h - 16) / 2));
                GlStateManager.disableDepth();
                RenderHelper.disableStandardItemLighting();
            }
            Platform.setupDrawFont();
            Minecraft mc = Minecraft.getMinecraft();
            String label = category.title() + " (" + category.items().size() + ")";
            String trimmed = mc.fontRenderer.trimStringToWidth(label, Math.max(10, w - 26));
            mc.fontRenderer.drawStringWithShadow(trimmed, 24,
                    Math.max(0, (h - mc.fontRenderer.FONT_HEIGHT) / 2),
                    active ? 0xFFFFFFFF : 0xFFD4D4D4);
        }
    }

    private final class ItemGridCanvas extends Widget<ItemGridCanvas> implements Interactable, NfrVirtualWindow {
        private int visibleTop = 0;
        private int visibleBottom = 400;

        private ItemGridCanvas() {
            background(new Rectangle().color(0x66000000));
        }

        int columns(int width) {
            return Math.max(1, (Math.max(CELL_SIZE, width) + CELL_GAP) / (CELL_SIZE + CELL_GAP));
        }

        int preferredHeight(int width) {
            int cols = columns(width);
            int rows = (filteredItems.size() + cols - 1) / cols;
            return rows == 0 ? 0 : rows * (CELL_SIZE + CELL_GAP) + CELL_GAP;
        }

        @Override
        public void updateVisibleWindow(int viewportTop, int viewportBottom) {
            this.visibleTop = Math.max(0, viewportTop - 48);
            this.visibleBottom = viewportBottom + 48;
        }

        @Nullable
        private CreativeItemCatalog.ItemEntry entryAt(int mx, int my) {
            if (mx < 0 || my < 0 || filteredItems.isEmpty()) return null;
            int step = CELL_SIZE + CELL_GAP;
            int cols = columns(getArea().w());
            int col = mx / step;
            int row = my / step;
            if (col < 0 || col >= cols) return null;
            if (mx % step >= CELL_SIZE || my % step >= CELL_SIZE) return null;
            int idx = row * cols + col;
            return idx >= 0 && idx < filteredItems.size() ? filteredItems.get(idx) : null;
        }

        @Override
        public @NotNull Result onMousePressed(int mouseButton) {
            if (mouseButton != 0) return Result.IGNORE;
            CreativeItemCatalog.ItemEntry hit = entryAt(getContext().getMouseX(), getContext().getMouseY());
            if (hit != null) {
                onSelect.accept(hit.id());
                onClose.run();
                return Result.SUCCESS;
            }
            return Result.IGNORE;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
            int w = getArea().w();
            int cols = columns(w);
            int step = CELL_SIZE + CELL_GAP;
            int firstRow = Math.max(0, visibleTop / step);
            int lastRow = Math.min((filteredItems.size() + cols - 1) / cols - 1,
                    Math.max(0, visibleBottom / step + 1));

            int mx = isHovering() ? context.getMouseX() : -1;
            int my = isHovering() ? context.getMouseY() : -1;
            CreativeItemCatalog.ItemEntry hover = isHovering() ? entryAt(mx, my) : null;
            hoveredItem = hover;

            Minecraft mc = Minecraft.getMinecraft();
            for (int row = firstRow; row <= lastRow; row++) {
                int y = row * step + 2;
                for (int col = 0; col < cols; col++) {
                    int idx = row * cols + col;
                    if (idx >= filteredItems.size()) break;
                    CreativeItemCatalog.ItemEntry entry = filteredItems.get(idx);
                    int x = col * step + 2;
                    boolean isHover = entry == hover;
                    Gui.drawRect(x, y, x + CELL_SIZE, y + CELL_SIZE,
                            isHover ? 0x6622D3EE : 0x77000000);
                    if (isHover) {
                        Gui.drawRect(x, y, x + CELL_SIZE, y + 1, 0xFF38BDF8);
                        Gui.drawRect(x, y + CELL_SIZE - 1, x + CELL_SIZE, y + CELL_SIZE, 0xFF38BDF8);
                    }
                    RenderHelper.enableGUIStandardItemLighting();
                    GlStateManager.enableDepth();
                    mc.getRenderItem().renderItemAndEffectIntoGUI(entry.stack(), x + 4, y + 4);
                    GlStateManager.disableDepth();
                    RenderHelper.disableStandardItemLighting();
                }
            }
        }
    }
}
