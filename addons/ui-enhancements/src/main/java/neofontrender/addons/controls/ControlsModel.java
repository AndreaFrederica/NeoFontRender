package neofontrender.addons.controls;

import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.KeyModifier;
import neofontrender.addons.api.input.ControlsControllerExtension;
import neofontrender.addons.api.input.ControlsControllerExtensions;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure state and query model for the modern Controls screen.
 * Tracks categories, Forge conflict graphs, text search, physical key lookup, and controller filters.
 */
public final class ControlsModel {
    public static final String ALL_CATEGORIES = "__ALL__";

    public enum KeyVisualState {
        UNBOUND,
        BOUND,
        CONFLICT
    }

    public enum FilterMode {
        ALL,
        CONFLICTS,
        UNBOUND,
        MODIFIED,
        CONTROLLER_BOUND,
        CONTROLLER_CONFLICTS
    }

    public static final class CategorySummary {
        private final String id;
        private final String displayName;
        private final int totalCount;
        private final int conflictCount;

        public CategorySummary(String id, String displayName, int totalCount, int conflictCount) {
            this.id = id;
            this.displayName = displayName;
            this.totalCount = totalCount;
            this.conflictCount = conflictCount;
        }

        public String id() { return id; }
        public String displayName() { return displayName; }
        public int totalCount() { return totalCount; }
        public int conflictCount() { return conflictCount; }
    }

    private final GameSettings options;
    private final List<KeyBinding> allBindings;
    private final Map<KeyBinding, SavedKey> initialSnapshot = new IdentityHashMap<>();
    private float initialSensitivity;
    private boolean initialInvertMouse;
    private boolean initialTouchscreen;
    private boolean initialAutoJump;
    private final Map<KeyBinding, List<KeyBinding>> conflicts = new IdentityHashMap<>();
    private final List<CategorySummary> categories = new ArrayList<>();

    private String selectedCategory = ALL_CATEGORIES;
    private FilterMode filterMode = FilterMode.ALL;
    private String searchQuery = "";
    private boolean keyLookupActive;
    private int lookupKeyCode;
    private KeyModifier lookupModifier = KeyModifier.NONE;
    private int visualSelectedKeyCode;
    private KeyModifier visualSelectedModifier = KeyModifier.NONE;

    public ControlsModel(GameSettings options) {
        this.options = options;
        this.allBindings = new ArrayList<>();
        if (options != null && options.keyBindings != null) {
            Collections.addAll(this.allBindings, options.keyBindings);
        }
        captureSnapshot();
        this.allBindings.sort(KeyBinding::compareTo);
        recomputeConflictsAndCategories();
    }

    boolean hasChanges() {
        if (options != null && (options.mouseSensitivity != initialSensitivity || options.invertMouse != initialInvertMouse
                || options.touchscreen != initialTouchscreen || options.autoJump != initialAutoJump)) return true;
        for (Map.Entry<KeyBinding, SavedKey> entry : initialSnapshot.entrySet()) {
            KeyBinding key = entry.getKey();
            SavedKey saved = entry.getValue();
            if (key.getKeyCode() != saved.keyCode || key.getKeyModifier() != saved.modifier) return true;
        }
        return false;
    }

    void captureSnapshot() {
        this.initialSensitivity = options == null ? 0.5F : options.mouseSensitivity;
        this.initialInvertMouse = options != null && options.invertMouse;
        this.initialTouchscreen = options != null && options.touchscreen;
        this.initialAutoJump = options != null && options.autoJump;
        for (KeyBinding kb : this.allBindings) {
            this.initialSnapshot.put(kb, new SavedKey(kb.getKeyCode(), kb.getKeyModifier()));
        }
    }

    public void restoreInitialSnapshot() {
        for (Map.Entry<KeyBinding, SavedKey> entry : initialSnapshot.entrySet()) {
            KeyBinding kb = entry.getKey();
            SavedKey saved = entry.getValue();
            kb.setKeyModifierAndCode(saved.modifier, saved.keyCode);
            if (options != null) {
                options.setOptionKeyBinding(kb, saved.keyCode);
            }
        }
        if (options != null) {
            options.mouseSensitivity = initialSensitivity;
            options.invertMouse = initialInvertMouse;
            options.touchscreen = initialTouchscreen;
            options.autoJump = initialAutoJump;
            options.saveOptions();
        }
        KeyBinding.resetKeyBindingArrayAndHash();
        recomputeConflictsAndCategories();
    }

    private static final class SavedKey {
        private final int keyCode;
        private final KeyModifier modifier;

        private SavedKey(int keyCode, KeyModifier modifier) {
            this.keyCode = keyCode;
            this.modifier = modifier == null ? KeyModifier.NONE : modifier;
        }
    }

    public GameSettings options() { return options; }

    public List<KeyBinding> allBindings() { return Collections.unmodifiableList(allBindings); }

    public List<CategorySummary> categories() { return Collections.unmodifiableList(categories); }

    public String selectedCategory() { return selectedCategory; }

