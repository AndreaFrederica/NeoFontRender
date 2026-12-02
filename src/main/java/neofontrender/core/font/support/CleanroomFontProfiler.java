package neofontrender.core.font.support;

import net.minecraft.client.Minecraft;
import net.minecraft.profiler.Profiler;

import java.util.Collections;
import java.util.List;

/** Optional bridge to Cleanroom's built-in hierarchical client profiler. */
public final class CleanroomFontProfiler {
    private static final String PROPERTY = "nfr.cleanroomProfiler";
    private static final boolean REQUESTED = Boolean.getBoolean(PROPERTY);

    private CleanroomFontProfiler() {}

    public static boolean requested() {
        return REQUESTED;
    }

    public static Scope section(String name) {
        if (!requested()) return Scope.NOOP;
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft == null || minecraft.profiler == null || !minecraft.profiler.profilingEnabled) {
            return Scope.NOOP;
        }
        minecraft.profiler.startSection(name);
        return new Scope(minecraft.profiler);
    }

    public static void begin() {
        if (!requested()) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft != null && minecraft.profiler != null) {
            minecraft.profiler.clearProfiling();
            minecraft.profiler.profilingEnabled = true;
        }
    }

    public static List<Profiler.Result> snapshot(String section) {
        if (!requested()) return Collections.emptyList();
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft == null || minecraft.profiler == null) return Collections.emptyList();
        return minecraft.profiler.getProfilingData(section);
    }

    public static void end() {
        if (!requested()) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft != null && minecraft.profiler != null) minecraft.profiler.profilingEnabled = false;
    }

    public static final class Scope implements AutoCloseable {
        private static final Scope NOOP = new Scope(null);
        private final Profiler profiler;

        private Scope(Profiler profiler) {
            this.profiler = profiler;
        }

        @Override
        public void close() {
            if (profiler != null) profiler.endSection();
        }
    }
}
