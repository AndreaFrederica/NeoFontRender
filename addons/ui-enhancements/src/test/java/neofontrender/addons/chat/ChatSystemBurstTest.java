package neofontrender.addons.chat;

import net.minecraft.util.text.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ChatSystemBurstTest {
    @Test void translatedSiblingsSurviveChannelCopyAndTwoBatchesWithoutDeduplication() {
        ChatMessageWrapCache<ITextComponent, String> cache = new ChatMessageWrapCache<>();
        List<ITextComponent> messages = new ArrayList<>();
        List<String> expected = new ArrayList<>();
        for (int batch = 1; batch <= 2; batch++) {
            for (int i = 0; i < 6; i++) {
                ITextComponent line = i == 0 ? new TextComponentString("===== ☢ ")
                        .appendSibling(new TextComponentTranslation("geiger.title")).appendText(" ☢ =====")
                        : new TextComponentTranslation("geiger.test" + i).appendText(" §e0.002 RAD/s");
                line.setStyle(new Style().setColor(TextFormatting.YELLOW));
                ITextComponent copy = line.createCopy();
                assertEquals(ChatSource.SERVER, ChatSourceClassifier.classify(false, line.getUnformattedText(), "", "", "", ""));
                if (i != 0) assertTrue(copy.getUnformattedText().endsWith(" §e0.002 RAD/s"));
                assertEquals(TextFormatting.YELLOW, copy.getSiblings().get(0).getStyle().getColor());
                messages.add(0, copy);
                expected.add(0, line.getFormattedText());
            }
            assertEquals(expected, cache.update(messages, 4096, m -> List.of(m.getFormattedText())));
        }
    }
}
