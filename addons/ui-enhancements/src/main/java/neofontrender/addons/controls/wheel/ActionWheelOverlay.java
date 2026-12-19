package neofontrender.addons.controls.wheel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import neofontrender.addons.api.input.ControlsControllerExtension;
import neofontrender.addons.api.input.ControlsControllerExtensions;
import neofontrender.addons.api.wheel.ActionWheelAction;
import neofontrender.addons.api.wheel.ActionWheelActionRegistry;
import neofontrender.addons.controls.ControlsConfig;
import neofontrender.addons.controls.ControlsModel;
import neofontrender.addons.tooltips.AddonI18n;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * In-game radial action wheel overlay supporting both keyboard+mouse pointer deflection
 * and controller stick selection via ControlsControllerExtension.
 */
public final class ActionWheelOverlay {
    public static final ActionWheelOverlay INSTANCE = new ActionWheelOverlay();

    private static final float OUTER_RADIUS = 92.0F;
    private static final float INNER_RADIUS = 32.0F;
    private static final float POINTER_CLAMP = 86.0F;
    private static final float MOUSE_DEADZONE = 16.0F;
    private static final float STICK_DEADZONE = 0.35F;
    private static final float SECTOR_GAP_PX = 2.6F;
    private static final long OPEN_ANIM_MS = 140L;
    private static final int MAX_SECTORS = 12;
    private static final String CTRL_CONFIRM = "neofontrender_ui_enhancements_controller:button/south";
    private static final String CTRL_CANCEL = "neofontrender_ui_enhancements_controller:button/east";

    private final Map<String, Boolean> previousTriggerDown = new HashMap<>();
    private final float[] stickScratch = new float[2];
    private final float[] sectorHover = new float[MAX_SECTORS];
    private final Deque<ActionWheelProfile> wheelStack = new ArrayDeque<>();
    private static final Map<String, ItemStack> ICON_CACHE = new HashMap<>();

    @Nullable
    private ActionWheelProfile rootProfile;
    @Nullable
    private ActionWheelProfile activeProfile;
    private boolean openedByController;
    private boolean inSubWheelToggle;
    private boolean previousConfirmDown;
    private boolean previousCancelDown;
    private long openedAtMs;
    private long lastFrameNanos;
    private float pointerX;
    private float pointerY;
    private float renderPtrX;
    private float renderPtrY;
    private float pointerActiveBlend;
    private int hoveredSector = -1;

    private ActionWheelOverlay() {}

    public boolean isWheelOpen() {
        return activeProfile != null;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!ControlsConfig.wheelEnabled || mc == null || mc.player == null || mc.world == null
                || mc.currentScreen != null) {
            closeWheel(false);
            previousTriggerDown.clear();
            return;
        }

        ControlsControllerExtension controller = ControlsControllerExtensions.current();
        for (ActionWheelProfile profile : ActionWheelConfig.profiles()) {
            boolean kbDown = isKeyboardTriggerDown(profile);
            boolean ctrlDown = controller != null
                    && profile.controllerControlId != null
                    && !profile.controllerControlId.isEmpty()
                    && controller.isControlDown(profile.controllerControlId, profile.controllerAxisDirection);
            boolean down = kbDown || ctrlDown;
            boolean wasDown = previousTriggerDown.getOrDefault(profile.id, false);
            previousTriggerDown.put(profile.id, down);

            if (activeProfile == null) {
                if (down && !wasDown) {
                    openWheel(profile, ctrlDown && !kbDown);
                    break;
                }
            } else if (rootProfile == profile && !inSubWheelToggle) {
                if (profile.triggerMode == ActionWheelProfile.TriggerMode.HOLD_RELEASE) {
                    if (!down) {
                        activateOrClose();
                        break;
                    }
                } else {
                    if (down && !wasDown) {
                        closeWheel(false);
                        break;
                    }
                }
            }
        }

