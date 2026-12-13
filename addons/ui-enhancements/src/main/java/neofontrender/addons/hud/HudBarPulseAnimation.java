package neofontrender.addons.hud;

/** ClassicBar-style sine pulse used by held-food preview overlays. */
final class HudBarPulseAnimation {
    private static final double SPEED = 3.0D;

    private HudBarPulseAnimation() {}

    private static long frozenAt, offset;

    static int previewAlpha() {
        long now = System.nanoTime();
        if (net.minecraft.client.Minecraft.getMinecraft().isGamePaused() && !NutritionOptions.ANIMATE_PAUSED.on()) {
            if (frozenAt == 0) frozenAt = now;
            now = frozenAt;
        } else if (frozenAt != 0) {
            offset += now - frozenAt;
            frozenAt = 0;
        }
        int value = NutritionOptions.PULSE.on() ? alpha(now - offset) : 255;
        return Math.round(value * NutritionOptions.opacity / 100f);
    }

    static int alpha(long nowNanos) {
        double seconds = nowNanos / 1_000_000_000.0D;
        return Math.round((float) ((Math.sin(seconds * SPEED) * 0.5D + 0.5D) * 255.0D));
    }
}