    public void selectedCategory(String category) {
        this.selectedCategory = category == null || category.isEmpty() ? ALL_CATEGORIES : category;
    }

    public FilterMode filterMode() { return filterMode; }

    public void filterMode(FilterMode mode) {
        this.filterMode = mode == null ? FilterMode.ALL : mode;
    }

    public String searchQuery() { return searchQuery; }

    public void searchQuery(String query) {
        this.searchQuery = query == null ? "" : query;
    }

    public boolean isKeyLookupActive() { return keyLookupActive; }

    public void setKeyLookupActive(boolean active) {
        this.keyLookupActive = active;
        if (!active) {
            this.lookupKeyCode = 0;
            this.lookupModifier = KeyModifier.NONE;
        }
    }

    public int lookupKeyCode() { return lookupKeyCode; }

    public KeyModifier lookupModifier() { return lookupModifier; }

    public void setLookupKey(int keyCode, KeyModifier modifier) {
        this.lookupKeyCode = keyCode;
        this.lookupModifier = modifier == null ? KeyModifier.NONE : modifier;
    }

    public void clearLookupKey() {
        this.lookupKeyCode = 0;
        this.lookupModifier = KeyModifier.NONE;
    }

    public int visualSelectedKeyCode() { return visualSelectedKeyCode; }

    public KeyModifier visualSelectedModifier() { return visualSelectedModifier; }

    public boolean hasVisualSelectedKey() { return visualSelectedKeyCode != 0; }

    public void setVisualSelectedKey(int keyCode, KeyModifier modifier) {
        this.visualSelectedKeyCode = keyCode;
        this.visualSelectedModifier = modifier == null ? KeyModifier.NONE : modifier;
    }

    public void clearVisualSelectedKey() {
        this.visualSelectedKeyCode = 0;
        this.visualSelectedModifier = KeyModifier.NONE;
    }

    public List<KeyBinding> bindingsForKey(int keyCode, KeyModifier modifier) {
        if (keyCode == 0) return Collections.emptyList();
        KeyModifier targetMod = modifier == null ? KeyModifier.NONE : modifier;
        List<KeyBinding> out = new ArrayList<>();
        for (KeyBinding binding : allBindings) {
            if (binding.getKeyCode() == keyCode && binding.getKeyModifier() == targetMod) {
                out.add(binding);
            }
        }
        return out;
    }

    public KeyVisualState keyVisualState(int keyCode, KeyModifier modifier) {
        List<KeyBinding> list = bindingsForKey(keyCode, modifier);
        if (list.isEmpty()) return KeyVisualState.UNBOUND;
        if (list.size() > 1) return KeyVisualState.CONFLICT;
        for (KeyBinding binding : list) {
            if (hasConflict(binding)) return KeyVisualState.CONFLICT;
        }
        return KeyVisualState.BOUND;
    }

    public int bindingCountForModifier(KeyModifier modifier) {
        KeyModifier targetMod = modifier == null ? KeyModifier.NONE : modifier;
        int count = 0;
        for (KeyBinding binding : allBindings) {
            if (binding.getKeyCode() != 0 && binding.getKeyModifier() == targetMod) {
                count++;
            }
        }
        return count;
    }

    public int unbindKey(int keyCode, KeyModifier modifier) {
        List<KeyBinding> targets = bindingsForKey(keyCode, modifier);
        if (targets.isEmpty()) return 0;
        for (KeyBinding binding : targets) {
            binding.setKeyModifierAndCode(KeyModifier.NONE, 0);
            if (options != null) {
                options.setOptionKeyBinding(binding, 0);
            }
        }
        KeyBinding.resetKeyBindingArrayAndHash();
        recomputeConflictsAndCategories();
        return targets.size();
    }

    public List<KeyBinding> conflictsOf(KeyBinding binding) {
        List<KeyBinding> list = conflicts.get(binding);
        return list == null ? Collections.emptyList() : list;
    }

    public boolean hasConflict(KeyBinding binding) {
        return !conflictsOf(binding).isEmpty();
    }

    public boolean isModified(KeyBinding binding) {
        return binding.getKeyCode() != binding.getKeyCodeDefault()
                || binding.getKeyModifier() != binding.getKeyModifierDefault();
    }

    public int totalConflictCount() {
        int count = 0;
        for (KeyBinding binding : allBindings) {
            if (hasConflict(binding)) count++;
        }
        return count;
    }

    public void recomputeConflictsAndCategories() {
        conflicts.clear();
        int n = allBindings.size();
        for (int i = 0; i < n; i++) {
            KeyBinding a = allBindings.get(i);
            if (a.getKeyCode() == 0) continue;
            for (int j = i + 1; j < n; j++) {
                KeyBinding b = allBindings.get(j);
                if (b.getKeyCode() == 0) continue;
                if (a.conflicts(b) || b.conflicts(a)) {
                    conflicts.computeIfAbsent(a, k -> new ArrayList<>()).add(b);
                    conflicts.computeIfAbsent(b, k -> new ArrayList<>()).add(a);
                }
            }
        }

        Map<String, int[]> counts = new LinkedHashMap<>();
        for (KeyBinding binding : allBindings) {
            int[] pair = counts.computeIfAbsent(binding.getKeyCategory(), k -> new int[2]);
            pair[0]++;
            if (hasConflict(binding)) pair[1]++;
        }
        categories.clear();
        for (Map.Entry<String, int[]> entry : counts.entrySet()) {
            categories.add(new CategorySummary(
                    entry.getKey(),
                    translate(entry.getKey()),
                    entry.getValue()[0],
                    entry.getValue()[1]));
        }
    }

