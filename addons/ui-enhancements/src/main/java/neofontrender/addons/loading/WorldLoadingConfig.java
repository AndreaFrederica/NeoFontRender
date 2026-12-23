package neofontrender.addons.loading;

import neofontrender.addons.ui.UiEnhancementsConfig;
import neofontrender.api.config.NfrConfigFile;

public final class WorldLoadingConfig {
    static boolean suppressTipsOverlay;
    static boolean readTipsResources;
    static boolean loadingDiagnostics;

    public static boolean suppressTipsOverlay() { return suppressTipsOverlay; }
    static boolean enabled = true;
    static boolean worldExit = true;
    static boolean smoothHandoff = true;
    static boolean keepMap = true;
    static int loadingFps = 60;
    static boolean exitLastFrame = true;
    static boolean exitAnimation = true;
    static int exitDim = 35;
    static boolean exitZoom = true;
    static boolean progressBlur = false;
    static boolean exitBlur = false;
    static int menuFadeMs = 280;
    static boolean traceLongFrames = false;
    static boolean worldJoin = true;
    static boolean dimensionChange = true;
    static boolean singleplayerServerProgress = true;
    static boolean modernPrompts = true;
    static boolean lastExitSnapshot = true;
    static boolean usePackResources = false;
    static boolean bottomShade = true;
    static boolean spawnPreview = true;
    static String previewStyle = "hybrid";
    static int previewScale = 1;
    static int previewSize = 80;
    static int previewFadeMs = 250;
    static boolean previewShade = false;
    static boolean progressBar = true;
    static boolean percentage = true;
    static boolean spinner = true;
    static boolean fadeOut = true;
    static int fadeOutDurationMillis = 360;
    static int accentColor = 0xFF52E875;
    static int textColor = 0xFFFFFFFF;

    private WorldLoadingConfig() {}

