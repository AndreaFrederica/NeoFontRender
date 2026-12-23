package neofontrender.addons.hud;

import icyllis.arc3d.core.Color;
import icyllis.arc3d.core.MathUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.MobEffects;
import neofontrender.addons.hud.api.HudBarSide;
import neofontrender.addons.hud.api.HudBarValue;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Arc3D color math with a host-LWJGL geometry batch; no second graphics context is created. */
final class Arc3DHudBarRenderer {
    private static final double Z = 0.0D;
    private static final ResourceLocation VANILLA_ICONS = new ResourceLocation("textures/gui/icons.png");
    private final Map<String, AnimatedValue> animation = new HashMap<>();

    void draw(String id, HudBarValue sample, HudBarSide side, int x, int y) {
        if (sample == null || sample.maximum <= 0.0F) return;
        float current = animated(id, sample.current);
        float ratio = clamp(current / sample.maximum);
        float secondary = clamp(sample.secondary / sample.maximum);
        float previewEnd = clamp((sample.current + sample.preview) / sample.maximum);
        float secondaryPreviewEnd = clamp((sample.secondary + sample.secondaryPreview) / sample.maximum);
        float depletion = clamp(sample.depletion / sample.maximum);
        float left = x;
        float top = y;
        float right = x + HudBarsConfig.width;
        float bottom = y + HudBarsConfig.height;
        HudBarTheme theme = HudBarTheme.parse(HudBarsConfig.theme);
        float radius = radius(theme);
        float inset = theme == HudBarTheme.MINIMAL ? 0.0F : 1.0F;
        int previewAlpha = sample.animatePreview ? HudBarPulseAnimation.previewAlpha() : 255;

        boolean lighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean texture = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int shadeModel = GL11.glGetInteger(GL11.GL_SHADE_MODEL);
        int textureBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        try {
            if (theme != HudBarTheme.MINIMAL) rounded(left, top, right, bottom, radius, HudBarsConfig.border);
            rounded(left + inset, top + inset, right - inset, bottom - inset,
                    Math.max(0.01F, radius - inset), HudBarsConfig.background);
            float innerLeft = left + inset;
            float innerRight = right - inset;
            float innerTop = top + inset;
            float innerBottom = bottom - inset;
            float span = Math.max(0.0F, innerRight - innerLeft);
            float innerRadius = Math.max(0, radius - inset);
            float primaryEnd = sample.preview > 0 ? Math.max(ratio, previewEnd) : ratio;
            float accentEnd = sample.secondaryPreview > 0 ? Math.max(secondary, secondaryPreviewEnd) : secondary;
            // All adjacent slices share one contour. The continuous theme keeps a flat leading
            // edge until the fill reaches the rounded end of the track.
            Track primary = new Track(innerLeft, innerTop, innerRight, innerBottom, side, innerRadius,
                    theme == HudBarTheme.CONTINUOUS ? 1 : primaryEnd);
            primary.slice(0, ratio, sample.primaryColor);
            primary.slice(ratio, primaryEnd, multiplyAlpha(sample.previewColor, previewAlpha));
            if (theme == HudBarTheme.GLASS && span * ratio > 2 && innerBottom - innerTop > 2) {
                float x0 = side == HudBarSide.RIGHT ? innerRight - span * ratio : innerLeft;
                rounded(x0 + 1, innerTop + .75F, x0 + span * ratio - 1,
                        MathUtil.lerp(innerTop, innerBottom, .42F), innerRadius, 0x2AFFFFFF);
            }
            if (accentEnd > 0) {
                int gainColor = multiplyAlpha(sample.secondaryColor, previewAlpha);
                Track accent = new Track(innerLeft, innerTop, innerRight, innerBottom, side, innerRadius,
                        theme == HudBarTheme.CONTINUOUS ? 1 : Math.max(primaryEnd, accentEnd));
                if (NutritionOptions.BAR_INNER_OUTLINE.on() && ("neofontrender_ui_enhancements:food".equals(id)
                        || "simpledifficulty:thirst".equals(id))) {
                    accent.edge(0, secondary, innerTop, innerBottom, sample.secondaryColor);
                    accent.edge(secondary, accentEnd, innerTop, innerBottom, gainColor);
                } else {
                    accent.slice(0, secondary, sample.secondaryColor);
                    accent.slice(secondary, accentEnd, gainColor);
                }
            }
            if (depletion > 0 && NutritionOptions.BAR_DEPLETION.on()) {
                float pad = Math.max(0, radius - inset);
                float stripeLeft = innerLeft + pad, stripeRight = innerRight - pad;
                float stripeWidth = Math.max(0, stripeRight - stripeLeft) * depletion;
                float stripeBottom = Math.min(innerBottom, innerTop + 1.25F);
                if (side == HudBarSide.RIGHT) quad(stripeLeft, innerTop,
                        stripeLeft + stripeWidth, stripeBottom, sample.depletionColor);
                else quad(stripeRight - stripeWidth, innerTop,
                        stripeRight, stripeBottom, sample.depletionColor);
            }
            if (theme == HudBarTheme.SEGMENTED) {
                int separator = withAlpha(HudBarsConfig.background, 190);
                for (int i = 1; i < 10; i++) {
                    float marker = innerLeft + span * i / 10.0F;
                    quad(marker - 0.35F, innerTop, marker + 0.35F, innerBottom, separator);
                }
            }
            if (theme == HudBarTheme.CLASSIC) drawClassicBevel(innerLeft, innerTop, innerRight, innerBottom);
            GlStateManager.enableTexture2D();
            drawText(sample.text, x, y);
            if (HudBarsConfig.showIcons) drawIcon(id, side, x, y);
        } finally {
            GlStateManager.shadeModel(shadeModel);
            if (cull) GlStateManager.enableCull();
            else GlStateManager.disableCull();
            if (texture) GlStateManager.enableTexture2D();
            else GlStateManager.disableTexture2D();
            if (blend) GlStateManager.enableBlend();
            else GlStateManager.disableBlend();
            if (depth) GlStateManager.enableDepth();
            else GlStateManager.disableDepth();
            if (lighting) GlStateManager.enableLighting();
            else GlStateManager.disableLighting();
            GlStateManager.bindTexture(textureBinding);
        }
    }