    public List<KeyBinding> filteredBindings() {
        List<KeyBinding> out = new ArrayList<>();
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        ControlsControllerExtension controller = ControlsControllerExtensions.current();
        for (KeyBinding binding : allBindings) {
            if (!ALL_CATEGORIES.equals(selectedCategory)
                    && !selectedCategory.equals(binding.getKeyCategory())) {
                continue;
            }
            if (!matchesFilter(binding, controller)) {
                continue;
            }
            if (lookupKeyCode != 0 && !matchesLookupKey(binding)) {
                continue;
            }
            if (visualSelectedKeyCode != 0 && !matchesVisualSelectedKey(binding)) {
                continue;
            }
            if (!q.isEmpty() && !matchesQuery(binding, q, controller)) {
                continue;
            }
            out.add(binding);
        }
        return out;
    }

    private boolean matchesFilter(KeyBinding binding, @Nullable ControlsControllerExtension controller) {
        switch (filterMode) {
            case CONFLICTS:
                return hasConflict(binding);
            case UNBOUND:
                return binding.getKeyCode() == 0;
            case MODIFIED:
                return isModified(binding);
            case CONTROLLER_BOUND:
                return controller != null && controller.hasBinding(binding.getKeyDescription());
            case CONTROLLER_CONFLICTS:
                return controller != null && controller.bindingUseCount(binding.getKeyDescription()) > 1;
            case ALL:
            default:
                return true;
        }
    }

    private boolean matchesLookupKey(KeyBinding binding) {
        if (binding.getKeyCode() != lookupKeyCode) return false;
        return lookupModifier == KeyModifier.NONE || binding.getKeyModifier() == lookupModifier;
    }

    private boolean matchesVisualSelectedKey(KeyBinding binding) {
        return binding.getKeyCode() == visualSelectedKeyCode
                && binding.getKeyModifier() == visualSelectedModifier;
    }

    private boolean matchesQuery(KeyBinding binding, String queryLower,
                                 @Nullable ControlsControllerExtension controller) {
        if (containsIgnoreCase(translate(binding.getKeyDescription()), queryLower)) return true;
        if (containsIgnoreCase(binding.getKeyDescription(), queryLower)) return true;
        if (containsIgnoreCase(translate(binding.getKeyCategory()), queryLower)) return true;
        if (containsIgnoreCase(binding.getDisplayName(), queryLower)) return true;
        if (controller != null) {
            String ctrlLabel = controller.bindingLabel(binding.getKeyDescription());
            if (!ctrlLabel.isEmpty() && containsIgnoreCase(ctrlLabel, queryLower)) return true;
        }
        return false;
    }

    public void setBinding(KeyBinding binding, int keyCode, KeyModifier modifier) {
        KeyModifier effectiveModifier = KeyModifier.isKeyCodeModifier(keyCode) || modifier == null
                ? KeyModifier.NONE
                : modifier;
        binding.setKeyModifierAndCode(effectiveModifier, keyCode);
        if (options != null) {
            options.setOptionKeyBinding(binding, keyCode);
        }
        KeyBinding.resetKeyBindingArrayAndHash();
        recomputeConflictsAndCategories();
    }

    public void unbind(KeyBinding binding) {
        setBinding(binding, 0, KeyModifier.NONE);
    }

    public void resetBinding(KeyBinding binding) {
        setBinding(binding, binding.getKeyCodeDefault(), binding.getKeyModifierDefault());
    }

    public void resetCategory(String category) {
        for (KeyBinding binding : allBindings) {
            if (ALL_CATEGORIES.equals(category) || category.equals(binding.getKeyCategory())) {
                binding.setKeyModifierAndCode(binding.getKeyModifierDefault(), binding.getKeyCodeDefault());
                if (options != null) {
                    options.setOptionKeyBinding(binding, binding.getKeyCodeDefault());
                }
            }
        }
        KeyBinding.resetKeyBindingArrayAndHash();
        if (options != null) options.saveOptions();
        recomputeConflictsAndCategories();
    }

    public void resetAll() {
        resetCategory(ALL_CATEGORIES);
    }

    public void saveOptions() {
        KeyBinding.resetKeyBindingArrayAndHash();
        if (options != null) options.saveOptions();
    }

    public static String translate(String key) {
        if (key == null || key.isEmpty()) return "";
        try {
            String translated = I18n.format(key);
            return translated == null || translated.isEmpty() ? key : translated;
        } catch (Throwable ignored) {
            return key;
        }
    }

    private static boolean containsIgnoreCase(String value, String needleLower) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needleLower);
    }
}
