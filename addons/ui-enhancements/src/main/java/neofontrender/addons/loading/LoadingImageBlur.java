package neofontrender.addons.loading;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import neofontrender.addons.ui.NfrUiEnhancements;

/** Full-resolution Gaussian. Pair adjacent taps with linear filtering, never enlarge a mip. */
final class LoadingImageBlur {
    private static int program, stepLocation, boundsLocation;
    private static boolean failed;
    private static final String SOURCE = """
            #version 120
            uniform sampler2D image;
            uniform vec2 stepUV;
            uniform vec2 edge;
            void main() {
                vec2 uv = gl_TexCoord[0].st;
                float offsets[5];
                offsets[0] = -3.230769; offsets[1] = -1.384615; offsets[2] = 0.0;
                offsets[3] = 1.384615; offsets[4] = 3.230769;
                float weights[5];
                weights[0] = 0.07027027; weights[1] = 0.31621622; weights[2] = 0.22702702;
                weights[3] = 0.31621622; weights[4] = 0.07027027;
                vec4 sum = vec4(0.0);
                for (int i = 0; i < 5; ++i) {
                    for (int j = 0; j < 5; ++j) {
                        vec2 sampleUV = uv + vec2(offsets[i], offsets[j]) * stepUV;
                        sum += texture2D(image, clamp(sampleUV, edge, vec2(1.0) - edge)) * weights[i] * weights[j];
                    }
                }
                gl_FragColor = sum * gl_Color;
            }
            """;

    static float spread(float progress) {
        return 1.35F * (1 - Math.max(0, Math.min(1, progress)));
    }

    static int begin(float progress, int w, int h) {
        float radius = spread(progress);
        if (radius <= 0 || failed) return -1;
        if (program == 0 && !compile()) return -1;
        int old = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL20.glUseProgram(program);
        GL20.glUniform2f(stepLocation, radius / w, radius / h);
        GL20.glUniform2f(boundsLocation, .5F / w, .5F / h);
        return old;
    }

    static void end(int old) {
        if (old >= 0) GL20.glUseProgram(old);
    }

    private static boolean compile() {
        int shader = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        int linked = GL20.glCreateProgram();
        try {
            GL20.glShaderSource(shader, SOURCE);
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetShaderInfoLog(shader, 1024));
            GL20.glAttachShader(linked, shader);
            GL20.glLinkProgram(linked);
            if (GL20.glGetProgrami(linked, GL20.GL_LINK_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetProgramInfoLog(linked, 1024));
            stepLocation = GL20.glGetUniformLocation(linked, "stepUV");
            boundsLocation = GL20.glGetUniformLocation(linked, "edge");
            program = linked;
            return true;
        } catch (RuntimeException ex) {
            failed = true;
            GL20.glDeleteProgram(linked);
            NfrUiEnhancements.LOGGER.warn("Loading blur unavailable; drawing unfiltered background", ex);
            return false;
        } finally {
            GL20.glDeleteShader(shader);
        }
    }
}
