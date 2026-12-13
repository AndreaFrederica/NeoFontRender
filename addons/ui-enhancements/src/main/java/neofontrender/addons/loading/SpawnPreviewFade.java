package neofontrender.addons.loading;

/** One envelope per spawn pass, independent of the individual tile animations. */
final class SpawnPreviewFade {
    private SpawnPreview current;
    private long entered, leaving;
    private boolean fading;
    private float initial;

    float opacity(SpawnPreview map, long now, boolean visible) {
        if (current != map) {
            current = null;
            if (map == null || !visible || map.count() == 0) return 0;
            current = map;
            entered = now;
            fading = false;
        }
        if (current == null) return 0;
        float incoming = WorldTransitionSession.ease(now - entered, 220);
        if (!visible && !fading) {
            fading = true;
            leaving = now;
            initial = incoming;
        }
        return fading ? initial * (1 - WorldTransitionSession.ease(now - leaving, 240)) : incoming;
    }
}
