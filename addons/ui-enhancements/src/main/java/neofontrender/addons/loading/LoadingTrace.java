package neofontrender.addons.loading;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import neofontrender.addons.ui.NfrUiEnhancements;

/** Draw order up to the display swap, with a heartbeat for repeated frames. */
public final class LoadingTrace {
    private static final StringBuilder draws = new StringBuilder();
    private static String previous = "";
    private static long lastLog;
    private static int progress = -1;
    private static int vanilla = -1;

    private LoadingTrace() {}

    static void duration(String name, long start, long now) {
        if (WorldLoadingConfig.loadingDiagnostics)
            NfrUiEnhancements.LOGGER.info("[UIE-Transition] {} durationMs={}", name, (now - start) / 1_000_000L);
    }

    static void gap(String phase, long nanos) {
        NfrUiEnhancements.LOGGER.info("[UIE-Transition] {} frameGapMs={}", phase, nanos / 1_000_000L);
    }

    public static void mark(String source) {
        if (!WorldLoadingConfig.loadingDiagnostics || draws.length() > 512) return;
        if (draws.length() > 0) draws.append(" > ");
        draws.append(source);
    }

    static void overlay(float amount, boolean hei) {
        if (!WorldLoadingConfig.loadingDiagnostics) return;
        progress = Math.round(amount * 100);
        mark(hei ? "UIE.HEI" : "UIE.world");
    }

    static void loading(int percent, boolean owned) {
        if (!WorldLoadingConfig.loadingDiagnostics) return;
        vanilla = percent;
        mark(owned ? "loading.accept" : "loading.skip");
    }

    public static void pool(String source, int count) {
        if (WorldLoadingConfig.loadingDiagnostics)
            NfrUiEnhancements.LOGGER.info("[UIE-Loading] tipSource={} entries={}", source, count);
    }

    static String name(GuiScreen screen) {
        return screen == null ? "none" : screen.getClass().getName();
    }

    public static void present() {
        if (draws.length() == 0) return;
        if (WorldLoadingConfig.loadingDiagnostics) {
            Minecraft mc = Minecraft.getMinecraft();
            String state = name(mc.currentScreen) + " server=" + (mc.getIntegratedServer() != null)
                    + " world=" + (mc.world != null) + " snapshot=" + WorldLoadingSnapshotManager.INSTANCE.hasActive()
                    + WorldLoadingRenderer.INSTANCE.traceState() + " draws=" + draws;
            long now = System.nanoTime();
            if (!state.equals(previous) || now - lastLog >= 1_000_000_000L) {
                NfrUiEnhancements.LOGGER.info("[UIE-Loading] screen={} vanilla={} modern={}", state, vanilla, progress);
                previous = state;
                lastLog = now;
            }
        }
        draws.setLength(0);
        progress = vanilla = -1;
    }
}