    private static float radius(HudBarTheme theme) {
        if (!HudBarsConfig.rounded || theme == HudBarTheme.FLAT || theme == HudBarTheme.SEGMENTED
                || theme == HudBarTheme.CLASSIC) return 0.01F;
        if (theme == HudBarTheme.MINIMAL) return Math.min(2.0F, HudBarsConfig.height * 0.5F);
        return Math.min(3.5F, HudBarsConfig.height * 0.5F);
    }

    private static int withAlpha(int color, int alpha) {
        return color & 0x00FFFFFF | (Math.max(0, Math.min(255, alpha)) << 24);
    }

    private static int multiplyAlpha(int color, int alpha) {
        return withAlpha(color, Color.alpha(color) * Math.max(0, Math.min(255, alpha)) / 255);
    }

    private static final class Track {
        final float origin, span;
        final List<Point> outline;

        Track(float left, float top, float right, float bottom, HudBarSide side, float radius, float end) {
            origin = side == HudBarSide.RIGHT ? right : left;
            span = side == HudBarSide.RIGHT ? left - right : right - left;
            float tip = origin + span * end;
            outline = contour(Math.min(origin, tip), top, Math.max(origin, tip), bottom, radius);
        }

        void edge(float start, float end, float top, float bottom, int color) {
            if (end <= start || Color.alpha(color) == 0) return;
            float a = origin + span * start, b = origin + span * end;
            List<Point> section = clip(clip(outline, Math.min(a, b), true), Math.max(a, b), false);
            polygon(clipAxis(section, top + 1, false, false), color);
            polygon(clipAxis(section, bottom - 1, true, false), color);
            if (Math.abs(span * start) < 1) {
                List<Point> cap = clip(section, origin + Math.signum(span), span < 0);
                polygon(clipAxis(clipAxis(cap, top + 1, true, false), bottom - 1, false, false), color);
            }
        }

