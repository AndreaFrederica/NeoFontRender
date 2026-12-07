package neofontrender.core.font.support;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.lang.reflect.Method;

/**
 * Binds a custom shader while keeping optional Angelica/Actinium state tracking coherent.
 *
 * <p>NFR cannot link Actinium directly because it must also run without that optional renderer.
 * This bridge therefore uses the public Actinium state and streaming APIs through reflection,
 * while falling back to ordinary LWJGL calls and no-op draw scopes when Actinium is absent or an
 * older build does not expose the API.</p>
 */
public final class OptionalGlProgramBinding {
    private static final String ANGELICA_STATE_MANAGER =
            "com.gtnewhorizons.angelica.glsm.GLStateManager";
    private static final String ANGELICA_PROGRAMS =
            "com.gtnewhorizons.angelica.glsm.GLSMPrograms";
    private static final String STREAMING_DRAW_OPTIONS =
            "com.gtnewhorizons.angelica.glsm.streaming.StreamingDrawOptions";
    private static volatile boolean resolved;
    private static volatile Method stateManagerUseProgram;
    private static Method getTrackedProgram;
    private static volatile boolean streamingOptionsResolved;
    private static volatile Method preserveExternalProgram;

    private OptionalGlProgramBinding() {
    }

    /** Reads the bound program before a temporary NFR shader replaces it. */
    public static int currentProgram() {
        return GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
    }

    public static void useProgram(int program) {
        Method method = resolve();
        if (method != null) {
            try {
                method.invoke(null, program);
                return;
            } catch (Throwable ignored) {
                // The optional renderer may be present but not initialized for this context.
                // The raw call still gives vanilla/OpenGL the correct behavior.
            }
        }
        GL20.glUseProgram(program);
    }

    public static int currentProgram() {
        resolve();
        Method method = getTrackedProgram;
        if (method != null) {
            try {
                // GLSM tracks zero for its emulated fixed pipeline even while a generated
                // shader is bound in the driver. Restore that logical state after a font draw.
                return (int) method.invoke(null);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                // The driver query is also used when no optional renderer is installed.
            }
        }
        return GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
    }

    /**
     * Keeps an optional Actinium streaming draw on the caller's shader program.
     *
     * <p>The returned scope is a no-op when Actinium or its public streaming API is absent, so
     * the same NFR draw path remains valid with the vanilla renderer.</p>
     */
    public static ExternalProgramScope preserveExternalProgram() {
        Method method = resolvePreserveExternalProgram();
        if (method == null) {
            return ExternalProgramScope.NOOP;
        }
        try {
            Object scope = method.invoke(null);
            if (scope instanceof AutoCloseable) {
                return new ExternalProgramScope((AutoCloseable) scope);
            }
        } catch (Throwable ignored) {
            // Older Actinium builds do not expose this optional API.
        }
        return ExternalProgramScope.NOOP;
    }

    public static final class ExternalProgramScope implements AutoCloseable {
        public static final ExternalProgramScope NOOP = new ExternalProgramScope(null);
        private final AutoCloseable delegate;
        private boolean closed;

        private ExternalProgramScope(AutoCloseable delegate) {
            this.delegate = delegate;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            if (delegate == null) {
                return;
            }
            try {
                delegate.close();
            } catch (Exception error) {
                throw new IllegalStateException("Unable to close Actinium streaming draw scope", error);
            }
        }
    }

    private static Method resolve() {
        if (resolved) return stateManagerUseProgram;
        synchronized (OptionalGlProgramBinding.class) {
            if (resolved) return stateManagerUseProgram;
            try {
                ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
                ClassLoader loader = contextLoader == null ? OptionalGlProgramBinding.class.getClassLoader()
                        : contextLoader;
                try {
                    Class<?> programs = loadClass(ANGELICA_PROGRAMS, loader);
                    getTrackedProgram = programs.getMethod("getActiveProgram");
                    stateManagerUseProgram = programs.getMethod("glUseProgram", int.class);
                } catch (ReflectiveOperationException | LinkageError legacy) {
                    getTrackedProgram = null;
                    stateManagerUseProgram = loadClass(ANGELICA_STATE_MANAGER, loader)
                            .getMethod("glUseProgram", int.class);
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {
                stateManagerUseProgram = null;
            }
            resolved = true;
            return stateManagerUseProgram;
        }
    }

    private static Class<?> loadClass(String name, ClassLoader loader) throws ClassNotFoundException {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException missingFromContext) {
            return Class.forName(name, false, OptionalGlProgramBinding.class.getClassLoader());
        }
    }

    private static Method resolvePreserveExternalProgram() {
        if (streamingOptionsResolved) return preserveExternalProgram;
        synchronized (OptionalGlProgramBinding.class) {
            if (streamingOptionsResolved) return preserveExternalProgram;
            try {
                ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
                ClassLoader loader = contextLoader == null
                        ? OptionalGlProgramBinding.class.getClassLoader() : contextLoader;
                preserveExternalProgram = loadClass(STREAMING_DRAW_OPTIONS, loader)
                        .getMethod("preserveExternalProgram");
            } catch (Throwable ignored) {
                preserveExternalProgram = null;
            }
            streamingOptionsResolved = true;
            return preserveExternalProgram;
        }
    }
}
