package neofontrender.addons.effects;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import neofontrender.addons.ui.NfrUiEnhancements;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/** Opt-in, read-only trace of the frames surrounding a container-screen replacement. */
final class ScreenEffectsGlTrace {
    private static final String PROPERTY = "uie.screenEffects.glTrace";
    static final ScreenEffectsGlTrace INSTANCE = Boolean.getBoolean(PROPERTY) ? new ScreenEffectsGlTrace() : null;

    private final String screenFilter = System.getProperty(PROPERTY + ".screen", "onlycrates").toLowerCase(Locale.ROOT);
    private final ByteBuffer pixel = Boolean.getBoolean(PROPERTY + ".pixels")
            ? BufferUtils.createByteBuffer(4) : null;
    private final ByteBuffer colorMask = BufferUtils.createByteBuffer(4);
    private final IntBuffer vector = BufferUtils.createIntBuffer(4);
    private long frame;
    private int remainingFrames;
    private boolean inRenderTick;

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void screenChanged(GuiOpenEvent event) {
        GuiScreen from = Minecraft.getMinecraft().currentScreen;
        GuiScreen to = event.getGui();
        if (!matches(from) && !matches(to)) return;
        remainingFrames = 4;
        NfrUiEnhancements.LOGGER.info("[ScreenEffects GL trace] frame={} screenChange from={} to={} cancelled={}",
                frame, screenName(from), screenName(to), event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void renderStart(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        frame++;
        inRenderTick = true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void renderEnd(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        snapshot("render.end", "");
        inRenderTick = false;
        if (remainingFrames > 0) remainingFrames--;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void beforeHud(RenderGameOverlayEvent.Pre event) {
        if (event.getType() == RenderGameOverlayEvent.ElementType.ALL) {
            snapshot("hud.pre", "cancelled=" + event.isCanceled());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void afterHud(RenderGameOverlayEvent.Post event) {
        if (event.getType() == RenderGameOverlayEvent.ElementType.ALL) snapshot("hud.post", "");
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void beforeScreen(GuiScreenEvent.DrawScreenEvent.Pre event) {
        snapshot("screen.pre", "cancelled=" + event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void afterScreen(GuiScreenEvent.DrawScreenEvent.Post event) {
        snapshot("screen.post", "");
    }

    boolean capturing() {
        return inRenderTick && remainingFrames > 0;
    }

    void snapshot(String stage, String detail) {
        if (!capturing()) return;

        Minecraft mc = Minecraft.getMinecraft();
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int main = mc.getFramebuffer().framebufferObject;
        GL11.glGetInteger(GL11.GL_VIEWPORT, vector);
        int x = vector.get(0), y = vector.get(1), w = vector.get(2), h = vector.get(3);
        String viewport = x + "," + y + "," + w + "," + h;
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (scissor) GL11.glGetInteger(GL11.GL_SCISSOR_BOX, vector);
        String scissorBox = scissor ? vector.get(0) + "," + vector.get(1) + ","
                + vector.get(2) + "," + vector.get(3) : "off";
        GL11.glGetBoolean(GL11.GL_COLOR_WRITEMASK, colorMask);
        String mask = "" + colorMask.get(0) + colorMask.get(1) + colorMask.get(2) + colorMask.get(3);
        int drawBuffer = GL11.glGetInteger(GL11.GL_DRAW_BUFFER);
        int readBuffer = GL11.glGetInteger(GL11.GL_READ_BUFFER);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        String rgbBlend = blend ? GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB) + ","
                + GL11.glGetInteger(GL14.GL_BLEND_DST_RGB) + ","
                + GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB) : "off";
        String samples = samplePixels(draw, read, main, drawBuffer, readBuffer, x, y, w, h);
        NfrUiEnhancements.LOGGER.info(
                "[ScreenEffects GL trace] frame={} stage={} screen={} {} fbo(draw/read/main)={}/{}/{} "
                        + "buffer(draw/read)={}/{} viewport={} program={} blend(src/dst/eq)={} "
                        + "depth(test/write/func)={}/{}/{} alphaTest={} stencil={} scissor={} mask={} texUnit={} srgb={} pixels={}",
                frame, stage, screenName(mc.currentScreen), detail, draw, read, main, drawBuffer, readBuffer,
                viewport, GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM), rgbBlend, GL11.glIsEnabled(GL11.GL_DEPTH_TEST),
                GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK), GL11.glGetInteger(GL11.GL_DEPTH_FUNC),
                GL11.glIsEnabled(GL11.GL_ALPHA_TEST), GL11.glIsEnabled(GL11.GL_STENCIL_TEST), scissorBox,
                mask, GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE), GL11.glIsEnabled(GL30.GL_FRAMEBUFFER_SRGB), samples);
    }

    private String samplePixels(int draw, int read, int main, int drawBuffer, int readBuffer,
                                int x, int y, int width, int height) {
        if (pixel == null) return "off";
        // Read the current draw target only if it is already readable without changing GL state.
        if (draw != read || (draw != main && draw != 0) || drawBuffer != readBuffer
                || readBuffer == GL11.GL_NONE || width < 4 || height < 4) return "target";
        if (GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING) != 0
                || GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS) != 0
                || GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS) != 0) return "pixelPack";
        return readRgb(x + width / 8, y + height / 4) + ","
                + readRgb(x + width / 8, y + height * 3 / 4) + ","
                + readRgb(x + width * 7 / 8, y + height / 4) + ","
                + readRgb(x + width * 7 / 8, y + height * 3 / 4);
    }

    private String readRgb(int x, int y) {
        pixel.clear();
        GL11.glReadPixels(x, y, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
        return String.format(Locale.ROOT, "%02x%02x%02x", pixel.get(0) & 255, pixel.get(1) & 255, pixel.get(2) & 255);
    }

    private boolean matches(GuiScreen screen) {
        return screen != null && screen.getClass().getName().toLowerCase(Locale.ROOT).contains(screenFilter);
    }

    private static String screenName(GuiScreen screen) {
        return screen == null ? "none" : screen.getClass().getName() + "@"
                + Integer.toHexString(System.identityHashCode(screen));
    }
}
