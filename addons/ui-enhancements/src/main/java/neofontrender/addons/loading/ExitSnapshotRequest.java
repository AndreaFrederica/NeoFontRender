package neofontrender.addons.loading;

import java.awt.image.BufferedImage;

/** One pause only. A render that never enters the main world pass cannot supply a picture. */
final class ExitSnapshotRequest {
    private final Object world;
    private final Object menu;
    private final int dimension;
    final String folder;
    final String server;
    private int framesLeft = 3;
    private int depth;
    private boolean active;
    private boolean mainPass;
    private boolean captured;
    private BufferedImage image;

    ExitSnapshotRequest(Object world, Object menu, int dimension, String folder, String server) {
        this.world = world;
        this.menu = menu;
        this.dimension = dimension;
        this.folder = folder;
        this.server = server;
    }

    boolean matches(Object world, Object menu, int dimension) {
        return this.world == world && this.menu == menu && this.dimension == dimension;
    }

    boolean beginFrame() {
        depth = 0;
        mainPass = false;
        active = !captured && framesLeft > 0;
        if (active) framesLeft--;
        return active || captured;
    }

    void endFrame() {
        active = false;
    }

    void enterPass(int pass) {
        if (active && ++depth == 1) mainPass = pass == 2;
    }

    void leavePass() {
        if (active && depth > 0) depth--;
    }

    boolean claimPass() {
        if (!active || !mainPass || depth != 1) return false;
        active = false;
        return true;
    }

    void complete(BufferedImage image) {
        complete(image, false);
    }

    void complete(BufferedImage image, boolean retained) {
        captured = image != null || retained;
        this.image = image;
    }

    BufferedImage result(String currentFolder, String currentServer) {
        if (folder != null) return folder.equals(currentFolder) ? image : null;
        return currentFolder == null && server.equalsIgnoreCase(currentServer) ? image : null;
    }
}
