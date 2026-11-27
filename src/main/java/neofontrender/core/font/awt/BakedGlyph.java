package neofontrender.core.font.awt;

import neofontrender.api.text.TextVisualBounds;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import neofontrender.core.font.support.FontRenderPipeline;
import neofontrender.core.font.support.FontRenderPerfStats;
import neofontrender.core.font.support.CleanroomFontProfiler;
import neofontrender.core.font.support.OptionalGlProgramBinding;
import neofontrender.core.font.support.FontRenderTuning;

/**
 * A glyph that has been uploaded to a texture atlas and can be rendered with a single quad.
 *
 * <p>Equivalent to 1.20.1 {@code net.minecraft.client.gui.font.glyphs.BakedGlyph},
 * but uses 1.12.2 {@link Tessellator} instead of {@code VertexConsumer}.</p>
 */
public class BakedGlyph {

    private final ResourceLocation textureLocation;
    private final float u0;
    private final float u1;
    private final float v0;
    private final float v1;
    private final float left;
    private final float right;
    private final float up;
    private final float down;
    private final float rasterScale;
    private final TextVisualBounds visibleBounds;

    public BakedGlyph(ResourceLocation textureLocation,
                      float u0, float u1, float v0, float v1,
                      float left, float right, float up, float down,
                      float rasterScale) {
        this(textureLocation, u0, u1, v0, v1, left, right, up, down, rasterScale,
                new TextVisualBounds(left, up, right, down));
    }

    public BakedGlyph(ResourceLocation textureLocation,
                      float u0, float u1, float v0, float v1,
                      float left, float right, float up, float down, float rasterScale,
                      TextVisualBounds visibleBounds) {
        this.textureLocation = textureLocation;
        this.u0 = u0;
        this.u1 = u1;
        this.v0 = v0;
        this.v1 = v1;
        this.left = left;
        this.right = right;
        this.up = up;
        this.down = down;
        this.rasterScale = rasterScale;
        this.visibleBounds = visibleBounds;
    }

    public ResourceLocation getTextureLocation() {
        return textureLocation;
    }

    public float getRasterScale() {
        return rasterScale;
    }

    public float getU0() { return u0; }
    public float getU1() { return u1; }
    public float getV0() { return v0; }
    public float getV1() { return v1; }
    public float getLeft() { return left; }
    public float getRight() { return right; }
    public float getUp() { return up; }
    public float getDown() { return down; }

    public float visualLeft() {
        return visibleBounds.left;
    }

    public float visualRight() {
        return visibleBounds.right;
    }

    public float visualTop() {
        return visibleBounds.top;
    }

    public float visualBottom() {
        return visibleBounds.bottom;
    }

    /**
     * Render this glyph at the given position using the current OpenGL color.
     *
     * @param italic  whether to apply italic slant
     * @param x      base X position
     * @param y      base Y position
     * @param red    color red component [0,1]
     * @param green  color green component [0,1]
     * @param blue   color blue component [0,1]
     * @param alpha  color alpha component [0,1]
     */
    public void render(boolean italic, float x, float y,
                       float red, float green, float blue, float alpha) {
        renderClipped(italic, x, y, red, green, blue, alpha, 0.0F, 0.0F);
    }

