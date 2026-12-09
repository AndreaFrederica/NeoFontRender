package neofontrender.addons.controls;

import net.minecraft.client.resources.I18n;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import net.minecraft.util.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Indexes all Minecraft & modded CreativeTabs categories plus a deduplicated "All Items" view
 * for fast per-category and global item search.
 */
final class CreativeItemCatalog {
    static final class ItemEntry {
        private final ItemStack stack;
        private final String id;
        private final String displayName;
        private final String searchIndex;

        private ItemEntry(ItemStack stack, String id, String displayName) {
            this.stack = stack;
            this.id = id;
            this.displayName = displayName;
            this.searchIndex = (displayName + " " + id).toLowerCase(Locale.ROOT);
        }

        ItemStack stack() { return stack; }
        String id() { return id; }
        String displayName() { return displayName; }

        boolean matches(String queryLower) {
            return queryLower.isEmpty() || searchIndex.contains(queryLower);
        }
    }

    static final class Category {
        private final String id;
        private final String title;
        private final ItemStack icon;
        private final List<ItemEntry> items;

        private Category(String id, String title, ItemStack icon, List<ItemEntry> items) {
            this.id = id;
            this.title = title;
            this.icon = icon;
            this.items = Collections.unmodifiableList(items);
        }

        String id() { return id; }
        String title() { return title; }
        ItemStack icon() { return icon; }
        List<ItemEntry> items() { return items; }
    }

    private final List<Category> categories;

    private CreativeItemCatalog(List<Category> categories) {
        this.categories = Collections.unmodifiableList(categories);
    }

    List<Category> categories() {
        return categories;
    }

    static CreativeItemCatalog build(String allCategoryTitle) {
        List<Category> tabCategories = new ArrayList<>();
        Map<String, ItemEntry> allMap = new LinkedHashMap<>();

        for (CreativeTabs tab : CreativeTabs.CREATIVE_TAB_ARRAY) {
            if (tab == null || tab == CreativeTabs.SEARCH
                    || tab == CreativeTabs.INVENTORY || tab == CreativeTabs.HOTBAR) {
                continue;
            }
            NonNullList<ItemStack> raw = NonNullList.create();
            try {
                tab.displayAllRelevantItems(raw);
            } catch (Throwable ignored) {
                continue;
            }
            List<ItemEntry> entries = new ArrayList<>(raw.size());
            for (ItemStack stack : raw) {
                ItemEntry entry = toEntry(stack);
                if (entry == null) continue;
                entries.add(entry);
                allMap.putIfAbsent(entry.id(), entry);
            }
            if (entries.isEmpty()) continue;

            String title = translateTab(tab);
            ItemStack icon = safeTabIcon(tab, entries.get(0).stack());
            tabCategories.add(new Category(tab.getTabLabel(), title, icon, entries));
        }

        // Include any registered items not exposed by a CreativeTab so global search is complete.
        for (Item item : Item.REGISTRY) {
            if (item == null) continue;
            ItemStack base = new ItemStack(item);
            ItemEntry entry = toEntry(base);
            if (entry != null) {
                allMap.putIfAbsent(entry.id(), entry);
            }
        }

        List<Category> result = new ArrayList<>(tabCategories.size() + 1);
        ItemStack allIcon = !allMap.isEmpty() ? allMap.values().iterator().next().stack() : ItemStack.EMPTY;
        result.add(new Category("__all__", allCategoryTitle, allIcon, new ArrayList<>(allMap.values())));
        result.addAll(tabCategories);
        return new CreativeItemCatalog(result);
    }

    @Nullable
    private static ItemEntry toEntry(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        ResourceLocation reg = stack.getItem().getRegistryName();
        if (reg == null) return null;
        int meta = stack.getMetadata();
        String id = meta > 0 ? (reg + "@" + meta) : reg.toString();
        String name;
        try {
            name = stack.getDisplayName();
        } catch (Throwable ignored) {
            name = id;
        }
        return new ItemEntry(stack.copy(), id, name == null ? id : name);
    }

    private static String translateTab(CreativeTabs tab) {
        String key = tab.getTranslationKey();
        if (key == null || key.isEmpty()) return tab.getTabLabel();
        try {
            String translated = I18n.format(key);
            return translated == null || translated.equals(key) ? tab.getTabLabel() : translated;
        } catch (Throwable ignored) {
            return tab.getTabLabel();
        }
    }

    private static ItemStack safeTabIcon(CreativeTabs tab, ItemStack fallback) {
        try {
            ItemStack icon = tab.getIcon();
            return icon == null || icon.isEmpty() ? fallback : icon;
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
