package neofontrender.addons.loading;

/** Client-thread timeline shared by the loading framebuffer, GUI and HUD. */
final class WorldTransitionSession {
    enum Phase { IDLE, SERVER, HANDOFF, RENDERER, TERRAIN, ENTER_FADE, SAVING, MENU_FADE }
    Phase phase = Phase.IDLE;
    long started, lastFrame;
    boolean integrated;

    void move(Phase next, long now) {
        if (phase == next) return;
        if (phase != Phase.IDLE) LoadingTrace.duration(phase.name(), started, now);
        if (next == Phase.IDLE || next == Phase.SAVING) integrated = false;
        if (next == Phase.SERVER) integrated = true;
        phase = next;
        started = now;
        if (next == Phase.IDLE) lastFrame = 0;
    }

    void frame(long now) {
        if (lastFrame != 0 && WorldLoadingConfig.traceLongFrames && now - lastFrame >= 33_000_000L)
            LoadingTrace.gap(phase.name(), now - lastFrame);
        lastFrame = now;
    }

    static float ease(long elapsed, int millis) {
        if (millis <= 0) return 1;
        float t = Math.min(1, Math.max(0, elapsed / (millis * 1e6F)));
        return t * t * (3 - 2 * t);
    }
}
