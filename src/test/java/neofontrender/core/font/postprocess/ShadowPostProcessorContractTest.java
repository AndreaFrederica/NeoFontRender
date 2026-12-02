package neofontrender.core.font.postprocess;

import neofontrender.api.text.postprocess.TextPostProcessApi;
import neofontrender.core.font.backend.TextRenderBackend;
import neofontrender.core.font.backend.TextRenderResult;
import neofontrender.core.font.pipeline.StructuredTextRuntime;
import neofontrender.core.font.support.ShadowRenderSpec;
import neofontrender.text.StructuredText;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShadowPostProcessorContractTest {
    @Test
    void nativeShadowCompositeSkipsTheOrdinaryForegroundRaster() {
        CountingBackend backend = new CountingBackend(true);
        var spec = ShadowRenderSpec.of(1, 1, 2, 0xFF000000, "solid", 0, "", null, 1);
        try (var registration = TextPostProcessApi.register(ShadowPostProcessor.INSTANCE)) {
            var layout = TextPostProcessPipeline.renderStructured(backend,
                    StructuredTextRuntime.parse("tooltip"), 0x80FFFFFF, 9, true, spec);
            assertSame(TextRenderResult.EMPTY, layout.resultForPostProcess());
            assertEquals(0x80 / 255.0F, layout.alphaForPostProcess());
            assertEquals(0, backend.foregrounds);
            assertEquals(1, backend.composites);
        }
    }

    @Test
    void shadowFallbackResolvesTheForegroundOnlyOnce() {
        CountingBackend backend = new CountingBackend(false);
        var spec = ShadowRenderSpec.of(1, 1, 2, 0xFF000000, "solid", 0, "", null, 1);
        try (var registration = TextPostProcessApi.register(ShadowPostProcessor.INSTANCE)) {
            var layout = TextPostProcessPipeline.renderStructured(backend,
                    StructuredTextRuntime.parse("tooltip"), 0xFFFFFFFF, 9, true, spec);
            layout.advance();
            layout.draw(0, 0);
            assertEquals(1, backend.foregrounds);
            assertEquals(1, backend.composites);
        }
    }

    private static final class CountingBackend implements TextRenderBackend {
        private final boolean nativeComposite;
        private int foregrounds;
        private int composites;

        private CountingBackend(boolean nativeComposite) {
            this.nativeComposite = nativeComposite;
        }

        @Override public boolean isReady() { return true; }
        @Override public float measure(String text, boolean bold, boolean italic) { return 0; }
        @Override public TextRenderResult render(String text, int argb, boolean bold, boolean italic) {
            foregrounds++;
            return TextRenderResult.EMPTY;
        }
        @Override public TextRenderResult renderStructuredShadowSourceAtSize(
                StructuredText text, int argb, float size, ShadowRenderSpec spec) {
            return TextRenderResult.EMPTY;
        }
        @Override public TextRenderResult renderStructuredModernShadowAtSize(
                StructuredText text, int argb, float size, ShadowRenderSpec spec) {
            composites++;
            return nativeComposite ? TextRenderResult.EMPTY : null;
        }
        @Override public void close() {}
    }

    @Test
    void prefersBackendNativeCompositionBeforeResolvingTheGenericShadowSource() throws Exception {
        InputStream stream = ShadowPostProcessor.class.getResourceAsStream(
                "/neofontrender/core/font/postprocess/ShadowPostProcessor.class");
        assertNotNull(stream);
        int[] index = {0};
        int[] nativeComposite = {-1};
        int[] genericSource = {-1};
        try (InputStream input = stream) {
            new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    if (!"process".equals(name)) return null;
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String name,
                                                    String descriptor, boolean isInterface) {
                            int call = index[0]++;
                            if ("neofontrender/core/font/backend/TextRenderBackend".equals(owner)
                                    && "renderStructuredModernShadowAtSize".equals(name)) {
                                nativeComposite[0] = call;
                            }
                            if ("neofontrender/api/text/postprocess/TextPostProcessContext".equals(owner)
                                    && "shadowSource".equals(name)) {
                                genericSource[0] = call;
                            }
                        }
                    };
                }
            }, 0);
        }
        assertTrue(nativeComposite[0] >= 0, "native shadow capability must be queried");
        assertTrue(genericSource[0] > nativeComposite[0],
                "generic shadow source must remain a fallback");
    }
}
