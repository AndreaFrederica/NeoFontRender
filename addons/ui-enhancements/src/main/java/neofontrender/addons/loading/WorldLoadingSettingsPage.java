package neofontrender.addons.loading;

import com.cleanroommc.modularui.api.widget.IWidget;
import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.addons.ui.NfrUiEnhancements;
import neofontrender.addons.ui.UiFeatures;
import neofontrender.api.client.settings.NfrFeature;
import neofontrender.api.client.settings.NfrSettingsPage;
import neofontrender.api.client.settings.NfrSettingsPageContext;
import neofontrender.api.client.settings.NfrSettingsPageSession;
import neofontrender.client.gui.component.base.NfrOptionsGrid;
import neofontrender.client.gui.component.business.NfrSettingsControls;
import neofontrender.client.gui.views.NfrContentView;

import java.util.Arrays;

final class WorldLoadingSettingsPage implements NfrSettingsPage {
    @Override public String id() { return NfrUiEnhancements.MOD_ID + ":world_loading"; }
    @Override public String titleKey() { return "neofontrender_ui_enhancements.gui.loading.category"; }
    @Override public String title() { return AddonI18n.tr(titleKey()); }
    @Override public int order() { return 1040; }
    @Override public NfrSettingsPageSession createSession() { return new Session(); }

    private static final class Session implements NfrSettingsPageSession {
        private final boolean enabled = WorldLoadingConfig.enabled;
        private final boolean worldJoin = WorldLoadingConfig.worldJoin;
        private final boolean dimensionChange = WorldLoadingConfig.dimensionChange;
        private final boolean singleplayerProgress = WorldLoadingConfig.singleplayerServerProgress;
        private final boolean modernPrompts = WorldLoadingConfig.modernPrompts;
        private final boolean smoothHandoff = WorldLoadingConfig.smoothHandoff;
        private final boolean keepMap = WorldLoadingConfig.keepMap;
        private final int loadingFps = WorldLoadingConfig.loadingFps;
        private final boolean exitLastFrame = WorldLoadingConfig.exitLastFrame;
        private final boolean exitAnimation = WorldLoadingConfig.exitAnimation;
        private final int exitDim = WorldLoadingConfig.exitDim;
        private final boolean exitZoom = WorldLoadingConfig.exitZoom;
        private final boolean progressBlur = WorldLoadingConfig.progressBlur;
        private final boolean exitBlur = WorldLoadingConfig.exitBlur;
        private final int menuFadeMs = WorldLoadingConfig.menuFadeMs;
        private final boolean traceLongFrames = WorldLoadingConfig.traceLongFrames;
        private final boolean worldExit = WorldLoadingConfig.worldExit;
        private final boolean suppress = WorldLoadingConfig.suppressTipsOverlay;
        private final boolean readTips = WorldLoadingConfig.readTipsResources;
        private final boolean diagnostics = WorldLoadingConfig.loadingDiagnostics;
        private final boolean usePackResources = WorldLoadingConfig.usePackResources;
        private final boolean lastExitSnapshot = WorldLoadingConfig.lastExitSnapshot;
        private final boolean bottomShade = WorldLoadingConfig.bottomShade;
        private final boolean spawnPreview = WorldLoadingConfig.spawnPreview;
        private final String previewStyle = WorldLoadingConfig.previewStyle;
        private final int previewScale = WorldLoadingConfig.previewScale;
        private final int previewSize = WorldLoadingConfig.previewSize;
        private final int previewFadeMs = WorldLoadingConfig.previewFadeMs;
        private final boolean previewShade = WorldLoadingConfig.previewShade;
        private final boolean progressBar = WorldLoadingConfig.progressBar;
        private final boolean percentage = WorldLoadingConfig.percentage;
        private final boolean spinner = WorldLoadingConfig.spinner;
        private final boolean fadeOut = WorldLoadingConfig.fadeOut;
        private final int fadeDuration = WorldLoadingConfig.fadeOutDurationMillis;
        private final int accentColor = WorldLoadingConfig.accentColor;
        private final int textColor = WorldLoadingConfig.textColor;

