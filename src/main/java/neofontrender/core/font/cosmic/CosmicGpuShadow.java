package neofontrender.core.font.cosmic;

import neofontrender.core.font.support.OptionalGlProgramBinding;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.resources.IResourceManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/** Blurs one coverage mask on a cache miss. Only the finished texture is retained by the text cache. */
final class CosmicGpuShadow implements AutoCloseable {
    private static final int MAX_RADIUS = 128;
    private static final int[] PASS_STATES = {
            GL11.GL_BLEND, GL11.GL_DEPTH_TEST, GL11.GL_SCISSOR_TEST, GL11.GL_STENCIL_TEST,
            GL11.GL_CULL_FACE, GL11.GL_ALPHA_TEST, GL11.GL_COLOR_LOGIC_OP, GL11.GL_DITHER,
            GL30.GL_FRAMEBUFFER_SRGB
    };

    private static final String VERTEX = """
            #version 130
            void main() {
                vec2 corner = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(corner * 2.0 - 1.0, 0.0, 1.0);
            }
            """;
    private static final String FRAGMENT = """
            #version 130
            uniform sampler2D sourceImage;
            uniform sampler2D horizontalImage;
            uniform ivec2 sourceSize;
            uniform ivec2 foregroundOrigin;
            uniform ivec2 shadowOrigin;
            uniform ivec2 outputSize;
            uniform int radius;
            uniform int pass;
            uniform vec4 tint;
            uniform float weights[129];
            out vec4 outputColor;

            vec4 sourceAt(ivec2 pixel) {
                if (any(lessThan(pixel, ivec2(0))) || any(greaterThanEqual(pixel, sourceSize)))
                    return vec4(0.0);
                return texelFetch(sourceImage, pixel, 0);
            }

            void main() {
                ivec2 pixel = ivec2(gl_FragCoord.xy);
                float coverage = 0.0;
                for (int tap = -radius; tap <= radius; ++tap) {
                    float sampleAlpha = 0.0;
                    if (pass == 0) {
                        sampleAlpha = sourceAt(pixel + ivec2(tap, 0) - shadowOrigin).a;
                    } else {
                        int y = pixel.y + tap;
                        if (y >= 0 && y < outputSize.y)
                            sampleAlpha = texelFetch(horizontalImage, ivec2(pixel.x, y), 0).r;
                    }
                    coverage += weights[abs(tap)] * sampleAlpha;
                }
                if (pass == 0) {
                    outputColor = vec4(coverage, 0.0, 0.0, 1.0);
                } else {
                    float alpha = floor(coverage * 255.0 + 0.5) * tint.a / 255.0;
                    alpha = floor(alpha * 255.0 + 0.5) / 255.0;
                    vec4 shadow = vec4(tint.rgb * alpha, alpha);
                    vec4 foreground = pass == 1 ? sourceAt(pixel - foregroundOrigin) : vec4(0.0);
                    outputColor = vec4(foreground.rgb * foreground.a, foreground.a)
                                + shadow * (1.0 - foreground.a);
                }
            }
            """;

    private final IntBuffer viewport = BufferUtils.createIntBuffer(16);
    private final ByteBuffer colorMask = BufferUtils.createByteBuffer(16);
    private final FloatBuffer weights = BufferUtils.createFloatBuffer(MAX_RADIUS + 1);
    private final boolean[] enabled = new boolean[PASS_STATES.length];
    private int program, vao, framebuffer, sourceTexture, horizontalTexture;
    private int sourceWidth, sourceHeight, horizontalWidth, horizontalHeight;

