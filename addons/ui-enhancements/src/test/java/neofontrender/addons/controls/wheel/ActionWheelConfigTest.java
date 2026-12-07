package neofontrender.addons.controls.wheel;

import net.minecraft.util.ResourceLocation;
import neofontrender.addons.api.wheel.ActionWheelAction;
import neofontrender.addons.api.wheel.ActionWheelActionRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActionWheelConfigTest {
    @Test
    void resolveSectorMapsCardinalDirectionsClockwiseFromTop() {
        assertEquals(-1, ActionWheelConfig.resolveSector(0.0F, 0.0F, 10.0F, 8));
        assertEquals(0, ActionWheelConfig.resolveSector(0.0F, -50.0F, 10.0F, 8));
        assertEquals(2, ActionWheelConfig.resolveSector(50.0F, 0.0F, 10.0F, 8));
        assertEquals(4, ActionWheelConfig.resolveSector(0.0F, 50.0F, 10.0F, 8));
        assertEquals(6, ActionWheelConfig.resolveSector(-50.0F, 0.0F, 10.0F, 8));
    }

    @Test
    void jsonRoundTripPreservesProfilesAndSlots(@TempDir Path tempDir) {
        Path configFile = tempDir.resolve("controls_wheels.json");
        ActionWheelConfig.loadFrom(configFile);
        List<ActionWheelProfile> initial = ActionWheelConfig.profiles();
        assertFalse(initial.isEmpty());

        ActionWheelProfile custom = ActionWheelConfig.addProfile("Combat");
        custom.slotCount = 4;
        custom.ensureSlotCount();
        custom.triggerMode = ActionWheelProfile.TriggerMode.TOGGLE_CLICK;
        custom.controllerControlId = "neofontrender_ui_enhancements_controller:button/left_shoulder";
        ActionWheelSlot slot0 = custom.slotAt(0);
        slot0.label = "Home";
        slot0.iconItem = "minecraft:compass";
        slot0.type = ActionWheelSlot.ActionType.COMMAND;
        slot0.target = "/home";
        ActionWheelSlot slot1 = custom.slotAt(1);
        slot1.label = "Sub";
        slot1.type = ActionWheelSlot.ActionType.SUB_WHEEL;
        slot1.target = initial.get(0).id;
        ActionWheelConfig.save();

        ActionWheelConfig.loadFrom(configFile);
        List<ActionWheelProfile> reloaded = ActionWheelConfig.profiles();
        assertEquals(2, reloaded.size());
        ActionWheelProfile loadedCombat = reloaded.get(1);
        assertEquals("Combat", loadedCombat.name);
        assertEquals(4, loadedCombat.slotCount);
        assertEquals(ActionWheelProfile.TriggerMode.TOGGLE_CLICK, loadedCombat.triggerMode);
        assertEquals("/home", loadedCombat.slotAt(0).target);
        assertEquals("minecraft:compass", loadedCombat.slotAt(0).iconItem);
        assertEquals(ActionWheelSlot.ActionType.SUB_WHEEL, loadedCombat.slotAt(1).type);
        assertEquals(initial.get(0).id, loadedCombat.slotAt(1).target);
        assertTrue(ActionWheelConfig.removeProfile(loadedCombat));
    }

    @Test
    void shrinkingAndExpandingSlotCountPreservesHiddenSectors() {
        ActionWheelProfile profile = ActionWheelProfile.createDefault();
        profile.slotCount = 8;
        profile.ensureSlotCount();
        profile.slotAt(6).label = "SectorSeven";
        profile.slotAt(6).type = ActionWheelSlot.ActionType.COMMAND;
        profile.slotAt(6).target = "/spawn";

        profile.slotCount = 4;
        profile.ensureSlotCount();
        assertEquals(4, profile.slotCount);

        profile.slotCount = 8;
        profile.ensureSlotCount();
        assertEquals("SectorSeven", profile.slotAt(6).label);
        assertEquals("/spawn", profile.slotAt(6).target);
    }

    @Test
    void actionRegistrySupportsThirdPartyRegistrationAndLookup() {
        ResourceLocation id = new ResourceLocation("example_mod", "custom_action");
        AtomicBoolean invoked = new AtomicBoolean(false);
        ActionWheelActionRegistry.register(id, () -> "Example", () -> "Custom Action",
                "minecraft:diamond", 0x38BDF8, mc -> invoked.set(true));
        try {
            ActionWheelAction found = ActionWheelActionRegistry.find("example_mod:custom_action");
            assertNotNull(found);
            assertEquals("Example", found.category());
            assertEquals("Custom Action", found.displayName());
            assertEquals("minecraft:diamond", found.defaultIconItem());
            found.execute(null);
            assertTrue(invoked.get());
        } finally {
            assertTrue(ActionWheelActionRegistry.unregister(id));
            assertNull(ActionWheelActionRegistry.find(id));
        }
    }
}
