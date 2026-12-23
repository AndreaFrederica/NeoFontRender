package neofontrender.client.gui;

import neofontrender.api.client.settings.NfrFeature;
import neofontrender.api.client.settings.NfrSettingsPage;
import neofontrender.api.client.settings.NfrSettingsPageSession;
import neofontrender.build.BuildFeatures;
import neofontrender.client.gui.NeofontrenderConfigScreen.Route;
import neofontrender.client.gui.model.NfrSettingsDraft;
import neofontrender.client.gui.pages.NfrSettingsRoute;
import neofontrender.core.config.NeofontrenderConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static neofontrender.client.gui.pages.NfrSettingsRoute.*;

/** Associate each switch with its actual settings page, including optional addon pages. */
final class NfrFeatures {
    private final Map<NfrFeature, Route> details = new LinkedHashMap<>();
    private final Map<NfrFeature, Route> staged = new LinkedHashMap<>();
    private final List<Runnable> saveOptions = new ArrayList<>();
    private NfrFeatureDraft choices;

    NfrFeatures(NfrSettingsDraft d, boolean welcome) {
        option(GENERAL, "enabled", () -> d.enabled, v -> d.enabled = v, NeofontrenderConfig::setEnabled);
        option(SHADOW, "shadow_modern", () -> d.modernShadow, v -> d.modernShadow = v,
                NeofontrenderConfig::setModernShadowEnabled);
        option(LABORATORY, "brilliant", () -> d.brilliantTextEnabled, v -> d.brilliantTextEnabled = v,
                NeofontrenderConfig::setBrilliantTextEnabled);
        option(GENERAL, "optimize_overlay", () -> d.optimizeDebugOverlay, v -> d.optimizeDebugOverlay = v,
                NeofontrenderConfig::setOptimizeDebugOverlay);
        if (!BuildFeatures.OUTLANDS) {
            option(FIXES, "fix_ime", () -> d.fixImeInput, v -> d.fixImeInput = v, NeofontrenderConfig::setFixImeInput);
        }
        option(FIXES, "fix_cjk_line_break", () -> d.fixCjkLineBreak, v -> d.fixCjkLineBreak = v,
                NeofontrenderConfig::setFixCjkLineBreak);
        option(FIXES, "sign_paste", () -> d.allowSignPaste, v -> d.allowSignPaste = v,
                NeofontrenderConfig::setAllowSignPaste);
        option(LABORATORY, "text_undo_redo", () -> d.laboratoryTextUndoRedo, v -> d.laboratoryTextUndoRedo = v,
                NeofontrenderConfig::setLaboratoryTextUndoRedo);
        option(LABORATORY, "hex_chat", () -> d.laboratoryHexChat, v -> d.laboratoryHexChat = v,
                NeofontrenderConfig::setLaboratoryHexChat);
        option(GENERAL, "show_main_menu_branding", () -> d.showMainMenuBranding, v -> d.showMainMenuBranding = v,
                NeofontrenderConfig::setShowMainMenuBranding);
        if (welcome) {
            choices = new NfrFeatureDraft();
            stage(List.copyOf(details.keySet()), () -> {
                saveOptions.forEach(Runnable::run);
                NeofontrenderConfig.save();
                NeofontrenderConfigScreen.reloadFontManager();
            });
        }
    }

    private void option(NfrSettingsRoute route, String key, Supplier<Boolean> read,
                        Consumer<Boolean> write, Consumer<Boolean> save) {
        boolean master = key.equals("enabled");
        var feature = new NfrFeature(NfrFeature.Group.FONT,
                master ? "neofontrender.feature.font" : "neofontrender.gui.option." + key,
                master ? "neofontrender.feature.font.help" : "neofontrender.tooltip." + key, read, write);
        details.put(feature, Route.builtin(route));
        boolean initial = read.get();
        saveOptions.add(() -> {
            if (initial != read.get()) save.accept(read.get());
        });
    }

    void addPage(NfrSettingsDraft draft, NfrSettingsPage owner, NfrSettingsPageSession page,
                 Map<String, Route> routes) {
        var features = page.features();
        for (var feature : features) {
            draft.trackSetting(owner.id() + ":" + feature.labelKey(), feature.read());
            details.put(feature, routes.getOrDefault(feature.detailsPageId(), routes.get(owner.id())));
        }
        if (choices != null) stage(features, () -> NeofontrenderConfigScreen.applyPage(page));
    }

    private void stage(List<NfrFeature> features, Runnable save) {
        var switches = choices.add(features, save);
        for (int i = 0; i < features.size(); i++) {
            staged.put(switches.get(i), details.get(features.get(i)));
        }
    }

    Map<NfrFeature, Route> links() { return choices == null ? details : staged; }

    void editDetails() {
        if (choices == null) return;
        choices.editDetails();
        choices = null;
    }

    boolean staged() { return choices != null; }
    void saveChoices() { choices.apply(); }
}