        void slice(float start, float end, int color) {
            if (end <= start || Color.alpha(color) == 0) return;
            float a = origin + span * start, b = origin + span * end;
            polygon(clip(clip(outline, Math.min(a, b), true), Math.max(a, b), false), color);
        }
    }

    private static List<Point> clip(List<Point> points, float edge, boolean keepRight) {
        return clipAxis(points, edge, keepRight, true);
    }

    private static List<Point> clipAxis(List<Point> points, float edge, boolean greater, boolean xAxis) {
        if (points.isEmpty()) return points;
        List<Point> result = new ArrayList<>(points.size() + 2);
        Point prev = points.get(points.size() - 1);
        for (Point next : points) {
            float from = xAxis ? prev.x : prev.y, to = xAxis ? next.x : next.y;
            boolean inside = greater ? to >= edge : to <= edge;
            if (inside != (greater ? from >= edge : from <= edge)) {
                float t = (edge - from) / (to - from);
                result.add(xAxis ? new Point(edge, MathUtil.lerp(prev.y, next.y, t))
                        : new Point(MathUtil.lerp(prev.x, next.x, t), edge));
            }
            if (inside) result.add(next);
            prev = next;
        }
        return result;
    }

    static void drawHeartGain(EntityPlayer player, float gain, int left, int bottom, int spacing) {
        int start = (int) Math.ceil(player.getHealth());
        int end = (int) Math.ceil(Math.min(player.getMaxHealth(), player.getHealth() + gain));
        int u = player.isPotionActive(MobEffects.POISON) ? 88 : player.isPotionActive(MobEffects.WITHER) ? 124 : 52;
        int v = player.world.getWorldInfo().isHardcoreModeEnabled() ? 45 : 0;
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        try {
            GlStateManager.enableBlend();
            Minecraft.getMinecraft().getTextureManager().bindTexture(VANILLA_ICONS);
            GlStateManager.color(1, 1, 1, HudBarPulseAnimation.previewAlpha() / 255f);
            for (int point = start & ~1; point < end; point += 2) {
                int skip = point < start ? 5 : 0;
                int x = left + point % 20 * 4;
                int y = bottom - point / 20 * spacing;
                if (NutritionOptions.ICON_MOTION.on() && player.getHealth() <= 4)
                    y += (player.ticksExisted + point / 2) & 1;
                Gui.drawModalRectWithCustomSizedTexture(x + skip, y, u + (point + 1 == end ? 9 : 0) + skip,
                        v, 9 - skip, 9, 256, 256);
            }
        } finally {
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.bindTexture(texture);
            if (!blend) GlStateManager.disableBlend();
        }
    }

    private static void drawClassicBevel(float left, float top, float right, float bottom) {
        quad(left, top, right, top + 1.0F, 0x70FFFFFF);
        quad(left, top, left + 1.0F, bottom, 0x70FFFFFF);
        quad(left, bottom - 1.0F, right, bottom, 0x80000000);
        quad(right - 1.0F, top, right, bottom, 0x80000000);
    }