    static void load() {
        NfrConfigFile file = UiEnhancementsConfig.file();
        file.define("worldLoading.enabled", true,
                        "Replace the 1.12 terrain-download screen with a modern loading overlay.")
                .define("worldLoading.worldExit", true, "Show the modern screen while leaving a world.")
                .define("worldLoading.smoothHandoff", true, "Keep loading frames moving during the vanilla local profile lookup.")
                .define("worldLoading.keepMap", true, "Keep map through handoff.")
                .define("worldLoading.loadingFps", 60, "Loading refresh target.")
                .define("worldLoading.exitLastFrame", true, "Use last world frame.")
                .define("worldLoading.exitAnimation", true, "Animate exit.")
                .define("worldLoading.exitDim", 35, "Exit dimming.")
                .define("worldLoading.exitZoom", true, "Slow zoom on exit.")
                .define("worldLoading.progressBlur", false, "Gradually sharpen the loading image as progress advances.")
                .define("worldLoading.exitBlur", false, "Soften exit background.")
                .define("worldLoading.menuFadeMs", 280, "Menu crossfade.")
                .define("worldLoading.traceLongFrames", false, "Log slow loading frames.")
                .define("worldLoading.worldJoin", true, "Use the overlay when entering a world.")
                .define("worldLoading.dimensionChange", true, "Use the overlay while changing dimensions.")
                .define("worldLoading.singleplayerServerProgress", true,
                        "Use integrated-server spawn preparation for singleplayer world-entry progress.")
                .define("worldLoading.modernPrompts", true,
                        "Modernize Forge startup queries shown while a world is loading.")
                .define("worldLoading.suppressTipsOverlay", false, "Hide the external Tips renderer without unloading its resources.")
                .define("worldLoading.readTipsResources", false, "Prefer localized Darkhax Tips entries for world loading.")
                .define("worldLoading.loadingDiagnostics", false, "Trace loading screen handoffs in latest.log.")
                .define("worldLoading.usePackResources", false,
                        "Use background.png and tips.txt from config/neofontrender/loading during world loading.")
                .define("worldLoading.lastExitSnapshot", true,
                        "Save the last clean singleplayer frame and use it on the next world entry.")
                .define("worldLoading.bottomShade", true, "Draw a bottom-up dark gradient behind the loading UI.")
                .define("worldLoading.spawnPreview", true, "Spawn map. Options: [True, False].")
                .define("worldLoading.previewStyle", "hybrid", "Map style. Options: ['hybrid', 'terrain', 'status'].")
                .define("worldLoading.previewScale", 1, "Map resolution. Options: [1, 2, 4].")
                .define("worldLoading.previewSize", 80, "Map size. Options: [50, 80, 100, 125, 150].")
                .define("worldLoading.previewFadeMs", 250, "Cell transition. Options: [0, 120, 250, 500, 750].")
                .define("worldLoading.previewShade", false, "Shade by elevation. Options: [True, False].")
                .define("worldLoading.progressBar", true, "Draw the thin progress line along the bottom edge.")
                .define("worldLoading.percentage", true, "Show the smoothed client-readiness estimate.")
                .define("worldLoading.spinner", true, "Show the programmatically drawn rotating indicator.")
                .define("worldLoading.fadeOut", true, "Fade the loading UI away after terrain becomes available.")
                .define("worldLoading.fadeOutDurationMillis", 360, "Loading UI fade-out duration (0-1500 ms).")
                .define("worldLoading.accentColor", "#FF52E875", "ARGB progress-line and spinner color.")
                .define("worldLoading.textColor", "#FFFFFFFF", "ARGB loading-label and percentage color.");
        enabled = file.getBoolean("worldLoading.enabled", true);
        worldExit = file.getBoolean("worldLoading.worldExit", true);
        smoothHandoff = file.getBoolean("worldLoading.smoothHandoff", true);
        keepMap = file.getBoolean("worldLoading.keepMap", true);
        loadingFps = file.getInt("worldLoading.loadingFps", 60, 30, 120);
        if (!java.util.Arrays.asList(30, 60, 90, 120).contains(loadingFps)) loadingFps = 60;
        exitLastFrame = file.getBoolean("worldLoading.exitLastFrame", true);
        exitAnimation = file.getBoolean("worldLoading.exitAnimation", true);
        exitDim = file.getInt("worldLoading.exitDim", 35, 0, 80);
        if (!java.util.Arrays.asList(0, 15, 25, 35, 50, 65, 80).contains(exitDim)) exitDim = 35;
        exitZoom = file.getBoolean("worldLoading.exitZoom", true);
        progressBlur = file.getBoolean("worldLoading.progressBlur", false);
        exitBlur = file.getBoolean("worldLoading.exitBlur", false);
        menuFadeMs = file.getInt("worldLoading.menuFadeMs", 280, 0, 750);
        if (!java.util.Arrays.asList(0, 120, 200, 280, 360, 500, 750).contains(menuFadeMs)) menuFadeMs = 280;
        traceLongFrames = file.getBoolean("worldLoading.traceLongFrames", false);
        worldJoin = file.getBoolean("worldLoading.worldJoin", true);
        dimensionChange = file.getBoolean("worldLoading.dimensionChange", true);
        singleplayerServerProgress = file.getBoolean("worldLoading.singleplayerServerProgress", true);
        modernPrompts = file.getBoolean("worldLoading.modernPrompts", true);
        suppressTipsOverlay = file.getBoolean("worldLoading.suppressTipsOverlay", false);
        readTipsResources = file.getBoolean("worldLoading.readTipsResources", false);
        loadingDiagnostics = file.getBoolean("worldLoading.loadingDiagnostics", false);
        usePackResources = file.getBoolean("worldLoading.usePackResources", false);
        lastExitSnapshot = file.getBoolean("worldLoading.lastExitSnapshot", true);
        bottomShade = file.getBoolean("worldLoading.bottomShade", true);
        spawnPreview = file.getBoolean("worldLoading.spawnPreview", true);
        previewStyle = file.getString("worldLoading.previewStyle", "hybrid");
        if (!java.util.Arrays.asList("hybrid", "terrain", "status").contains(previewStyle)) previewStyle = "hybrid";
        previewScale = file.getInt("worldLoading.previewScale", 1, 1, 4);
        if (!java.util.Arrays.asList(1, 2, 4).contains(previewScale)) previewScale = 1;
        previewSize = file.getInt("worldLoading.previewSize", 80, 50, 150);
        if (!java.util.Arrays.asList(50, 80, 100, 125, 150).contains(previewSize)) previewSize = 80;
        previewFadeMs = file.getInt("worldLoading.previewFadeMs", 250, 0, 750);
        if (!java.util.Arrays.asList(0, 120, 250, 500, 750).contains(previewFadeMs)) previewFadeMs = 250;
        previewShade = file.getBoolean("worldLoading.previewShade", false);
        progressBar = file.getBoolean("worldLoading.progressBar", true);
        percentage = file.getBoolean("worldLoading.percentage", true);
        spinner = file.getBoolean("worldLoading.spinner", true);
        fadeOut = file.getBoolean("worldLoading.fadeOut", true);
        fadeOutDurationMillis = file.getInt("worldLoading.fadeOutDurationMillis", 360, 0, 1500);
        accentColor = parseColor(file.getString("worldLoading.accentColor", "#FF52E875"), 0xFF52E875);
        textColor = parseColor(file.getString("worldLoading.textColor", "#FFFFFFFF"), 0xFFFFFFFF);
        file.save();
    }