    /** Draws a vertically cropped glyph for TextAnimator's glitch slice layers. */
    public void renderClipped(boolean italic, float x, float y,
                              float red, float green, float blue, float alpha,
                              float maskTop, float maskBottom) {
        float f = FontRenderTuning.alignToPixel(x + this.left);
        float f1 = FontRenderTuning.alignToPixel(x + this.right);
        float f2 = this.up;
        float f3 = this.down;
        float f4 = FontRenderTuning.alignToPixel(y + f2);
        float f5 = FontRenderTuning.alignToPixel(y + f3);
        float clippedTop = Math.max(0.0F, Math.min(1.0F, maskTop));
        float clippedBottom = Math.max(0.0F, Math.min(1.0F, maskBottom));
        float clippedV0 = this.v0 + (this.v1 - this.v0) * clippedTop;
        float clippedV1 = this.v1 - (this.v1 - this.v0) * clippedBottom;
        f4 += (f5 - f4) * clippedTop;
        f5 -= (f5 - FontRenderTuning.alignToPixel(y + f2)) * clippedBottom;
        if (f5 <= f4 || clippedV1 <= clippedV0) return;
        float slant0 = italic ? 1.0F - 0.25F * f2 : 0.0F;
        float slant1 = italic ? 1.0F - 0.25F * f3 : 0.0F;
        FontRenderTuning.applyBoundTextureFilter(rasterScale);

        // AWT glyph pages are normalized to white straight-alpha in AwtTtfGlyphProvider.
        // Do not use premultiplied blending here: GL_ONE blending makes
        // low-coverage white edge texels contribute at full strength and produces a bright halo.
        final long started = FontRenderPerfStats.enabled() ? System.nanoTime() : 0L;
        try (CleanroomFontProfiler.Scope profile = CleanroomFontProfiler.section("nfr.font.glyph.draw");
             FontRenderPipeline.State state = FontRenderPipeline.begin(rasterScale, false);
             OptionalGlProgramBinding.ExternalProgramScope ignored = state.preserveExternalProgram()) {
            Tessellator tessellator = Tessellator.getInstance();
            BufferBuilder buffer = tessellator.getBuffer();
            buffer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);

            buffer.pos(f + slant0, f4, 0.0D)
                  .tex(this.u0, clippedV0)
                  .color(red, green, blue, alpha)
                  .endVertex();
            buffer.pos(f + slant1, f5, 0.0D)
                  .tex(this.u0, clippedV1)
                  .color(red, green, blue, alpha)
                  .endVertex();
            buffer.pos(f1 + slant1, f5, 0.0D)
                  .tex(this.u1, clippedV1)
                  .color(red, green, blue, alpha)
                  .endVertex();
            buffer.pos(f1 + slant0, f4, 0.0D)
                  .tex(this.u1, clippedV0)
                  .color(red, green, blue, alpha)
                  .endVertex();

            tessellator.draw();
        } finally {
            if (FontRenderPerfStats.enabled()) {
                FontRenderPerfStats.recordGlyphDraw(System.nanoTime() - started);
            }
        }
    }

    /**
     * Write this glyph's vertices to the given buffer without drawing.
     * Used for batched rendering where multiple glyphs share the same texture.
     *
     * @param buffer  the buffer builder to write vertices to
     * @param italic  whether to apply italic slant
     * @param x      base X position
     * @param y      base Y position
     * @param red    color red component [0,1]
     * @param green  color green component [0,1]
     * @param blue   color blue component [0,1]
     * @param alpha  color alpha component [0,1]
     */
    public void writeVertices(BufferBuilder buffer, boolean italic, float x, float y,
                              float red, float green, float blue, float alpha) {
        float f = FontRenderTuning.alignToPixel(x + this.left);
        float f1 = FontRenderTuning.alignToPixel(x + this.right);
        float f2 = this.up;
        float f3 = this.down;
        float f4 = FontRenderTuning.alignToPixel(y + f2);
        float f5 = FontRenderTuning.alignToPixel(y + f3);
        float slant0 = italic ? 1.0F - 0.25F * f2 : 0.0F;
        float slant1 = italic ? 1.0F - 0.25F * f3 : 0.0F;

        buffer.pos(f + slant0, f4, 0.0D)
              .tex(this.u0, this.v0)
              .color(red, green, blue, alpha)
              .endVertex();
        buffer.pos(f + slant1, f5, 0.0D)
              .tex(this.u0, this.v1)
              .color(red, green, blue, alpha)
              .endVertex();
        buffer.pos(f1 + slant1, f5, 0.0D)
              .tex(this.u1, this.v1)
              .color(red, green, blue, alpha)
              .endVertex();
        buffer.pos(f1 + slant0, f4, 0.0D)
              .tex(this.u1, this.v0)
              .color(red, green, blue, alpha)
              .endVertex();
    }

    /**
     * Render a strikethrough or underline effect using the white glyph texture.
     *
     * @param x0     effect start X
     * @param y0     effect start Y
     * @param x1     effect end X
     * @param y1     effect end Y
     * @param depth  Z depth offset
     * @param red    color red [0,1]
     * @param green  color green [0,1]
     * @param blue   color blue [0,1]
     * @param alpha  color alpha [0,1]
     */
    public void renderEffect(float x0, float y0, float x1, float y1, float depth,
                             float red, float green, float blue, float alpha) {
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();
        buffer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);

        buffer.pos(x0, y0, depth)
              .tex(this.u0, this.v0)
              .color(red, green, blue, alpha)
              .endVertex();
        buffer.pos(x0, y1, depth)
              .tex(this.u0, this.v1)
              .color(red, green, blue, alpha)
              .endVertex();
        buffer.pos(x1, y1, depth)
              .tex(this.u1, this.v1)
              .color(red, green, blue, alpha)
              .endVertex();
        buffer.pos(x1, y0, depth)
              .tex(this.u1, this.v0)
              .color(red, green, blue, alpha)
              .endVertex();

        tessellator.draw();
    }
}
