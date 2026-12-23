package neofontrender.addons.chat;

import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.event.ClickEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatCopyControllerTest {
    @Test
    void clickEventComponentsAreExcludedFromDragSelection() {
        TextComponentString component = new TextComponentString("copy");
        assertFalse(ChatCopyController.hasClickEvent(component));
        component.getStyle().setClickEvent(
                new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/ct hand"));
        assertTrue(ChatCopyController.hasClickEvent(component));
    }
}
