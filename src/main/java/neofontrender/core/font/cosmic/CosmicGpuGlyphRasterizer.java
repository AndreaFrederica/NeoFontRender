package neofontrender.core.font.cosmic;

import neofontrender.core.font.support.OptionalGlProgramBinding;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/** Bakes a monochrome vector outline directly into an R8 SDF atlas. */
final class CosmicGpuGlyphRasterizer implements AutoCloseable {
    private static final int HEADER = 9;
    private static final int MAX_EDGES = 224;
    private static final int[] RASTER_STATES = {
            GL11.GL_BLEND, GL11.GL_DEPTH_TEST, GL11.GL_STENCIL_TEST, GL11.GL_SCISSOR_TEST,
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
            uniform vec4 edges[224];
            uniform int edgeCount;
            uniform vec2 origin;
            uniform float distanceRange;
            out vec4 result;
            void main() {
                vec2 point = gl_FragCoord.xy - origin;
                float distanceSquared = distanceRange * distanceRange;
                int winding = 0;
                for (int i = 0; i < edgeCount; ++i) {
                    vec2 a = edges[i].xy;
                    vec2 b = edges[i].zw;
                    vec2 delta = b - a;
                    if ((a.y <= point.y && b.y > point.y) || (b.y <= point.y && a.y > point.y)) {
                        float crossing = a.x + (point.y - a.y) * delta.x / delta.y;
                        if (crossing < point.x) winding += delta.y > 0.0 ? 1 : -1;
                    }
                    float t = clamp(dot(point - a, delta) / max(dot(delta, delta), 1e-8), 0.0, 1.0);
                    vec2 offset = point - (a + t * delta);
                    distanceSquared = min(distanceSquared, dot(offset, offset));
                }
                float distance = sqrt(distanceSquared) * (winding == 0 ? -1.0 : 1.0);
                result = vec4(clamp(0.5 + distance / (2.0 * distanceRange), 0.0, 1.0), 0.0, 0.0, 1.0);
            }
            """;

    private final IntBuffer viewport = BufferUtils.createIntBuffer(4);
    private final ByteBuffer colorMask = BufferUtils.createByteBuffer(4);
    private final FloatBuffer edges = BufferUtils.createFloatBuffer(MAX_EDGES * 4);
    private final boolean[] states = new boolean[RASTER_STATES.length];
    private int program, framebuffer, vao;
    private int edgeUniform, countUniform, originUniform, rangeUniform;

    static boolean supported() {
        return CosmicGpuShadow.supported();
    }

    static boolean accepts(float[] outline) {
        return outline != null && outline.length >= HEADER && (outline.length - HEADER) % 4 == 0
                && outline.length <= HEADER + MAX_EDGES * 4;
    }

    void bake(int texture, int x, int y, int width, int height, float[] outline, int range) {
        initialize();
        viewport.clear();
        colorMask.clear();
        GL11C.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        GL11C.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMask);
        int previousFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousProgram = OptionalGlProgramBinding.currentProgram();
        for (int i = 0; i < RASTER_STATES.length; i++) {
            states[i] = GL11.glIsEnabled(RASTER_STATES[i]);
            if (states[i]) GL11.glDisable(RASTER_STATES[i]);
        }
        try {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, texture, 0);
            if (GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Incomplete Cosmic glyph atlas framebuffer");
            }
            GL11.glViewport(x, y, width, height);
            GL11.glColorMask(true, true, true, true);
            GL30.glBindVertexArray(vao);
            OptionalGlProgramBinding.useProgram(program);
            edges.clear();
            edges.put(outline, HEADER, outline.length - HEADER).flip();
            GL20C.glUniform4fv(edgeUniform, edges);
            GL20.glUniform1i(countUniform, edges.remaining() / 4);
            GL20.glUniform2f(originUniform, x, y);
            GL20.glUniform1f(rangeUniform, Math.max(1, Math.min(8, range)));
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        } finally {
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, 0, 0);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousFramebuffer);
            GL30.glBindVertexArray(previousVao);
            OptionalGlProgramBinding.useProgram(previousProgram);
            GL11.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
            GL11.glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0,
                    colorMask.get(2) != 0, colorMask.get(3) != 0);
            for (int i = 0; i < RASTER_STATES.length; i++) if (states[i]) GL11.glEnable(RASTER_STATES[i]);
        }
    }

    private void initialize() {
        if (program != 0) return;
        int vertex = compile(GL20.GL_VERTEX_SHADER, VERTEX);
        int fragment = 0;
        try {
            fragment = compile(GL20.GL_FRAGMENT_SHADER, FRAGMENT);
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vertex);
            GL20.glAttachShader(program, fragment);
            GL30.glBindFragDataLocation(program, 0, "result");
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
                throw new IllegalStateException(GL20.glGetProgramInfoLog(program, 4096));
            }
            edgeUniform = GL20.glGetUniformLocation(program, "edges[0]");
            countUniform = GL20.glGetUniformLocation(program, "edgeCount");
            originUniform = GL20.glGetUniformLocation(program, "origin");
            rangeUniform = GL20.glGetUniformLocation(program, "distanceRange");
            framebuffer = GL30.glGenFramebuffers();
            vao = GL30.glGenVertexArrays();
        } finally {
            GL20.glDeleteShader(vertex);
            if (fragment != 0) GL20.glDeleteShader(fragment);
        }
    }

    private static int compile(int type, String code) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, code);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
            String message = GL20.glGetShaderInfoLog(shader, 4096);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException(message);
        }
        return shader;
    }

    @Override public void close() {
        if (vao != 0) GL30.glDeleteVertexArrays(vao);
        if (framebuffer != 0) GL30.glDeleteFramebuffers(framebuffer);
        if (program != 0) GL20.glDeleteProgram(program);
    }
}
