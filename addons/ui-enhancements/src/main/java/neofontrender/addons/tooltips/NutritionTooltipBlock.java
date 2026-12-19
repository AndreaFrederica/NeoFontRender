package neofontrender.addons.tooltips;

import neofontrender.addons.hud.DrinkValues;
import neofontrender.addons.hud.FoodValues;
import neofontrender.addons.hud.NutritionOptions;
import neofontrender.addons.hud.NutritionIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.GuiIngameForge;
import java.util.ArrayList;
import java.util.List;

/** Both metrics and their warning participate in the same retained layout as the mod footer. */
final class NutritionTooltipBlock implements TooltipVisualBlock {
    private static final ResourceLocation WATER = new ResourceLocation("simpledifficulty:textures/gui/thirsthud.png");
    private static final String PREFIX = "neofontrender_ui_enhancements.";
    private record Row(String label, int color) { }
    private final boolean drink, warning, modern, continuous;
    private final float value, secondary;
    private final int width, rowHeight, icons;
    private final FontRenderer font;
    private final List<Row> rows = new ArrayList<>();

    static void add(TooltipVisualPlan plan, ItemStack stack, FontRenderer font, int maxWidth) {
        if (font == null || stack == null || stack.isEmpty()) return;
        if (NutritionOptions.tooltip(false)) {
            FoodValues food = FoodValues.of(stack, Minecraft.getMinecraft().player);
            if (food != null) plan.addAfter(0, new NutritionTooltipBlock(false, food.hunger(), food.saturation(),
                    food.harmful(), font, maxWidth));
        }
        if (NutritionOptions.tooltip(true)) {
            DrinkValues water = DrinkValues.of(stack);
            if (water != null) plan.addAfter(0, new NutritionTooltipBlock(true, water.water(), water.hydration(),
                    water.dirtyChance() > 0, font, maxWidth));
        }
    }
    private NutritionTooltipBlock(boolean drink, float value, float secondary, boolean risk, FontRenderer font, int limit) {
        this.drink = drink;
        this.value = value;
        this.secondary = secondary;
        this.font = font;
        warning = risk && NutritionOptions.DANGER.on();
        rowHeight = Math.max(10, font.FONT_HEIGHT + 1);
        continuous = NutritionOptions.CONTINUOUS_GRAPHICS.on();
        modern = NutritionOptions.MODERN_GRAPHICS.on();
        icons = Math.max(0, Math.min(Math.min(10, limit / 9),
                continuous ? 10 : Math.max(1, (int) Math.ceil(Math.max(value, secondary) / 2))));
        if (NutritionOptions.TOOLTIP_TEXT.on()) {
            line(drink ? "gui.hud.thirst_value" : "tooltip.food.hunger", value, drink ? 0xFF78BCFF : 0xFFFFD580, limit);
            line(drink ? "gui.hud.hydration_value" : "tooltip.food.saturation", secondary, 0xFF87E9FF, limit);
        }
        if (warning) wrap(AddonI18n.tr(PREFIX + "gui.nutrition." + (drink ? "dirty" : "harmful")), 0xFFFF956E, limit);
        int measured = icons * 9;
        for (Row row : rows) measured = Math.max(measured, font.getStringWidth(row.label));
        width = Math.max(1, Math.min(measured, limit));
    }
    private void line(String key, float number, int color, int limit) {
        String amount = String.format(java.util.Locale.ROOT, "%.2f", number).replaceAll("0+$", "").replaceAll("\\.$", "");
        wrap(AddonI18n.tr(PREFIX + key) + ": " + amount, color, limit);
    }
    private void wrap(String text, int color, int limit) {
        for (String line : TooltipLayout.wrapLine(font, text, Math.max(1, limit))) rows.add(new Row(line, color));
    }
    @Override public TooltipVisualBlock constrain(int maxWidth) {
        return maxWidth >= width ? this : new NutritionTooltipBlock(drink, value, secondary, warning, font, maxWidth);
    }
    @Override public int width() { return width; }
    @Override public int height() { return rows.size() * rowHeight + (icons > 0 ? 10 : 0); }
    @Override public String debugLabel() { return drink ? "drink" : "food"; }
    @Override public void draw(int x, int y, FontRenderer renderer) {
        if (icons > 0) {
            int accent = NutritionOptions.accentColor(drink);
            int primary = NutritionOptions.primaryColor(drink, warning);
            if (continuous) {
                int span = icons * 9;
                float maximum = Math.max(20f, Math.max(value, secondary));
                float scale = span / maximum;
                Gui.drawRect(x, y + 1, x + span, y + 9, 0xFF414957);
                if (secondary > 0) Gui.drawRect(x, y + 1, x + Math.max(1, Math.round(secondary * scale)), y + 9, accent);
                Gui.drawRect(x + 1, y + 2, x + span - 1, y + 8, 0xFF202633);
                int filled = Math.min(span - 1, Math.max(2, Math.round(value * scale)));
                if (value > 0) Gui.drawRect(x + 1, y + 3, x + filled, y + 7, primary);
                // Keep the saturation outline intact. Narrow tooltips retain only the midpoint.
                for (int tick = 1; tick < 10; tick++) {
                    boolean middle = tick == 5;
                    if (!middle && span < 40) continue;
                    int offset = Math.round(span * tick / 10f);
                    int ink = value > 0 && offset < filled ? 0xA0182030 : 0x88CAD8EA;
                    Gui.drawRect(x + offset, y + (middle ? 4 : 6), x + offset + 1, y + 8, ink);
                }
            } else if (modern) {
                for (int i = 0; i < icons; i++) {
                    int left = x + i * 9;
                    Gui.drawRect(left, y, left + 8, y + 9, 0xFF414957);
                    fillCell(left, y, secondary / 2 - i, accent, 0);
                    Gui.drawRect(left + 1, y + 1, left + 7, y + 8, 0xFF202633);
                    fillCell(left, y, value / 2 - i, primary, 2);
                }
            } else {
                GlStateManager.color(1, 1, 1, 1);
                Minecraft.getMinecraft().getTextureManager().bindTexture(drink ? WATER : GuiIngameForge.ICONS);
                int v = drink ? 0 : 27;
                for (int i = 0; i < icons; i++) {
                    Gui.drawModalRectWithCustomSizedTexture(x + i * 9, y, drink ? 0 : 16, v, 9, 9, 256, 256);
                    if (i * 2 < value) {
                        int u = (drink ? 36 : 52) + (warning ? 36 : 0) + (value < 2 * (i + 1) ? 9 : 0);
                        Gui.drawModalRectWithCustomSizedTexture(x + i * 9, y, u, v, 9, 9, 256, 256);
                    }
                }
                for (int i = 0; i < icons && i * 2 < secondary; i++)
                    NutritionIcons.outline(x + i * 9, y, drink, secondary / 2 - i, drink ? 0xFF6EE5FF : 0xFFFFCA47);
            }
            y += 10;
        }
        for (Row row : rows) {
            renderer.drawStringWithShadow(row.label, x, y, row.color);
            y += rowHeight;
        }
    }

    private static void fillCell(int x, int y, float fraction, int color, int inset) {
        if (fraction <= 0) return;
        int height = Math.max(1, Math.round((9 - 2 * inset) * Math.min(1, fraction)));
        Gui.drawRect(x + inset, y + 9 - inset - height, x + 8 - inset, y + 9 - inset, color);
    }
}