        if (activeProfile != null) {
            if (Keyboard.isKeyDown(Keyboard.KEY_ESCAPE)) {
                closeWheel(false);
                return;
            }
            boolean interactiveMode = inSubWheelToggle
                    || activeProfile.triggerMode == ActionWheelProfile.TriggerMode.TOGGLE_CLICK;
            if (interactiveMode && controller != null) {
                boolean confirmDown = controller.isControlDown(CTRL_CONFIRM, 0);
                boolean cancelDown = controller.isControlDown(CTRL_CANCEL, 0);
                boolean confirmEdge = confirmDown && !previousConfirmDown;
                boolean cancelEdge = cancelDown && !previousCancelDown;
                previousConfirmDown = confirmDown;
                previousCancelDown = cancelDown;
                if (confirmEdge) {
                    activateOrClose();
                    return;
                }
                if (cancelEdge) {
                    navigateBackOrClose();
                    return;
                }
            }
            updateSelection(controller);
        }
    }

    /** Feeds mouse look deltas captured by EntityRenderer into wheel selection without turning the camera. */
    public void consumeMouseDelta(int dx, int dy) {
        if (activeProfile == null || (dx == 0 && dy == 0)) return;
        pointerX += dx * 0.45F;
        pointerY -= dy * 0.45F;
        float dist = (float) Math.hypot(pointerX, pointerY);
        if (dist > POINTER_CLAMP) {
            pointerX = pointerX / dist * POINTER_CLAMP;
            pointerY = pointerY / dist * POINTER_CLAMP;
        }
        openedByController = false;
    }

    @SubscribeEvent
    public void onMouseEvent(MouseEvent event) {
        if (activeProfile == null) return;
        boolean interactiveMode = inSubWheelToggle
                || activeProfile.triggerMode == ActionWheelProfile.TriggerMode.TOGGLE_CLICK;
        if (interactiveMode && event.isButtonstate()) {
            if (event.getButton() == 0) {
                activateOrClose();
                event.setCanceled(true);
            } else if (event.getButton() == 1) {
                navigateBackOrClose();
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL || activeProfile == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.currentScreen != null) return;

        ScaledResolution res = event.getResolution();
        float cx = res.getScaledWidth() * 0.5F;
        float cy = res.getScaledHeight() * 0.5F;
        long nowNanos = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016F : Math.min(0.05F, Math.max(0.001F, (nowNanos - lastFrameNanos) * 1.0e-9F));
        lastFrameNanos = nowNanos;

        float hoverLerp = 1.0F - (float) Math.exp(-dt * 18.0F);
        float ptrLerp = 1.0F - (float) Math.exp(-dt * 30.0F);
        int count = Math.min(MAX_SECTORS, Math.max(1, activeProfile.slotCount));
        for (int i = 0; i < count; i++) {
            float target = (i == hoveredSector) ? 1.0F : 0.0F;
            sectorHover[i] += (target - sectorHover[i]) * hoverLerp;
            if (Math.abs(target - sectorHover[i]) < 0.002F) {
                sectorHover[i] = target;
            }
        }
        renderPtrX += (pointerX - renderPtrX) * ptrLerp;
        renderPtrY += (pointerY - renderPtrY) * ptrLerp;
        float activeTarget = hoveredSector >= 0 ? 1.0F : 0.0F;
        pointerActiveBlend += (activeTarget - pointerActiveBlend) * hoverLerp;

        float progress = Math.min(1.0F, (System.currentTimeMillis() - openedAtMs) / (float) OPEN_ANIM_MS);
        float ease = 1.0F - (1.0F - progress) * (1.0F - progress) * (1.0F - progress);
        float scale = 0.84F + 0.16F * ease;

        drawWheel(mc, activeProfile, cx, cy, OUTER_RADIUS * scale, INNER_RADIUS * scale,
                hoveredSector, sectorHover, ease, true,
                renderPtrX * scale, renderPtrY * scale, pointerActiveBlend, !wheelStack.isEmpty());
    }

    private void resetAnimState() {
        this.lastFrameNanos = System.nanoTime();
        this.pointerX = 0.0F;
        this.pointerY = 0.0F;
        this.renderPtrX = 0.0F;
        this.renderPtrY = 0.0F;
        this.pointerActiveBlend = 0.0F;
        this.hoveredSector = -1;
        Arrays.fill(this.sectorHover, 0.0F);
    }

    private void openWheel(ActionWheelProfile profile, boolean byController) {
        profile.ensureSlotCount();
        this.wheelStack.clear();
        this.rootProfile = profile;
        this.activeProfile = profile;
        this.openedByController = byController;
        this.inSubWheelToggle = false;
        ControlsControllerExtension ctrl = ControlsControllerExtensions.current();
        this.previousConfirmDown = ctrl != null && ctrl.isControlDown(CTRL_CONFIRM, 0);
        this.previousCancelDown = ctrl != null && ctrl.isControlDown(CTRL_CANCEL, 0);
        this.openedAtMs = System.currentTimeMillis();
        resetAnimState();
    }

    private void activateOrClose() {
        if (activeProfile == null) return;
        if (hoveredSector >= 0 && hoveredSector < activeProfile.slotCount) {
            ActionWheelSlot slot = activeProfile.slotAt(hoveredSector);
            if (slot.type == ActionWheelSlot.ActionType.SUB_WHEEL) {
                ActionWheelProfile next = ActionWheelConfig.findById(slot.target);
                if (next != null && next != activeProfile) {
                    next.ensureSlotCount();
                    wheelStack.push(activeProfile);
                    activeProfile = next;
                    inSubWheelToggle = true;
                    openedAtMs = System.currentTimeMillis();
                    resetAnimState();
                    return;
                }
            }
            closeWheel(true);
            return;
        }
        navigateBackOrClose();
    }

    private void navigateBackOrClose() {
        if (!wheelStack.isEmpty()) {
            activeProfile = wheelStack.pop();
            openedAtMs = System.currentTimeMillis();
            resetAnimState();
            return;
        }
        closeWheel(false);
    }

    private void closeWheel(boolean executeSelected) {
        ActionWheelProfile closing = this.activeProfile;
        int sector = this.hoveredSector;
        this.wheelStack.clear();
        this.rootProfile = null;
        this.activeProfile = null;
        this.inSubWheelToggle = false;
        resetAnimState();
        if (executeSelected && closing != null && sector >= 0 && sector < closing.slotCount) {
            ActionWheelExecutor.INSTANCE.execute(closing.slotAt(sector));
        }
    }

    private void updateSelection(@Nullable ControlsControllerExtension controller) {
        if (activeProfile == null) return;
        if (controller != null && controller.readWheelStick(stickScratch)) {
            openedByController = true;
            pointerX = stickScratch[0] * POINTER_CLAMP;
            pointerY = stickScratch[1] * POINTER_CLAMP;
            hoveredSector = ActionWheelConfig.resolveSector(
                    stickScratch[0], stickScratch[1], STICK_DEADZONE, activeProfile.slotCount);
        } else if (openedByController) {
            pointerX *= 0.65F;
            pointerY *= 0.65F;
            hoveredSector = -1;
        } else {
            hoveredSector = ActionWheelConfig.resolveSector(
                    pointerX, pointerY, MOUSE_DEADZONE, activeProfile.slotCount);
        }
    }

    private static boolean isKeyboardTriggerDown(ActionWheelProfile profile) {
        int code = profile.triggerKeyCode;
        if (code == 0) return false;
        boolean keyDown = code < 0 ? Mouse.isButtonDown(code + 100) : Keyboard.isKeyDown(code);
        if (!keyDown) return false;
        if (profile.triggerModifier == null || "NONE".equalsIgnoreCase(profile.triggerModifier)) {
            return true;
        }
        switch (profile.triggerModifier.toUpperCase(Locale.ROOT)) {
            case "SHIFT":
                return Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
            case "CONTROL":
                return Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
            case "ALT":
                return Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
            default:
                return true;
        }
    }

    /** Shared radial wheel renderer used by both the live HUD overlay and the Tab 3 editor preview. */
    public static void drawWheel(Minecraft mc, ActionWheelProfile profile,
                                 float cx, float cy, float outerR, float innerR,
                                 int selectedSector, float alpha,
                                 boolean showPointer, float ptrX, float ptrY) {
        drawWheel(mc, profile, cx, cy, outerR, innerR, selectedSector, null, alpha,
                showPointer, ptrX, ptrY, selectedSector >= 0 ? 1.0F : 0.0F, false);
    }

    public static void drawWheel(Minecraft mc, ActionWheelProfile profile,
                                 float cx, float cy, float outerR, float innerR,
                                 int selectedSector, @Nullable float[] hoverWeights, float alpha,
                                 boolean showPointer, float ptrX, float ptrY,
                                 float pointerActive, boolean hasParentWheel) {
        profile.ensureSlotCount();
        int count = profile.slotCount;
        double span = (Math.PI * 2.0) / count;
        double halfSpan = span * 0.5;
        float halfGapPx = SECTOR_GAP_PX * 0.5F;

        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.disableTexture2D();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.disableAlpha();

        // Draw each ring sector with constant-width parallel gaps and smooth hover transitions
        for (int i = 0; i < count; i++) {
            ActionWheelSlot slot = profile.slotAt(i);
            float hover = (hoverWeights != null && i < hoverWeights.length)
                    ? hoverWeights[i]
                    : (i == selectedSector ? 1.0F : 0.0F);
            float rOut = outerR + 6.5F * hover;
            float rIn = innerR;
            double edgeStart = -Math.PI * 0.5 + i * span - halfSpan;
            double edgeEnd = -Math.PI * 0.5 + i * span + halfSpan;

            int baseRgb = slot.isEmpty() ? 0x121212 : 0x1C1C1E;
            int activeRgb = slot.isEmpty() ? 0x2C2C2E : lerpRgb(0x1C1C1E, slot.accentColor, 0.72F);
            int rgb = lerpRgb(baseRgb, activeRgb, hover);
            float baseAlpha = slot.isEmpty() ? 0.56F : 0.78F;
            float sectorAlpha = (baseAlpha + (0.90F - baseAlpha) * hover) * alpha;
            fillParallelRingSector(cx, cy, rIn, rOut, edgeStart, edgeEnd, halfGapPx, rgb, sectorAlpha);

            // Outer accent strip on populated sectors (thickens and brightens smoothly on hover)
            if (!slot.isEmpty()) {
                float stripW = 2.6F + 1.4F * hover;
                fillParallelRingSector(cx, cy, rOut - stripW, rOut, edgeStart, edgeEnd, halfGapPx,
                        slot.accentColor, (0.62F + 0.38F * hover) * alpha);
            }
        }

        // Center hub disc spaced by the same constant gap width as the sector dividers
        float hubR = Math.max(8.0F, innerR - SECTOR_GAP_PX);
        fillCircle(cx, cy, hubR, 0x121214, 0.88F * alpha);
        int hubAccent = (selectedSector >= 0 && selectedSector < count)
                ? profile.slotAt(selectedSector).accentColor
                : 0xFFFFFF;
        drawRingOutline(cx, cy, hubR - 1.0F, hubR,
                lerpRgb(0xFFFFFF, hubAccent, pointerActive),
                (0.14F + 0.34F * pointerActive) * alpha);

        // Subtle directional arc on the hub rim pointing toward the cursor
        if (showPointer) {
            float ptrDist = (float) Math.hypot(ptrX, ptrY);
            if (ptrDist > 4.0F) {
                double ptrAngle = Math.atan2(ptrY, ptrX);
                float dirAlpha = Math.min(1.0F, (ptrDist - 4.0F) / 16.0F) * (0.45F + 0.45F * pointerActive) * alpha;
                fillArcRing(cx, cy, hubR - 2.2F, hubR + 0.2F, ptrAngle - 0.32, ptrAngle + 0.32,
                        lerpRgb(0xFFFFFF, hubAccent, pointerActive), dirAlpha);
            }
        }

        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();

        // Draw sector icons and labels
        for (int i = 0; i < count; i++) {
            ActionWheelSlot slot = profile.slotAt(i);
            float hover = (hoverWeights != null && i < hoverWeights.length)
                    ? hoverWeights[i]
                    : (i == selectedSector ? 1.0F : 0.0F);
            float labelR = (innerR + outerR) * 0.52F + 2.5F * hover;
            double mid = -Math.PI * 0.5 + i * span;
            float lx = cx + (float) Math.cos(mid) * labelR;
            float ly = cy + (float) Math.sin(mid) * labelR;
            ItemStack iconStack = resolveIconStack(slot.iconItem);
            String label = resolveSlotDisplayLabel(slot, i);
            if (slot.type == ActionWheelSlot.ActionType.SUB_WHEEL) {
                label = label + " ›";
            }
            int maxW = Math.max(36, (int) (outerR * 0.72F));
            String trimmed = mc.fontRenderer.trimStringToWidth(label, maxW);
            int tw = mc.fontRenderer.getStringWidth(trimmed);
            int baseText = slot.isEmpty() ? 0x707070 : 0xDCDCE0;
            int textColor = 0xFF000000 | lerpRgb(baseText, 0xFFFFFF, hover);
            if (!iconStack.isEmpty()) {
                RenderHelper.enableGUIStandardItemLighting();
                GlStateManager.enableDepth();
                mc.getRenderItem().renderItemAndEffectIntoGUI(iconStack,
                        Math.round(lx - 8.0F), Math.round(ly - 11.0F));
                GlStateManager.disableDepth();
                RenderHelper.disableStandardItemLighting();
                mc.fontRenderer.drawStringWithShadow(trimmed,
                        lx - tw * 0.5F, ly + 6.0F, textColor);
            } else {
                mc.fontRenderer.drawStringWithShadow(trimmed,
                        lx - tw * 0.5F, ly - mc.fontRenderer.FONT_HEIGHT * 0.5F, textColor);
            }
        }

        // Center hub title
        String centerText = selectedSector >= 0 && selectedSector < count
                ? resolveSlotDisplayLabel(profile.slotAt(selectedSector), selectedSector)
                : AddonI18n.tr(hasParentWheel
                        ? "neofontrender_ui_enhancements.controls.wheel_back"
                        : "neofontrender_ui_enhancements.controls.wheel_cancel");
        String trimmedCenter = mc.fontRenderer.trimStringToWidth(centerText, (int) (innerR * 1.85F));
        int cw = mc.fontRenderer.getStringWidth(trimmedCenter);
        mc.fontRenderer.drawStringWithShadow(trimmedCenter,
                cx - cw * 0.5F, cy - mc.fontRenderer.FONT_HEIGHT * 0.5F,
                selectedSector >= 0 ? 0xFFF8FAFC : 0xFFA3A3A3);

        // Apple-style translucent circular cursor drawn on top of sectors and labels
        if (showPointer) {
            GlStateManager.enableBlend();
            GlStateManager.disableTexture2D();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.disableAlpha();
            drawCircularPointer(cx + ptrX, cy + ptrY, pointerActive, hubAccent, alpha);
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
        }

        GlStateManager.popMatrix();
    }

    public static ItemStack resolveIconStack(@Nullable String itemId) {
        if (itemId == null) return ItemStack.EMPTY;
        String key = itemId.trim();
        if (key.isEmpty()) return ItemStack.EMPTY;
        ItemStack cached = ICON_CACHE.get(key);
        if (cached != null) return cached;
        ItemStack parsed = parseItemStack(key);
        if (ICON_CACHE.size() > 256) ICON_CACHE.clear();
        ICON_CACHE.put(key, parsed);
        return parsed;
    }

    private static ItemStack parseItemStack(String raw) {
        String idPart = raw;
        int meta = 0;
        int at = raw.lastIndexOf('@');
        if (at > 0 && at < raw.length() - 1) {
            idPart = raw.substring(0, at).trim();
            try {
                meta = Math.max(0, Integer.parseInt(raw.substring(at + 1).trim()));
            } catch (NumberFormatException ignored) {
                meta = 0;
            }
        }
        try {
            Item item = Item.REGISTRY.getObject(new ResourceLocation(idPart));
            return item == null ? ItemStack.EMPTY : new ItemStack(item, 1, meta);
        } catch (RuntimeException ignored) {
            return ItemStack.EMPTY;
        }
    }

    public static String resolveSlotDisplayLabel(ActionWheelSlot slot, int index) {
        if (slot == null || slot.isEmpty()) {
            return "#" + (index + 1);
        }
        if (slot.label != null && !slot.label.trim().isEmpty()) {
            return slot.label.trim();
        }
        if (slot.type == ActionWheelSlot.ActionType.KEY_BINDING) {
            return ControlsModel.translate(slot.target);
        }
        if (slot.type == ActionWheelSlot.ActionType.SUB_WHEEL) {
            ActionWheelProfile sub = ActionWheelConfig.findById(slot.target);
            return sub == null ? slot.target : sub.name;
        }
        if (slot.type == ActionWheelSlot.ActionType.ACTION) {
            ActionWheelAction action = ActionWheelActionRegistry.find(slot.target);
            return action == null ? slot.target : action.displayName();
        }
        return slot.target;
    }

    /**
     * Renders a ring sector whose radial borders are offset by a constant pixel distance
     * {@code halfGapPx} from the dividing rays, producing parallel equal-width gaps from inner to outer radius.
     */
    private static void fillParallelRingSector(float cx, float cy, float innerR, float outerR,
                                               double edgeStart, double edgeEnd, float halfGapPx,
                                               int rgb, float alpha) {
        if (outerR <= innerR || alpha <= 0.002F) return;
        double inOffset = Math.asin(Math.min(0.95, halfGapPx / Math.max(1.0F, innerR)));
        double outOffset = Math.asin(Math.min(0.95, halfGapPx / Math.max(1.0F, outerR)));
        double inStart = edgeStart + inOffset;
        double inEnd = edgeEnd - inOffset;
        double outStart = edgeStart + outOffset;
        double outEnd = edgeEnd - outOffset;
        if (inEnd <= inStart) {
            double mid = (edgeStart + edgeEnd) * 0.5;
            inStart = mid;
            inEnd = mid;
        }
        if (outEnd <= outStart) {
            return;
        }
        int steps = Math.max(18, (int) Math.ceil((outEnd - outStart) * 36.0));
        float r = ((rgb >> 16) & 255) / 255.0F;
        float g = ((rgb >> 8) & 255) / 255.0F;
        float b = (rgb & 255) / 255.0F;
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_TRIANGLE_STRIP, DefaultVertexFormats.POSITION_COLOR);
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            double outAngle = outStart + (outEnd - outStart) * t;
            double inAngle = inStart + (inEnd - inStart) * t;
            buf.pos(cx + Math.cos(outAngle) * outerR, cy + Math.sin(outAngle) * outerR, 0)
                    .color(r, g, b, alpha).endVertex();
            buf.pos(cx + Math.cos(inAngle) * innerR, cy + Math.sin(inAngle) * innerR, 0)
                    .color(r, g, b, alpha).endVertex();
        }
        tess.draw();
    }

    private static void fillArcRing(float cx, float cy, float innerR, float outerR,
                                    double startRad, double endRad, int rgb, float alpha) {
        if (endRad <= startRad || outerR <= innerR || alpha <= 0.002F) return;
        int steps = Math.max(10, (int) Math.ceil((endRad - startRad) * 28.0));
        float r = ((rgb >> 16) & 255) / 255.0F;
        float g = ((rgb >> 8) & 255) / 255.0F;
        float b = (rgb & 255) / 255.0F;
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_TRIANGLE_STRIP, DefaultVertexFormats.POSITION_COLOR);
        for (int i = 0; i <= steps; i++) {
            double angle = startRad + (endRad - startRad) * (i / (double) steps);
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            buf.pos(cx + cos * outerR, cy + sin * outerR, 0).color(r, g, b, alpha).endVertex();
            buf.pos(cx + cos * innerR, cy + sin * innerR, 0).color(r, g, b, alpha).endVertex();
        }
        tess.draw();
    }

    private static void drawRingOutline(float cx, float cy, float innerR, float outerR, int rgb, float alpha) {
        fillArcRing(cx, cy, innerR, outerR, 0.0, Math.PI * 2.0, rgb, alpha);
    }

    /** Apple iPadOS/visionOS-inspired translucent circular cursor with contrast halo and accent tint. */
    private static void drawCircularPointer(float x, float y, float activeBlend, int accentRgb, float alpha) {
        float radius = 6.2F + 1.3F * activeBlend;
        int tintRgb = lerpRgb(0xFFFFFF, accentRgb, 0.35F * activeBlend);
        int rimRgb = lerpRgb(0xFFFFFF, accentRgb, 0.55F * activeBlend);
        // Soft dark contrast halo for readability over bright blocks/sky
        fillCircle(x, y, radius + 1.4F, 0x000000, 0.26F * alpha);
        // Translucent frosted disc
        fillCircle(x, y, radius, tintRgb, (0.30F + 0.12F * activeBlend) * alpha);
        // Crisp luminous outer rim
        drawRingOutline(x, y, radius - 1.0F, radius, rimRgb, (0.72F + 0.22F * activeBlend) * alpha);
        // Fine center precision dot
        fillCircle(x, y, 1.5F, 0xFFFFFF, 0.90F * alpha);
    }

    private static int lerpRgb(int from, int to, float t) {
        float clamped = Math.max(0.0F, Math.min(1.0F, t));
        int r1 = (from >> 16) & 255;
        int g1 = (from >> 8) & 255;
        int b1 = from & 255;
        int r2 = (to >> 16) & 255;
        int g2 = (to >> 8) & 255;
        int b2 = to & 255;
        int r = Math.round(r1 + (r2 - r1) * clamped);
        int g = Math.round(g1 + (g2 - g1) * clamped);
        int b = Math.round(b1 + (b2 - b1) * clamped);
        return (r << 16) | (g << 8) | b;
    }

    private static void fillCircle(float cx, float cy, float radius, int rgb, float alpha) {
        int steps = 36;
        float r = ((rgb >> 16) & 255) / 255.0F;
        float g = ((rgb >> 8) & 255) / 255.0F;
        float b = (rgb & 255) / 255.0F;
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_TRIANGLE_FAN, DefaultVertexFormats.POSITION_COLOR);
        buf.pos(cx, cy, 0).color(r, g, b, alpha).endVertex();
        for (int i = 0; i <= steps; i++) {
            double angle = (Math.PI * 2.0) * i / steps;
            buf.pos(cx + Math.cos(angle) * radius, cy + Math.sin(angle) * radius, 0)
                    .color(r, g, b, alpha).endVertex();
        }
        tess.draw();
    }
}
