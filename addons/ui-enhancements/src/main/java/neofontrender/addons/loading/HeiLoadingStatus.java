package neofontrender.addons.loading;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Iterator;
import net.minecraftforge.fml.common.ProgressManager;

/** Read-only: GCT-Core owns draining the HEI client queue. */
final class HeiLoadingStatus {
    private static boolean resolved;
    private static Method starting;
    private static Field loader;
    private static long nextSample;
    private static String detail = "";

    private HeiLoadingStatus() {}

    private static void resolve() {
        resolved = true;
        try {
            Class<?> type = Class.forName("mezz.jei.startup.JeiStarter", false,
                    HeiLoadingStatus.class.getClassLoader());
            starting = type.getMethod("isStarting");
            Field thread = type.getDeclaredField("loader");
            thread.setAccessible(true);
            loader = thread;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            // Plain JEI and older HEI builds need no wait presentation.
        }
    }

    static String current() {
        if (!resolved) resolve();
        if (starting == null) return null;
        try {
            if (!Boolean.TRUE.equals(starting.invoke(null))) {
                nextSample = 0;
                detail = "";
                return null;
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            starting = null;
            return null;
        }
        long now = System.nanoTime();
        if (nextSample == 0 || now - nextSample >= 0) {
            nextSample = now + 150_000_000L;
            detail = "";
            try {
                Iterator<ProgressManager.ProgressBar> bars = ProgressManager.barIterator();
                while (bars.hasNext()) {
                    ProgressManager.ProgressBar bar = bars.next();
                    String title = bar.getTitle();
                    if (isHeiBar(title)) detail = format(title, bar.getMessage(), bar.getStep(), bar.getSteps());
                }
                if (detail.isEmpty() && loader != null && loader.get(null) instanceof Thread thread) {
                    detail = stage(thread.getStackTrace());
                }
            } catch (IllegalAccessException | RuntimeException | LinkageError ignored) {
                // The worker can finish while we sample its current work.
            }
        }
        return detail;
    }

    static boolean isHeiBar(String title) {
        return title != null && (title.startsWith("HEI: ") || title.startsWith("JEI: ")
                || title.startsWith("Had Enough Items") || title.equals("Registering item subtypes")
                || title.equals("Registering recipe categories") || title.equals("Registering advanced search")
                || title.equals("Registering mod plugins") || title.equals("Registering ingredient aliases"));
    }

    static String format(String title, String message, int step, int total) {
        return title + (total > 0 && step >= 0 && step <= total ? " (" + step + "/" + total + ")" : "")
                + (message == null || message.isEmpty() ? "" : ": " + message);
    }

    static String stage(StackTraceElement[] trace) {
        for (StackTraceElement frame : trace) {
            if (!frame.getClassName().startsWith("mezz.jei.")) continue;
            String method = frame.getMethodName();
            if (method.startsWith("register") || method.startsWith("build") || method.startsWith("create")
                    || method.startsWith("load") || method.startsWith("index") || method.startsWith("sort")) {
                String owner = frame.getClassName();
                return owner.substring(owner.lastIndexOf('.') + 1) + "." + method;
            }
        }
        return "";
    }
}
