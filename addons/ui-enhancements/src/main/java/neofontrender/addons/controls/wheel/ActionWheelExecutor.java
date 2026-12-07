package neofontrender.addons.controls.wheel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import neofontrender.addons.api.wheel.ActionWheelAction;
import neofontrender.addons.api.wheel.ActionWheelActionRegistry;
import neofontrender.api.client.input.NfrKeyBindingControllerInput;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Executes radial action wheel slots (KeyBinding tap/toggle pulses and chat/command dispatch).
 */
public final class ActionWheelExecutor {
    public static final ActionWheelExecutor INSTANCE = new ActionWheelExecutor();

    private final Map<KeyBinding, Integer> pulsedTicks = new HashMap<>();
    private final Map<String, KeyBinding> toggledHolds = new HashMap<>();

    private ActionWheelExecutor() {}

    public void execute(@Nullable ActionWheelSlot slot) {
        if (slot == null || slot.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.player == null) return;
        switch (slot.type) {
            case COMMAND:
                String raw = slot.target == null ? "" : slot.target.trim();
                if (!raw.isEmpty()) {
                    for (String part : raw.split(";")) {
                        String cmd = part.trim();
                        if (!cmd.isEmpty()) {
                            mc.player.sendChatMessage(cmd);
                        }
                    }
                }
                break;
            case KEY_BINDING:
                KeyBinding binding = findKeyBinding(mc, slot.target);
                if (binding == null) return;
                if (slot.holdToggle) {
                    toggleHold(binding);
                } else {
                    pulseKey(binding);
                }
                break;
            case ACTION:
                ActionWheelAction action = ActionWheelActionRegistry.find(slot.target);
                if (action != null && action.isAvailable(mc)) {
                    action.execute(mc);
                }
                break;
            case NONE:
            default:
                break;
        }
    }

    private void pulseKey(KeyBinding binding) {
        NfrKeyBindingControllerInput input = (NfrKeyBindingControllerInput) (Object) binding;
        input.nfr$setControllerInput(true, true);
        pulsedTicks.put(binding, 2);
    }

    private void toggleHold(KeyBinding binding) {
        String key = binding.getKeyDescription();
        NfrKeyBindingControllerInput input = (NfrKeyBindingControllerInput) (Object) binding;
        if (toggledHolds.containsKey(key)) {
            toggledHolds.remove(key);
            input.nfr$clearControllerInput();
        } else {
            toggledHolds.put(key, binding);
            input.nfr$setControllerInput(true, true);
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.player == null || mc.world == null) {
            clearAll();
            return;
        }
        if (!pulsedTicks.isEmpty()) {
            Iterator<Map.Entry<KeyBinding, Integer>> it = pulsedTicks.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<KeyBinding, Integer> entry = it.next();
                int remaining = entry.getValue() - 1;
                if (remaining <= 0) {
                    if (!toggledHolds.containsKey(entry.getKey().getKeyDescription())) {
                        ((NfrKeyBindingControllerInput) (Object) entry.getKey()).nfr$clearControllerInput();
                    }
                    it.remove();
                } else {
                    entry.setValue(remaining);
                }
            }
        }
        for (KeyBinding binding : toggledHolds.values()) {
            ((NfrKeyBindingControllerInput) (Object) binding).nfr$setControllerInput(true, false);
        }
    }

    public void clearAll() {
        for (KeyBinding binding : pulsedTicks.keySet()) {
            ((NfrKeyBindingControllerInput) (Object) binding).nfr$clearControllerInput();
        }
        for (KeyBinding binding : toggledHolds.values()) {
            ((NfrKeyBindingControllerInput) (Object) binding).nfr$clearControllerInput();
        }
        pulsedTicks.clear();
        toggledHolds.clear();
    }

    @Nullable
    public static KeyBinding findKeyBinding(Minecraft mc, String description) {
        if (mc == null || mc.gameSettings == null || mc.gameSettings.keyBindings == null
                || description == null || description.isEmpty()) {
            return null;
        }
        for (KeyBinding binding : mc.gameSettings.keyBindings) {
            if (description.equals(binding.getKeyDescription())) {
                return binding;
            }
        }
        return null;
    }
}
