package neofontrender.client.gui.font;

import neofontrender.core.config.NeofontrenderConfig;
import neofontrender.core.font.support.ClientTextureDisposal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.IResource;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.text.AttributedString;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Asynchronous LRU preview texture cache for {@link neofontrender.client.gui.component.business.NfrFontList}.
 * Rasterizes each font entry's display name using that font's own face on a background thread and uploads
 * small linear-filtered {@link DynamicTexture} strips on the render thread.
 */
public final class FontListPreviewCache {
    public static final FontListPreviewCache INSTANCE = new FontListPreviewCache();

    private static final int MAX_TEXTURES = 128;
    private static final int RASTER_SCALE = 2;
    private static final int MAX_RASTER_WIDTH = 512;
    private static final float BASE_FONT_SIZE_PT = 10.5F;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "NFR-FontListPreview");
        thread.setDaemon(true);
        return thread;
    });

    private final Map<String, TextureEntry> uploaded = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, TextureEntry> eldest) {
            if (size() > MAX_TEXTURES) {
                ClientTextureDisposal.delete(eldest.getValue().location);
                return true;
            }
            return false;
        }
    };

    private final ConcurrentHashMap<String, RasterResult> pending = new ConcurrentHashMap<>();
    private final Set<String> inFlight = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<String> failed = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final AtomicInteger nextId = new AtomicInteger();

    private FontListPreviewCache() {
    }

    @Nullable
    public TextureEntry getOrRequest(FontEntry entry, int rowHeightGui) {
        if (entry == null || entry.displayName == null || entry.displayName.isEmpty()) {
            return null;
        }
        String key = cacheKey(entry, rowHeightGui);
        if (failed.contains(key)) {
            return null;
        }
        TextureEntry ready = uploaded.get(key);
        if (ready != null) {
            return ready;
        }
        RasterResult finished = pending.remove(key);
        if (finished != null) {
            if (finished.pixels == null || finished.width <= 0 || finished.height <= 0) {
                failed.add(key);
                return null;
            }
            TextureEntry texture = upload(finished);
            uploaded.put(key, texture);
            return texture;
        }
        if (inFlight.add(key)) {
            worker.execute(() -> rasterizeAsync(key, entry, Math.max(12, rowHeightGui)));
        }
        return null;
    }

    private TextureEntry upload(RasterResult raster) {
        TextureManager manager = Minecraft.getMinecraft().getTextureManager();
        DynamicTexture dynamic = new DynamicTexture(raster.width, raster.height);
        System.arraycopy(raster.pixels, 0, dynamic.getTextureData(), 0, raster.pixels.length);
        dynamic.updateDynamicTexture();
        ResourceLocation location = new ResourceLocation("neofontrender",
                "font_list_preview/" + nextId.incrementAndGet());
        manager.loadTexture(location, dynamic);
        GlStateManager.bindTexture(dynamic.getGlTextureId());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        return new TextureEntry(location, raster.width / (float) RASTER_SCALE,
                raster.height / (float) RASTER_SCALE);
    }

    private void rasterizeAsync(String key, FontEntry entry, int rowHeightGui) {
        try {
            Font font = resolveFont(entry, BASE_FONT_SIZE_PT * RASTER_SCALE);
            if (font == null) {
                pending.put(key, RasterResult.FAILED);
                return;
            }
            String text = entry.displayName;
            Font fallback = new Font(Font.SANS_SERIF, Font.PLAIN, Math.round(BASE_FONT_SIZE_PT * RASTER_SCALE));
            int imgHeight = rowHeightGui * RASTER_SCALE;

            BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            Graphics2D pg = probe.createGraphics();
            int textWidth;
            int ascent;
            int descent;
            try {
                applyHints(pg);
                FontMetrics fm = pg.getFontMetrics(font);
                FontMetrics fallbackFm = pg.getFontMetrics(fallback);
                ascent = Math.max(fm.getAscent(), fallbackFm.getAscent());
                descent = Math.max(fm.getDescent(), fallbackFm.getDescent());
                textWidth = measureWidth(text, font, fallback, fm, fallbackFm);
            } finally {
                pg.dispose();
            }

            int imgWidth = Math.max(4, Math.min(MAX_RASTER_WIDTH, textWidth + 6));
            BufferedImage image = new BufferedImage(imgWidth, imgHeight, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            try {
                applyHints(g);
                g.setColor(Color.WHITE);
                int baseline = Math.max(ascent, (imgHeight + ascent - descent) / 2);
                baseline = Math.min(imgHeight - 2, baseline);
                if (font.canDisplayUpTo(text) == -1) {
                    g.setFont(font);
                    g.drawString(text, 2, baseline);
                } else {
                    AttributedString attributed = new AttributedString(text);
                    for (int i = 0; i < text.length(); ) {
                        int cp = text.codePointAt(i);
                        int next = i + Character.charCount(cp);
                        attributed.addAttribute(TextAttribute.FONT,
                                font.canDisplay(cp) ? font : fallback, i, next);
                        i = next;
                    }
                    g.drawString(attributed.getIterator(), 2, baseline);
                }
            } finally {
                g.dispose();
            }

            int[] pixels = image.getRGB(0, 0, imgWidth, imgHeight, null, 0, imgWidth);
            pending.put(key, new RasterResult(pixels, imgWidth, imgHeight));
        } catch (Throwable ignored) {
            pending.put(key, RasterResult.FAILED);
        } finally {
            inFlight.remove(key);
        }
    }

    private static int measureWidth(String text, Font font, Font fallback,
                                    FontMetrics primaryFm, FontMetrics fallbackFm) {
        if (font.canDisplayUpTo(text) == -1) {
            return primaryFm.stringWidth(text);
        }
        int total = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int next = i + Character.charCount(cp);
            String chunk = text.substring(i, next);
            total += (font.canDisplay(cp) ? primaryFm : fallbackFm).stringWidth(chunk);
            i = next;
        }
        return total;
    }

    @Nullable
    private static Font resolveFont(FontEntry entry, float sizePx) {
        String path = entry.path == null ? "" : entry.path.trim();
        if (!path.isEmpty()) {
            if (path.indexOf(':') > 1) {
                try (IResource resource = Minecraft.getMinecraft().getResourceManager()
                        .getResource(new ResourceLocation(path));
                     InputStream stream = resource.getInputStream()) {
                    return Font.createFont(Font.TRUETYPE_FONT, stream).deriveFont(Font.PLAIN, sizePx);
                } catch (Throwable ignored) {
                    // Fall through to file/system lookup.
                }
            }
            File file = NeofontrenderConfig.resolveFontFile(path);
            if (file != null && file.isFile()) {
                try {
                    return Font.createFont(Font.TRUETYPE_FONT, file).deriveFont(Font.PLAIN, sizePx);
                } catch (Throwable ignored) {
                    // Fall through to system lookup.
                }
            }
        }
        String candidate = entry.faceName != null && !entry.faceName.isEmpty()
                ? entry.faceName : entry.familyName;
        if (candidate == null || candidate.isEmpty()) {
            return null;
        }
        Font loaded = new Font(candidate, Font.PLAIN, Math.round(sizePx)).deriveFont(sizePx);
        if (entry.familyName != null && !entry.familyName.isEmpty()
                && !candidate.equalsIgnoreCase(entry.familyName)
                && "Dialog".equalsIgnoreCase(loaded.getFamily())) {
            loaded = new Font(entry.familyName, Font.PLAIN, Math.round(sizePx)).deriveFont(sizePx);
        }
        return loaded;
    }

    private static void applyHints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    private static String cacheKey(FontEntry entry, int rowHeightGui) {
        return rowHeightGui + "|" + (entry.path == null ? "" : entry.path)
                + "|" + entry.familyName + "|" + entry.faceName + "|" + entry.displayName;
    }

    public static final class TextureEntry {
        public final ResourceLocation location;
        public final float widthGui;
        public final float heightGui;

        private TextureEntry(ResourceLocation location, float widthGui, float heightGui) {
            this.location = location;
            this.widthGui = widthGui;
            this.heightGui = heightGui;
        }
    }

    private static final class RasterResult {
        private static final RasterResult FAILED = new RasterResult(null, 0, 0);
        private final int[] pixels;
        private final int width;
        private final int height;

        private RasterResult(int[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }
}