        @Override public java.util.List<NfrFeature> features() {
            return java.util.List.of(
                    UiFeatures.toggle(NfrFeature.Group.LOADING, "gui.loading.category", "tooltip.loading.enabled",
                            () -> WorldLoadingConfig.enabled, value -> WorldLoadingConfig.enabled = value),
                    UiFeatures.toggle(NfrFeature.Group.LOADING, "gui.loading.spawnPreview", "tooltip.loading.spawnPreview",
                            () -> WorldLoadingConfig.spawnPreview, value -> WorldLoadingConfig.spawnPreview = value));
        }

        @Override public IWidget createView(NfrSettingsPageContext context) {
            NfrSettingsControls c = context.controls();
            NfrOptionsGrid grid = c.grid()
                    .add(c.toggleText(() -> tr("gui.loading.enabled"), () -> tr("tooltip.loading.enabled"),
                            () -> WorldLoadingConfig.enabled, value -> WorldLoadingConfig.enabled = value))
                    .add(c.toggleText(() -> tr("gui.loading.world_join"), () -> tr("tooltip.loading.scope"),
                            () -> WorldLoadingConfig.worldJoin, value -> WorldLoadingConfig.worldJoin = value))
                    .add(c.toggleText(() -> tr("gui.loading.exit"), () -> tr("tooltip.loading.exit"),
                            () -> WorldLoadingConfig.worldExit, value -> WorldLoadingConfig.worldExit = value))
                    .add(c.toggleText(() -> tr("gui.loading.smoothHandoff"), () -> "",
                            () -> WorldLoadingConfig.smoothHandoff, value -> WorldLoadingConfig.smoothHandoff = value))
                    .add(c.toggleText(() -> tr("gui.loading.keepMap"), () -> "",
                            () -> WorldLoadingConfig.keepMap, value -> WorldLoadingConfig.keepMap = value))
                    .add(c.dropdownText("loading_loadingFps", () -> tr("gui.loading.loadingFps"),
                            () -> Integer.toString(WorldLoadingConfig.loadingFps), value -> WorldLoadingConfig.loadingFps = Integer.parseInt(value),
                            Arrays.asList("30", "60", "90", "120"), value -> value + " FPS").size(260, 24))
                    .add(c.toggleText(() -> tr("gui.loading.exitLastFrame"), () -> "",
                            () -> WorldLoadingConfig.exitLastFrame, value -> WorldLoadingConfig.exitLastFrame = value))
                    .add(c.toggleText(() -> tr("gui.loading.exitAnimation"), () -> "",
                            () -> WorldLoadingConfig.exitAnimation, value -> WorldLoadingConfig.exitAnimation = value))
                    .add(c.dropdownText("loading_exitDim", () -> tr("gui.loading.exitDim"),
                            () -> Integer.toString(WorldLoadingConfig.exitDim), value -> WorldLoadingConfig.exitDim = Integer.parseInt(value),
                            Arrays.asList("0", "15", "25", "35", "50", "65", "80"), value -> value + "%").size(260, 24))
                    .add(c.toggleText(() -> tr("gui.loading.exitZoom"), () -> "",
                            () -> WorldLoadingConfig.exitZoom, value -> WorldLoadingConfig.exitZoom = value))
                    .add(c.toggleText(() -> tr("gui.loading.progressBlur"), () -> tr("tooltip.loading.progressBlur"),
                            () -> WorldLoadingConfig.progressBlur, value -> WorldLoadingConfig.progressBlur = value))
                    .add(c.toggleText(() -> tr("gui.loading.exitBlur"), () -> "",
                            () -> WorldLoadingConfig.exitBlur, value -> WorldLoadingConfig.exitBlur = value))
                    .add(c.dropdownText("loading_menuFadeMs", () -> tr("gui.loading.menuFadeMs"),
                            () -> Integer.toString(WorldLoadingConfig.menuFadeMs), value -> WorldLoadingConfig.menuFadeMs = Integer.parseInt(value),
                            Arrays.asList("0", "120", "200", "280", "360", "500", "750"), value -> value + " ms").size(260, 24))
                    .add(c.toggleText(() -> tr("gui.loading.traceLongFrames"), () -> "",
                            () -> WorldLoadingConfig.traceLongFrames, value -> WorldLoadingConfig.traceLongFrames = value))
                    .add(c.toggleText(() -> tr("gui.loading.dimension_change"), () -> tr("tooltip.loading.scope"),
                            () -> WorldLoadingConfig.dimensionChange, value -> WorldLoadingConfig.dimensionChange = value))
                    .add(c.toggleText(() -> tr("gui.loading.singleplayer_progress"),
                            () -> tr("tooltip.loading.singleplayer_progress"),
                            () -> WorldLoadingConfig.singleplayerServerProgress,
                            value -> WorldLoadingConfig.singleplayerServerProgress = value))
                    .add(c.toggleText(() -> tr("gui.loading.modern_prompts"),
                            () -> tr("tooltip.loading.modern_prompts"),
                            () -> WorldLoadingConfig.modernPrompts,
                            value -> WorldLoadingConfig.modernPrompts = value))
                    .add(c.toggleText(() -> tr("gui.loading.pack_resources"),
                            () -> tr("tooltip.loading.pack_resources"),
                            () -> WorldLoadingConfig.usePackResources,
                            value -> WorldLoadingConfig.usePackResources = value))
                    .add(c.toggleText(() -> tr("gui.loading.suppress_tips"), () -> tr("tooltip.loading.suppress_tips"),
                            () -> WorldLoadingConfig.suppressTipsOverlay, value -> WorldLoadingConfig.suppressTipsOverlay = value))
                    .add(c.toggleText(() -> tr("gui.loading.read_tips"), () -> tr("tooltip.loading.read_tips"),
                            () -> WorldLoadingConfig.readTipsResources, value -> WorldLoadingConfig.readTipsResources = value))
                    .add(c.toggleText(() -> tr("gui.loading.trace"), () -> tr("tooltip.loading.trace"),
                            () -> WorldLoadingConfig.loadingDiagnostics, value -> WorldLoadingConfig.loadingDiagnostics = value))
                    .add(c.toggleText(() -> tr("gui.loading.last_exit_snapshot"),
                            () -> tr("tooltip.loading.last_exit_snapshot"),
                            () -> WorldLoadingConfig.lastExitSnapshot,
                            value -> WorldLoadingConfig.lastExitSnapshot = value))
                    .add(c.toggleText(() -> tr("gui.loading.bottom_shade"), () -> "",
                            () -> WorldLoadingConfig.bottomShade, value -> WorldLoadingConfig.bottomShade = value))
                    .add(c.toggleText(() -> tr("gui.loading.spawnPreview"), () -> tr("tooltip.loading.spawnPreview"),
                            () -> WorldLoadingConfig.spawnPreview, value -> WorldLoadingConfig.spawnPreview = value))
                    .add(c.dropdownText("loading_previewStyle", () -> tr("gui.loading.previewStyle"),
                            () -> String.valueOf(WorldLoadingConfig.previewStyle), value -> WorldLoadingConfig.previewStyle = value,
                            Arrays.asList("hybrid", "terrain", "status"), value -> tr("gui.loading.style." + value)).size(260, 24))
                    .add(c.dropdownText("loading_previewScale", () -> tr("gui.loading.previewScale"),
                            () -> String.valueOf(WorldLoadingConfig.previewScale), value -> WorldLoadingConfig.previewScale = Integer.parseInt(value),
                            Arrays.asList("1", "2", "4"), value -> (25 * Integer.parseInt(value)) + " × " + (25 * Integer.parseInt(value))).size(260, 24))
                    .add(c.dropdownText("loading_previewSize", () -> tr("gui.loading.previewSize"),
                            () -> String.valueOf(WorldLoadingConfig.previewSize), value -> WorldLoadingConfig.previewSize = Integer.parseInt(value),
                            Arrays.asList("50", "80", "100", "125", "150"), value -> value + " px").size(260, 24))
                    .add(c.dropdownText("loading_previewFadeMs", () -> tr("gui.loading.previewFadeMs"),
                            () -> String.valueOf(WorldLoadingConfig.previewFadeMs), value -> WorldLoadingConfig.previewFadeMs = Integer.parseInt(value),
                            Arrays.asList("0", "120", "250", "500", "750"), value -> value + " ms").size(260, 24))
                    .add(c.toggleText(() -> tr("gui.loading.previewShade"), () -> tr("tooltip.loading.previewShade"),
                            () -> WorldLoadingConfig.previewShade, value -> WorldLoadingConfig.previewShade = value))
                    .add(c.toggleText(() -> tr("gui.loading.progress_bar"), () -> "",
                            () -> WorldLoadingConfig.progressBar, value -> WorldLoadingConfig.progressBar = value))
                    .add(c.toggleText(() -> tr("gui.loading.percentage"), () -> tr("tooltip.loading.percentage"),
                            () -> WorldLoadingConfig.percentage, value -> WorldLoadingConfig.percentage = value))
                    .add(c.toggleText(() -> tr("gui.loading.spinner"), () -> "",
                            () -> WorldLoadingConfig.spinner, value -> WorldLoadingConfig.spinner = value))
                    .add(c.toggleText(() -> tr("gui.loading.fade_out"), () -> "",
                            () -> WorldLoadingConfig.fadeOut, value -> WorldLoadingConfig.fadeOut = value))
                    .add(c.dropdownText("loading_fade_duration", () -> tr("gui.loading.fade_duration"),
                            () -> Integer.toString(WorldLoadingConfig.fadeOutDurationMillis),
                            value -> WorldLoadingConfig.fadeOutDurationMillis = Integer.parseInt(value),
                            Arrays.asList("0", "120", "220", "360", "500", "750", "1000", "1500"),
                            value -> value + " ms").size(260, 24))
                    .add(c.colorText("loading_accent", () -> tr("gui.loading.accent_color"),
                            () -> WorldLoadingConfig.accentColor,
                            value -> WorldLoadingConfig.accentColor = value, true).size(260, 24))
                    .add(c.colorText("loading_text", () -> tr("gui.loading.text_color"),
                            () -> WorldLoadingConfig.textColor,
                            value -> WorldLoadingConfig.textColor = value, true).size(260, 24));
            return new PageView(grid);
        }

