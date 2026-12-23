package neofontrender.addons.hud;

import net.minecraft.init.Items;
import net.minecraft.init.PotionTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.PotionType;
import net.minecraft.potion.PotionUtils;
import net.minecraftforge.fml.common.Loader;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/** Shared by the tooltip layout and both HUD styles. No LemonSkin dependency. */
public record DrinkValues(int water, float hydration, float dirtyChance) {
    private static final String API = "com.charles445.simpledifficulty.api.";
    private static final class Holder {
        static final Adapter ADAPTER = resolve();
        static Adapter resolve() {
            if (!Loader.isModLoaded("simpledifficulty")) return null;
            try { return new Adapter(); }
            catch (ReflectiveOperationException | LinkageError ignored) { return null; }
        }
    }

    float waterGain(float current) {
        return Math.max(0, Math.min(20 - current, water));
    }

    float hydrationGain(float current, float saturated) {
        if (current >= 20) return 0;
        return Math.max(0, Math.min(current + waterGain(current) - saturated, hydration));
    }

    public static DrinkValues of(ItemStack stack) {
        if (stack == null || stack.isEmpty() || Holder.ADAPTER == null) return null;
        try {
            DrinkValues result = Holder.ADAPTER.read(stack);
            if (result == null || result.water <= 0) return null;
            return Holder.ADAPTER.effectiveRisk(result);
        } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }

    private static final class Adapter {
        final Class<?> base = Class.forName("com.charles445.simpledifficulty.item.ItemDrinkBase");
        final Method water = base.getMethod("getThirstLevel", ItemStack.class);
        final Method hydration = base.getMethod("getSaturationLevel", ItemStack.class);
        final Method chance = base.getMethod("getDirtyChance", ItemStack.class);
        final Method enabled = Class.forName(API + "config.QuickConfig").getMethod("isThirstEnabled");
        final Field entries = Class.forName(API + "config.JsonConfig").getField("consumableThirst");
        final Class<?> entry = Class.forName(API + "config.json.JsonConsumableThirst");
        final Method matches = entry.getMethod("matches", ItemStack.class);
        final Field amount = entry.getField("amount"), saturation = entry.getField("saturation"), dirty = entry.getField("thirstyChance");
        final Class<?> type = Class.forName(API + "thirst.ThirstEnum");
        final Method thirst = type.getMethod("getThirst"), sat = type.getMethod("getSaturation"), risk = type.getMethod("getThirstyChance");
        final Field potions = Class.forName(API + "SDPotions").getField("potionTypes");

        final Object thirstConfig;
        final Field parasites, parasiteChance;

        Adapter() throws ReflectiveOperationException {
            Object config = null;
            Field enabled = null, probability = null;
            try {
                Object server = Class.forName("com.charles445.simpledifficulty.config.ModConfig").getField("server").get(null);
                config = server.getClass().getField("thirst").get(server);
                enabled = config.getClass().getField("thirstParasites");
                probability = config.getClass().getField("thirstParasitesChance");
            } catch (ReflectiveOperationException ignored) { /* older SD */ }
            thirstConfig = config;
            parasites = enabled;
            parasiteChance = probability;
        }

        // Reforged 0.8.5 treats 0.75 as a parasite gate, not a flat probability of thirst.
        DrinkValues effectiveRisk(DrinkValues raw) throws IllegalAccessException {
            if (raw.dirtyChance != 0.75F || parasiteChance == null) return raw;
            float chance = parasites.getBoolean(thirstConfig) ? ((Number) parasiteChance.get(thirstConfig)).floatValue() : 0;
            return new DrinkValues(raw.water, raw.hydration, raw.dirtyChance * chance);
        }

        DrinkValues read(ItemStack stack) throws ReflectiveOperationException {
            if (!(boolean) enabled.invoke(null)) return null;
            var item = stack.getItem();
            if (entries.get(null) instanceof Map<?, ?> map && map.get(String.valueOf(item.getRegistryName())) instanceof Iterable<?> list) {
                for (Object value : list) {
                    if (entry.isInstance(value) && (boolean) matches.invoke(value, stack))
                        return new DrinkValues(amount.getInt(value), saturation.getFloat(value), dirty.getFloat(value));
                }
            }
            if (base.isInstance(item)) return new DrinkValues((int) water.invoke(item, stack),
                    (float) hydration.invoke(item, stack), (float) chance.invoke(item, stack));
            if (item != Items.POTIONITEM) return null;
            PotionType potion = PotionUtils.getPotionFromItem(stack);
            if (potion == PotionTypes.EMPTY || potion.getRegistryName() == null) return null;
            if (!"minecraft".equals(potion.getRegistryName().getNamespace())
                    && !(potions.get(null) instanceof Map<?, ?> known && known.containsValue(potion))) return null;
            boolean plain = potion == PotionTypes.WATER || potion == PotionTypes.MUNDANE
                    || potion == PotionTypes.AWKWARD || potion == PotionTypes.THICK;
            Object kind = type.getField(plain ? "NORMAL" : "POTION").get(null);
            return new DrinkValues((int) thirst.invoke(kind), (float) sat.invoke(kind), (float) risk.invoke(kind));
        }
    }
}
