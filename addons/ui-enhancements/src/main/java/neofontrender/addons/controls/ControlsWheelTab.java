package neofontrender.addons.controls;

import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Platform;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.settings.KeyModifier;
import neofontrender.addons.api.input.ControlsControllerExtension;
import neofontrender.addons.api.input.ControlsControllerExtensions;
import neofontrender.addons.api.wheel.ActionWheelAction;
import neofontrender.addons.api.wheel.ActionWheelActionRegistry;
import neofontrender.addons.controls.wheel.ActionWheelConfig;
import neofontrender.addons.controls.wheel.ActionWheelOverlay;
import neofontrender.addons.controls.wheel.ActionWheelProfile;
import neofontrender.addons.controls.wheel.ActionWheelSlot;
import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.client.gui.component.base.NfrLayout;
import neofontrender.client.gui.component.base.NfrScrollablePane;
import neofontrender.client.gui.component.base.NfrSectionDivider;
import neofontrender.client.gui.component.base.NfrStringValue;
import neofontrender.client.gui.component.base.NfrTextButton;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Visual radial action wheel editor tab with live clickable wheel preview and sector inspector. */
final class ControlsWheelTab extends ParentWidget<ControlsWheelTab> implements ILayoutWidget {
    private static final String WHEEL_CTRL_CAPTURE_ID = "__nfr_wheel_trigger__";
    private static final int[] ACCENT_PALETTE = {
            0x38BDF8, 0x34D399, 0xA78BFA, 0xFBBF24, 0xFB7185, 0x60A5FA, 0x2DD4BF, 0xF97316
    };
    private static final int ROW_H = 22;
    private static final int GAP = 6;

    private final ControlsModel model;
    private final Consumer<ActionWheelProfile> onStartWheelKeyCapture;
    private final Runnable onCancelCaptures;
    private final Consumer<Consumer<String>> onOpenItemPicker;

    private ActionWheelProfile selectedProfile;
    private int selectedSector = 0;
    private boolean capturingTriggerKey;
    private String keyPickerQuery = "";
    private String actionPickerQuery = "";

    private final ControlsVirtualList profileList;
    private final NfrScrollablePane profilePane;
    private final NfrTextButton addProfileBtn;
    private final NfrTextButton removeProfileBtn;
    private final WheelPreviewCanvas previewCanvas;

    private final TextFieldWidget profileNameField;
    private final NfrTextButton slotCountBtn;
    private final NfrTextButton triggerModeBtn;
    private final NfrTextButton kbTriggerBtn;
    private final NfrTextButton kbTriggerClearBtn;
    private final NfrTextButton ctrlTriggerBtn;
    private final NfrTextButton ctrlTriggerClearBtn;

    private final TextFieldWidget slotLabelField;
    private final TextFieldWidget slotIconField;
    private final NfrTextButton pickIconItemBtn;
    private final NfrTextButton useHeldItemBtn;
    private final NfrTextButton slotTypeBtn;
    private final NfrTextButton slotAccentBtn;
    private final NfrTextButton slotHoldToggleBtn;
    private final NfrTextButton slotClearBtn;
    private final TextFieldWidget commandField;
    private final TextFieldWidget keyPickerSearchField;
    private final ControlsVirtualList keyPickerList;
    private final NfrScrollablePane keyPickerPane;
    private final NfrTextButton createSubWheelBtn;
    private final ControlsVirtualList subWheelList;
    private final NfrScrollablePane subWheelPane;
    private final TextFieldWidget actionPickerSearchField;
    private final ControlsVirtualList actionPickerList;
    private final NfrScrollablePane actionPickerPane;

