package neofontrender.addons.notifications;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import static org.junit.jupiter.api.Assertions.*;

class NutritionNoticesTest {
    private static CompatibilityNotification notice(String mod) {
        var result = new CompatibilityNotification();
        result.modid = mod;
        return result;
    }
    @Test void customAndDisabledNoticesSurviveUpgradeWithoutDuplicates() {
        var custom = notice("appleskin");
        custom.id = "pack-food";
        custom.enabled = false;
        var old = new ArrayList<>(List.of(notice("rgbchat"), custom));
        var defaults = List.of(notice("appleskin"), notice("lemonskin"), notice("other"));
        CompatibilityNotificationRegistry.migrateNutrition(old, defaults);
        CompatibilityNotificationRegistry.migrateNutrition(old, defaults);
        assertEquals(3, old.size());
        assertSame(custom, old.get(1));
        assertFalse(old.get(1).enabled);
        assertEquals("lemonskin", old.get(2).resolvedId());
        var empty = new ArrayList<CompatibilityNotification>();
        CompatibilityNotificationRegistry.migrateNutrition(empty, defaults);
        assertTrue(empty.isEmpty());
    }
    @Test void bothBuiltInsHaveLocalizedTitlesAndMessages() throws Exception {
        String root = "/assets/neofontrender_ui_enhancements/";
        try (var in = new InputStreamReader(getClass().getResourceAsStream(root + "default-compatibility-notifications.json"), StandardCharsets.UTF_8)) {
            var list = JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("notifications");
            for (String mod : List.of("appleskin", "lemonskin")) {
                int count = 0;
                for (var element : list) {
                    var row = element.getAsJsonObject();
                    if (!mod.equals(row.get("modid").getAsString())) continue;
                    assertTrue(row.get("enabled").getAsBoolean());
                    assertTrue(row.get("showOnce").getAsBoolean());
                    count++;
                }
                assertEquals(1, count);
                for (String locale : List.of("zh_cn", "en_us")) {
                    Properties labels = new Properties();
                    try (var lang = new InputStreamReader(getClass().getResourceAsStream(root + "lang/" + locale + ".lang"), StandardCharsets.UTF_8)) {
                        labels.load(lang);
                    }
                    assertEquals(mod, labels.getProperty(notice(mod).resolvedTitleKey()).toLowerCase(java.util.Locale.ROOT));
                    assertFalse(labels.getProperty(notice(mod).resolvedMessageKey()).isBlank());
                }
            }
        }
    }
}
