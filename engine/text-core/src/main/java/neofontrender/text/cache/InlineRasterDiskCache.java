package neofontrender.text.cache;

import neofontrender.text.InlineRaster;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Persistent PNG-backed LRU disk cache for {@link InlineRaster} values.
 *
 * <p>Each entry is stored as {@code <sha256>.png} inside the configured directory. Successful reads
 * refresh file modification timestamps so byte-budget eviction removes the least-recently-used
 * entries first.
 */
public final class InlineRasterDiskCache {
    private static final System.Logger LOGGER = System.getLogger(InlineRasterDiskCache.class.getName());
    private static final String FORMAT_VERSION = "nfr-inline-raster-v1\u0000";
    private static final long MAX_ENTRY_BYTES = 32L * 1024L * 1024L;
    private static final long MAX_ENTRY_PIXELS = 64L * 1024L * 1024L;
    private static final String IMAGE_SUFFIX = ".png";
    private static final String TEMP_SUFFIX = ".png.tmp";

    private final Supplier<Path> directorySupplier;
    private final BooleanSupplier enabledSupplier;
    private final LongSupplier maxBytesSupplier;
    private final Object ioLock = new Object();

    public InlineRasterDiskCache(Supplier<Path> directorySupplier, BooleanSupplier enabledSupplier,
                                 LongSupplier maxBytesSupplier) {
        this.directorySupplier = Objects.requireNonNull(directorySupplier, "directorySupplier");
        this.enabledSupplier = Objects.requireNonNull(enabledSupplier, "enabledSupplier");
        this.maxBytesSupplier = Objects.requireNonNull(maxBytesSupplier, "maxBytesSupplier");
    }

    /** Creates a disabled no-op cache instance. */
    public static InlineRasterDiskCache disabled() {
        return new InlineRasterDiskCache(() -> null, () -> false, () -> 0L);
    }

