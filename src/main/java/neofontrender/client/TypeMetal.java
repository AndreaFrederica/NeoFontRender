package neofontrender.client;

import neofontrender.NeoFontRender;
import neofontrender.core.config.NeofontrenderConfig;
import net.minecraftforge.fml.common.Loader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Addons report their actual configuration before client postInit. No optional classes are loaded here. */
public final class TypeMetal {
    private static boolean ui, latex, typst;
    private static TypeMetal snapshot;
    public final Map<String, String> modules;
    public final List<String> active;
    final String suffix;
    final List<String> messages;

    public static void registerUi(boolean latexEnabled) {
        ui = true;
        latex = latexEnabled;
    }

    public static void registerTypst(boolean enabled) {
        typst = enabled;
    }

    static void initialize() {
        if (snapshot != null) return;
        // Keep the snapshot even when hidden so enabling the table never requires a rescan.
        snapshot = new TypeMetal(ui, typst, latex, Loader::isModLoaded);
        if (NeofontrenderConfig.enableEasterEgg()) {
            for (String message : snapshot.messages) NeoFontRender.LOGGER.info(message);
        }
    }

    public static TypeMetal current() { return snapshot; }

    TypeMetal(boolean ui, boolean typst, boolean latex, Predicate<String> loaded) {
        Map<String, String> names = new LinkedHashMap<>();
        List<String> lit = new ArrayList<>();
        names.put("Pb", "NeoFontRender");
        names.put("W", "Typst");
        names.put("Sb", "UIE");
        names.put("Bi", "UIE LaTeX");
        names.put("Ac", "Actinium / ACT");
        boolean act = loaded.test("actinium") || loaded.test("act");
        lit.add("Pb");
        if (typst) lit.add("W");
        if (ui) lit.add("Sb");
        if (ui && latex) lit.add("Bi");
        if (act) lit.add("Ac");
        String fontCodes = "Pb-82" + (typst ? " + W-74" : "");
        String uiCodes = "Sb-51" + (latex ? " + Bi-83" : "");
        suffix = " [" + fontCodes + (ui ? " + " + uiCodes : "") + (act ? " :: Ac-89" : "") + "]";
        List<String> logs = new ArrayList<>();
        logs.add("[" + fontCodes + " // Plumbum] Typesetting & font rendering pipeline ready.");
        if (ui) logs.add("[" + uiCodes + " // Stibium] Interface polish & layout stability engaged.");
        if (act) logs.add(ui ? "[Pb-82 + Sb-51 :: Ac-89] Type-metal & UI polish synced with Ac/ACT."
                : "[Pb-82 :: Ac-89] Type-metal synced with Ac/ACT.");
        messages = Collections.unmodifiableList(logs);

        // Symbol, display name, Forge ID. Only explicitly mapped mods light up.
        String[][] mods = {
                {"V", "VintageFix", "vintagefix"}, {"F", "FoamFix", "foamfix"},
                {"P", "Phosphor", "phosphor"}, {"Al", "Alfheim", "alfheim"},
                {"N", "Nothirium", "nothirium"}, {"Sc", "Stellar Core", "stellarcore"},
                {"U", "Universal Tweaks", "universaltweaks"}, {"C", "Chibi", "chibi"},
                {"B", "BetterFps", "betterfps"}, {"Es", "Entity Culling", "entityculling"},
                {"He", "Hesperus", "hesperus"}, {"Ga", "Gnetum", "gnetum"}
        };
        for (String[] mod : mods) {
            names.put(mod[0], mod[1]);
            if (loaded.test(mod[2])) lit.add(mod[0]);
        }
        modules = Collections.unmodifiableMap(names);
        active = Collections.unmodifiableList(lit);
    }
}
