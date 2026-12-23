package neofontrender.addons.hud;

import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.addons.ui.NfrUiEnhancements;
import neofontrender.addons.ui.UiFeatures;
import neofontrender.api.client.settings.NfrFeature;
import neofontrender.api.client.settings.NfrSettingsPage;
import neofontrender.api.client.settings.NfrSettingsPageContext;
import neofontrender.api.client.settings.NfrSettingsPageSession;
import neofontrender.client.gui.component.base.NfrOptionsGrid;
import neofontrender.client.gui.views.NfrContentView;
import com.cleanroommc.modularui.api.widget.IWidget;
import java.util.EnumSet;
import java.util.List;

final class NutritionSettingsPage implements NfrSettingsPage {
    static final String PREFIX = "neofontrender_ui_enhancements.gui.nutrition.";
    @Override public String id() { return NfrUiEnhancements.MOD_ID + ":nutrition"; }
    @Override public String titleKey() { return PREFIX + "category"; }
    @Override public String title() { return AddonI18n.tr(titleKey()); }
    @Override public int order() { return 1006; }
    @Override public NfrSettingsPageSession createSession() { return new Session(); }
    private static final class Page extends NfrContentView<Page> {
        Page(NfrOptionsGrid grid) { super(section(grid, grid::preferredHeight)); }
    }
    private static final class Session implements NfrSettingsPageSession {
        private final EnumSet<NutritionOptions> original = EnumSet.noneOf(NutritionOptions.class);
        private final int opacity = NutritionOptions.opacity, water = NutritionOptions.waterColor,
                hydration = NutritionOptions.hydrationColor, foodPreview = NutritionOptions.foodPreviewColor,
                waterPreview = NutritionOptions.waterPreviewColor, danger = NutritionOptions.dangerColor;
        Session() { for (var option : NutritionOptions.values()) if (option.enabled) original.add(option); }
        @Override public java.util.List<NfrFeature> features() {
            return java.util.List.of(
                    UiFeatures.toggle(NfrFeature.Group.HUD, "gui.nutrition.category", "feature.nutrition.help",
                            () -> NutritionOptions.ENABLED.enabled, value -> NutritionOptions.ENABLED.enabled = value));
        }

        @Override public IWidget createView(NfrSettingsPageContext context) {
            var c = context.controls();
            var grid = c.grid();
            for (var option : NutritionOptions.values()) {
                if (option == NutritionOptions.CONTINUOUS_GRAPHICS) continue;
                if (option == NutritionOptions.MODERN_GRAPHICS) {
                    grid.add(c.dropdownText("nutrition_graphics", () -> AddonI18n.tr(PREFIX + "graphics"),
                            () -> NutritionOptions.CONTINUOUS_GRAPHICS.enabled ? "continuous"
                                    : option.enabled ? "segmented" : "vanilla",
                            v -> {
                                option.enabled = !v.equals("vanilla");
                                NutritionOptions.CONTINUOUS_GRAPHICS.enabled = v.equals("continuous");
                            }, List.of("vanilla", "segmented", "continuous"),
                            v -> AddonI18n.tr(PREFIX + "graphics." + v)).size(260, 24));
                    continue;
                }
                grid.add(c.toggleText(() -> AddonI18n.tr(PREFIX + option.key), () -> "",
                        () -> option.enabled, v -> option.enabled = v));
            }
            grid.add(c.dropdownText("nutrition_opacity", () -> AddonI18n.tr(PREFIX + "opacity"),
                    () -> Integer.toString(NutritionOptions.opacity), v -> NutritionOptions.opacity = Integer.parseInt(v),
                    List.of("25", "40", "50", "65", "75", "90", "100"), v -> v + "%").size(260, 24));
            grid.add(c.colorText("nutrition_water", () -> AddonI18n.tr(PREFIX + "waterColor"),
                    () -> NutritionOptions.waterColor, v -> NutritionOptions.waterColor = v, true).size(260, 24));
            grid.add(c.colorText("nutrition_hydration", () -> AddonI18n.tr(PREFIX + "hydrationColor"),
                    () -> NutritionOptions.hydrationColor, v -> NutritionOptions.hydrationColor = v, true).size(260, 24));
            grid.add(c.colorText("nutrition_food_preview", () -> AddonI18n.tr(PREFIX + "foodPreviewColor"),
                    () -> NutritionOptions.foodPreviewColor, v -> NutritionOptions.foodPreviewColor = v, true).size(260, 24));
            grid.add(c.colorText("nutrition_water_preview", () -> AddonI18n.tr(PREFIX + "waterPreviewColor"),
                    () -> NutritionOptions.waterPreviewColor, v -> NutritionOptions.waterPreviewColor = v, true).size(260, 24));
            grid.add(c.colorText("nutrition_danger", () -> AddonI18n.tr(PREFIX + "dangerColor"),
                    () -> NutritionOptions.dangerColor, v -> NutritionOptions.dangerColor = v, true).size(260, 24));
            return new Page(grid);
        }
        @Override public void apply() { NutritionOptions.save(); }
        @Override public void cancel() {
            for (var option : NutritionOptions.values()) option.enabled = original.contains(option);
            NutritionOptions.opacity = opacity;
            NutritionOptions.waterColor = water;
            NutritionOptions.hydrationColor = hydration;
            NutritionOptions.foodPreviewColor = foodPreview;
            NutritionOptions.waterPreviewColor = waterPreview;
            NutritionOptions.dangerColor = danger;
        }
    }
}
