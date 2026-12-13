package neofontrender.addons.loading;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import neofontrender.addons.ui.NfrUiEnhancements;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Stores user-owned last-exit screenshots for local saves and remote server addresses, then
 * exposes the matching image as a temporary loading texture on the next visit. No image assets
 * are bundled with the addon.
 */
public enum WorldLoadingSnapshotManager {
    INSTANCE;

    private static final String SNAPSHOT_DIRECTORY = "neofontrender-ui";
    // Legacy screenshots may already contain a menu. Never use them as a fallback.
    static final String SNAPSHOT_FILE = "last-exit-v2.png";
    private static final String SERVER_SNAPSHOT_DIRECTORY = "neofontrender-ui-loading";
    private final ExecutorService writer = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "NFR World Snapshot Writer");
        thread.setDaemon(true);
        return thread;
    });

    private ExitSnapshotRequest request;
    private final ConcurrentHashMap<File, BufferedImage> pending = new ConcurrentHashMap<>();
    private DynamicTexture texture;
    private ResourceLocation textureLocation;
    private int textureWidth;
    private int textureHeight;

    final WorldSnapshotBuffer exitFrame = new WorldSnapshotBuffer();

    private static boolean wantsFrame() {
        return WorldLoadingConfig.enabled && WorldLoadingConfig.worldExit && WorldLoadingConfig.exitLastFrame;
    }

    public void requestCleanExitFrame(GuiIngameMenu menu) {
        request = null;
        Minecraft mc = Minecraft.getMinecraft();
        exitFrame.release();
        if ((!WorldLoadingConfig.lastExitSnapshot && !wantsFrame()) || mc.world == null) return;
        IntegratedServer server = mc.getIntegratedServer();
        String folder = server == null ? null : server.getFolderName();
        ServerData data = mc.getCurrentServerData();
        String address = server == null && data != null ? cleanServerAddress(data.serverIP) : null;
        if (folder != null || address != null) {
            request = new ExitSnapshotRequest(mc.world, menu, mc.world.provider.getDimension(), folder, address);
        }
    }

    private static boolean matches(ExitSnapshotRequest candidate, Minecraft mc) {
        return (WorldLoadingConfig.lastExitSnapshot || wantsFrame()) && mc.world != null
                && candidate.matches(mc.world, mc.currentScreen, mc.world.provider.getDimension());
    }

    public void beginFrame() {
        if (request != null && (!matches(request, Minecraft.getMinecraft()) || !request.beginFrame())) {
            request = null;
            exitFrame.release();
        }
    }

    public void endFrame() {
        if (request != null) request.endFrame();
    }

    public void enterPass(int pass) {
        if (request != null) request.enterPass(pass);
    }

    public void leavePass() {
        if (request != null) request.leavePass();
    }

    public void captureWorldBeforeRenderLast(RenderGlobal context) {
        ExitSnapshotRequest candidate = request;
        if (candidate == null || !candidate.claimPass()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!matches(candidate, mc) || context != mc.renderGlobal || !OpenGlHelper.isFramebufferEnabled()) return;
        Framebuffer target = mc.getFramebuffer();
        if (target.framebufferWidth != mc.displayWidth || target.framebufferHeight != mc.displayHeight) return;
        try {
            long start = System.nanoTime();
            candidate.complete(WorldSnapshotBuffer.capture(target.framebufferObject,
                    target.framebufferTexture, target.framebufferWidth, target.framebufferHeight,
                    wantsFrame() ? exitFrame : null, WorldLoadingConfig.lastExitSnapshot), exitFrame.ready());
            LoadingTrace.duration("snapshot.copy", start, System.nanoTime());
        } catch (RuntimeException | LinkageError failure) {
            request = null;
            NfrUiEnhancements.LOGGER.warn("Could not capture world snapshot", failure);
        }
    }

    public void saveCurrentWorldAndRelease() {
        Minecraft mc = Minecraft.getMinecraft();
        ExitSnapshotRequest candidate = request;
        request = null;
        // launchIntegratedServer also calls loadWorld(null) with the new background prepared.
        if (mc.world == null) return;
        releaseActive();
        if (candidate == null || !matches(candidate, mc)) {
            exitFrame.release();
            return;
        }
        if (!WorldLoadingConfig.lastExitSnapshot) return;
        IntegratedServer server = mc.getIntegratedServer();
        String folder = server == null ? null : server.getFolderName();
        ServerData data = mc.getCurrentServerData();
        String address = data == null ? candidate.server : cleanServerAddress(data.serverIP);
        BufferedImage image = candidate.result(folder, address);
        if (image == null) return;
        File destination = folder != null ? snapshotFile(folder) : serverSnapshotFile(address);
        if (destination == null) return;
        pending.put(destination, image);
        writer.execute(() -> {
            try {
                writeAtomically(destination.toPath(), image);
            } finally {
                pending.remove(destination, image);
            }
        });
    }

    /** Loads the matching save's last screenshot before its integrated server starts. */
    public void prepareForWorld(String folder) {
        releaseActive();
        if (!WorldLoadingConfig.lastExitSnapshot) return;
        File file = snapshotFile(folder);
        BufferedImage image = file == null ? null : pending.get(file);
        if (image == null && (file == null || !file.isFile())) return;
        try {
            long start = System.nanoTime();
            if (image == null) image = ImageIO.read(file);
            long decoded = System.nanoTime();
            LoadingTrace.duration("snapshot.decode", start, decoded);
            if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) return;
            textureWidth = image.getWidth();
            textureHeight = image.getHeight();
            texture = new DynamicTexture(image);
            texture.setBlurMipmap(true, false);
            textureLocation = Minecraft.getMinecraft().getTextureManager()
                    .getDynamicTextureLocation("nfr_world_loading", texture);
            LoadingTrace.duration("snapshot.upload", decoded, System.nanoTime());
        } catch (Throwable throwable) {
            NfrUiEnhancements.LOGGER.warn("Could not load world snapshot {}", file, throwable);
            releaseActive();
        }
    }

    /** Loads the matching client-owned screenshot for a remote multiplayer server. */
    public void prepareForServer(String address) {
        releaseActive();
        if (!WorldLoadingConfig.lastExitSnapshot) return;
        String safeAddress = cleanServerAddress(address);
        if (safeAddress == null) return;
        File file = serverSnapshotFile(safeAddress);
        if (file == null) return;
        BufferedImage queued = pending.get(file);
        if (queued == null && !file.isFile()) return;
        try {
            BufferedImage image = queued == null ? ImageIO.read(file) : queued;
            if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) return;
            textureWidth = image.getWidth();
            textureHeight = image.getHeight();
            texture = new DynamicTexture(image);
            texture.setBlurMipmap(true, false);
            textureLocation = Minecraft.getMinecraft().getTextureManager()
                    .getDynamicTextureLocation("nfr_server_loading", texture);
        } catch (Throwable throwable) {
            NfrUiEnhancements.LOGGER.warn("Could not load server snapshot {}", file, throwable);
            releaseActive();
        }
    }

    public boolean hasActive() {
        return textureLocation != null && textureWidth > 0 && textureHeight > 0;
    }

    /** Draws the image with aspect-fill cropping so no stretching or letterboxing is introduced. */
    public boolean draw(int width, int height, float alpha, float imageProgress) {
        if (!hasActive() || width <= 0 || height <= 0 || alpha <= 0.0F) return false;
        float imageAspect = textureWidth / (float) textureHeight;
        float screenAspect = width / (float) height;
        float u0 = 0.0F;
        float u1 = 1.0F;
        float v0 = 0.0F;
        float v1 = 1.0F;
        if (imageAspect > screenAspect) {
            float visible = screenAspect / imageAspect;
            u0 = (1.0F - visible) * 0.5F;
            u1 = 1.0F - u0;
        } else if (imageAspect < screenAspect) {
            float visible = imageAspect / screenAspect;
            v0 = (1.0F - visible) * 0.5F;
            v1 = 1.0F - v0;
        }

        Minecraft.getMinecraft().getTextureManager().bindTexture(textureLocation);
        GlStateManager.enableTexture2D();
        LoadingBlendMode.enableSourceOver();
        GlStateManager.color(1.0F, 1.0F, 1.0F, Math.max(0.0F, Math.min(1.0F, alpha)));
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        buffer.begin(7, DefaultVertexFormats.POSITION_TEX);
        buffer.pos(0.0D, height, 0.0D).tex(u0, v1).endVertex();
        buffer.pos(width, height, 0.0D).tex(u1, v1).endVertex();
        buffer.pos(width, 0.0D, 0.0D).tex(u1, v0).endVertex();
        buffer.pos(0.0D, 0.0D, 0.0D).tex(u0, v0).endVertex();
        int previous = LoadingImageBlur.begin(imageProgress, textureWidth, textureHeight);
        try {
            Tessellator.getInstance().draw();
        } finally {
            LoadingImageBlur.end(previous);
        }
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        return true;
    }

    public void releaseActive() {
        if (textureLocation != null) {
            Minecraft.getMinecraft().getTextureManager().deleteTexture(textureLocation);
        }
        texture = null;
        textureLocation = null;
        textureWidth = 0;
        textureHeight = 0;
    }

    private static void writeAtomically(Path destination, BufferedImage image) {
        Path temporary = null;
        try {
            Files.createDirectories(destination.getParent());
            temporary = Files.createTempFile(destination.getParent(), "last-exit-", ".png");
            if (!ImageIO.write(image, "png", temporary.toFile())) {
                throw new IOException("No PNG writer is available");
            }
            try {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Throwable throwable) {
            NfrUiEnhancements.LOGGER.warn("Could not save world snapshot {}", destination, throwable);
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static File snapshotFile(String folder) {
        if (folder == null || folder.trim().isEmpty()) return null;
        try {
            File saves = new File(Minecraft.getMinecraft().gameDir, "saves").getCanonicalFile();
            File world = new File(saves, folder).getCanonicalFile();
            if (!world.toPath().startsWith(saves.toPath())) return null;
            return new File(new File(world, SNAPSHOT_DIRECTORY), SNAPSHOT_FILE);
        } catch (IOException exception) {
            NfrUiEnhancements.LOGGER.warn("Could not resolve snapshot path for world {}", folder, exception);
            return null;
        }
    }

    private static File serverSnapshotFile(String address) {
        String safeAddress = cleanServerAddress(address);
        if (safeAddress == null) return null;
        try {
            File config = new File(Minecraft.getMinecraft().gameDir, "config").getCanonicalFile();
            File root = new File(config, SERVER_SNAPSHOT_DIRECTORY).getCanonicalFile();
            return new File(root, serverSnapshotName(safeAddress));
        } catch (IOException exception) {
            NfrUiEnhancements.LOGGER.warn("Could not resolve snapshot path for server {}", address,
                    exception);
            return null;
        }
    }

    private static String cleanServerAddress(String address) {
        if (address == null) return null;
        String result = address.replace('\r', ' ').replace('\n', ' ').trim();
        return result.isEmpty() ? null : result;
    }

    static String serverSnapshotName(String address) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(address.toLowerCase(java.util.Locale.ROOT)
                            .getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2 + 9);
            for (byte value : digest) result.append(String.format("%02x", value & 0xFF));
            return result.append('-').append(SNAPSHOT_FILE).toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
