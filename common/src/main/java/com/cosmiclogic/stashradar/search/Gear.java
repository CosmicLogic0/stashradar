package com.cosmiclogic.stashradar.search;

import com.cosmiclogic.stashradar.StashRadarGear;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.enchantment.ItemEnchantments;









import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/** Enchantments and wear of real items (1.12.0), for {@link StashRadarGear}. */
public final class Gear {

    /** For the list of enchantments this version has. */



    public static final String MINECRAFT = "1.21";






    private Gear() {
    }

    /** Id and level of everything on this item; for enchanted books what they'd put on one. */
    public static Map<String, Integer> enchantments(ItemStack stack) {
        Map<String, Integer> out = new LinkedHashMap<>();

        add(out, stack.get(DataComponents.ENCHANTMENTS));
        add(out, stack.get(DataComponents.STORED_ENCHANTMENTS));









        return out;
    }


    private static void add(Map<String, Integer> out, ItemEnchantments enchantments) {
        if (enchantments != null) {
            for (it.unimi.dsi.fastutil.objects.Object2IntMap.Entry<Holder<Enchantment>> e : enchantments.entrySet()) {
                out.put(e.getKey().getRegisteredName(), e.getIntValue());
            }
        }
    }


    public static Predicate<ItemStack> of(StashRadarGear gear) {
        return gear.worn ? stack -> stack.isDamageableItem() && gear.matches(stack.getDamageValue(), stack.getMaxDamage())
                : stack -> gear.matches(enchantments(stack));
    }

    /** "Diamond Sword: Sharpness IV, Mending" or "Diamond Pickaxe: 12% left". */
    public static String detail(StashRadarGear gear, ItemStack stack) {
        return stack.getHoverName().getString() + ": "
                + (gear.worn ? StashRadarGear.left(stack.getDamageValue(), stack.getMaxDamage()) : gear.describe(enchantments(stack)));
    }

    /** The search with this text, or null when it's an item ("enchanted book") or something else. */
    public static StashRadarGear parse(String text) {
        StashRadarGear gear = StashRadarGear.parse(text);
        return gear == null || Ids.findItem(text.trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_')) != null ? null : gear;
    }
}
