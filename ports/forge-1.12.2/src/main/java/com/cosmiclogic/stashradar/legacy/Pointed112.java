package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadarLists;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityItemFrame;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** The item a player holds or looks at (1.8.0), for the commands and for the keys on the player's own game. */
final class Pointed112 {

    private static final double REACH = 20;

    private Pointed112() {
    }

    /** The item in the main hand, else the off hand, else what the player looks at. Empty when there's nothing. */
    static ItemStack held(EntityPlayer player) {
        ItemStack stack = player.getHeldItemMainhand();
        if (stack.isEmpty()) {
            stack = player.getHeldItemOffhand();
        }
        return stack.isEmpty() ? looked(player.world, player) : stack;
    }

    /** What the player looks at: the item in an item frame, an item on the ground, or the block itself. */
    static ItemStack looked(World world, Entity viewer) {
        Vec3d eye = viewer.getPositionEyes(1.0f);
        Vec3d end = eye.add(viewer.getLook(1.0f).scale(REACH));
        ItemStack found = ItemStack.EMPTY;
        double nearest = REACH * REACH;
        RayTraceResult hit = world.rayTraceBlocks(eye, end, false, false, false);
        if (hit != null && hit.typeOfHit == RayTraceResult.Type.BLOCK) {
            nearest = hit.hitVec.squareDistanceTo(eye);
            IBlockState state = world.getBlockState(hit.getBlockPos());
            Item item = Item.getItemFromBlock(state.getBlock());
            if (item == Items.AIR) {
                item = state.getBlock().getItemDropped(state, new java.util.Random(0), 0);   // doors, redstone, crops
            }
            found = item == null || item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, 1, state.getBlock().damageDropped(state));
        }
        for (Entity e : world.getEntitiesWithinAABB(Entity.class, viewer.getEntityBoundingBox().grow(REACH + 1))) {
            ItemStack shown = e instanceof EntityItemFrame ? ((EntityItemFrame) e).getDisplayedItem()
                    : e instanceof EntityItem ? ((EntityItem) e).getItem() : ItemStack.EMPTY;
            RayTraceResult at = shown.isEmpty() ? null : e.getEntityBoundingBox().grow(0.1).calculateIntercept(eye, end);
            // A little closer than the block: a frame is flat against the wall it hangs on.
            if (at != null && at.hitVec.squareDistanceTo(eye) <= nearest + 0.05) {
                nearest = at.hitVec.squareDistanceTo(eye);
                found = shown;
            }
        }
        return found;
    }

    /** The item's own name, without a name from an anvil: "Blue Wool", "Potion of Healing". */
    static String name(ItemStack stack) {
        return stack.getItem().getItemStackDisplayName(stack);
    }

    /** The same item, and the same kind of it (1.12.2 has all wool colors, planks and potions as one item). */
    static Predicate<ItemStack> like(ItemStack stack) {
        String name = name(stack);
        return other -> other.getItem() == stack.getItem() && name(other).equals(name);
    }

    /** True when the id alone would find other things too: blue and red wool are both "wool" on 1.12.2. */
    static boolean needsName(ItemStack stack) {
        return stack.getHasSubtypes() || !name(stack).equals(name(new ItemStack(stack.getItem())));
    }

    /**
     * The list that fills up the hotbar and the off hand again ("all 64 torch"), or null when nothing is running low.
     *
     * @param names false for servers with Stash Radar Plugin, which know these kinds by id only
     */
    static String refill(EntityPlayer player, boolean names) {
        List<StashRadarLists.Stack> carried = new ArrayList<>();
        for (int i = 0; i < player.inventory.getSizeInventory(); i++) {
            ItemStack stack = player.inventory.getStackInSlot(i);
            if (!stack.isEmpty()) {
                String id = names && needsName(stack) ? name(stack).replace(',', ' ').replace("\"", "") : ContainerSearch112.itemId(stack.getItem());
                // 0-8 is the hotbar, 40 the off hand
                carried.add(new StashRadarLists.Stack(id, stack.getCount(), stack.getMaxStackSize(), i < 9 || i == 40));
            }
        }
        return StashRadarLists.refill(carried);
    }
}
