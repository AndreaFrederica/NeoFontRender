package neofontrender.core.font.awt;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextRunBatcherStreamingTest {
    @Test
    void packsTheSameBytesAsCleanroomBufferBuilder() {
        float[] vertices = {
                -12.5F, 23.125F, 0.125F, 0.875F, 1.0F, 0.25F, 0.5F, 0.7F,
                32.25F, -7.5F, 0.875F, 0.125F, 0.25F, 1.0F, 0.75F, 1.0F,
        };
        var format = DefaultVertexFormats.POSITION_TEX_COLOR;
        assertTrue(TextRunBatcher.supportsStreamingFormat(format));
        assertFalse(TextRunBatcher.supportsStreamingFormat(DefaultVertexFormats.POSITION_COLOR));

        BufferBuilder vanilla = new BufferBuilder(64);
        vanilla.begin(GL11.GL_QUADS, format);
        for (int i = 0; i < vertices.length; i += 8) {
            vanilla.pos(vertices[i], vertices[i + 1], 0.0)
                    .tex(vertices[i + 2], vertices[i + 3])
                    .color(vertices[i + 4], vertices[i + 5], vertices[i + 6], vertices[i + 7])
                    .endVertex();
        }
        vanilla.finishDrawing();

        ByteBuffer packed = ByteBuffer.allocateDirect(128).order(ByteOrder.nativeOrder());
        TextRunBatcher.packStreamingVertices(packed, vertices, 2);
        assertEquals(vanilla.getByteBuffer(), packed);
    }
}
