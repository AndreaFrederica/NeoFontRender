package neofontrender.addons.hud;

import neofontrender.addons.ui.UiEnhancementsConfig;
import net.minecraft.client.gui.GuiScreen;

public enum NutritionOptions {
    ENABLED("enabled", true),
    ICON_OVERLAYS("iconOverlays", false),
    PREVIEW("preview", true),
    SATURATION("saturation", true),
    EXHAUSTION("exhaustion", true),
    HEALTH_PREVIEW("healthPreview", false),
    DRINK_PREVIEW("drinkPreview", true),
    HYDRATION("hydration", true),
    WATER_EXHAUSTION("waterExhaustion", true),
    BAR_INNER_OUTLINE("barInnerOutline", false),
    BAR_DEPLETION("barDepletion", false),
    CONTINUOUS_GRAPHICS("continuousGraphics", false),
    TOOLTIP_TEXT("tooltipText", true),
    MODERN_GRAPHICS("modernGraphics", false),
    FOOD_TOOLTIP("foodTooltip", true),
    DRINK_TOOLTIP("drinkTooltip", true),
    FOOD_SHIFT("foodShift", false),
    DRINK_SHIFT("drinkShift", false),
    RECIPE_BOOK("recipeBook", true),
    DANGER("danger", true),
    PULSE("pulse", true),
    ICON_MOTION("iconMotion", true),
    ANIMATE_PAUSED("animatePaused", false),
    DEBUG_FOOD("debugFood", true),
    DEBUG_WATER("debugWater", true);

    final String key;
    final boolean initial;
    boolean enabled;
    static String foodFormat = "", waterFormat = "";
    static int opacity = 65;
    static int waterColor = 0xFF3988DB, hydrationColor = 0xFF80C9FF;

    static int foodPreviewColor = 0xFFFFAC73, waterPreviewColor = 0xFF76B6F5, dangerColor = 0xFFE96363;

    public static int primaryColor(boolean drink, boolean warning) {
        return warning ? dangerColor : drink ? waterColor : HudBarsConfig.foodColor;
    }

    public static int accentColor(boolean drink) {
        return drink ? hydrationColor : HudBarsConfig.saturationColor;
    }

    NutritionOptions(String key, boolean initial) {
        this.key = key;
        this.enabled = this.initial = initial;
    }

    public boolean on() { return ENABLED.enabled && enabled; }
    public static boolean tooltip(boolean drink) {
        return (drink ? DRINK_TOOLTIP : FOOD_TOOLTIP).on()
                && (!(drink ? DRINK_SHIFT : FOOD_SHIFT).on() || GuiScreen.isShiftKeyDown());
    }

    static void load() {
        var f = UiEnhancementsConfig.file();
        for (NutritionOptions option : values()) {
            String key = "nutrition." + option.key;
            f.define(key, option.initial, option.key);
            option.enabled = f.getBoolean(key, option.initial);
        }
        f.define("nutrition.foodDebugFormat", "", "Empty = localized. Tokens: %h, %s, %e, %eM.")
                .define("nutrition.waterDebugFormat", "", "Empty = localized. Tokens: %t, %s, %e, %eM.")
                .define("nutrition.opacity", 65, "Maximum preview opacity, percent.")
                .define("nutrition.waterColor", "#FF3988DB", "Water color.")
                .define("nutrition.hydrationColor", "#FF80C9FF", "Hydration color.")
                .define("nutrition.foodPreviewColor", "#FFFFAC73", "Food gain preview.")
                .define("nutrition.waterPreviewColor", "#FF76B6F5", "Water gain preview.")
                .define("nutrition.dangerColor", "#FFE96363", "Harmful food or drink.");
        foodFormat = f.getString("nutrition.foodDebugFormat", "");
        waterFormat = f.getString("nutrition.waterDebugFormat", "");
        opacity = f.getInt("nutrition.opacity", 65, 1, 100);
        waterColor = HudBarsConfig.parse(f.getString("nutrition.waterColor", "#FF3988DB"), 0xFF3988DB);
        hydrationColor = HudBarsConfig.parse(f.getString("nutrition.hydrationColor", "#FF80C9FF"), 0xFF80C9FF);
        foodPreviewColor = HudBarsConfig.parse(f.getString("nutrition.foodPreviewColor", "#FFFFAC73"), 0xFFFFAC73);
        waterPreviewColor = HudBarsConfig.parse(f.getString("nutrition.waterPreviewColor", "#FF76B6F5"), 0xFF76B6F5);
        dangerColor = HudBarsConfig.parse(f.getString("nutrition.dangerColor", "#FFE96363"), 0xFFE96363);
        f.save();
    }

    static void save() {
        var f = UiEnhancementsConfig.file();
        for (NutritionOptions option : values()) f.set("nutrition." + option.key, option.enabled);
        f.set("nutrition.opacity", opacity).set("nutrition.waterColor", HudBarsConfig.color(waterColor))
                .set("nutrition.hydrationColor", HudBarsConfig.color(hydrationColor))
                .set("nutrition.foodPreviewColor", HudBarsConfig.color(foodPreviewColor))
                .set("nutrition.waterPreviewColor", HudBarsConfig.color(waterPreviewColor))
                .set("nutrition.dangerColor", HudBarsConfig.color(dangerColor)).save();
    }
}
