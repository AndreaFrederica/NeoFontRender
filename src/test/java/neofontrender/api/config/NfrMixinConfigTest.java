package neofontrender.api.config;

import cc.sirrus.modernconfig.api.ConfigFile;
import cc.sirrus.modernconfig.api.MixinConfig;
import cc.sirrus.modernconfig.api.ModernConfigApi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class NfrMixinConfigTest {
    @TempDir Path directory;

    @Test
    void createsDefaultsAndPersistsThemBeforeClose() throws Exception {
        Path path = directory.resolve("config/neofontrender-mixins.toml");
        try (MixinConfig config = NfrMixinConfig.load(path)) {
            assertTrue(NfrMixinConfig.enabled(config, "example.MixinOne"));
            assertTrue(Files.size(path) > 0);
            try (ConfigFile saved = ModernConfigApi.builder("test")
                    .directory(path.getParent()).fileName(path.getFileName().toString()).open()) {
                assertEquals(Boolean.TRUE, saved.getValue("mixins.MixinOne", null));
                assertTrue(saved.getComment("mixins").contains("restart required"));
            }
        }
    }

    @Test
    void fillsExistingEmptyFile() throws Exception {
        Path path = Files.createFile(directory.resolve("empty.toml"));
        try (MixinConfig config = NfrMixinConfig.load(path)) {
            assertTrue(NfrMixinConfig.enabled(config, "example.MixinOne"));
        }
        try (ConfigFile saved = ModernConfigApi.builder("test")
                .directory(path.getParent()).fileName(path.getFileName().toString()).open()) {
            assertEquals(Boolean.TRUE, saved.getValue("mixins.MixinOne", null));
        }
    }

    @Test
    void addingDefaultsPreservesOverridesCommentsAndUnknownKeys() throws Exception {
        Path path = directory.resolve("existing.toml");
        Files.writeString(path, "# My switches\n[mixins]\n# Keep disabled\n"
                + "MixinOne = false\nMixinTwo = false\nUnknownMixin = false\n"
                + "[mixins.example]\nMixinTwo = true\nMixinThree = false\n");
        try (MixinConfig config = NfrMixinConfig.load(path)) {
            assertFalse(NfrMixinConfig.enabled(config, "example.MixinOne"));
            assertTrue(NfrMixinConfig.enabled(config, "example.MixinTwo"));
            assertFalse(NfrMixinConfig.enabled(config, "example.MixinThree"));
            assertTrue(NfrMixinConfig.enabled(config, "example.MixinNew"));
        }
        try (ConfigFile saved = ModernConfigApi.builder("test")
                .directory(path.getParent()).fileName(path.getFileName().toString()).open()) {
            assertEquals(Boolean.FALSE, saved.getValue("mixins.MixinOne", null));
            assertEquals(Boolean.FALSE, saved.getValue("mixins.MixinTwo", null));
            assertEquals(Boolean.TRUE, saved.getValue("mixins.example.MixinTwo", null));
            assertEquals(Boolean.FALSE, saved.getValue("mixins.UnknownMixin", null));
            assertTrue(saved.getComment("mixins").contains("My switches"));
            assertTrue(saved.getComment("mixins.MixinOne").contains("Keep disabled"));
            assertEquals(Boolean.TRUE, saved.getValue("mixins.MixinNew", null));
        }
    }

    @Test
    void readingExistingSwitchDoesNotRewriteFile() throws Exception {
        Path path = directory.resolve("unchanged.toml");
        String original = "[mixins]\nMixinOne=false # custom formatting\n";
        Files.writeString(path, original);
        try (MixinConfig config = NfrMixinConfig.load(path)) {
            assertFalse(NfrMixinConfig.enabled(config, "example.MixinOne"));
            assertFalse(NfrMixinConfig.enabled(config, "example.MixinOne"));
        }
        assertEquals(original, Files.readString(path));
    }
}