    static void save() {
        UiEnhancementsConfig.file()
                .set("worldLoading.enabled", enabled)
                .set("worldLoading.worldExit", worldExit)
                .set("worldLoading.smoothHandoff", smoothHandoff)
                .set("worldLoading.keepMap", keepMap)
                .set("worldLoading.loadingFps", loadingFps)
                .set("worldLoading.exitLastFrame", exitLastFrame)
                .set("worldLoading.exitAnimation", exitAnimation)
                .set("worldLoading.exitDim", exitDim)
                .set("worldLoading.exitZoom", exitZoom)
                .set("worldLoading.progressBlur", progressBlur)
                .set("worldLoading.exitBlur", exitBlur)
                .set("worldLoading.menuFadeMs", menuFadeMs)
                .set("worldLoading.traceLongFrames", traceLongFrames)
                .set("worldLoading.worldJoin", worldJoin)
                .set("worldLoading.dimensionChange", dimensionChange)
                .set("worldLoading.singleplayerServerProgress", singleplayerServerProgress)
                .set("worldLoading.modernPrompts", modernPrompts)
                .set("worldLoading.suppressTipsOverlay", suppressTipsOverlay)
                .set("worldLoading.readTipsResources", readTipsResources)
                .set("worldLoading.loadingDiagnostics", loadingDiagnostics)
                .set("worldLoading.usePackResources", usePackResources)
                .set("worldLoading.lastExitSnapshot", lastExitSnapshot)
                .set("worldLoading.bottomShade", bottomShade)
                .set("worldLoading.spawnPreview", spawnPreview)
                .set("worldLoading.previewStyle", previewStyle)
                .set("worldLoading.previewScale", previewScale)
                .set("worldLoading.previewSize", previewSize)
                .set("worldLoading.previewFadeMs", previewFadeMs)
                .set("worldLoading.previewShade", previewShade)
                .set("worldLoading.progressBar", progressBar)
                .set("worldLoading.percentage", percentage)
                .set("worldLoading.spinner", spinner)
                .set("worldLoading.fadeOut", fadeOut)
                .set("worldLoading.fadeOutDurationMillis", fadeOutDurationMillis)
                .set("worldLoading.accentColor", String.format("#%08X", accentColor))
                .set("worldLoading.textColor", String.format("#%08X", textColor))
                .save();
        WorldLoadingRenderer.INSTANCE.configChanged();
    }

    private static int parseColor(String value, int fallback) {
        try {
            String normalized = value == null ? "" : value.trim();
            if (normalized.startsWith("#")) normalized = normalized.substring(1);
            if (normalized.length() == 6) normalized = "FF" + normalized;
            return (int) Long.parseLong(normalized, 16);
        } catch (RuntimeException exception) {
            return fallback;
        }
    }
}
