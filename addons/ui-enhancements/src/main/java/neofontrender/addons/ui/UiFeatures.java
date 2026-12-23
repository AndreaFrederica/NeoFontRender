package neofontrender.addons.ui;

import neofontrender.api.client.settings.NfrFeature;

import java.util.function.Consumer;
import java.util.function.Supplier;

public final class UiFeatures {
    private UiFeatures() {}

    public static NfrFeature toggle(NfrFeature.Group group, String label, String help,
                                    Supplier<Boolean> read, Consumer<Boolean> write) {
        return new NfrFeature(group, NfrUiEnhancements.MOD_ID + "." + label,
                NfrUiEnhancements.MOD_ID + "." + help, read, write);
    }
}
