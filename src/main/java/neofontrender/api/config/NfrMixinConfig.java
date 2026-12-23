package neofontrender.api.config;

import cc.sirrus.modernconfig.api.MixinConfig;

import java.nio.file.Path;

/**
 * Boot-time mixin switches. Values are read before mixin application and require restart.
 * Delegates to {@link MixinConfig} ({@code cc.sirrus.modernconfig}).
 */
public final class NfrMixinConfig {
    private static volatile MixinConfig instance;

    private static MixinConfig instance() {
        MixinConfig current = instance;
        if (current == null) {
            synchronized (NfrMixinConfig.class) {
                current = instance;
                if (current == null) {
                    current = MixinConfig.open("neofontrender", "neofontrender-mixins.toml");
                    instance = current;
                }
            }
        }
        return current;
    }

    static MixinConfig load(Path path) {
        return MixinConfig.openAt(path);
    }

    /** Key is a mixin simple name or fully qualified class name. */
    public static boolean enabled(String mixinClassName) {
        return instance().enabled(mixinClassName);
    }

    /** Reads a boot-time switch without creating a new entry in the user's config file. */
    public static boolean isEnabled(String mixinClassName) {
        return instance().isEnabled(mixinClassName);
    }

    static boolean enabled(MixinConfig config, String mixinClassName) {
        return config.enabled(mixinClassName);
    }

    public static Path path() {
        return instance().path();
    }

    private NfrMixinConfig() {}
}