    ControlsWheelTab(ControlsModel model,
                     Consumer<ActionWheelProfile> onStartWheelKeyCapture,
                     Runnable onCancelCaptures,
                     Consumer<Consumer<String>> onOpenItemPicker) {
        this.model = model;
        this.onStartWheelKeyCapture = onStartWheelKeyCapture;
        this.onCancelCaptures = onCancelCaptures;
        this.onOpenItemPicker = onOpenItemPicker;
        this.selectedProfile = ActionWheelConfig.profiles().get(0);

        this.profileList = new ControlsVirtualList(22, 2);
        this.profilePane = new NfrScrollablePane(profileList);
        this.addProfileBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_add"), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    selectedProfile = ActionWheelConfig.addProfile("Wheel " + (ActionWheelConfig.profiles().size() + 1));
                    selectedSector = 0;
                    rebuildProfileList();
                    rebuildKeyPicker();
                    layoutWidgets();
                    return true;
                });
        this.removeProfileBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_delete"), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    if (ActionWheelConfig.removeProfile(selectedProfile)) {
                        selectedProfile = ActionWheelConfig.profiles().get(0);
                        selectedSector = 0;
                        rebuildProfileList();
                        rebuildKeyPicker();
                        layoutWidgets();
                    }
                    return true;
                });

        this.previewCanvas = new WheelPreviewCanvas();

        this.profileNameField = new TextFieldWidget()
                .setMaxLength(48)
                .hintText(AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_name_hint"))
                .value(new NfrStringValue(
                        () -> selectedProfile.name == null ? "" : selectedProfile.name,
                        value -> {
                            selectedProfile.name = value == null ? "" : value;
                            ActionWheelConfig.save();
                        }));

        this.slotCountBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_slots",
                        selectedProfile.slotCount), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    selectedProfile.slotCount = nextSlotCount(selectedProfile.slotCount);
                    selectedProfile.ensureSlotCount();
                    if (selectedSector >= selectedProfile.slotCount) selectedSector = 0;
                    ActionWheelConfig.save();
                    return true;
                });

        this.triggerModeBtn = new NfrTextButton(this::triggerModeLabel, true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    selectedProfile.triggerMode = selectedProfile.triggerMode == ActionWheelProfile.TriggerMode.HOLD_RELEASE
                            ? ActionWheelProfile.TriggerMode.TOGGLE_CLICK
                            : ActionWheelProfile.TriggerMode.HOLD_RELEASE;
                    ActionWheelConfig.save();
                    return true;
                });

        this.kbTriggerBtn = new NfrTextButton(this::kbTriggerLabel, true)
                .active(() -> capturingTriggerKey)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    onStartWheelKeyCapture.accept(selectedProfile);
                    return true;
                });
        this.kbTriggerClearBtn = new NfrTextButton(() -> "×", true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    onCancelCaptures.run();
                    selectedProfile.triggerKeyCode = 0;
                    selectedProfile.triggerModifier = "NONE";
                    ActionWheelConfig.save();
                    return true;
                });

        this.ctrlTriggerBtn = new NfrTextButton(this::ctrlTriggerLabel, true)
                .active(() -> {
                    ControlsControllerExtension ext = ControlsControllerExtensions.current();
                    return ext != null && ext.isCapturing(WHEEL_CTRL_CAPTURE_ID);
                })
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    ControlsControllerExtension ext = ControlsControllerExtensions.current();
                    if (ext == null) return false;
                    onCancelCaptures.run();
                    if (ext.isCapturing(WHEEL_CTRL_CAPTURE_ID)) ext.cancelCapture();
                    else ext.beginCapture(WHEEL_CTRL_CAPTURE_ID);
                    return true;
                });
        this.ctrlTriggerClearBtn = new NfrTextButton(() -> "×", true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    selectedProfile.controllerControlId = "";
                    selectedProfile.controllerAxisDirection = 0;
                    ActionWheelConfig.save();
                    return true;
                });

        this.slotLabelField = new TextFieldWidget()
                .setMaxLength(32)
                .hintText(AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_slot_label_hint"))
                .value(new NfrStringValue(
                        () -> currentSlot().label == null ? "" : currentSlot().label,
                        value -> {
                            currentSlot().label = value == null ? "" : value;
                            ActionWheelConfig.save();
                        }));

        this.slotIconField = new TextFieldWidget()
                .setMaxLength(96)
                .hintText(AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_icon_hint"))
                .value(new NfrStringValue(
                        () -> currentSlot().iconItem == null ? "" : currentSlot().iconItem,
                        value -> {
                            currentSlot().iconItem = value == null ? "" : value.trim();
                            ActionWheelConfig.save();
                        }));

        this.pickIconItemBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_icon_pick"), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    onCancelCaptures.run();
                    onOpenItemPicker.accept(itemId -> {
                        currentSlot().iconItem = itemId == null ? "" : itemId.trim();
                        ActionWheelConfig.save();
                    });
                    return true;
                });

        this.useHeldItemBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_icon_held"), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    Minecraft mc = Minecraft.getMinecraft();
                    if (mc == null || mc.player == null) return false;
                    ItemStack held = mc.player.getHeldItemMainhand();
                    if (held.isEmpty()) return false;
                    ResourceLocation reg = held.getItem().getRegistryName();
                    if (reg == null) return false;
                    int meta = held.getMetadata();
                    currentSlot().iconItem = meta > 0 ? (reg + "@" + meta) : reg.toString();
                    ActionWheelConfig.save();
                    return true;
                });

        this.slotTypeBtn = new NfrTextButton(this::slotTypeLabel, true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    ActionWheelSlot slot = currentSlot();
                    if (slot.type == ActionWheelSlot.ActionType.NONE) {
                        slot.type = ActionWheelSlot.ActionType.KEY_BINDING;
                    } else if (slot.type == ActionWheelSlot.ActionType.KEY_BINDING) {
                        slot.type = ActionWheelSlot.ActionType.ACTION;
                        rebuildActionPicker();
                    } else if (slot.type == ActionWheelSlot.ActionType.ACTION) {
                        slot.type = ActionWheelSlot.ActionType.COMMAND;
                    } else if (slot.type == ActionWheelSlot.ActionType.COMMAND) {
                        slot.type = ActionWheelSlot.ActionType.SUB_WHEEL;
                        rebuildSubWheelList();
                    } else {
                        slot.type = ActionWheelSlot.ActionType.NONE;
                        slot.target = "";
                    }
                    ActionWheelConfig.save();
                    layoutWidgets();
                    return true;
                });

        this.slotAccentBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_slot_color"), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    ActionWheelSlot slot = currentSlot();
                    int idx = 0;
                    for (int i = 0; i < ACCENT_PALETTE.length; i++) {
                        if (ACCENT_PALETTE[i] == slot.accentColor) {
                            idx = (i + 1) % ACCENT_PALETTE.length;
                            break;
                        }
                    }
                    slot.accentColor = ACCENT_PALETTE[idx];
                    ActionWheelConfig.save();
                    return true;
                });

        this.slotHoldToggleBtn = new NfrTextButton(
                () -> AddonI18n.tr(currentSlot().holdToggle
                        ? "neofontrender_ui_enhancements.controls.wheel_hold_toggle_on"
                        : "neofontrender_ui_enhancements.controls.wheel_hold_toggle_off"), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    ActionWheelSlot slot = currentSlot();
                    slot.holdToggle = !slot.holdToggle;
                    ActionWheelConfig.save();
                    return true;
                });

        this.slotClearBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_slot_clear"), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    ActionWheelSlot slot = currentSlot();
                    slot.label = "";
                    slot.iconItem = "";
                    slot.type = ActionWheelSlot.ActionType.NONE;
                    slot.target = "";
                    slot.holdToggle = false;
                    ActionWheelConfig.save();
                    layoutWidgets();
                    return true;
                });

        this.commandField = new TextFieldWidget()
                .setMaxLength(200)
                .hintText(AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_command_hint"))
                .value(new NfrStringValue(
                        () -> currentSlot().target == null ? "" : currentSlot().target,
                        value -> {
                            currentSlot().target = value == null ? "" : value;
                            ActionWheelConfig.save();
                        }));

        this.keyPickerSearchField = new TextFieldWidget()
                .setMaxLength(64)
                .hintText(AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_key_search_hint"))
                .value(new NfrStringValue(() -> keyPickerQuery, value -> {
                    keyPickerQuery = value == null ? "" : value;
                    rebuildKeyPicker();
                }));

        this.keyPickerList = new ControlsVirtualList(20, 2);
        this.keyPickerPane = new NfrScrollablePane(keyPickerList);

        this.createSubWheelBtn = new NfrTextButton(
                () -> AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_sub_create"), true)
                .onMousePressed(b -> {
                    if (b != 0) return false;
                    String subName = selectedProfile.name + " #" + (selectedSector + 1);
                    ActionWheelProfile created = ActionWheelConfig.addProfile(subName);
                    ActionWheelSlot slot = currentSlot();
                    slot.type = ActionWheelSlot.ActionType.SUB_WHEEL;
                    slot.target = created.id;
                    if (slot.label == null || slot.label.trim().isEmpty()) {
                        slot.label = created.name;
                    }
                    ActionWheelConfig.save();
                    rebuildProfileList();
                    rebuildSubWheelList();
                    layoutWidgets();
                    return true;
                });
        this.subWheelList = new ControlsVirtualList(20, 2);
        this.subWheelPane = new NfrScrollablePane(subWheelList);

        this.actionPickerSearchField = new TextFieldWidget()
                .setMaxLength(64)
                .hintText(AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_action_search_hint"))
                .value(new NfrStringValue(() -> actionPickerQuery, value -> {
                    actionPickerQuery = value == null ? "" : value;
                    rebuildActionPicker();
                }));
        this.actionPickerList = new ControlsVirtualList(20, 2);
        this.actionPickerPane = new NfrScrollablePane(actionPickerList);

        child(profilePane.widget());
        child(addProfileBtn);
        child(removeProfileBtn);
        child(previewCanvas);
        child(profileNameField);
        child(slotCountBtn);
        child(triggerModeBtn);
        child(kbTriggerBtn);
        child(kbTriggerClearBtn);
        child(ctrlTriggerBtn);
        child(ctrlTriggerClearBtn);
        child(slotLabelField);
        child(slotIconField);
        child(pickIconItemBtn);
        child(useHeldItemBtn);
        child(slotTypeBtn);
        child(slotAccentBtn);
        child(slotHoldToggleBtn);
        child(slotClearBtn);
        child(commandField);
        child(keyPickerSearchField);
        child(keyPickerPane.widget());
        child(createSubWheelBtn);
        child(subWheelPane.widget());
        child(actionPickerSearchField);
        child(actionPickerPane.widget());

        rebuildProfileList();
        rebuildKeyPicker();
        rebuildSubWheelList();
        rebuildActionPicker();
    }

    private void rebuildProfileList() {
        List<IWidget> items = new ArrayList<>();
        for (ActionWheelProfile profile : ActionWheelConfig.profiles()) {
            items.add(new NfrTextButton(() -> profileRowLabel(profile), false)
                    .active(() -> selectedProfile == profile)
                    .onMousePressed(b -> {
                        if (b != 0) return false;
                        selectedProfile = profile;
                        selectedProfile.ensureSlotCount();
                        if (selectedSector >= selectedProfile.slotCount) selectedSector = 0;
                        rebuildKeyPicker();
                        layoutWidgets();
                        return true;
                    }));
        }
        profileList.setRows(items);
    }

    private static String profileRowLabel(ActionWheelProfile profile) {
        String name = profile.name == null || profile.name.trim().isEmpty() ? profile.id : profile.name.trim();
        KeyModifier mod = parseModifier(profile.triggerModifier);
        String key = profile.triggerKeyCode == 0 ? "" : (" [" + ControlsKeyboardTab.formatKeyCombo(profile.triggerKeyCode, mod) + "]");
        return name + key;
    }

    void setCapturingTriggerKey(boolean capturing) {
        this.capturingTriggerKey = capturing;
    }

    private ActionWheelSlot currentSlot() {
        return selectedProfile.slotAt(selectedSector);
    }

    private static int nextSlotCount(int current) {
        switch (current) {
            case 4: return 6;
            case 6: return 8;
            case 8: return 12;
            default: return 4;
        }
    }

    private String triggerModeLabel() {
        return AddonI18n.tr(selectedProfile.triggerMode == ActionWheelProfile.TriggerMode.HOLD_RELEASE
                ? "neofontrender_ui_enhancements.controls.wheel_mode_hold"
                : "neofontrender_ui_enhancements.controls.wheel_mode_toggle");
    }

    private String kbTriggerLabel() {
        if (capturingTriggerKey) {
            return "> " + AddonI18n.tr("neofontrender_ui_enhancements.controls.press_key") + " <";
        }
        KeyModifier mod = parseModifier(selectedProfile.triggerModifier);
        return AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_kb_trigger",
                ControlsKeyboardTab.formatKeyCombo(selectedProfile.triggerKeyCode, mod));
    }

    private String ctrlTriggerLabel() {
        ControlsControllerExtension ext = ControlsControllerExtensions.current();
        if (ext == null) return "-";
        if (ext.isCapturing(WHEEL_CTRL_CAPTURE_ID)) {
            return ext.isCaptureArmed()
                    ? AddonI18n.tr("neofontrender_ui_enhancements.controls.controller_press")
                    : AddonI18n.tr("neofontrender_ui_enhancements.controls.controller_release");
        }
        String label = ext.controlLabel(selectedProfile.controllerControlId,
                selectedProfile.controllerAxisDirection);
        if (label.isEmpty()) {
            label = AddonI18n.tr("neofontrender_ui_enhancements.controls.unbound");
        }
        return AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_ctrl_trigger", label);
    }

    private String slotTypeLabel() {
        switch (currentSlot().type) {
            case KEY_BINDING:
                return AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_type_key");
            case ACTION:
                return AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_type_action");
            case COMMAND:
                return AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_type_command");
            case SUB_WHEEL:
                return AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_type_subwheel");
            case NONE:
            default:
                return AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_type_none");
        }
    }

    private void rebuildActionPicker() {
        String q = actionPickerQuery.trim().toLowerCase(Locale.ROOT);
        List<IWidget> rows = new ArrayList<>();
        String currentCategory = null;
        for (ActionWheelAction action : ActionWheelActionRegistry.all()) {
            String id = action.id().toString();
            String title = action.displayName();
            String cat = action.category();
            if (!q.isEmpty()
                    && !title.toLowerCase(Locale.ROOT).contains(q)
                    && !cat.toLowerCase(Locale.ROOT).contains(q)
                    && !id.toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            if (!cat.equals(currentCategory)) {
                currentCategory = cat;
                rows.add(new NfrSectionDivider(cat));
            }
            rows.add(new NfrTextButton(() -> title, false)
                    .active(() -> id.equals(currentSlot().target))
                    .onMousePressed(b -> {
                        if (b != 0) return false;
                        ActionWheelSlot slot = currentSlot();
                        slot.type = ActionWheelSlot.ActionType.ACTION;
                        slot.target = id;
                        if (slot.label == null || slot.label.trim().isEmpty()) {
                            slot.label = title;
                        }
                        if ((slot.iconItem == null || slot.iconItem.trim().isEmpty())
                                && action.defaultIconItem() != null && !action.defaultIconItem().isEmpty()) {
                            slot.iconItem = action.defaultIconItem();
                        }
                        slot.accentColor = action.defaultAccentColor();
                        ActionWheelConfig.save();
                        return true;
                    }));
        }
        actionPickerList.setRows(rows);
        actionPickerPane.resetScroll();
        if (isValid()) layoutWidgets();
    }

    private void rebuildSubWheelList() {
        List<IWidget> rows = new ArrayList<>();
        for (ActionWheelProfile candidate : ActionWheelConfig.profiles()) {
            if (candidate == selectedProfile) continue;
            String id = candidate.id;
            rows.add(new NfrTextButton(() -> profileRowLabel(candidate), false)
                    .active(() -> id.equals(currentSlot().target))
                    .onMousePressed(b -> {
                        if (b != 0) return false;
                        ActionWheelSlot slot = currentSlot();
                        slot.type = ActionWheelSlot.ActionType.SUB_WHEEL;
                        slot.target = id;
                        if (slot.label == null || slot.label.trim().isEmpty()) {
                            slot.label = candidate.name;
                        }
                        ActionWheelConfig.save();
                        return true;
                    }));
        }
        subWheelList.setRows(rows);
        subWheelPane.resetScroll();
    }

    private void rebuildKeyPicker() {
        String q = keyPickerQuery.trim().toLowerCase(Locale.ROOT);
        List<IWidget> rows = new ArrayList<>();
        String currentCategory = null;
        for (KeyBinding binding : model.allBindings()) {
            String desc = binding.getKeyDescription();
            String title = ControlsModel.translate(desc);
            String cat = ControlsModel.translate(binding.getKeyCategory());
            if (!q.isEmpty()
                    && !title.toLowerCase(Locale.ROOT).contains(q)
                    && !cat.toLowerCase(Locale.ROOT).contains(q)
                    && !desc.toLowerCase(Locale.ROOT).contains(q)
                    && !binding.getDisplayName().toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            if (!binding.getKeyCategory().equals(currentCategory)) {
                currentCategory = binding.getKeyCategory();
                rows.add(new NfrSectionDivider(cat));
            }
            String kbRef = binding.getKeyCode() == 0 ? "" : (" [" + binding.getDisplayName() + "]");
            String display = title + kbRef;
            rows.add(new NfrTextButton(() -> display, false)
                    .active(() -> desc.equals(currentSlot().target))
                    .onMousePressed(b -> {
                        if (b != 0) return false;
                        ActionWheelSlot slot = currentSlot();
                        slot.type = ActionWheelSlot.ActionType.KEY_BINDING;
                        slot.target = desc;
                        if (slot.label == null || slot.label.trim().isEmpty()) {
                            slot.label = title;
                        }
                        ActionWheelConfig.save();
                        return true;
                    }));
        }
        keyPickerList.setRows(rows);
        keyPickerPane.resetScroll();
        if (isValid()) layoutWidgets();
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        ControlsControllerExtension ext = ControlsControllerExtensions.current();
        if (ext != null && ext.isCapturing(WHEEL_CTRL_CAPTURE_ID)) {
            ControlsControllerExtension.CapturedControl captured = ext.pollRawCapture();
            if (captured != null) {
                selectedProfile.controllerControlId = captured.control().toString();
                selectedProfile.controllerAxisDirection = captured.axisDirection();
                ActionWheelConfig.save();
            }
        }
        super.draw(context, widgetTheme);
    }

    @Override
    public boolean layoutWidgets() {
        int width = Math.max(0, getArea().w());
        int height = Math.max(0, getArea().h());
        int leftW = Math.min(270, Math.max(200, width * 43 / 100));
        int rightX = leftW + GAP + 4;
        int rightW = Math.max(120, width - rightX);

        // Left top: multi-wheel profile list + add/remove buttons
        int halfBtn = Math.max(50, (leftW - GAP) / 2);
        NfrLayout.place(addProfileBtn, 0, 0, halfBtn, ROW_H);
        NfrLayout.place(removeProfileBtn, halfBtn + GAP, 0, Math.max(0, leftW - halfBtn - GAP), ROW_H);
        int listH = Math.min(92, Math.max(48, height * 22 / 100));
        profilePane.layout(0, ROW_H + GAP, leftW, listH, Math.max(0, leftW - 6),
                Math.max(listH, profileList.preferredHeight()));
        int previewTop = ROW_H + GAP + listH + GAP;
        NfrLayout.place(previewCanvas, 0, previewTop, leftW, Math.max(120, height - previewTop));

        // Right: profile settings + selected sector inspector
        int y = 0;
        NfrLayout.place(profileNameField, rightX, y, rightW, ROW_H);
        y += ROW_H + GAP;

        int halfW = Math.max(60, (rightW - GAP) / 2);
        NfrLayout.place(slotCountBtn, rightX, y, halfW, ROW_H);
        NfrLayout.place(triggerModeBtn, rightX + halfW + GAP, y, Math.max(0, rightW - halfW - GAP), ROW_H);
        y += ROW_H + GAP;

        int clearW = 22;
        NfrLayout.place(kbTriggerBtn, rightX, y, Math.max(40, rightW - clearW - 2), ROW_H);
        NfrLayout.place(kbTriggerClearBtn, rightX + rightW - clearW, y, clearW, ROW_H);
        y += ROW_H + GAP;

        boolean hasCtrl = ControlsControllerExtensions.isAvailable();
        ctrlTriggerBtn.setEnabled(hasCtrl);
        ctrlTriggerClearBtn.setEnabled(hasCtrl);
        if (hasCtrl) {
            NfrLayout.place(ctrlTriggerBtn, rightX, y, Math.max(40, rightW - clearW - 2), ROW_H);
            NfrLayout.place(ctrlTriggerClearBtn, rightX + rightW - clearW, y, clearW, ROW_H);
            y += ROW_H + GAP;
        } else {
            NfrLayout.place(ctrlTriggerBtn, 0, 0, 0, 0);
            NfrLayout.place(ctrlTriggerClearBtn, 0, 0, 0, 0);
        }

        // Sector editor
        y += 4;
        NfrLayout.place(slotLabelField, rightX, y, rightW, ROW_H);
        y += ROW_H + GAP;

        int heldW = 78;
        int pickW = 72;
        NfrLayout.place(slotIconField, rightX, y, Math.max(40, rightW - heldW - pickW - GAP * 2), ROW_H);
        NfrLayout.place(pickIconItemBtn, rightX + rightW - heldW - GAP - pickW, y, pickW, ROW_H);
        NfrLayout.place(useHeldItemBtn, rightX + rightW - heldW, y, heldW, ROW_H);
        y += ROW_H + GAP;

        int thirdW = Math.max(54, (rightW - GAP * 2) / 3);
        NfrLayout.place(slotTypeBtn, rightX, y, thirdW, ROW_H);
        NfrLayout.place(slotAccentBtn, rightX + thirdW + GAP, y, thirdW, ROW_H);
        NfrLayout.place(slotClearBtn, rightX + (thirdW + GAP) * 2, y,
                Math.max(0, rightW - (thirdW + GAP) * 2), ROW_H);
        y += ROW_H + GAP;

        ActionWheelSlot.ActionType type = currentSlot().type;
        boolean isKey = type == ActionWheelSlot.ActionType.KEY_BINDING;
        boolean isAction = type == ActionWheelSlot.ActionType.ACTION;
        boolean isCmd = type == ActionWheelSlot.ActionType.COMMAND;
        boolean isSub = type == ActionWheelSlot.ActionType.SUB_WHEEL;

        slotHoldToggleBtn.setEnabled(isKey);
        keyPickerSearchField.setEnabled(isKey);
        keyPickerPane.widget().setEnabled(isKey);
        actionPickerSearchField.setEnabled(isAction);
        actionPickerPane.widget().setEnabled(isAction);
        commandField.setEnabled(isCmd);
        createSubWheelBtn.setEnabled(isSub);
        subWheelPane.widget().setEnabled(isSub);

        if (isKey) {
            NfrLayout.place(slotHoldToggleBtn, rightX, y, rightW, ROW_H);
            y += ROW_H + GAP;
            NfrLayout.place(keyPickerSearchField, rightX, y, rightW, ROW_H);
            y += ROW_H + GAP;
            int pickerListH = Math.max(40, height - y);
            keyPickerPane.layout(rightX, y, rightW, pickerListH, Math.max(0, rightW - 6),
                    Math.max(pickerListH, keyPickerList.preferredHeight()));
            NfrLayout.place(actionPickerSearchField, 0, 0, 0, 0);
            actionPickerPane.layout(0, 0, 0, 0, 0, 0);
            NfrLayout.place(commandField, 0, 0, 0, 0);
            NfrLayout.place(createSubWheelBtn, 0, 0, 0, 0);
            subWheelPane.layout(0, 0, 0, 0, 0, 0);
        } else if (isAction) {
            NfrLayout.place(actionPickerSearchField, rightX, y, rightW, ROW_H);
            y += ROW_H + GAP;
            int actionListH = Math.max(40, height - y);
            actionPickerPane.layout(rightX, y, rightW, actionListH, Math.max(0, rightW - 6),
                    Math.max(actionListH, actionPickerList.preferredHeight()));
            NfrLayout.place(slotHoldToggleBtn, 0, 0, 0, 0);
            NfrLayout.place(keyPickerSearchField, 0, 0, 0, 0);
            keyPickerPane.layout(0, 0, 0, 0, 0, 0);
            NfrLayout.place(commandField, 0, 0, 0, 0);
            NfrLayout.place(createSubWheelBtn, 0, 0, 0, 0);
            subWheelPane.layout(0, 0, 0, 0, 0, 0);
        } else if (isCmd) {
            NfrLayout.place(commandField, rightX, y, rightW, ROW_H);
            NfrLayout.place(slotHoldToggleBtn, 0, 0, 0, 0);
            NfrLayout.place(keyPickerSearchField, 0, 0, 0, 0);
            keyPickerPane.layout(0, 0, 0, 0, 0, 0);
            NfrLayout.place(actionPickerSearchField, 0, 0, 0, 0);
            actionPickerPane.layout(0, 0, 0, 0, 0, 0);
            NfrLayout.place(createSubWheelBtn, 0, 0, 0, 0);
            subWheelPane.layout(0, 0, 0, 0, 0, 0);
        } else if (isSub) {
            NfrLayout.place(createSubWheelBtn, rightX, y, rightW, ROW_H);
            y += ROW_H + GAP;
            int subListH = Math.max(40, height - y);
            subWheelPane.layout(rightX, y, rightW, subListH, Math.max(0, rightW - 6),
                    Math.max(subListH, subWheelList.preferredHeight()));
            NfrLayout.place(commandField, 0, 0, 0, 0);
            NfrLayout.place(slotHoldToggleBtn, 0, 0, 0, 0);
            NfrLayout.place(keyPickerSearchField, 0, 0, 0, 0);
            keyPickerPane.layout(0, 0, 0, 0, 0, 0);
            NfrLayout.place(actionPickerSearchField, 0, 0, 0, 0);
            actionPickerPane.layout(0, 0, 0, 0, 0, 0);
        } else {
            NfrLayout.place(commandField, 0, 0, 0, 0);
            NfrLayout.place(slotHoldToggleBtn, 0, 0, 0, 0);
            NfrLayout.place(keyPickerSearchField, 0, 0, 0, 0);
            keyPickerPane.layout(0, 0, 0, 0, 0, 0);
            NfrLayout.place(actionPickerSearchField, 0, 0, 0, 0);
            actionPickerPane.layout(0, 0, 0, 0, 0, 0);
            NfrLayout.place(createSubWheelBtn, 0, 0, 0, 0);
            subWheelPane.layout(0, 0, 0, 0, 0, 0);
        }
        return true;
    }

    private static KeyModifier parseModifier(@Nullable String name) {
        if (name == null || name.isEmpty()) return KeyModifier.NONE;
        try {
            return KeyModifier.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return KeyModifier.NONE;
        }
    }

    private final class WheelPreviewCanvas extends Widget<WheelPreviewCanvas> implements Interactable {
        private WheelPreviewCanvas() {
            background(new Rectangle().color(0x88000000));
        }

        @Override
        public @NotNull Result onMousePressed(int mouseButton) {
            if (mouseButton != 0) return Result.IGNORE;
            float cx = getArea().w() * 0.5F;
            float cy = getArea().h() * 0.5F;
            float dx = getContext().getMouseX() - cx;
            float dy = getContext().getMouseY() - cy;
            float innerR = Math.min(cx, cy) * 0.28F;
            int sector = ActionWheelConfig.resolveSector(dx, dy, innerR, selectedProfile.slotCount);
            if (sector >= 0) {
                selectedSector = sector;
                layoutWidgets();
                return Result.SUCCESS;
            }
            return Result.IGNORE;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
            Minecraft mc = Minecraft.getMinecraft();
            float w = getArea().w();
            float h = getArea().h();
            float cx = w * 0.5F;
            float cy = h * 0.5F + 6.0F;
            float outerR = Math.max(48.0F, Math.min(w, h) * 0.42F - 8.0F);
            float innerR = outerR * 0.34F;

            ActionWheelOverlay.drawWheel(mc, selectedProfile, cx, cy, outerR, innerR,
                    selectedSector, 1.0F, false, 0, 0);

            Platform.setupDrawFont();
            String header = AddonI18n.tr("neofontrender_ui_enhancements.controls.wheel_preview_header",
                    selectedProfile.name, selectedSector + 1, selectedProfile.slotCount);
            mc.fontRenderer.drawStringWithShadow(header, 6, 4, 0xFF94A3B8);
        }
    }
}
