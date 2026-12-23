package neofontrender.api.config;

import cc.sirrus.modernconfig.api.ConfigFile;
import cc.sirrus.modernconfig.api.ConfigFormat;
import cc.sirrus.modernconfig.api.ConfigStorage;
import cc.sirrus.modernconfig.api.ModernConfigApi;

import java.nio.file.Path;

/** Read-only integration-pack defaults overlaid by a writable user TOML file. */
public final class NfrLayeredConfigFile implements AutoCloseable {
    private final ConfigFile delegate;

    public NfrLayeredConfigFile(String ownerId, String fileName) {
        String id = NfrConfigFile.validateId(ownerId);
        String name = NfrConfigFile.validateFileName(fileName);
        this.delegate = ModernConfigApi.builder(id)
                .storage(ConfigStorage.LAYERED)
                .format(ConfigFormat.TOML)
                .fileName(name)
                .open();
    }

    public synchronized Object get(String key, Object fallback) {
        return delegate.getValue(key, fallback);
    }

    public synchronized boolean containsUser(String key) {
        return delegate.containsUser(key);
    }

    public synchronized NfrLayeredConfigFile set(String key, Object value) {
        delegate.set(key, value);
        return this;
    }

    public synchronized void save() {
        delegate.save();
    }

    public Path userPath() {
        return delegate.path();
    }

    @Override
    public synchronized void close() {
        delegate.close();
    }
}
