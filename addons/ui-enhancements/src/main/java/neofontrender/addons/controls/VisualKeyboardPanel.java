package neofontrender.addons.controls;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Platform;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.KeyModifier;
import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrTextButton;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Collapsible interactive ANSI 104-key + 5-button mouse visualization panel.
 * Supports modifier layer switching, conflict/bound color coding, hover tooltips,
 * click-to-filter/bind, and physical key press highlighting.
 */
final class VisualKeyboardPanel extends ParentWidget<VisualKeyboardPanel> implements ILayoutWidget {
    private static final int HEADER_H = 18;
    private static final int HEADER_GAP = 4;
    private static final int PAD = 4;
    private static final long PHYSICAL_HIGHLIGHT_MS = 2200L;

    private static final int COLOR_PANEL_BG = 0xB80B111A;
    private static final int COLOR_PANEL_BORDER = 0x88334155;

    private static final int COLOR_KEY_UNBOUND_BG = 0xD41B2432;
    private static final int COLOR_KEY_UNBOUND_BORDER = 0xFF334155;
    private static final int COLOR_KEY_BOUND_BG = 0xDC133852;
    private static final int COLOR_KEY_BOUND_BORDER = 0xFF38BDF8;
    private static final int COLOR_KEY_CONFLICT_BG = 0xE05E1924;
    private static final int COLOR_KEY_CONFLICT_BORDER = 0xFFEF4444;
    private static final int COLOR_KEY_SELECTED_BORDER = 0xFFFACC15;
    private static final int COLOR_KEY_PHYSICAL_BORDER = 0xFF4ADE80;
    private static final int COLOR_KEY_HOVER_OVERLAY = 0x2EFFFFFF;

    private final ControlsModel model;
    private final Supplier<KeyBinding> capturingBindingSupplier;
    private final BiConsumer<Integer, KeyModifier> onBindVirtualKey;
    private final Runnable onSelectionChanged;

    private final NfrTextButton modNoneBtn;
    private final NfrTextButton modCtrlBtn;
    private final NfrTextButton modShiftBtn;
    private final NfrTextButton modAltBtn;
    private final NfrTextButton unbindSelectedBtn;
    private final NfrTextButton clearSelectionBtn;
    private final KeyboardCanvas canvas;

    private KeyModifier activeModifier = KeyModifier.NONE;
    private int highlightedPhysicalKeyCode;
    private long physicalHighlightUntilMs;

    VisualKeyboardPanel(ControlsModel model,
                        Supplier<KeyBinding> capturingBindingSupplier,
                        BiConsumer<Integer, KeyModifier> onBindVirtualKey,
                        Runnable onSelectionChanged) {
        this.model = model;
        this.capturingBindingSupplier = capturingBindingSupplier;
        this.onBindVirtualKey = onBindVirtualKey;
        this.onSelectionChanged = onSelectionChanged;

        background(new Rectangle().color(COLOR_PANEL_BG));

        this.modNoneBtn = modifierButton(KeyModifier.NONE, "neofontrender_ui_enhancements.controls.visual.mod_none");
        this.modCtrlBtn = modifierButton(KeyModifier.CONTROL, "neofontrender_ui_enhancements.controls.visual.mod_ctrl");
        this.modShiftBtn = modifierButton(KeyModifier.SHIFT, "neofontrender_ui_enhancements.controls.visual.mod_shift");
        this.modAltBtn = modifierButton(KeyModifier.ALT, "neofontrender_ui_enhancements.controls.visual.mod_alt");

        this.unbindSelectedBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.visual.unbind_key"), true)
                .onMousePressed(button -> {
                    if (button != 0 || !model.hasVisualSelectedKey()) return false;
                    int removed = model.unbindKey(model.visualSelectedKeyCode(), model.visualSelectedModifier());
                    if (removed > 0) {
                        onSelectionChanged.run();
                    }
                    return true;
                });

        this.clearSelectionBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.visual.clear_selection"), true)
                .onMousePressed(button -> {
                    if (button != 0 || !model.hasVisualSelectedKey()) return false;
                    model.clearVisualSelectedKey();
                    onSelectionChanged.run();
                    return true;
                });

        this.canvas = new KeyboardCanvas();

        child(modNoneBtn);
        child(modCtrlBtn);
        child(modShiftBtn);
        child(modAltBtn);
        child(unbindSelectedBtn);
        child(clearSelectionBtn);
        child(canvas);
    }

