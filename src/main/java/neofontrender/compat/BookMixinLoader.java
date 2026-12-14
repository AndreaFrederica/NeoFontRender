package neofontrender.compat;

import zone.rong.mixinbooter.Context;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.Collections;
import java.util.List;

/** Book classes are only available after Forge has discovered the optional mod jars. */
public final class BookMixinLoader implements ILateMixinLoader {
    @Override public List<String> getMixinConfigs() {
        return Collections.singletonList("mixins.neofontrender.books.json");
    }

    @Override public boolean shouldMixinConfigQueue(Context context) {
        return context.isModPresent("mantle") && context.isModPresent("tconstruct");
    }
}
