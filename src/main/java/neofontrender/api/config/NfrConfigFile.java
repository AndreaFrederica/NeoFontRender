package neofontrender.api.config;

import cc.sirrus.modernconfig.api.ConfigFile;
import cc.sirrus.modernconfig.api.ConfigFormat;
import cc.sirrus.modernconfig.api.ConfigLayer;
import cc.sirrus.modernconfig.api.ConfigStorage;
import cc.sirrus.modernconfig.api.ModernConfigApi;
import cc.sirrus.modernconfig.core.ConfigPathResolver;
import neofontrender.core.config.NeofontrenderConfig;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A typed, comment-preserving TOML store for NFR integrations.
 * Delegates dedicated and layered files to {@link ModernConfigApi} ({@code cc.sirrus.modernconfig}).
 */
public final class NfrConfigFile implements AutoCloseable {
    private static final Set<NfrConfigFile> OPEN_LAYERED =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static volatile ConfigLayer globalActiveLayer = ConfigLayer.USER;

    private final String ownerId;
    private final NfrConfigStorage storage;
    private final Path path;
    private final String prefix;
    private ConfigFile delegate;

    NfrConfigFile(String ownerId, NfrConfigStorage storage, String fileName) {
        this.ownerId = ownerId;
        this.storage = storage;
        if (storage == NfrConfigStorage.INDEPENDENT || storage == NfrConfigStorage.LAYERED) {
            ConfigStorage modernStorage = storage == NfrConfigStorage.LAYERED
                    ? ConfigStorage.LAYERED : ConfigStorage.INDEPENDENT;
            this.delegate = ModernConfigApi.builder(ownerId)
                    .storage(modernStorage)
                    .format(ConfigFormat.TOML)
                    .fileName(validateFileName(fileName))
                    .open();
            if (storage == NfrConfigStorage.LAYERED) {
                this.delegate.activeLayer(globalActiveLayer);
                OPEN_LAYERED.add(this);
            }
            this.path = delegate.path();
            this.prefix = "";
        } else {
            this.path = ConfigPathResolver.resolveConfigDir().resolve("neofontrender.toml");
            this.prefix = "extensions." + ownerId + ".";
        }
    }

    public static ConfigLayer activeLayer() {
        return globalActiveLayer;
    }

    public static void setActiveLayer(ConfigLayer layer) {
        if (layer == null) return;
        globalActiveLayer = layer;
        synchronized (OPEN_LAYERED) {
            for (NfrConfigFile file : OPEN_LAYERED) {
                if (file.delegate != null) {
                    file.delegate.activeLayer(layer);
                }
            }
        }
    }

    public static Path activePathFor(ConfigLayer layer) {
        if (layer == ConfigLayer.SYSTEM) {
            return ConfigPathResolver.resolveSystemConfigDir().resolve("neofontrender.toml");
        }
        if (layer == ConfigLayer.PACK) {
            return ConfigPathResolver.resolveConfigDir().resolve("pack-neofontrender.toml");
        }
        return ConfigPathResolver.resolveConfigDir().resolve("neofontrender.toml");
    }

    public String ownerId() { return ownerId; }
    public NfrConfigStorage storage() { return storage; }
    public Path path() { return path; }

    public synchronized boolean getBoolean(String key, boolean defaultValue) {
        if (delegate != null) return delegate.getBoolean(key, defaultValue);
        Object value = get(key, defaultValue);
        return value instanceof Boolean ? (Boolean) value : defaultValue;
    }

    public synchronized int getInt(String key, int defaultValue, int min, int max) {
        if (delegate != null) return delegate.getInt(key, defaultValue, min, max);
        Object value = get(key, defaultValue);
        int parsed = value instanceof Number ? ((Number) value).intValue() : defaultValue;
        return Math.max(min, Math.min(max, parsed));
    }

    public synchronized double getDouble(String key, double defaultValue, double min, double max) {
        if (delegate != null) return delegate.getDouble(key, defaultValue, min, max);
        Object value = get(key, defaultValue);
        double parsed = value instanceof Number ? ((Number) value).doubleValue() : defaultValue;
        if (!Double.isFinite(parsed)) parsed = defaultValue;
        return Math.max(min, Math.min(max, parsed));
    }