        @Override public void apply() { WorldLoadingConfig.save(); }

        @Override public void cancel() {
            WorldLoadingConfig.enabled = enabled;
            WorldLoadingConfig.worldJoin = worldJoin;
            WorldLoadingConfig.dimensionChange = dimensionChange;
            WorldLoadingConfig.singleplayerServerProgress = singleplayerProgress;
            WorldLoadingConfig.modernPrompts = modernPrompts;
            WorldLoadingConfig.smoothHandoff = smoothHandoff;
            WorldLoadingConfig.keepMap = keepMap;
            WorldLoadingConfig.loadingFps = loadingFps;
            WorldLoadingConfig.exitLastFrame = exitLastFrame;
            WorldLoadingConfig.exitAnimation = exitAnimation;
            WorldLoadingConfig.exitDim = exitDim;
            WorldLoadingConfig.exitZoom = exitZoom;
            WorldLoadingConfig.progressBlur = progressBlur;
            WorldLoadingConfig.exitBlur = exitBlur;
            WorldLoadingConfig.menuFadeMs = menuFadeMs;
            WorldLoadingConfig.traceLongFrames = traceLongFrames;
            WorldLoadingConfig.worldExit = worldExit;
            WorldLoadingConfig.suppressTipsOverlay = suppress;
            WorldLoadingConfig.readTipsResources = readTips;
            WorldLoadingConfig.loadingDiagnostics = diagnostics;
            WorldLoadingConfig.usePackResources = usePackResources;
            WorldLoadingConfig.lastExitSnapshot = lastExitSnapshot;
            WorldLoadingConfig.bottomShade = bottomShade;
            WorldLoadingConfig.spawnPreview = spawnPreview;
            WorldLoadingConfig.previewStyle = previewStyle;
            WorldLoadingConfig.previewScale = previewScale;
            WorldLoadingConfig.previewSize = previewSize;
            WorldLoadingConfig.previewFadeMs = previewFadeMs;
            WorldLoadingConfig.previewShade = previewShade;
            WorldLoadingConfig.progressBar = progressBar;
            WorldLoadingConfig.percentage = percentage;
            WorldLoadingConfig.spinner = spinner;
            WorldLoadingConfig.fadeOut = fadeOut;
            WorldLoadingConfig.fadeOutDurationMillis = fadeDuration;
            WorldLoadingConfig.accentColor = accentColor;
            WorldLoadingConfig.textColor = textColor;
        }
    }

    private static String tr(String key) {
        return AddonI18n.tr("neofontrender_ui_enhancements." + key);
    }

    private static final class PageView extends NfrContentView<PageView> {
        private PageView(NfrOptionsGrid grid) { super(section(grid, grid::preferredHeight)); }
    }
}