    private static void drawIcon(String id, HudBarSide side, int x, int y) {
        int u;
        int v;
        int backgroundU = -1;
        if (id.endsWith(":health")) { u = 52; v = 0; backgroundU = 16; }
        else if (id.endsWith(":absorption")) { u = 160; v = 0; backgroundU = 16; }
        else if (id.endsWith(":armor")) { u = 43; v = 9; }
        else if (id.endsWith(":toughness")) { u = 43; v = 9; }
        else if (id.endsWith(":food")) { u = 52; v = 27; backgroundU = 16; }
        else if (id.endsWith(":thirst")) { u = 36; v = 0; backgroundU = 0; }
        else if (id.endsWith(":air")) { u = 16; v = 18; }
        else if (id.endsWith(":mount_health")) { u = 88; v = 9; backgroundU = 16; }
        else return;
        int iconX = side == HudBarSide.RIGHT ? x + HudBarsConfig.width + 1 : x - 10;
        int iconY = y + (HudBarsConfig.height - 9) / 2;
        Minecraft.getMinecraft().getTextureManager().bindTexture(id.endsWith(":thirst") ? SimpleDifficultyHud.ICONS : VANILLA_ICONS);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        if (backgroundU >= 0) Gui.drawModalRectWithCustomSizedTexture(iconX, iconY, backgroundU, v, 9, 9, 256, 256);
        Gui.drawModalRectWithCustomSizedTexture(iconX, iconY, u, v, 9, 9, 256, 256);
    }

    /** Icon presentation of the same sample; positions are independent of bar width and theme. */
    static void drawIcons(HudBarValue sample, int x, int y, boolean water) {
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        int v = water ? 0 : 27;
        var mc = Minecraft.getMinecraft();
        boolean hungry = !water && mc.player != null && mc.player.isPotionActive(net.minecraft.init.MobEffects.HUNGER);
        int empty = water ? 0 : hungry ? 133 : 16;
        int full = water ? 36 : hungry ? 88 : 52;
        int ticks = mc.ingameGUI.getUpdateCounter();
        boolean shake = NutritionOptions.ICON_MOTION.on() && sample.secondary <= 0
                && ticks % (Math.max(0, (int) sample.current) * 3 + 1) == 0;
        float unit = sample.maximum / 10.0F;
        int alpha = HudBarPulseAnimation.previewAlpha();
        try {
            GlStateManager.enableBlend();
            Minecraft.getMinecraft().getTextureManager().bindTexture(water ? SimpleDifficultyHud.ICONS : VANILLA_ICONS);
            for (int i = 0; i < 10; i++) {
                int left = x + 72 - i * 8;
                int iconY = y + (shake ? Math.floorMod((ticks * 31 + i * 71) ^ (i << 2), 3) - 1 : 0);
                float remaining = sample.current - i * unit;
                GlStateManager.color(1, 1, 1, 1);
                Gui.drawModalRectWithCustomSizedTexture(left, iconY, empty, v, 9, 9, 256, 256);
                if (remaining > 0) Gui.drawModalRectWithCustomSizedTexture(left, iconY,
                        remaining >= unit ? full : full + 9, v, 9, 9, 256, 256);
                if (remaining < unit && remaining + sample.preview > 0 && sample.preview > 0) {
                    int tint = sample.previewColor == NutritionOptions.dangerColor ? sample.previewColor : 0xFFFFFFFF;
                    GlStateManager.color(((tint >> 16) & 255) / 255f, ((tint >> 8) & 255) / 255f,
                            (tint & 255) / 255f, alpha / 255.0F);
                    Gui.drawModalRectWithCustomSizedTexture(left, iconY,
                            remaining + sample.preview >= unit ? full : full + 9, v, 9, 9, 256, 256);
                }
            }
            for (int i = 0; i < 10; i++) {
                int left = x + 72 - i * 8;
                int iconY = y + (shake ? Math.floorMod((ticks * 31 + i * 71) ^ (i << 2), 3) - 1 : 0);
                float current = sample.secondary / unit - i;
                if (current < 1 && sample.secondaryPreview > 0)
                    NutritionIcons.outline(left, iconY, water, current + sample.secondaryPreview / unit,
                            multiplyAlpha(sample.secondaryColor, alpha));
                NutritionIcons.outline(left, iconY, water, current, sample.secondaryColor);
                NutritionIcons.outline(x + i * 8, iconY, water, sample.depletion / unit - i, sample.depletionColor);
            }
        } finally {
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.bindTexture(texture);
            if (blend) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
        }
    }

