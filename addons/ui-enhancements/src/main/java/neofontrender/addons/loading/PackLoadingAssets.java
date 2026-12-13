package neofontrender.addons.loading;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.gui.Gui;
import neofontrender.addons.ui.NfrUiEnhancements;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;

public final class PackLoadingAssets {
    private static DynamicTexture background;
    private static int imageWidth, imageHeight;
    private static boolean checked;

    private PackLoadingAssets() {}

    public static Path directory() {
        return Minecraft.getMinecraft().gameDir.toPath().resolve("config/neofontrender/loading");
    }

    public static List<String> readTips(Path path) throws IOException {
        List<String> tips = new ArrayList<>();
        if (!Files.isRegularFile(path)) return tips;
        for (String raw : Files.readAllLines(path, java.nio.charset.StandardCharsets.UTF_8)) {
            String line = raw.replace("\uFEFF", "").trim();
            if (!line.isEmpty() && !line.startsWith("#")) tips.add(line);
        }
        return tips;
    }

    public static void invalidate() {
        checked = false;
    }

    private static void load() {
        checked = true;
        if (background != null) background.deleteGlTexture();
        background = null;
        Path file = directory().resolve("background.png");
        if (!Files.isRegularFile(file)) return;
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            if (image == null) throw new IOException("Unsupported background image");
            imageWidth = image.getWidth();
            imageHeight = image.getHeight();
            background = new DynamicTexture(image);
        } catch (IOException | RuntimeException ex) {
            NfrUiEnhancements.LOGGER.warn("Cannot load world loading background {}", file, ex);
        }
    }

    static boolean draw(int width, int height, float alpha, float imageProgress) {
        if (!checked) load();
        if (background == null || width <= 0 || height <= 0) return false;
        float scale = Math.max((float) width / imageWidth, (float) height / imageHeight);
        float w = imageWidth * scale, h = imageHeight * scale;
        GlStateManager.enableTexture2D();
        GlStateManager.bindTexture(background.getGlTextureId());
        GlStateManager.color(1, 1, 1, alpha);
        int previous = LoadingImageBlur.begin(imageProgress, imageWidth, imageHeight);
        try {
            if (previous >= 0) background.setBlurMipmap(true, false);
            Gui.drawModalRectWithCustomSizedTexture(0, 0, (w - width) / 2, (h - height) / 2,
                    width, height, w, h);
        } finally {
            if (previous >= 0) background.restoreLastBlurMipmap();
            LoadingImageBlur.end(previous);
        }
        GlStateManager.color(1, 1, 1, 1);
        return true;
    }
}
