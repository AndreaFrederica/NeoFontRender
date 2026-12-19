package neofontrender.addons.loading;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PackLoadingAssetsTest {
    @Test void packText(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("tips.txt");
        assertTrue(PackLoadingAssets.readTips(file).isEmpty());
        Files.write(file, "\uFEFF# header\r\n\n  95% \u63d0\u793a  \n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(Collections.singletonList("95% \u63d0\u793a"), PackLoadingAssets.readTips(file));
    }
}
