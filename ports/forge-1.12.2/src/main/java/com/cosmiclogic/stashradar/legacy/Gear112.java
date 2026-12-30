package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadarGear;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/** Enchantments and wear of real items (1.12.0), for {@link StashRadarGear}. */
final class Gear112 {

    static final String MINECRAFT = "1.12.2";

    private Gear112() {
    }

    /** Id and level of everything on this item; for enchanted books what they'd put on one. */
    static Map<String, Integer> enchantments(ItemStack stack) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<Enchantment, Integer> e : EnchantmentHelper.getEnchantments(stack).entrySet()) {
            if (e.getKey() != null) {
                out.put(String.valueOf(e.getKey().getRegistryName()), e.getValue());
            }
        }
        return out;
    }

    static Predicate<ItemStack> of(StashRadarGear gear) {
        return gear.worn ? stack -> stack.isItemStackDamageable() && gear.matches(stack.getItemDamage(), stack.getMaxDamage())
                : stack -> gear.matches(enchantments(stack));
    }

    static String detail(StashRadarGear gear, ItemStack stack) {
        return stack.getDisplayName() + ": "
                + (gear.worn ? StashRadarGear.left(stack.getItemDamage(), stack.getMaxDamage()) : gear.describe(enchantments(stack)));
    }

    /** The search with this text, or null when it's an item ("enchanted book") or something else. */
    static StashRadarGear parse(String text) {
        StashRadarGear gear = StashRadarGear.parse(text);
        return gear == null || FindCommand112.isItem(text) ? null : gear;
    }
}
