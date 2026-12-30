package com.cosmiclogic.stashradar.search;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The item a player holds or looks at (1.8.0). Used by the server's commands and by the keys on the player's own game,
 * so both pick the same thing.
 */
public final class Pointed {

    /** How far away the thing you look at may be, in blocks. */
    public static final double REACH = 20;

    private Pointed() {
    }

    /** The item in the main hand, else the off hand, else what the player looks at. Empty when there's nothing. */
    public static ItemStack held(Level level, Player player) {
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty()) {
            stack = player.getOffhandItem();
        }
        return stack.isEmpty() ? looked(level, player) : stack;
    }

    /** What the player looks at: the item in an item frame, an item on the ground, or the block itself. */
    public static ItemStack looked(Level level, Entity viewer) {
        //#if MC >= 1.17
        Vec3 eye = viewer.getEyePosition();
        //#else
        Vec3 eye = viewer.getEyePosition(1.0f);
        //#endif
        Vec3 end = eye.add(viewer.getViewVector(1.0f).scale(REACH));
        ItemStack found = ItemStack.EMPTY;
        double nearest = REACH * REACH;
        HitResult hit = viewer.pick(REACH, 1.0f, false);
        if (hit instanceof BlockHitResult && hit.getType() == HitResult.Type.BLOCK) {
            nearest = hit.getLocation().distanceToSqr(eye);
            // Blocks without an item of their own (water, fire) give air, which is an empty stack.
            found = new ItemStack(level.getBlockState(((BlockHitResult) hit).getBlockPos()).getBlock().asItem());
        }
        for (Entity e : level.getEntitiesOfClass(Entity.class, viewer.getBoundingBox().inflate(REACH + 1), x -> x instanceof ItemFrame || x instanceof ItemEntity)) {
            ItemStack shown = e instanceof ItemFrame ? ((ItemFrame) e).getItem() : ((ItemEntity) e).getItem();
            Vec3 at = shown.isEmpty() ? null : e.getBoundingBox().inflate(0.1).clip(eye, end).orElse(null);
            // A little closer than the block: a frame is flat against the wall it hangs on.
            if (at != null && at.distanceToSqr(eye) <= nearest + 0.05) {
                nearest = at.distanceToSqr(eye);
                found = shown;
            }
        }
        return found;
    }

    /** The item's own name, without a name from an anvil: "Potion of Healing", "Diamond Sword". */
    public static String name(ItemStack stack) {
        return stack.getItem().getName(stack).getString();
    }

    /** The same item. Things that are one item with different names (potions, player heads) must be the same kind too. */
    public static Predicate<ItemStack> like(ItemStack stack) {
        String name = name(stack);
        return other -> other.getItem() == stack.getItem() && name(other).equals(name);
    }

    /** The list that fills up the hotbar and the off hand again ("all 64 torch"), or null when nothing is running low. */
    public static String refill(Player player) {
        //#if MC >= 1.17
        Inventory inventory = player.getInventory();
        //#else
        Inventory inventory = player.inventory;
        //#endif
        List<com.cosmiclogic.stashradar.StashRadarLists.Stack> carried = new ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                // 0-8 is the hotbar, 40 the off hand
                carried.add(new com.cosmiclogic.stashradar.StashRadarLists.Stack(Ids.item(stack.getItem()), stack.getCount(),
                        stack.getMaxStackSize(), i < 9 || i == 40));
            }
        }
        return com.cosmiclogic.stashradar.StashRadarLists.refill(carried);
    }
}
