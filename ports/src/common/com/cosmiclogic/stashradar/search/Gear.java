package com.cosmiclogic.stashradar.search;

import com.cosmiclogic.stashradar.StashRadarGear;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
//#if MC >= 1.20.5
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.enchantment.ItemEnchantments;
//#else
import net.minecraft.world.item.enchantment.EnchantmentHelper;
//#endif
//#if MC >= 1.19.3 && MC < 1.20.5
import net.minecraft.core.registries.BuiltInRegistries;
//#elif MC < 1.19.3
import net.minecraft.core.Registry;
//#endif

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/** Enchantments and wear of real items (1.12.0), for {@link StashRadarGear}. */
public final class Gear {

    /** For the list of enchantments this version has. */
    //#if MC >= 1.21.11
    public static final String MINECRAFT = "1.21.11";
    //#elif MC >= 1.21
    public static final String MINECRAFT = "1.21";
    //#elif MC >= 1.19
    public static final String MINECRAFT = "1.19";
    //#else
    public static final String MINECRAFT = "1.16";
    //#endif

    private Gear() {
    }

    /** Id and level of everything on this item; for enchanted books what they'd put on one. */
    public static Map<String, Integer> enchantments(ItemStack stack) {
        Map<String, Integer> out = new LinkedHashMap<>();
        //#if MC >= 1.20.5
        add(out, stack.get(DataComponents.ENCHANTMENTS));
        add(out, stack.get(DataComponents.STORED_ENCHANTMENTS));
        //#else
        for (Map.Entry<Enchantment, Integer> e : EnchantmentHelper.getEnchantments(stack).entrySet()) {
            //#if MC >= 1.19.3
            out.put(String.valueOf(BuiltInRegistries.ENCHANTMENT.getKey(e.getKey())), e.getValue());
            //#else
            out.put(String.valueOf(Registry.ENCHANTMENT.getKey(e.getKey())), e.getValue());
            //#endif
        }
        //#endif
        return out;
    }

    //#if MC >= 1.20.5
    private static void add(Map<String, Integer> out, ItemEnchantments enchantments) {
        if (enchantments != null) {
            for (it.unimi.dsi.fastutil.objects.Object2IntMap.Entry<Holder<Enchantment>> e : enchantments.entrySet()) {
                out.put(e.getKey().getRegisteredName(), e.getIntValue());
            }
        }
    }
    //#endif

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
