package neofontrender.addons.controls.wheel;

/** Single sector entry inside an action wheel. */
public final class ActionWheelSlot {
    public enum ActionType {
        NONE,
        KEY_BINDING,
        COMMAND,
        SUB_WHEEL,
        ACTION
    }

    public String label = "";
    public ActionType type = ActionType.NONE;
    /** Target KeyBinding description, command/chat text, or sub-wheel profile id. */
    public String target = "";
    /** Optional item icon identifier (namespace:path[@meta], e.g. "minecraft:compass"). */
    public String iconItem = "";
    /** Accent RGB color (0xRRGGBB) used when this sector is highlighted. */
    public int accentColor = 0x38BDF8;
    /** When true and type is KEY_BINDING, pulses a toggle hold instead of a single tap. */
    public boolean holdToggle = false;

    public ActionWheelSlot() {}

    public ActionWheelSlot(String label, ActionType type, String target, int accentColor) {
        this.label = label == null ? "" : label;
        this.type = type == null ? ActionType.NONE : type;
        this.target = target == null ? "" : target;
        this.accentColor = accentColor & 0xFFFFFF;
    }

    public boolean isEmpty() {
        return type == null || type == ActionType.NONE || target == null || target.trim().isEmpty();
    }

    public ActionWheelSlot copy() {
        ActionWheelSlot slot = new ActionWheelSlot(label, type, target, accentColor);
        slot.iconItem = iconItem == null ? "" : iconItem;
        slot.holdToggle = holdToggle;
        return slot;
    }
}