    private NfrTextButton modifierButton(KeyModifier modifier, String langKey) {
        return new NfrTextButton(() -> {
            int count = model.bindingCountForModifier(modifier);
            String base = AddonI18n.tr(langKey);
            return count > 0 ? (base + " (" + count + ")") : base;
        }, true)
                .active(() -> activeModifier == modifier)
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    setActiveModifier(modifier);
                    return true;
                });
    }

    KeyModifier activeModifier() {
        return activeModifier;
    }

    void setActiveModifier(KeyModifier modifier) {
        KeyModifier next = modifier == null ? KeyModifier.NONE : modifier;
        if (this.activeModifier == next) return;
        this.activeModifier = next;
        if (model.hasVisualSelectedKey()) {
            model.setVisualSelectedKey(model.visualSelectedKeyCode(), next);
            onSelectionChanged.run();
        }
        if (isValid()) {
            layoutWidgets();
        }
    }

    void highlightKey(int keyCode, KeyModifier modifier) {
        if (keyCode == 0) return;
        this.activeModifier = modifier == null ? KeyModifier.NONE : modifier;
        this.highlightedPhysicalKeyCode = keyCode;
        this.physicalHighlightUntilMs = System.currentTimeMillis() + PHYSICAL_HIGHLIGHT_MS;
    }

    boolean onPhysicalKeyPressed(int keyCode, KeyModifier activeMod) {
        if (keyCode == 0 || keyCode == Keyboard.KEY_ESCAPE) return false;
        KeyModifier targetMod = KeyModifier.isKeyCodeModifier(keyCode)
                ? KeyModifier.NONE
                : (activeMod == null ? KeyModifier.NONE : activeMod);
        this.activeModifier = targetMod;
        this.highlightedPhysicalKeyCode = keyCode;
        this.physicalHighlightUntilMs = System.currentTimeMillis() + PHYSICAL_HIGHLIGHT_MS;
        model.setVisualSelectedKey(keyCode, targetMod);
        onSelectionChanged.run();
        if (isValid()) {
            layoutWidgets();
        }
        return true;
    }

    /**
     * Intercepts mouse clicks while a key binding capture is active so clicking a virtual key
     * or modifier toggle on this panel binds the clicked virtual key instead of raw mouse button 0.
     */
    boolean handleCapturedMouseClick(int mouseButton) {
        if (mouseButton != 0 || !isValid()) return false;
        int absX = getContext().getAbsMouseX();
        int absY = getContext().getAbsMouseY();
        if (isInside(modNoneBtn, absX, absY)) {
            setActiveModifier(KeyModifier.NONE);
            return true;
        }
        if (isInside(modCtrlBtn, absX, absY)) {
            setActiveModifier(KeyModifier.CONTROL);
            return true;
        }
        if (isInside(modShiftBtn, absX, absY)) {
            setActiveModifier(KeyModifier.SHIFT);
            return true;
        }
        if (isInside(modAltBtn, absX, absY)) {
            setActiveModifier(KeyModifier.ALT);
            return true;
        }
        if (isInside(canvas, absX, absY)) {
            int localX = absX - canvas.getArea().x;
            int localY = absY - canvas.getArea().y;
            VisualKeyboardLayout.KeyRect hit = canvas.hitTest(localX, localY);
            if (hit != null) {
                KeyModifier targetMod = KeyModifier.isKeyCodeModifier(hit.spec.keyCode)
                        ? KeyModifier.NONE
                        : activeModifier;
                highlightKey(hit.spec.keyCode, targetMod);
                onBindVirtualKey.accept(hit.spec.keyCode, targetMod);
                return true;
            }
            return true;
        }
        return false;
    }

    private static boolean isInside(Widget<?> widget, int absX, int absY) {
        if (!widget.isEnabled() || !widget.isValid()) return false;
        int x = widget.getArea().x;
        int y = widget.getArea().y;
        return absX >= x && absX < x + widget.getArea().w()
                && absY >= y && absY < y + widget.getArea().h();
    }

    int preferredHeight(int availableBodyHeight) {
        int maxAllowed = Math.max(96, availableBodyHeight - 106);
        int target = Math.max(108, Math.min(156, (int) (availableBodyHeight * 0.42F)));
        return Math.min(target, maxAllowed);
    }

    @Override
    public boolean layoutWidgets() {
        int w = Math.max(0, getArea().w());
        int h = Math.max(0, getArea().h());
        int innerW = Math.max(0, w - PAD * 2);

        int modW = Math.max(46, Math.min(68, innerW / 9));
        int x = PAD;
        NfrLayout.place(modNoneBtn, x, PAD, modW, HEADER_H);
        x += modW + 3;
        NfrLayout.place(modCtrlBtn, x, PAD, modW, HEADER_H);
        x += modW + 3;
        NfrLayout.place(modShiftBtn, x, PAD, modW, HEADER_H);
        x += modW + 3;
        NfrLayout.place(modAltBtn, x, PAD, modW, HEADER_H);

        boolean hasSelection = model.hasVisualSelectedKey();
        boolean hasBindingsOnSelection = hasSelection
                && !model.bindingsForKey(model.visualSelectedKeyCode(), model.visualSelectedModifier()).isEmpty();
        clearSelectionBtn.setEnabled(hasSelection);
        unbindSelectedBtn.setEnabled(hasBindingsOnSelection);

        int rightX = w - PAD;
        if (hasSelection) {
            int clearW = 62;
            rightX -= clearW;
            NfrLayout.place(clearSelectionBtn, rightX, PAD, clearW, HEADER_H);
            rightX -= 4;
        } else {
            NfrLayout.place(clearSelectionBtn, 0, 0, 0, 0);
        }
        if (hasBindingsOnSelection) {
            int unbindW = 62;
            rightX -= unbindW;
            NfrLayout.place(unbindSelectedBtn, rightX, PAD, unbindW, HEADER_H);
        } else {
            NfrLayout.place(unbindSelectedBtn, 0, 0, 0, 0);
        }

        int canvasY = PAD + HEADER_H + HEADER_GAP;
        int canvasH = Math.max(0, h - canvasY - PAD);
        NfrLayout.place(canvas, PAD, canvasY, innerW, canvasH);
        return true;
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        int w = getArea().w();
        int h = getArea().h();
        drawBorder(0, 0, w, h, COLOR_PANEL_BORDER);
        drawHeaderStatus(w);
        super.draw(context, widgetTheme);
    }

    private void drawHeaderStatus(int width) {
        int leftEdge = modAltBtn.getArea().rx + modAltBtn.getArea().w() + 8;
        int rightEdge = width - PAD;
        if (unbindSelectedBtn.isEnabled()) {
            rightEdge = unbindSelectedBtn.getArea().rx - 8;
        } else if (clearSelectionBtn.isEnabled()) {
            rightEdge = clearSelectionBtn.getArea().rx - 8;
        }
        int availW = rightEdge - leftEdge;
        if (availW < 30) return;

        Platform.setupDrawFont();
        Minecraft mc = Minecraft.getMinecraft();
        KeyBinding capturing = capturingBindingSupplier.get();
        String text;
        int color;
        if (capturing != null) {
            String actionName = ControlsModel.translate(capturing.getKeyDescription());
            text = AddonI18n.tr("neofontrender_ui_enhancements.controls.visual.capturing", actionName);
            color = 0xFFFDE047;
        } else if (model.hasVisualSelectedKey()) {
            String keyLabel = ControlsKeyboardTab.formatKeyCombo(
                    model.visualSelectedKeyCode(), model.visualSelectedModifier());
            int count = model.bindingsForKey(model.visualSelectedKeyCode(), model.visualSelectedModifier()).size();
            text = AddonI18n.tr("neofontrender_ui_enhancements.controls.visual.selected_summary", keyLabel, count);
            color = count > 1 ? 0xFFFCA5A5 : 0xFFBAE6FD;
        } else {
            text = AddonI18n.tr("neofontrender_ui_enhancements.controls.visual.hint");
            color = 0xFF94A3B8;
        }
        String trimmed = mc.fontRenderer.trimStringToWidth(text, availW);
        int textY = PAD + Math.max(0, (HEADER_H - mc.fontRenderer.FONT_HEIGHT) / 2);
        mc.fontRenderer.drawStringWithShadow(trimmed, leftEdge, textY, color);
    }

    private static void drawBorder(int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0) return;
        Gui.drawRect(x, y, x + w, y + 1, color);
        Gui.drawRect(x, y + h - 1, x + w, y + h, color);
        Gui.drawRect(x, y, x + 1, y + h, color);
        Gui.drawRect(x + w - 1, y, x + w, y + h, color);
    }

    private final class KeyboardCanvas extends Widget<KeyboardCanvas> implements Interactable {
        private int cachedW = -1;
        private int cachedH = -1;
        private List<VisualKeyboardLayout.KeyRect> cachedRects = Collections.emptyList();

        private KeyboardCanvas() {
            tooltipAutoUpdate(true);
            tooltipDynamic(this::buildTooltip);
        }

        private List<VisualKeyboardLayout.KeyRect> rects() {
            int w = getArea().w();
            int h = getArea().h();
            if (w != cachedW || h != cachedH) {
                cachedW = w;
                cachedH = h;
                cachedRects = VisualKeyboardLayout.computeRects(2, 2, Math.max(0, w - 4), Math.max(0, h - 4));
            }
            return cachedRects;
        }

        @Nullable
        private VisualKeyboardLayout.KeyRect hitTest(int localX, int localY) {
            return VisualKeyboardLayout.hitTest(rects(), localX, localY);
        }

        private void buildTooltip(RichTooltip rich) {
            if (!isValid()) return;
            int localX = getContext().getAbsMouseX() - getArea().x;
            int localY = getContext().getAbsMouseY() - getArea().y;
            VisualKeyboardLayout.KeyRect hovered = hitTest(localX, localY);
            if (hovered == null) return;

            int keyCode = hovered.spec.keyCode;
            String keyTitle = ControlsKeyboardTab.formatKeyCombo(keyCode, activeModifier);
            List<KeyBinding> bindings = model.bindingsForKey(keyCode, activeModifier);
            ControlsModel.KeyVisualState state = model.keyVisualState(keyCode, activeModifier);

            String stateTag;
            if (state == ControlsModel.KeyVisualState.CONFLICT) {
                stateTag = " §c[" + AddonI18n.tr("neofontrender_ui_enhancements.controls.visual.state_conflict", bindings.size()) + "]";
            } else if (state == ControlsModel.KeyVisualState.BOUND) {
                stateTag = " §b[" + AddonI18n.tr("neofontrender_ui_enhancements.controls.visual.state_bound") + "]";
            } else {
                stateTag = " §7[" + AddonI18n.tr("neofontrender_ui_enhancements.controls.unbound") + "]";
            }
            rich.addLine("§f" + keyTitle + stateTag);

            if (!bindings.isEmpty()) {
                int shown = Math.min(bindings.size(), 8);
                for (int i = 0; i < shown; i++) {
                    KeyBinding kb = bindings.get(i);
                    String desc = ControlsModel.translate(kb.getKeyDescription());
                    String cat = ControlsModel.translate(kb.getKeyCategory());
                    String prefix = model.hasConflict(kb) ? "§c• " : "§e• ";
                    rich.addLine(prefix + desc + " §8(" + cat + ")");
                }
                if (bindings.size() > shown) {
                    rich.addLine("§7+" + (bindings.size() - shown) + " ...");
                }
            }

            if (capturingBindingSupplier.get() != null) {
                rich.addLine("§a" + AddonI18n.tr("neofontrender_ui_enhancements.controls.visual.tooltip_click_bind"));
            } else {
                rich.addLine("§7" + AddonI18n.tr("neofontrender_ui_enhancements.controls.visual.tooltip_click_filter"));
            }
        }

        @Override
        public @NotNull Result onMousePressed(int mouseButton) {
            int localX = getContext().getMouseX();
            int localY = getContext().getMouseY();
            VisualKeyboardLayout.KeyRect hit = hitTest(localX, localY);
            if (hit == null) return Result.IGNORE;

            if (mouseButton == 0) {
                if (capturingBindingSupplier.get() != null) {
                    highlightKey(hit.spec.keyCode, activeModifier);
                    onBindVirtualKey.accept(hit.spec.keyCode, activeModifier);
                    return Result.SUCCESS;
                }
                if (model.visualSelectedKeyCode() == hit.spec.keyCode
                        && model.visualSelectedModifier() == activeModifier) {
                    model.clearVisualSelectedKey();
                } else {
                    model.setVisualSelectedKey(hit.spec.keyCode, activeModifier);
                }
                onSelectionChanged.run();
                if (VisualKeyboardPanel.this.isValid()) {
                    VisualKeyboardPanel.this.layoutWidgets();
                }
                return Result.SUCCESS;
            }
            if (mouseButton == 1 && capturingBindingSupplier.get() == null) {
                int removed = model.unbindKey(hit.spec.keyCode, activeModifier);
                if (removed > 0) {
                    onSelectionChanged.run();
                    if (VisualKeyboardPanel.this.isValid()) {
                        VisualKeyboardPanel.this.layoutWidgets();
                    }
                    return Result.SUCCESS;
                }
            }
            return Result.IGNORE;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
            List<VisualKeyboardLayout.KeyRect> list = rects();
            if (list.isEmpty()) return;

            int mouseX = context.getMouseX();
            int mouseY = context.getMouseY();
            boolean canvasHovered = isHovering();
            long now = System.currentTimeMillis();
            boolean physicalPulseActive = highlightedPhysicalKeyCode != 0 && now < physicalHighlightUntilMs;

            Minecraft mc = Minecraft.getMinecraft();
            Platform.setupDrawFont();

            for (VisualKeyboardLayout.KeyRect rect : list) {
                VisualKeyboardLayout.KeySpec spec = rect.spec;
                List<KeyBinding> bindings = model.bindingsForKey(spec.keyCode, activeModifier);
                ControlsModel.KeyVisualState state = model.keyVisualState(spec.keyCode, activeModifier);

                int bg;
                int border;
                int textColor;
                if (state == ControlsModel.KeyVisualState.CONFLICT) {
                    bg = COLOR_KEY_CONFLICT_BG;
                    border = COLOR_KEY_CONFLICT_BORDER;
                    textColor = 0xFFFECACA;
                } else if (state == ControlsModel.KeyVisualState.BOUND) {
                    bg = COLOR_KEY_BOUND_BG;
                    border = COLOR_KEY_BOUND_BORDER;
                    textColor = 0xFFE0F2FE;
                } else {
                    bg = COLOR_KEY_UNBOUND_BG;
                    border = COLOR_KEY_UNBOUND_BORDER;
                    textColor = 0xFF94A3B8;
                }

                boolean selected = model.visualSelectedKeyCode() == spec.keyCode
                        && model.visualSelectedModifier() == activeModifier;
                boolean physicalDown = isPhysicalInputDown(spec);
                boolean physicalHighlighted = physicalDown
                        || (physicalPulseActive && highlightedPhysicalKeyCode == spec.keyCode);
                boolean hovered = canvasHovered && rect.contains(mouseX, mouseY);

                Gui.drawRect(rect.x, rect.y, rect.x + rect.w, rect.y + rect.h, bg);
                if (hovered) {
                    Gui.drawRect(rect.x, rect.y, rect.x + rect.w, rect.y + rect.h, COLOR_KEY_HOVER_OVERLAY);
                }

                int activeBorder = selected ? COLOR_KEY_SELECTED_BORDER
                        : (physicalHighlighted ? COLOR_KEY_PHYSICAL_BORDER : border);
                drawBorder(rect.x, rect.y, rect.w, rect.h, activeBorder);
                if (selected || physicalHighlighted) {
                    drawBorder(rect.x + 1, rect.y + 1, Math.max(0, rect.w - 2), Math.max(0, rect.h - 2), activeBorder);
                }

                drawKeyLabel(mc, rect, spec.label, selected ? 0xFFFEF08A : textColor);

                if (bindings.size() > 1) {
                    drawCountBadge(mc, rect, String.valueOf(bindings.size()), 0xFFEF4444);
                } else if (state == ControlsModel.KeyVisualState.CONFLICT) {
                    drawCountBadge(mc, rect, "!", 0xFFEF4444);
                }
            }
        }

        private boolean isPhysicalInputDown(VisualKeyboardLayout.KeySpec spec) {
            try {
                if (spec.mouse) {
                    int btn = spec.keyCode + 100;
                    return btn >= 0 && btn < Mouse.getButtonCount() && Mouse.isButtonDown(btn);
                }
                return spec.keyCode > 0 && Keyboard.isKeyDown(spec.keyCode);
            } catch (Throwable ignored) {
                return false;
            }
        }

        private void drawKeyLabel(Minecraft mc, VisualKeyboardLayout.KeyRect rect, String label, int color) {
            int maxW = Math.max(1, rect.w - 3);
            int maxH = Math.max(1, rect.h - 2);
            int rawW = mc.fontRenderer.getStringWidth(label);
            float scale = 1.0F;
            if (rawW > maxW) {
                scale = Math.min(scale, (float) maxW / rawW);
            }
            if (mc.fontRenderer.FONT_HEIGHT > maxH) {
                scale = Math.min(scale, (float) maxH / mc.fontRenderer.FONT_HEIGHT);
            }
            scale = Math.max(0.45F, Math.min(1.0F, scale));

            String text = label;
            if (rawW * scale > maxW + 0.5F) {
                text = mc.fontRenderer.trimStringToWidth(label, Math.max(1, (int) (maxW / scale)));
            }
            int drawW = mc.fontRenderer.getStringWidth(text);
            float cx = rect.x + (rect.w - drawW * scale) * 0.5F;
            float cy = rect.y + (rect.h - mc.fontRenderer.FONT_HEIGHT * scale) * 0.5F;

            GlStateManager.pushMatrix();
            GlStateManager.translate(cx, cy, 0.0F);
            if (scale < 0.99F) {
                GlStateManager.scale(scale, scale, 1.0F);
            }
            mc.fontRenderer.drawString(text, 0, 0, color);
            GlStateManager.popMatrix();
        }

        private void drawCountBadge(Minecraft mc, VisualKeyboardLayout.KeyRect rect, String text, int badgeColor) {
            if (rect.w < 10 || rect.h < 10) return;
            float scale = 0.65F;
            int textW = Math.round(mc.fontRenderer.getStringWidth(text) * scale);
            int bw = Math.max(5, textW + 2);
            int bh = 7;
            int bx = rect.x + rect.w - bw - 1;
            int by = rect.y + 1;
            Gui.drawRect(bx, by, bx + bw, by + bh, badgeColor);
            GlStateManager.pushMatrix();
            GlStateManager.translate(bx + 1.0F, by + 1.0F, 0.0F);
            GlStateManager.scale(scale, scale, 1.0F);
            mc.fontRenderer.drawString(text, 0, 0, 0xFFFFFFFF);
            GlStateManager.popMatrix();
        }
    }
}
