package neofontrender.addons.chat;

/** Never take over a foreign subclass, even if it extends a known backend. */
final class ChatBackendPolicy {
    enum Action { KEEP, INSTALL, DETACH, EXTERNAL }

    static Action choose(boolean enabled, boolean managed, boolean vanilla, boolean embedded) {
        if (!managed && !vanilla && !embedded) return Action.EXTERNAL;
        if (enabled) return managed ? Action.KEEP : Action.INSTALL;
        return vanilla ? Action.KEEP : Action.DETACH;
    }
}
