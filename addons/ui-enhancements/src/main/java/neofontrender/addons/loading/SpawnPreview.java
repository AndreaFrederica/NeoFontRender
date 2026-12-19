package neofontrender.addons.loading;

/** One integrated-server spawn pass. Only immutable pixel tiles cross to the GUI thread. */
final class SpawnPreview {
    static final int SIDE = 25, COUNT = SIDE * SIDE;
    final int centerX, centerZ, scale;
    final String style;
    private final Tile[] tiles = new Tile[COUNT];
    private int count;
    private boolean closed;

    SpawnPreview(int x, int z, int scale, String style) {
        centerX = x;
        centerZ = z;
        this.scale = scale;
        this.style = style;
    }

    int index(int x, int z) {
        int col = x - centerX + SIDE / 2, row = z - centerZ + SIDE / 2;
        return col < 0 || row < 0 || col >= SIDE || row >= SIDE ? -1 : row * SIDE + col;
    }

    synchronized boolean accepts(int i) { return !closed && i >= 0 && i < COUNT && tiles[i] == null; }
    synchronized void loaded(int i) {
        if (!accepts(i)) return;
        tiles[i] = Tile.LOADING;
        count++;
    }
    synchronized boolean needsCompletion(int i) {
        return !closed && i >= 0 && i < COUNT && (tiles[i] == null || tiles[i] == Tile.LOADING);
    }
    synchronized void add(int i, int[] colors, long now) {
        if (!needsCompletion(i)) return;
        if (tiles[i] == null) count++;
        tiles[i] = new Tile(colors, now);
    }
    synchronized int count() { return count; }
    synchronized void close() { closed = true; }
    synchronized void copyTo(Tile[] target) { System.arraycopy(tiles, 0, target, 0, COUNT); }

    static final class Tile {
        static final Tile LOADING = new Tile(null, 0);
        final int[] colors;
        final long start;
        Tile(int[] colors, long start) { this.colors = colors; this.start = start; }
    }

    static int mix(int from, int to, float t) {
        int result = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = (from >>> shift) & 255, b = (to >>> shift) & 255;
            result |= Math.round(a + (b - a) * t) << shift;
        }
        return result;
    }
}
