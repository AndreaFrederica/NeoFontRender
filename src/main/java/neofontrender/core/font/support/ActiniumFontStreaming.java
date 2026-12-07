package neofontrender.core.font.support;

import net.minecraft.client.renderer.vertex.VertexFormat;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;

/** Optional direct submission to Actinium's streaming drawer. */
public final class ActiniumFontStreaming {
    private static final ThreadLocal<Boolean> USE_TESSELLATOR = new ThreadLocal<>();

    private ActiniumFontStreaming() {}

    public static boolean isLinked() {
        return Binding.API != null;
    }

    public static boolean isEnabled() {
        return Binding.API != null && Binding.API.isEnabled();
    }

    /** Leaves captured geometry on the normal Tessellator path so Actinium can capture it. */
    public static boolean canDrawImmediately() {
        return USE_TESSELLATOR.get() == null && Binding.API != null && Binding.API.canDrawImmediately();
    }

    public static void withTessellatorForBenchmark(Runnable action) {
        Boolean previous = USE_TESSELLATOR.get();
        USE_TESSELLATOR.set(Boolean.TRUE);
        try {
            action.run();
        } finally {
            if (previous == null) USE_TESSELLATOR.remove();
            else USE_TESSELLATOR.set(previous);
        }
    }

    public static void draw(ByteBuffer vertices, VertexFormat format, int count) {
        draw(vertices, format, count, "Revo Font AWT");
    }

    public static void draw(ByteBuffer vertices, VertexFormat format, int count, String label) {
        Binding.API.draw(vertices, format, count, label);
    }

    private record Binding(Method enabled, Method drawRaw, Method deferred, Method intercept,
                           Method recordMode) {
        private static final Binding API = find();

        private static Binding find() {
            try {
                ClassLoader loader = ActiniumFontStreaming.class.getClassLoader();
                Class<?> drawer = Class.forName("com.dhj.actinium.render.BufferBuilderStreamingDrawer",
                        false, loader);
                Class<?> deferred = Class.forName("com.gtnewhorizons.angelica.client.rendering.DeferredDrawBatcher",
                        false, loader);
                Class<?> tessellator = Class.forName("com.gtnewhorizon.gtnhlib.client.renderer.TessellatorManager",
                        false, loader);
                Class<?> displayLists = Class.forName("com.gtnewhorizons.angelica.glsm.DisplayListManager",
                        false, loader);
                return new Binding(drawer.getMethod("isEnabled"),
                        drawer.getMethod("drawRaw", ByteBuffer.class, VertexFormat.class,
                                int.class, int.class, String.class),
                        deferred.getMethod("isActive"),
                        tessellator.getMethod("shouldInterceptBufferBuilderDraw"),
                        displayLists.getMethod("getRecordMode"));
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }

        boolean isEnabled() {
            try {
                return Boolean.TRUE.equals(enabled.invoke(null));
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return false;
            }
        }

        boolean canDrawImmediately() {
            if (!isEnabled()) return false;
            try {
                return Boolean.FALSE.equals(deferred.invoke(null))
                        && Boolean.FALSE.equals(intercept.invoke(null))
                        && recordMode.invoke(null) instanceof Enum<?> mode
                        && "NONE".equals(mode.name());
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return false;
            }
        }

        void draw(ByteBuffer vertices, VertexFormat format, int count, String label) {
            try {
                drawRaw.invoke(null, vertices, format, count, GL11.GL_QUADS, label);
            } catch (InvocationTargetException error) {
                // The call may already have submitted geometry. Never retry it through Tessellator.
                if (error.getCause() instanceof RuntimeException runtime) throw runtime;
                if (error.getCause() instanceof Error cause) throw cause;
                throw new IllegalStateException("Actinium font draw failed", error.getCause());
            } catch (IllegalAccessException error) {
                throw new IllegalStateException("Cannot invoke Actinium font drawer", error);
            }
        }
    }
}
