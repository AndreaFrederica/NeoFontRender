package neofontrender.addons.hud;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.init.MobEffects;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.PotionEffect;
import java.lang.reflect.Field;

/** One stack-aware food resolver for tooltips, health and hunger. */
public record FoodValues(float hunger, float modifier, PotionEffect effect) {
    private static final Field EFFECT = effectField();
    private static final java.util.Map<net.minecraft.item.Item, java.util.function.Function<ItemStack, PotionEffect>> EFFECTS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** Optional stack-sensitive effects for mod foods whose effects are not stored on ItemFood. */
    public static void registerEffect(net.minecraft.item.Item item, java.util.function.Function<ItemStack, PotionEffect> effect) {
        EFFECTS.put(item, effect);
    }
    private static Field effectField() {
        for (Field field : ItemFood.class.getDeclaredFields()) {
            if (field.getType() == PotionEffect.class && field.trySetAccessible()) return field;
        }
        return null;
    }
    public static FoodValues of(ItemStack stack, EntityPlayer player) {
        if (stack == null || stack.isEmpty()) return null;
        var dynamic = AppleCoreCompat.foodValue(stack, player);
        ItemFood food = stack.getItem() instanceof ItemFood f ? f : null;
        if (dynamic == null && food == null) return null;
        PotionEffect effect = null;
        var provider = EFFECTS.get(stack.getItem());
        if (provider != null) effect = provider.apply(stack);
        else if (stack.getItem() == Items.GOLDEN_APPLE) effect = stack.getMetadata() == 1
                ? new PotionEffect(MobEffects.REGENERATION, 400, 1) : new PotionEffect(MobEffects.REGENERATION, 100, 1);
        else if (food != null && EFFECT != null) try { effect = (PotionEffect) EFFECT.get(food); }
        catch (IllegalAccessException ignored) { }
        return dynamic != null ? new FoodValues(dynamic.hunger, dynamic.saturationModifier, effect)
                : new FoodValues(food.getHealAmount(stack), food.getSaturationModifier(stack), effect);
    }
    static FoodValues held(EntityPlayer player) {
        FoodValues food = of(player.getHeldItemMainhand(), player);
        return food == null ? of(player.getHeldItemOffhand(), player) : food;
    }
    public boolean harmful() { return effect != null && effect.getPotion().isBadEffect(); }
    public float saturation() { return 2 * hunger * modifier; }

    static float healing(EntityPlayer player) {
        if (!NutritionOptions.HEALTH_PREVIEW.on() || !player.shouldHeal()) return 0;
        FoodValues held = held(player);
        if (held == null || held.harmful()) return 0;
        float heal = 0;
        if (player.canEat(false) && player.world.getGameRules().getBoolean("naturalRegeneration")) {
            float food = Math.min(AppleCoreCompat.maximumHunger(player), player.getFoodStats().getFoodLevel() + held.hunger);
            float sat = Math.min(food, NutritionClient.saturation(player) + held.saturation());
            heal = estimatedRegen(food, sat, NutritionClient.exhaustion(player), AppleCoreCompat.maximumExhaustion(player));
        }
        if (held.effect != null && held.effect.getPotion() == MobEffects.REGENERATION)
            heal += held.effect.getDuration() / Math.max(1, 50 >> Math.min(30, held.effect.getAmplifier()));
        return Math.min(heal, player.getMaxHealth() - player.getHealth());
    }

    // Bound the simulation for modded stats and tiny fractional saturation values.
    static float estimatedRegen(float food, float sat, float spent, float limit) {
        if (!Float.isFinite(food + sat + spent + limit) || limit <= 0 || spent < 0) return 0;
        float heal = 0;
        for (int step = 0; step < 256 && food >= 18; step++) {
            if (spent > limit) {
                spent -= limit;
                if (sat > 0) sat = Math.max(0, sat - 1); else food--;
            } else if (food >= 20 && sat > 0) {
                double cost = Math.min(6, sat);
                double total = (Math.floor((limit - spent) / cost) + 1) * cost;
                heal += (float) (total / 6);
                spent = Math.max(Math.nextUp(limit), (float) (spent + total));
            } else {
                heal++;
                spent += 6;
            }
        }
        return heal;
    }
}