    private float animated(String id, float target) {
        AnimatedValue value = animation.get(id);
        long now = System.nanoTime();
        if (value == null || !HudBarsConfig.smoothValues) {
            animation.put(id, new AnimatedValue(target, now));
            return target;
        }
        float seconds = Math.min((now - value.nanos) / 1_000_000_000.0F, 0.1F);
        float factor = 1.0F - (float) Math.exp(-12.0F * seconds);
        value.value = MathUtil.lerp(value.value, target, factor);
        if (Math.abs(value.value - target) < 0.01F) value.value = target;
        value.nanos = now;
        return value.value;
    }

    private static void drawText(String text, int x, int y) {
        if (text == null || text.isEmpty()) return;
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        float scale = Math.max(0.5F, Math.min(1.25F, HudBarsConfig.textScale / 100.0F));
        float textX = "classic".equals(HudBarsConfig.textPosition)
                ? x + 9.0F
                : x + (HudBarsConfig.width - font.getStringWidth(text) * scale) * 0.5F;
        float textY = y + (HudBarsConfig.height - font.FONT_HEIGHT * scale) * 0.5F;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(textX, textY, 0.0F);
            GlStateManager.scale(scale, scale, 1.0F);
            font.drawString(text, 0, 0, 0xFFFFFFFF, true);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    private static void rounded(float left, float top, float right, float bottom, float requestedRadius, int color) {
        if (right <= left || bottom <= top) return;
        polygon(contour(left, top, right, bottom, requestedRadius), color);
    }

    private static List<Point> contour(float left, float top, float right, float bottom, float requestedRadius) {
        float radius = Math.max(0.01F, Math.min(requestedRadius,
                Math.min((right - left) * 0.5F, (bottom - top) * 0.5F)));
        List<Point> points = new ArrayList<>(24);
        corner(points, right - radius, top + radius, radius, -90, 0);
        corner(points, right - radius, bottom - radius, radius, 0, 90);
        corner(points, left + radius, bottom - radius, radius, 90, 180);
        corner(points, left + radius, top + radius, radius, 180, 270);
        return points;
    }

    private static void polygon(List<Point> points, int color) {
        if (points.size() < 3) return;
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();
        buffer.begin(GL11.GL_TRIANGLE_FAN, DefaultVertexFormats.POSITION_COLOR);
        for (Point point : points) vertex(buffer, point.x, point.y, color);
        tessellator.draw();
    }

    private static void quad(float left, float top, float right, float bottom, int color) {
        if (right <= left || bottom <= top) return;
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        vertex(buffer, left, top, color); vertex(buffer, left, bottom, color);
        vertex(buffer, right, bottom, color); vertex(buffer, right, top, color);
        tessellator.draw();
    }

    private static void corner(List<Point> out, float x, float y, float radius, int from, int to) {
        int segments = 5;
        for (int i = 0; i <= segments; i++) {
            double angle = Math.toRadians(MathUtil.lerp(from, to, i / (float) segments));
            out.add(new Point(x + (float) Math.cos(angle) * radius, y + (float) Math.sin(angle) * radius));
        }
    }

    private static void vertex(BufferBuilder buffer, float x, float y, int color) {
        buffer.pos(x, y, Z).color(Color.red(color), Color.green(color), Color.blue(color), Color.alpha(color)).endVertex();
    }

    private static float clamp(float value) { return Math.max(0.0F, Math.min(1.0F, value)); }

    private static final class AnimatedValue {
        private float value;
        private long nanos;
        private AnimatedValue(float value, long nanos) { this.value = value; this.nanos = nanos; }
    }

    private static final class Point {
        private final float x, y;
        private Point(float x, float y) { this.x = x; this.y = y; }
    }
}
