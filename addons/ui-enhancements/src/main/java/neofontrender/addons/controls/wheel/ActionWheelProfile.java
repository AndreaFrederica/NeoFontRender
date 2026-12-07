package neofontrender.addons.controls.wheel;

import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.List;

/** Configurable radial action wheel profile with keyboard and controller triggers. */
public final class ActionWheelProfile {
    public enum TriggerMode {
        HOLD_RELEASE,
        TOGGLE_CLICK
    }

    public String id = "main";
    public String name = "Quick Wheel";
    public int slotCount = 8;
    public TriggerMode triggerMode = TriggerMode.HOLD_RELEASE;
    /** LWJGL key code (0 = unbound; negative values represent mouse buttons: -100 + button). */
    public int triggerKeyCode = Keyboard.KEY_R;
    /** Optional Forge KeyModifier name ("NONE", "SHIFT", "CONTROL", "ALT"). */
    public String triggerModifier = "ALT";
    /** Optional controller control ResourceLocation string (e.g. "neofontrender_ui_enhancements_controller:left_shoulder"). */
    public String controllerControlId = "";
    public int controllerAxisDirection = 0;
    public List<ActionWheelSlot> slots = new ArrayList<>();

    public ActionWheelProfile() {
        ensureSlotCount();
    }

    public void ensureSlotCount() {
        if (slotCount != 4 && slotCount != 6 && slotCount != 8 && slotCount != 12) {
            slotCount = 8;
        }
        if (slots == null) slots = new ArrayList<>();
        while (slots.size() < slotCount) {
            slots.add(new ActionWheelSlot());
        }
        // Preserve slots beyond slotCount so shrinking and re-expanding never discards user data.
    }

    public ActionWheelSlot slotAt(int index) {
        ensureSlotCount();
        if (index < 0 || index >= slots.size()) return new ActionWheelSlot();
        ActionWheelSlot slot = slots.get(index);
        if (slot == null) {
            slot = new ActionWheelSlot();
            slots.set(index, slot);
        }
        return slot;
    }

    public static ActionWheelProfile createDefault() {
        ActionWheelProfile profile = new ActionWheelProfile();
        profile.id = "main";
        profile.name = "Quick Wheel";
        profile.slotCount = 8;
        profile.triggerMode = TriggerMode.HOLD_RELEASE;
        profile.triggerKeyCode = Keyboard.KEY_R;
        profile.triggerModifier = "ALT";
        profile.slots.clear();
        profile.slots.add(new ActionWheelSlot("Inventory", ActionWheelSlot.ActionType.KEY_BINDING,
                "key.inventory", 0x38BDF8));
        profile.slots.add(new ActionWheelSlot("Advancements", ActionWheelSlot.ActionType.KEY_BINDING,
                "key.advancements", 0x34D399));
        profile.slots.add(new ActionWheelSlot("Perspective", ActionWheelSlot.ActionType.KEY_BINDING,
                "key.togglePerspective", 0xA78BFA));
        profile.slots.add(new ActionWheelSlot("Screenshot", ActionWheelSlot.ActionType.KEY_BINDING,
                "key.screenshot", 0xFBBF24));
        profile.slots.add(new ActionWheelSlot("Swap Hands", ActionWheelSlot.ActionType.KEY_BINDING,
                "key.swapHands", 0xFB7185));
        profile.slots.add(new ActionWheelSlot("Player List", ActionWheelSlot.ActionType.KEY_BINDING,
                "key.playerlist", 0x60A5FA));
        profile.slots.add(new ActionWheelSlot("Chat", ActionWheelSlot.ActionType.KEY_BINDING,
                "key.chat", 0x2DD4BF));
        profile.slots.add(new ActionWheelSlot("", ActionWheelSlot.ActionType.NONE, "", 0x94A3B8));
        profile.ensureSlotCount();
        return profile;
    }
}
