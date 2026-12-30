package com.cosmiclogic.stashradar.search;

import com.cosmiclogic.stashradar.StashRadarGear;
import com.cosmiclogic.stashradar.StashRadarLists;
import com.cosmiclogic.stashradar.StashRadarSlots;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
//#if MC >= 1.18.2
import net.minecraft.tags.TagKey;
//#endif

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** One thing that was searched for, as the slots of an open chest need it (1.9.0). */
public final class SlotMatch {

    public final Predicate<ItemStack> match;
    public final String name;
    public final int amount;

    private SlotMatch(Predicate<ItemStack> match, String name, int amount) {
        this.match = match;
        this.name = name;
        this.amount = amount;
    }

    /** {@code typed} is what follows "/find ". Empty when it isn't a search. */
    public static List<SlotMatch> of(String typed) {
        List<SlotMatch> out = new ArrayList<>();
        for (StashRadarLists.Want w : StashRadarSlots.wants(typed, words -> Ids.findItem(words.trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_')) != null)) {
            StashRadarGear gear = Gear.parse(w.text);
            if (gear != null) {
                out.add(new SlotMatch(Gear.of(gear), gear.shortTitle(), w.amount));
                continue;
            }
            Item item = Ids.findItem(w.text);
            if (item != null) {
                out.add(new SlotMatch(ContainerSearch.of(item), new ItemStack(item).getHoverName().getString(), w.amount));
            } else if (w.text.startsWith("#")) {
                Predicate<ItemStack> tag = tagged(w.text.substring(1));
                if (tag != null) {
                    out.add(new SlotMatch(tag, w.text.replace("#minecraft:", "#"), w.amount));
                }
            } else {
                out.add(new SlotMatch(ContainerSearch.named(w.text.replace("\"", "")), w.text, w.amount));
            }
        }
        return out;
    }

    /** How many of it this stack is, or holds (a shulker box, a bundle). */
    public int count(ItemStack stack) {
        return ContainerSearch.count(stack, match, true, 0);
    }

    private static Predicate<ItemStack> tagged(String id) {
        //#if MC >= 1.21.11
        net.minecraft.resources.Identifier key = net.minecraft.resources.Identifier.tryParse(id);
        //#else
        net.minecraft.resources.ResourceLocation key = net.minecraft.resources.ResourceLocation.tryParse(id);
        //#endif
        if (key == null) {
            return null;
        }
        //#if MC >= 1.19.3
        TagKey<Item> tag = TagKey.create(net.minecraft.core.registries.Registries.ITEM, key);
        return stack -> stack.is(tag);
        //#elif MC >= 1.18.2
        TagKey<Item> tag = TagKey.create(net.minecraft.core.Registry.ITEM_REGISTRY, key);
        return stack -> stack.is(tag);
        //#else
        net.minecraft.tags.Tag<Item> tag = net.minecraft.tags.ItemTags.getAllTags().getTag(key);
        return tag == null ? null : stack -> tag.contains(stack.getItem());
        //#endif
    }
}
