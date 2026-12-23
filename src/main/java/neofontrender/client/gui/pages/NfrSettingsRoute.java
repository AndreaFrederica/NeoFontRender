package neofontrender.client.gui.pages;

/** Stable route metadata for every settings content view. */
public enum NfrSettingsRoute {
    FEATURES(14,"neofontrender.gui.category.features"),
    SEARCH(13,"neofontrender.gui.category.search"),
    FONT(0,"neofontrender.gui.category.font"),
    GENERAL(1,"neofontrender.gui.category.general"),
    RENDERING(2,"neofontrender.gui.category.rendering"),
    PERFORMANCE(3,"neofontrender.gui.category.performance"),
    ADVANCED(4,"neofontrender.gui.category.advanced"),
    CACHE(5,"neofontrender.gui.category.cache"),
    BENCHMARK(12,"neofontrender.gui.category.benchmark"),
    SHADOW(8,"neofontrender.gui.category.shadow"),
    FIXES(9,"neofontrender.gui.category.fixes"),
    COMPATIBILITY(11,"neofontrender.gui.category.compatibility"),
    LABORATORY(10,"neofontrender.gui.category.laboratory"),
    ABOUT(6,"neofontrender.gui.category.about"),
    LICENSES(7,"neofontrender.gui.category.licenses");
    public final int id; public final String titleKey;
    NfrSettingsRoute(int id,String titleKey){this.id=id;this.titleKey=titleKey;}
    public static NfrSettingsRoute byId(int id){for(NfrSettingsRoute route:values())if(route.id==id)return route;return FONT;}
}
