package neofontrender.core.font.cosmic;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;
import neofontrender.api.text.TextVisualBounds;
import neofontrender.core.font.support.ModernShadowRasterizer;
import neofontrender.core.font.support.ShadowRenderSpec;

/** Standalone JNI/shape/raster smoke test used by the Gradle verification task. */
public final class CosmicSmokeTest {
    private CosmicSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        CosmicRuntimeSupport.Compatibility compatibility = CosmicRuntimeSupport.ensureLoaded();
        if (!compatibility.isSupported()) {
            throw new IllegalStateException(compatibility.getMessage());
        }
        boolean systemOnly = args.length > 0 && "--system-only".equals(args[0]);
        byte[] font = systemOnly ? null : readResource("/assets/neofontrender/fonts/noto_sans_sc-regular.otf");
        String primaryFamily = systemOnly ? "" : args.length > 0 ? args[0] : "";
        byte[] emojiFont = systemOnly ? null : args.length > 1
                ? Files.readAllBytes(Paths.get(args[1]))
                : readResource("/assets/neofontrender/fonts/noto_color_emoji_regular.ttf");
        byte[][] suppliedFonts = systemOnly ? new byte[0][] : new byte[][] {font, emojiFont};
        String[] suppliedAliases = systemOnly ? new String[0] : new String[] {
                "neofontrender:fonts/noto_sans_sc-regular.otf",
                "neofontrender:fonts/noto_color_emoji_regular.ttf"
        };
        long engine = CosmicNative.createEngine(suppliedFonts, suppliedAliases, primaryFamily,
                new String[0],
                "", "", "", "",
                false,
                0,
                9.0F, Locale.getDefault().toLanguageTag());
        try {
            String resolvedFamily = CosmicNative.primaryFamily(engine);
            String resolvedFace = CosmicNative.resolvedFace(engine, 0).split("\\|", 2)[0];
            if (!primaryFamily.isEmpty()
                    && !normalizeFamily(resolvedFace).startsWith(normalizeFamily(primaryFamily))) {
                throw new IllegalStateException("requested primary family '" + primaryFamily
                        + "' resolved to '" + resolvedFace + "' in family '" + resolvedFamily + "'");
            }
            String sample = "Cosmic 中文 العربية";
            float width = CosmicNative.measure(engine, sample, 0);
            byte[] raster = CosmicNative.render(engine, sample, 0xFFFFFFFF, 0, 2.0F);
            ByteBuffer data = ByteBuffer.wrap(raster).order(ByteOrder.LITTLE_ENDIAN);
            int magic = data.getInt();
            int pixelWidth = data.getInt();
            int pixelHeight = data.getInt();
            data.getInt(); // offset x
            data.getInt(); // offset y
            float rasterAdvance = data.getFloat();
            float baseline = data.getFloat();
            float scale = data.getFloat();
            if (magic != 0x434F534D || width <= 0.0F || pixelWidth <= 0 || pixelHeight <= 0
                    || rasterAdvance <= 0.0F || baseline <= 0.0F || scale != 2.0F) {
                throw new IllegalStateException("invalid raster: width=" + width + ", pixels=" + pixelWidth + "x" + pixelHeight);
            }
            boolean visible = false;
            while (data.remaining() >= 4) {
                int pixel = data.getInt();
                int alpha = pixel >>> 24;
                if (alpha != 0) {
                    visible = true;
                }
                // Native payloads are straight RGBA. Premultiplication is deferred to the texture
                // upload boundary so Kirino HDR can perform it at float precision.
            }
            if (!visible) {
                throw new IllegalStateException("cosmic-text raster contains no visible pixels");
            }
            assertTransparentBorder(raster);
            verifyGeometry(engine);
            if (Boolean.getBoolean("nfr.cosmicGeometryBenchmark")) benchmarkGeometry(engine);
            float doubledWidth = CosmicNative.measureSized(engine, sample, 0, 18.0F);
            byte[] doubledRaster = CosmicNative.renderSized(
                    engine, sample, 0xFFFFFFFF, 0, 18.0F, 1.0F);
            ByteBuffer doubledData = ByteBuffer.wrap(doubledRaster).order(ByteOrder.LITTLE_ENDIAN);
            doubledData.getInt();
            int doubledPixelWidth = doubledData.getInt();
            int doubledPixelHeight = doubledData.getInt();
            doubledData.position(28);
            float doubledScale = doubledData.getFloat();
            if (Math.abs(doubledWidth - width * 2.0F) > Math.max(1.0F, width * 0.03F)
                    || doubledPixelWidth <= pixelWidth / 2 || doubledPixelHeight <= pixelHeight / 2
                    || doubledScale != 1.0F) {
                throw new IllegalStateException("native font-size request did not enlarge the "
                        + "logical font: base=" + width + "/" + pixelWidth + "x" + pixelHeight
                        + ", doubled=" + doubledWidth + "/" + doubledPixelWidth + "x"
                        + doubledPixelHeight + " scale=" + doubledScale);
            }
            assertTransparentBorder(doubledRaster);
            System.out.println("Cosmic smoke test: family=" + CosmicNative.primaryFamily(engine)
                    + ", faces=[" + CosmicNative.resolvedFace(engine, 0)
                    + ", " + CosmicNative.resolvedFace(engine, 1)
                    + ", " + CosmicNative.resolvedFace(engine, 2)
                    + ", " + CosmicNative.resolvedFace(engine, 3) + "]"
                    + ", advance=" + width + ", baseline=" + baseline + ", raster=" + pixelWidth + "x" + pixelHeight);
            byte[] emojiRaster = CosmicNative.render(engine, "A\uD83D\uDE00\u2764\uFE0F\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66", 0xFFFFFFFF, 0, 2.0F);
            assertTransparentBorder(emojiRaster);
            boolean fallbackChromatic = hasChromaticPixels(emojiRaster);
            boolean primaryChromatic = fallbackChromatic;
            if (!systemOnly) {
                long emojiEngine = CosmicNative.createEngine(new byte[][] {emojiFont},
                        new String[] {"neofontrender:fonts/noto_color_emoji_regular.ttf"}, "",
                        new String[0],
                        "", "", "", "",
                        false,
                        0,
                        9.0F, Locale.getDefault().toLanguageTag());
                try {
                    primaryChromatic = hasChromaticPixels(CosmicNative.render(
                            emojiEngine, "\uD83D\uDE00\u2764\uFE0F", 0xFFFFFFFF, 0, 2.0F));
                } finally {
                    CosmicNative.destroyEngine(emojiEngine);
                }
            }
            System.out.println("Cosmic emoji smoke: systemOnly=" + systemOnly + ", fallbackColor=" + fallbackChromatic
                    + ", primaryColor=" + primaryChromatic);
            if (!fallbackChromatic || !primaryChromatic) {
                throw new IllegalStateException("cosmic-text emoji color path failed: fallback="
                        + fallbackChromatic + ", primary=" + primaryChromatic);
            }
            assertSingleNativeCluster(engine, "\uD840\uDC00", "supplementary CJK");
            assertSingleNativeCluster(engine, "e\u0301", "combining sequence");
            assertSingleNativeCluster(engine,
                    "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66",
                    "emoji ZWJ sequence");
            assertSingleNativeCluster(engine, "ffi", "Latin ligature");
        } finally {
            CosmicNative.destroyEngine(engine);
        }
    }

    private record GeometrySample(String text, int flags) {}

    private static final GeometrySample[] GEOMETRY_SAMPLES = {
            new GeometrySample("Thaumium Pickaxe", 0),
            new GeometrySample("jiffy AV  ", 2),
            new GeometrySample("\u5965\u672F\u5DE5\u4F5C\u53F0\uFF08\u9AD8\u7EA7\uFF09", 0),
            new GeometrySample("\u88C5\u5907\u5DF2\u5F3A\u5316\uD83D\uDE00 \u2705", 1),
            new GeometrySample("Durability 1,024 / 2,048", 4 | 8),
            new GeometrySample("e\u0301 العربية \uD840\uDC00", 0)
    };

    private static final ShadowRenderSpec GEOMETRY_SHADOW =
            ShadowRenderSpec.of(1, 1, 2, 0xFF000000, "solid", 0, "", null, 0.6F);
    private static final float GEOMETRY_BASELINE = 7;
    private static volatile float geometrySink;

    private static void verifyGeometry(long engine) {
        for (float scale : new float[]{1, 2, 4}) {
            float maxDelta = 0;
            float maxShadowDelta = 0;
            for (GeometrySample sample : GEOMETRY_SAMPLES) {
                float[] measured = nativeGeometry(engine, sample, scale);
                byte[] reused = CosmicNative.renderSized(engine, sample.text, 0xFFFFFFFF, sample.flags, 9, scale);
                byte[] reshaped = CosmicNative.renderSized(engine, sample.text, 0xFFFFFFFF, sample.flags, 9, scale);
                if (!Arrays.equals(reused, reshaped)) {
                    throw new IllegalStateException("rendering reused geometry differently for " + sample);
                }
                CosmicRasterPreparation.Raster raster = prepareGeometryRaster(reused, false);
                if (Math.abs(measured[0] - raster.advance()) > 0.01F) {
                    throw new IllegalStateException("advance mismatch for " + sample);
                }
                float delta = edgeDelta(raster.foreground().bounds(), geometryBounds(measured));
                maxDelta = Math.max(maxDelta, delta);
                if (delta > 1.0F) throw new IllegalStateException("ink bounds mismatch for " + sample + ": " + delta);
                TextVisualBounds shadowInk = rasterGeometry(engine, sample, scale, true).foreground().bounds();
                TextVisualBounds shadowGeometry = ModernShadowRasterizer.layoutBounds(
                        geometryBounds(measured), scale, 1, GEOMETRY_SHADOW);
                maxShadowDelta = Math.max(maxShadowDelta, edgeDelta(shadowInk, shadowGeometry));
            }
            float[] spaces = nativeGeometry(engine, new GeometrySample("   ", 0), scale);
            if (!(spaces[0] > 0) || !geometryBounds(spaces).isEmpty()) {
                throw new IllegalStateException("spaces should advance without adding visible geometry");
            }
            System.out.printf(Locale.ROOT, "Cosmic geometry %.0fx: max foreground delta %.3f px, soft shadow delta %.3f px%n",
                    scale, maxDelta, maxShadowDelta);
        }
    }

    private static void benchmarkGeometry(long engine) {
        int rounds = 25;
        int repetitions = 100;
        for (float scale : new float[]{2, 4}) {
            for (boolean shadow : new boolean[]{false, true}) {
                for (int i = 0; i < 6; i++) {
                    timeGeometry(engine, scale, shadow, false, repetitions);
                    timeGeometry(engine, scale, shadow, true, repetitions);
                }
                double[] raster = new double[rounds];
                double[] metrics = new double[rounds];
                for (int i = 0; i < rounds; i++) {
                    if ((i & 1) == 0) {
                        raster[i] = timeGeometry(engine, scale, shadow, false, repetitions);
                        metrics[i] = timeGeometry(engine, scale, shadow, true, repetitions);
                    } else {
                        metrics[i] = timeGeometry(engine, scale, shadow, true, repetitions);
                        raster[i] = timeGeometry(engine, scale, shadow, false, repetitions);
                    }
                }
                Arrays.sort(raster);
                Arrays.sort(metrics);
                int p95 = (int) Math.ceil(rounds * 0.95) - 1;
                double oldMedian = raster[rounds / 2];
                double newMedian = metrics[rounds / 2];
                System.out.printf(Locale.ROOT,
                        "Cosmic geometry %.0fx shadow=%s (%d lines/path): raster p50/p95 %.2f/%.2f us, "
                                + "metrics %.2f/%.2f us, median speedup %.2fx%n",
                        scale, shadow, rounds * repetitions * GEOMETRY_SAMPLES.length,
                        oldMedian, raster[p95], newMedian, metrics[p95], oldMedian / newMedian);
            }
        }
    }

    private static double timeGeometry(long engine, float scale, boolean shadow, boolean metrics, int repetitions) {
        float result = 0;
        long start = System.nanoTime();
        for (int i = 0; i < repetitions; i++) {
            for (GeometrySample sample : GEOMETRY_SAMPLES) {
                if (metrics) {
                    float[] geometry = nativeGeometry(engine, sample, scale);
                    TextVisualBounds bounds = geometryBounds(geometry);
                    if (shadow) bounds = ModernShadowRasterizer.layoutBounds(bounds, scale, 1, GEOMETRY_SHADOW);
                    result += geometry[0] + bounds.width();
                } else {
                    float advance = CosmicNative.measureSized(engine, sample.text, sample.flags, 9);
                    CosmicRasterPreparation.Raster foreground = rasterGeometry(engine, sample, scale, false);
                    CosmicRasterPreparation.Raster raster = shadow ? rasterGeometry(engine, sample, scale, true) : foreground;
                    result += advance + foreground.foreground().bounds().width() + raster.foreground().bounds().width();
                }
            }
        }
        geometrySink = result;
        return (System.nanoTime() - start) / (1000.0 * repetitions * GEOMETRY_SAMPLES.length);
    }

    private static float[] nativeGeometry(long engine, GeometrySample sample, float scale) {
        return CosmicNative.measureGeometrySized(engine, sample.text, sample.flags, 9, scale);
    }

    private static TextVisualBounds geometryBounds(float[] geometry) {
        return new TextVisualBounds(geometry[1], geometry[2], geometry[3], geometry[4])
                .translate(0, GEOMETRY_BASELINE);
    }

    private static CosmicRasterPreparation.Raster rasterGeometry(
            long engine, GeometrySample sample, float scale, boolean shadow) {
        byte[] raster = CosmicNative.renderSized(engine, sample.text, 0xFFFFFFFF, sample.flags, 9, scale);
        return prepareGeometryRaster(raster, shadow);
    }

    private static CosmicRasterPreparation.Raster prepareGeometryRaster(byte[] raster, boolean shadow) {
        return CosmicRasterPreparation.prepare(raster, new CosmicRasterPreparation.Options(
                1, GEOMETRY_BASELINE, false, 0, shadow, GEOMETRY_SHADOW.color, GEOMETRY_SHADOW));
    }

    private static float edgeDelta(TextVisualBounds first, TextVisualBounds second) {
        return Math.max(Math.max(Math.abs(first.left - second.left), Math.abs(first.top - second.top)),
                Math.max(Math.abs(first.right - second.right), Math.abs(first.bottom - second.bottom)));
    }

    private static void assertSingleNativeCluster(long engine, String value, String label) {
        int[] ranges = CosmicNative.clusterRangesSized(engine, value, 0, 9.0F);
        if (ranges == null || ranges.length != 2 || ranges[0] != 0
                || ranges[1] != value.length()) {
            throw new IllegalStateException(label + " was split across native animation objects: "
                    + java.util.Arrays.toString(ranges));
        }
    }

    private static String normalizeFamily(String value) {
        return value.replaceAll("[^\\p{L}\\p{N}]", "").toLowerCase(Locale.ROOT);
    }

    private static boolean hasChromaticPixels(byte[] raster) {
        ByteBuffer data = ByteBuffer.wrap(raster).order(ByteOrder.LITTLE_ENDIAN);
        data.position(36);
        while (data.remaining() >= 4) {
            int pixel = data.getInt();
            int alpha = pixel >>> 24;
            int red = pixel >>> 16 & 0xFF;
            int green = pixel >>> 8 & 0xFF;
            int blue = pixel & 0xFF;
            if (alpha != 0 && (red != green || green != blue)) {
                return true;
            }
        }
        return false;
    }

    private static void assertTransparentBorder(byte[] raster) {
        ByteBuffer data = ByteBuffer.wrap(raster).order(ByteOrder.LITTLE_ENDIAN);
        data.getInt();
        int width = data.getInt();
        int height = data.getInt();
        if (width <= 0 || height <= 0) {
            return;
        }
        data.position(36);
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = data.getInt();
        }
        for (int x = 0; x < width; x++) {
            if (pixels[x] != 0 || pixels[(height - 1) * width + x] != 0) {
                throw new IllegalStateException("cosmic-text raster has non-transparent horizontal border");
            }
        }
        for (int y = 0; y < height; y++) {
            if (pixels[y * width] != 0 || pixels[y * width + width - 1] != 0) {
                throw new IllegalStateException("cosmic-text raster has non-transparent vertical border");
            }
        }
    }

    private static byte[] readResource(String path) throws Exception {
        try (InputStream input = CosmicSmokeTest.class.getResourceAsStream(path)) {
            if (input == null) {
                throw new IllegalStateException("missing test font " + path);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] block = new byte[8192];
            int read;
            while ((read = input.read(block)) >= 0) {
                output.write(block, 0, read);
            }
            return output.toByteArray();
        }
    }
}
