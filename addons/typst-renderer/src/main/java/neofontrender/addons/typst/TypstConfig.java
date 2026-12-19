package neofontrender.addons.typst;

import neofontrender.api.config.NfrConfigApi;
import neofontrender.api.config.NfrConfigFile;
import neofontrender.core.config.NeofontrenderConfig;
import neofontrender.text.InlineRenderDefaults;

import java.io.File;
import java.nio.file.Path;

/** Independent settings for the optional native Typst engine. */
final class TypstConfig {
    private static NfrConfigFile file;
    private static boolean enabled;
    private static volatile boolean downloadHud = true;
    private static int maxToken = 4096;
    private static int memoryCacheEntries = 256;
    private static float memoryCacheMegapixels = 32.0F;
    private static boolean diskCacheEnabled = true;
    private static int diskCacheMaxMegabytes = 64;

    private TypstConfig() {}

    static synchronized void load() {
        if (file == null) {
            file = NfrConfigApi.builder(TypstRendererMod.MOD_ID)
                    .storage(neofontrender.api.config.NfrConfigStorage.LAYERED)
                    .fileName("neofontrender-typst-renderer.toml").open();
        }
        file.define("enabled", false, "Recognize <typst:...> inline documents.")
                .define("downloadHud", true, "Show Typst package download and rendering status.")
                .define("maxToken", 4096, "Maximum UTF-16 source length accepted by one token.")
                .define("memoryCacheEntries", 256,
                        "Maximum number of rasterized Typst entries kept in memory (16-1024).")
                .define("memoryCacheMegapixels", 32.0D,
                        "Maximum decoded texture pixels kept by the Typst memory cache (4-128 megapixels).")
                .define("diskCacheEnabled", true,
                        "Persist rasterized Typst render results to disk across restarts.")
                .define("diskCacheMaxMegabytes", 64,
                        "Maximum disk space used by the Typst render cache (8-1024 MB).");
        enabled = file.getBoolean("enabled", false);
        downloadHud = file.getBoolean("downloadHud", true);
        maxToken = file.getInt("maxToken", 4096, 128, 32768);
        memoryCacheEntries = clampMemoryCacheEntries(file.getInt("memoryCacheEntries", 256,
                16, 1024));
        memoryCacheMegapixels = clampMemoryCacheMegapixels(file.getDouble(
                "memoryCacheMegapixels", 32.0D, 4.0D, 128.0D));
        diskCacheEnabled = file.getBoolean("diskCacheEnabled", true);
        diskCacheMaxMegabytes = clampDiskCacheMegabytes(file.getInt(
                "diskCacheMaxMegabytes", 64, 8, 1024));
        file.save();
    }

    static boolean enabled() { return enabled; }
    static boolean downloadHud() { return downloadHud; }
    static void setDownloadHud(boolean value) { downloadHud = value; }
    static void setEnabled(boolean value) { enabled = value; }
    /** Typst and LaTeX deliberately share the UIE laboratory raster setting. */
    static float oversample() { return InlineRenderDefaults.rasterOversample(); }
    static int maxToken() { return maxToken; }
    static int memoryCacheEntries() { return memoryCacheEntries; }
    static void setMemoryCacheEntries(int value) { memoryCacheEntries = clampMemoryCacheEntries(value); }
    static float memoryCacheMegapixels() { return memoryCacheMegapixels; }
    static void setMemoryCacheMegapixels(double value) {
        memoryCacheMegapixels = clampMemoryCacheMegapixels(value);
    }
    static boolean diskCacheEnabled() { return diskCacheEnabled; }
    static void setDiskCacheEnabled(boolean value) { diskCacheEnabled = value; }
    static int diskCacheMaxMegabytes() { return diskCacheMaxMegabytes; }
    static void setDiskCacheMaxMegabytes(int value) {
        diskCacheMaxMegabytes = clampDiskCacheMegabytes(value);
    }
    static long diskCacheMaxBytes() { return (long) diskCacheMaxMegabytes * 1024L * 1024L; }

    static int clampMemoryCacheEntries(int value) {
        return Math.max(16, Math.min(1024, value));
    }

    static float clampMemoryCacheMegapixels(double value) {
        return (float) Math.max(4.0D, Math.min(128.0D, value));
    }

    static int clampDiskCacheMegabytes(int value) {
        return Math.max(8, Math.min(1024, value));
    }

    static synchronized void save() {
        if (file == null) load();
        file.set("enabled", enabled);
        file.set("downloadHud", downloadHud);
        file.set("maxToken", maxToken);
        file.set("memoryCacheEntries", memoryCacheEntries);
        file.set("memoryCacheMegapixels", memoryCacheMegapixels);
        file.set("diskCacheEnabled", diskCacheEnabled);
        file.set("diskCacheMaxMegabytes", diskCacheMaxMegabytes);
        file.save();
    }

    /** Keeps Typst render cache under the shared neofontrender/cache directory. */
    static Path diskCacheDirectory() {
        return diskCacheDirectory(NeofontrenderConfig.fontDirectory().getParentFile());
    }

    static Path diskCacheDirectory(File neofontrenderDirectory) {
        File parent = neofontrenderDirectory == null
                ? new File("neofontrender") : neofontrenderDirectory;
        return parent.toPath().resolve("cache").resolve("typst-raster");
    }

    /** Keeps Typst data beside the existing user-managed font directory. */
    static File libraryDirectory() {
        return libraryDirectory(NeofontrenderConfig.fontDirectory().getParentFile());
    }

    static File libraryDirectory(File neofontrenderDirectory) {
        File parent = neofontrenderDirectory == null
                ? new File("neofontrender") : neofontrenderDirectory;
        File directory = new File(parent, "typst");
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IllegalStateException("Could not create Typst library directory: "
                    + directory);
        }
        File packages = new File(directory, "packages");
        if (!packages.isDirectory() && !packages.mkdirs() && !packages.isDirectory()) {
            throw new IllegalStateException("Could not create Typst package directory: " + packages);
        }
        return directory;
    }
}
