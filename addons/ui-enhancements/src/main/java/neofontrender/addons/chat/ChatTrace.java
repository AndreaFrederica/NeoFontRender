package neofontrender.addons.chat;

import net.minecraft.util.text.ITextComponent;
import org.apache.logging.log4j.LogManager;
import java.util.IdentityHashMap;

/** Opt-in, client-thread only. Never log text, translation keys, names or channel IDs. */
public final class ChatTrace {
    public static final boolean ENABLED = Boolean.getBoolean("revo.ui.chat.trace");
    private static final IdentityHashMap<ITextComponent, Entry> entries = ENABLED ? new IdentityHashMap<>() : null;
    private static int sequence;
    private static final class Entry {
        final int id = ++sequence;
        boolean drawn;
    }

    private ChatTrace() {}

    static void clear() { if (ENABLED) entries.clear(); }

    static String identity(Object backend) {
        return backend.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(backend));
    }

    private static Entry entry(ITextComponent component) {
        Entry value = entries.get(component);
        if (value == null) {
            value = new Entry();
            bind(component, value);
        }
        return value;
    }

    private static void bind(ITextComponent component, Entry value) {
        if (entries.size() >= 1024) entries.clear();
        entries.put(component, value);
    }

    public static void copy(ITextComponent from, ITextComponent to) {
        if (ENABLED && from != null && to != null && from != to) bind(to, entry(from));
    }

    public static void stage(ITextComponent component, String stage) {
        if (ENABLED && component != null) LogManager.getLogger("RevoChatTrace").info("#{} {}", entry(component).id, stage);
    }

    public static void drawn(ITextComponent component, int alpha) {
        if (!ENABLED || component == null || alpha == 0) return;
        Entry value = entries.get(component);
        if (value != null && !value.drawn) {
            value.drawn = true;
            stage(component, "first-draw");
        }
    }
}
