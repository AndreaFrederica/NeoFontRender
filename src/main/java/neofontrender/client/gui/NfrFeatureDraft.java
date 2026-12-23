package neofontrender.client.gui;

import neofontrender.api.client.settings.NfrFeature;

import java.util.ArrayList;
import java.util.List;

/** Keep first-run changes local until saving or entering a settings session with rollback. */
final class NfrFeatureDraft {
    private final List<NfrFeature> switches = new ArrayList<>();
    private final List<java.util.function.Consumer<Boolean>> commits = new ArrayList<>();

    List<NfrFeature> add(List<NfrFeature> features, Runnable savePage) {
        if (features.isEmpty()) return List.of();
        int start = switches.size();
        List<Choice> choices = new ArrayList<>();
        for (NfrFeature feature : features) {
            Choice choice = new Choice(feature);
            choices.add(choice);
            switches.add(new NfrFeature(feature.group(), feature.labelKey(), feature.tooltipKey(),
                    () -> choice.value, value -> choice.value = value, feature.detailsPageId()));
        }
        commits.add(save -> {
            boolean changed = false;
            for (Choice choice : choices) {
                if (choice.value == choice.initial) continue;
                choice.feature.write().accept(choice.value);
                changed = true;
            }
            if (changed && save) savePage.run();
        });
        return List.copyOf(switches.subList(start, switches.size()));
    }

    List<NfrFeature> switches() { return List.copyOf(switches); }

    /** Transfer pending switches to the detail sessions without persisting them. */
    void editDetails() { commits.forEach(commit -> commit.accept(false)); }

    void apply() { commits.forEach(commit -> commit.accept(true)); }

    private static final class Choice {
        final NfrFeature feature;
        final boolean initial;
        boolean value;

        Choice(NfrFeature feature) {
            this.feature = feature;
            this.initial = this.value = feature.read().get();
        }
    }
}