    static boolean supported() {
        try {
            return GL.getCapabilities().OpenGL30;
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    Output render(CosmicRasterPreparation.Layer source, float scale, float sizeRatio,
                  neofontrender.core.font.support.ShadowRenderSpec spec, int color,
                  boolean compose, boolean hdr) {
        float blurPixels = spec.blurRadius * sizeRatio * scale;
        int radius = neofontrender.core.font.support.ModernShadowRasterizer.gaussianKernelRadius(blurPixels);
        int dx = Math.round(spec.offsetX * sizeRatio * scale);
        int dy = Math.round(spec.offsetY * sizeRatio * scale);
        int left = radius + Math.max(0, -dx);
        int top = radius + Math.max(0, -dy);
        int width = source.width() + 2 * radius + Math.abs(dx);
        int height = source.height() + 2 * radius + Math.abs(dy);
        int textureLimit = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
        if (radius > MAX_RADIUS || width > textureLimit || height > textureLimit) return null;

        Texture result = new Texture();
        boolean complete = false;
        try (State ignored = new State()) {
            initialize();
            GL30.glBindVertexArray(vao);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
            GL11.glViewport(0, 0, width, height);
            OptionalGlProgramBinding.useProgram(program);
            GL20.glUniform1i(uniform("sourceImage"), 0);
            GL20.glUniform1i(uniform("horizontalImage"), 1);
            GL20.glUniform2i(uniform("sourceSize"), source.width(), source.height());
            GL20.glUniform2i(uniform("outputSize"), width, height);
            GL20.glUniform2i(uniform("foregroundOrigin"), left, top);
            GL20.glUniform2i(uniform("shadowOrigin"), left + dx, top + dy);
            GL20.glUniform1i(uniform("radius"), radius);
            GL20.glUniform4f(uniform("tint"), (color >> 16 & 255) / 255F,
                    (color >> 8 & 255) / 255F, (color & 255) / 255F, (color >>> 24) / 255F * spec.opacity);
            uploadWeights(radius, blurPixels);

            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, sourceTexture);
            uploadSource(source);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, result.getGlTextureId());
            allocate(hdr ? GL30.GL_RGBA16F : GL11.GL_RGBA8, width, height, GL11.GL_LINEAR);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, horizontalTexture);
            if (width != horizontalWidth || height != horizontalHeight) {
                allocate(GL30.GL_R16F, width, height, GL11.GL_NEAREST);
                horizontalWidth = width;
                horizontalHeight = height;
            }
            // Unit one must not sample the render target, even in a branch with no reads.
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            attach(horizontalTexture);
            GL20.glUniform1i(uniform("pass"), 0);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

            attach(result.getGlTextureId());
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, horizontalTexture);
            GL20.glUniform1i(uniform("pass"), compose ? 1 : 2);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, 0, 0);
            complete = true;
            return new Output(result, width, height, source.x() - left / scale, source.y() - top / scale);
        } finally {
            if (!complete) GL11.glDeleteTextures(result.getGlTextureId());
        }
    }

    private void uploadSource(CosmicRasterPreparation.Layer source) {
        int width = source.width(), height = source.height();
        if (width != sourceWidth || height != sourceHeight) {
            allocate(GL11.GL_RGBA8, width, height, GL11.GL_NEAREST);
            sourceWidth = width;
            sourceHeight = height;
        }
        IntBuffer pixels = BufferUtils.createIntBuffer(source.rgba().length);
        pixels.put(source.rgba()).flip();
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, width, height,
                GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
    }

    private void uploadWeights(int radius, float blurPixels) {
        float sigma = Math.max(0.5F, blurPixels / 3.0F);
        weights.clear();
        float total = 0;
        for (int i = 0; i <= radius; i++) {
            float weight = (float) Math.exp(-(i * (double) i) / (2.0 * sigma * sigma));
            weights.put(weight);
            total += i == 0 ? weight : 2 * weight;
        }
        weights.flip();
        for (int i = 0; i <= radius; i++) weights.put(i, weights.get(i) / total);
        org.lwjgl.opengl.GL20C.glUniform1fv(uniform("weights[0]"), weights);
    }

    private int uniform(String name) {
        return GL20.glGetUniformLocation(program, name);
    }

    private void initialize() {
        if (program != 0) return;
        int vertex = compile(GL20.GL_VERTEX_SHADER, VERTEX);
        try {
            int fragment = compile(GL20.GL_FRAGMENT_SHADER, FRAGMENT);
            try {
                program = GL20.glCreateProgram();
                GL20.glAttachShader(program, vertex);
                GL20.glAttachShader(program, fragment);
                GL30.glBindFragDataLocation(program, 0, "outputColor");
                GL20.glLinkProgram(program);
                if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
                    throw new IllegalStateException(GL20.glGetProgramInfoLog(program, 4096));
                }
            } finally {
                GL20.glDeleteShader(fragment);
            }
        } finally {
            GL20.glDeleteShader(vertex);
        }
        vao = GL30.glGenVertexArrays();
        framebuffer = GL30.glGenFramebuffers();
        sourceTexture = GL11.glGenTextures();
        horizontalTexture = GL11.glGenTextures();
    }

    private static int compile(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
            String message = GL20.glGetShaderInfoLog(shader, 4096);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException(message);
        }
        return shader;
    }

    private static void allocate(int format, int width, int height, int filter) {
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, width, height, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
    }

    private static void attach(int texture) {
        GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, texture, 0);
        int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Incomplete shadow framebuffer: 0x" + Integer.toHexString(status));
        }
    }

    @Override public void close() {
        if (program != 0) GL20.glDeleteProgram(program);
        if (vao != 0) GL30.glDeleteVertexArrays(vao);
        if (framebuffer != 0) GL30.glDeleteFramebuffers(framebuffer);
        if (sourceTexture != 0) GL11.glDeleteTextures(sourceTexture);
        if (horizontalTexture != 0) GL11.glDeleteTextures(horizontalTexture);
    }

    record Output(AbstractTexture texture, int width, int height, float x, float y) {}

    private static final class Texture extends AbstractTexture {
        private Texture() { glTextureId = GL11.glGenTextures(); }
        @Override public void loadTexture(IResourceManager resources) {}
    }

    private final class State implements AutoCloseable {
        private final int drawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        private final int oldProgram = OptionalGlProgramBinding.currentProgram();
        private final int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        private final int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        private final int unpackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        private final int unpackAlignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        private final int unpackRowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        private final int unpackSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        private final int unpackSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        private final int textureZero;
        private final int textureOne;

        private State() {
            viewport.clear();
            colorMask.clear();
            org.lwjgl.opengl.GL11C.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            org.lwjgl.opengl.GL11C.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMask);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            textureZero = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            textureOne = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            for (int i = 0; i < PASS_STATES.length; i++) {
                enabled[i] = GL11.glIsEnabled(PASS_STATES[i]);
                if (enabled[i]) GL11.glDisable(PASS_STATES[i]);
            }
            GL11.glColorMask(true, true, true, true);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        }

        @Override public void close() {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer);
            GL11.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
            GL30.glBindVertexArray(oldVao);
            OptionalGlProgramBinding.useProgram(oldProgram);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureZero);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureOne);
            GL13.glActiveTexture(activeTexture);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, unpackAlignment);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, unpackRowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, unpackSkipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, unpackSkipPixels);
            GL11.glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0,
                    colorMask.get(2) != 0, colorMask.get(3) != 0);
            for (int i = 0; i < PASS_STATES.length; i++) if (enabled[i]) GL11.glEnable(PASS_STATES[i]);
        }
    }
}