    /** Reads a cached raster if enabled and present, returning {@code null} on miss or corruption. */
    public InlineRaster read(String key) {
        if (key == null || key.isEmpty() || !isEnabled()) return null;
        Path directory = resolveDirectory();
        if (directory == null) return null;
        Path file = entryFile(directory, key);
        synchronized (ioLock) {
            if (!Files.isRegularFile(file)) return null;
            try {
                long size = Files.size(file);
                if (size <= 0L || size > MAX_ENTRY_BYTES) {
                    deleteQuietly(file);
                    return null;
                }
                BufferedImage image = ImageIO.read(file.toFile());
                if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0
                        || (long) image.getWidth() * image.getHeight() > MAX_ENTRY_PIXELS) {
                    deleteQuietly(file);
                    return null;
                }
                int width = image.getWidth();
                int height = image.getHeight();
                int[] argb = image.getRGB(0, 0, width, height, null, 0, width);
                touch(file);
                return new InlineRaster(width, height, argb);
            } catch (Throwable error) {
                LOGGER.log(System.Logger.Level.WARNING,
                        "Failed to read cached inline raster; deleting corrupt entry: " + file, error);
                deleteQuietly(file);
                return null;
            }
        }
    }

    /** Persists a raster atomically and enforces the configured byte budget. */
    public void write(String key, InlineRaster raster) {
        if (key == null || key.isEmpty() || raster == null || !isEnabled()) return;
        long budget = maxBytes();
        if (budget <= 0L) return;
        Path directory = resolveDirectory();
        if (directory == null) return;
        synchronized (ioLock) {
            Path target = entryFile(directory, key);
            Path temporary = null;
            try {
                Files.createDirectories(directory);
                temporary = Files.createTempFile(directory, "raster-", TEMP_SUFFIX);
                BufferedImage image = new BufferedImage(
                        raster.width(), raster.height(), BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0, 0, raster.width(), raster.height(), raster.argb(), 0, raster.width());
                if (!ImageIO.write(image, "png", temporary.toFile())) {
                    throw new IOException("No PNG writer is available");
                }
                moveReplacing(temporary, target);
                temporary = null;
                trimLocked(directory, budget);
            } catch (Throwable error) {
                LOGGER.log(System.Logger.Level.WARNING,
                        "Failed to persist inline raster cache entry: " + target, error);
            } finally {
                if (temporary != null) deleteQuietly(temporary);
            }
        }
    }

    /** Trims cached entries in the configured directory to satisfy the current byte budget. */
    public void trim() {
        long budget = maxBytes();
        Path directory = resolveDirectory();
        if (directory == null) return;
        synchronized (ioLock) {
            if (!Files.isDirectory(directory)) return;
            trimLocked(directory, Math.max(0L, budget));
        }
    }

    /** Deletes all cached raster files and stray temporary files in the configured directory. */
    public void clear() {
        Path directory = resolveDirectory();
        if (directory == null) return;
        synchronized (ioLock) {
            if (!Files.isDirectory(directory)) return;
            try (Stream<Path> stream = Files.list(directory)) {
                List<Path> entries = stream.toList();
                for (Path entry : entries) {
                    String name = entry.getFileName().toString();
                    if ((name.endsWith(IMAGE_SUFFIX) || name.endsWith(TEMP_SUFFIX))
                            && Files.isRegularFile(entry)) {
                        deleteQuietly(entry);
                    }
                }
            } catch (IOException error) {
                LOGGER.log(System.Logger.Level.WARNING,
                        "Failed to clear inline raster disk cache: " + directory, error);
            }
        }
    }

    /** Returns file count and total bytes currently occupied by cached entries. */
    public Stats stats() {
        Path directory = resolveDirectory();
        if (directory == null) return new Stats(0, 0L);
        synchronized (ioLock) {
            if (!Files.isDirectory(directory)) return new Stats(0, 0L);
            int count = 0;
            long totalBytes = 0L;
            try (Stream<Path> stream = Files.list(directory)) {
                for (Path entry : stream.toList()) {
                    if (!entry.getFileName().toString().endsWith(IMAGE_SUFFIX)
                            || !Files.isRegularFile(entry)) continue;
                    count++;
                    totalBytes += Files.size(entry);
                }
            } catch (IOException error) {
                LOGGER.log(System.Logger.Level.WARNING,
                        "Failed to inspect inline raster disk cache: " + directory, error);
            }
            return new Stats(count, totalBytes);
        }
    }

    private boolean isEnabled() {
        try {
            return enabledSupplier.getAsBoolean();
        } catch (RuntimeException error) {
            LOGGER.log(System.Logger.Level.WARNING, "Failed to query disk cache enabled flag", error);
            return false;
        }
    }

    private long maxBytes() {
        try {
            return Math.max(0L, maxBytesSupplier.getAsLong());
        } catch (RuntimeException error) {
            LOGGER.log(System.Logger.Level.WARNING, "Failed to query disk cache byte limit", error);
            return 0L;
        }
    }

    private Path resolveDirectory() {
        try {
            Path directory = directorySupplier.get();
            return directory == null ? null : directory.toAbsolutePath().normalize();
        } catch (RuntimeException error) {
            LOGGER.log(System.Logger.Level.WARNING, "Failed to resolve disk cache directory", error);
            return null;
        }
    }

    private void trimLocked(Path directory, long budget) {
        List<FileEntry> entries = new ArrayList<>();
        long totalBytes = 0L;
        try (Stream<Path> stream = Files.list(directory)) {
            for (Path path : stream.toList()) {
                if (!path.getFileName().toString().endsWith(IMAGE_SUFFIX)
                        || !Files.isRegularFile(path)) continue;
                long size = Files.size(path);
                long modified = Files.getLastModifiedTime(path).toMillis();
                entries.add(new FileEntry(path, size, modified));
                totalBytes += size;
            }
        } catch (IOException error) {
            LOGGER.log(System.Logger.Level.WARNING,
                    "Failed to enumerate inline raster disk cache for eviction: " + directory, error);
            return;
        }
        if (totalBytes <= budget) return;
        entries.sort(Comparator.comparingLong((FileEntry entry) -> entry.modified)
                .thenComparing(entry -> entry.path.getFileName().toString()));
        for (FileEntry entry : entries) {
            if (totalBytes <= budget) break;
            if (deleteQuietly(entry.path)) {
                totalBytes -= entry.size;
            }
        }
    }

    private static Path entryFile(Path directory, String key) {
        return directory.resolve(hashKey(key) + IMAGE_SUFFIX);
    }

    private static String hashKey(String key) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(FORMAT_VERSION.getBytes(StandardCharsets.UTF_8));
            byte[] hash = digest.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                builder.append(Character.forDigit((value >>> 4) & 0xF, 16));
                builder.append(Character.forDigit(value & 0xF, 16));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 digest is unavailable", error);
        }
    }

    private static void moveReplacing(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException fallback) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void touch(Path file) {
        try {
            Files.setLastModifiedTime(file, FileTime.from(Instant.now()));
        } catch (IOException error) {
            LOGGER.log(System.Logger.Level.DEBUG,
                    "Could not update inline raster cache access time: " + file, error);
        }
    }

    private static boolean deleteQuietly(Path file) {
        try {
            return Files.deleteIfExists(file);
        } catch (IOException error) {
            LOGGER.log(System.Logger.Level.DEBUG,
                    "Could not delete inline raster cache file: " + file, error);
            return false;
        }
    }

    /** Immutable snapshot of disk cache occupancy. */
    public static final class Stats {
        private final int fileCount;
        private final long totalBytes;

        public Stats(int fileCount, long totalBytes) {
            this.fileCount = fileCount;
            this.totalBytes = totalBytes;
        }

        public int fileCount() { return fileCount; }
        public long totalBytes() { return totalBytes; }
    }

    private static final class FileEntry {
        final Path path;
        final long size;
        final long modified;

        FileEntry(Path path, long size, long modified) {
            this.path = path;
            this.size = size;
            this.modified = modified;
        }
    }
}
