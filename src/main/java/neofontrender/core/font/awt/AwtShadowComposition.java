package neofontrender.core.font.awt;

import neofontrender.core.font.support.ModernShadowRasterizer;
import neofontrender.core.font.support.ShadowRenderSpec;
import neofontrender.text.InlineRaster;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** Composes every colored shadow below all foreground runs at the chosen raster scale. */
final class AwtShadowComposition {
    static final int MAX_PIXELS = 2_000_000;
    private static final int MAX_DIMENSION = 4096;

    record Layer(BufferedImage image, int x, int y, int shadowArgb) {}
    record Raster(InlineRaster image, int x, int y) {}

    private AwtShadowComposition() {}

    static boolean fits(int width, int height) {
        return width > 0 && width <= MAX_DIMENSION && height > 0 && height <= MAX_DIMENSION
                && (long) width * height <= MAX_PIXELS;
    }

    static Raster compose(List<Layer> foreground, float scale, float sizeRatio, ShadowRenderSpec spec) {
        if (foreground.isEmpty()) return null;
        int padding = (int) Math.ceil((Math.max(Math.abs(spec.offsetX), Math.abs(spec.offsetY))
                + spec.blurRadius) * scale * sizeRatio) + 3;
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE;
        int right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
        for (Layer layer : foreground) {
            left = Math.min(left, layer.x);
            top = Math.min(top, layer.y);
            right = Math.max(right, layer.x + layer.image.getWidth());
            bottom = Math.max(bottom, layer.y + layer.image.getHeight());
        }
        if (!fits(right - left + 2 * padding, bottom - top + 2 * padding)) return null;

        List<Layer> shadows = new ArrayList<>(foreground.size());
        for (Layer layer : foreground) {
            int width = layer.image.getWidth();
            int height = layer.image.getHeight();
            int[] pixels = layer.image.getRGB(0, 0, width, height, null, 0, width);
            ModernShadowRasterizer.Result shadow = ModernShadowRasterizer.shadow(pixels, width, height, scale,
                    spec.offsetX * sizeRatio, spec.offsetY * sizeRatio, spec.blurRadius * sizeRatio,
                    layer.shadowArgb, spec.opacity, false);
            BufferedImage image = new BufferedImage(shadow.width, shadow.height, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, shadow.width, shadow.height, shadow.pixels, 0, shadow.width);
            Layer blurred = new Layer(image, layer.x - shadow.originX, layer.y - shadow.originY, 0);
            shadows.add(blurred);
            left = Math.min(left, blurred.x);
            top = Math.min(top, blurred.y);
            right = Math.max(right, blurred.x + shadow.width);
            bottom = Math.max(bottom, blurred.y + shadow.height);
        }
        int width = right - left;
        int height = bottom - top;
        if (!fits(width, height)) return null;
        BufferedImage composed = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = composed.createGraphics();
        try {
            for (Layer shadow : shadows) graphics.drawImage(shadow.image, shadow.x - left, shadow.y - top, null);
            for (Layer layer : foreground) graphics.drawImage(layer.image, layer.x - left, layer.y - top, null);
        } finally {
            graphics.dispose();
        }
        int[] pixels = composed.getRGB(0, 0, width, height, null, 0, width);
        neofontrender.core.font.support.FontPixelUtils.normalizeTransparentRgb(pixels, width, height);
        return new Raster(new InlineRaster(width, height, pixels), left, top);
    }
}