    public synchronized String getString(String key, String defaultValue) {
        if (delegate != null) return delegate.getString(key, defaultValue);
        Object value = get(key, defaultValue);
        return value instanceof String ? (String) value : defaultValue;
    }

    /** Returns an untyped value. Prefer the typed getters when possible. */
    public synchronized Object getValue(String key, Object defaultValue) {
        return delegate != null ? delegate.getValue(key, defaultValue) : get(key, defaultValue);
    }

    public synchronized boolean contains(String key) {
        if (delegate != null) return delegate.contains(key);
        checkKey(key);
        return NeofontrenderConfig.hasExtensionValue(fullKey(key));
    }

    public synchronized Object remove(String key) {
        if (delegate != null) return delegate.remove(key);
        checkKey(key);
        return NeofontrenderConfig.removeExtensionValue(fullKey(key));
    }

    public synchronized List<String> getStringList(String key, List<String> defaultValue) {
        if (delegate != null) return delegate.getStringList(key, defaultValue);
        Object value = get(key, defaultValue);
        if (!(value instanceof List)) return immutableCopy(defaultValue);
        List<String> result = new ArrayList<>();
        for (Object item : (List<?>) value) if (item != null) result.add(item.toString());
        return Collections.unmodifiableList(result);
    }

    public synchronized NfrConfigFile set(String key, Object value) {
        if (delegate != null) {
            delegate.set(key, value);
            return this;
        }
        checkKey(key);
        if (value == null) throw new IllegalArgumentException("Config value must not be null");
        NeofontrenderConfig.setExtensionValue(fullKey(key),
                value instanceof List ? new ArrayList<>((List<?>) value) : value);
        return this;
    }

    /** Adds a default only when the key is absent, and optionally records a TOML comment. */
    public synchronized NfrConfigFile define(String key, Object defaultValue, String comment) {
        if (delegate != null) {
            delegate.define(key, defaultValue, comment);
            return this;
        }
        checkKey(key);
        String fullKey = fullKey(key);
        if (!NeofontrenderConfig.hasExtensionValue(fullKey)) {
            NeofontrenderConfig.setExtensionValue(fullKey, defaultValue instanceof List
                    ? new ArrayList<>((List<?>) defaultValue) : defaultValue);
        }
        if (comment != null && !comment.isEmpty()) NeofontrenderConfig.setExtensionComment(fullKey, comment);
        return this;
    }

    public synchronized void save() {
        if (delegate != null) delegate.save();
        else NeofontrenderConfig.saveExtensionValues();
    }

    /** Copies the current user layer to the integration-pack layer. Intended for pack authors. */
    public synchronized void promoteUserToPack() {
        if (storage != NfrConfigStorage.LAYERED || delegate == null) {
            throw new IllegalStateException("Configuration is not layered");
        }
        delegate.promoteUserToPack();
    }

    @Override
    public synchronized void close() {
        if (delegate != null) {
            delegate.close();
            delegate = null;
        }
    }

    private Object get(String key, Object defaultValue) {
        checkKey(key);
        return NeofontrenderConfig.getExtensionValue(fullKey(key), defaultValue);
    }

    private String fullKey(String key) { return prefix + key; }

    static String validateId(String id) {
        if (id == null || !id.matches("[a-z0-9_.-]+"))
            throw new IllegalArgumentException("ownerId must match [a-z0-9_.-]+");
        return id.toLowerCase(Locale.ROOT);
    }

    static String validateFileName(String name) {
        if (name == null || !name.matches("[A-Za-z0-9_.-]+\\.toml"))
            throw new IllegalArgumentException("fileName must be a simple .toml file name");
        return name;
    }

    private static void checkKey(String key) {
        if (key == null || key.isEmpty() || key.startsWith(".") || key.endsWith(".") || key.contains(".."))
            throw new IllegalArgumentException("Invalid config key: " + key);
    }

    private static List<String> immutableCopy(List<String> values) {
        return Collections.unmodifiableList(new ArrayList<>(values));
    }
}
